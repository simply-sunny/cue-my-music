package mix.cuemymusic.client.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonObject
import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.client.dsp.BeatAnalyzer
import mix.cuemymusic.client.player.decodeTrack
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?} else {
/*import net.minecraft.resource.Identifier*/
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingDeque
import kotlin.math.max
import kotlin.math.min

/** What the mixer knows about a song: its tempo, beat grid, key and a three-band waveform. */
object Analysis {
    const val RATE = BeatAnalyzer.WAVE_RATE

    class Info(
        val seconds: Double,
        val bpm: Double,
        val firstBeat: Double,
        val key: String?,
        val low: ByteArray,
        val mid: ByteArray,
        val high: ByteArray,
    ) {
        val peaks: FloatArray = FloatArray(low.size) { max(low[it].toInt() and 255, max(mid[it].toInt() and 255, high[it].toInt() and 255)) / 255f }
        private val loud: Float = peaks.sortedArray().let { if (it.isEmpty()) 0f else it[(it.size * 0.9).toInt().coerceAtMost(it.lastIndex)] }
        val hasBeat: Boolean get() = bpm > 0.0
        val beat: Double get() = if (hasBeat) 60.0 / bpm else 0.5
        val bar: Double get() = beat * BEATS_PER_BAR

        /** The first beat at or after `second`. */
        fun beatAtOrAfter(second: Double): Double {
            if (!hasBeat) return second
            val n = Math.ceil((second - firstBeat) / beat - 1e-6)
            return firstBeat + max(0.0, n) * beat
        }

        /** The last beat at or before `second`. */
        fun beatAtOrBefore(second: Double): Double {
            if (!hasBeat) return second
            val n = Math.floor((second - firstBeat) / beat + 1e-6)
            return firstBeat + max(0.0, n) * beat
        }

        fun musicalStart(): Double {
            val i = peaks.indexOfFirst { it > loud * QUIET }
            return if (i < 0) 0.0 else i.toDouble() / RATE
        }

        fun musicalEnd(): Double {
            val i = peaks.indexOfLast { it > loud * QUIET }
            return if (i < 0) seconds else (i + 1).toDouble() / RATE
        }

        fun tailDecay(): Double {
            val end = musicalEnd()
            val i = peaks.indexOfLast { it > loud * HALF }
            return if (i < 0) 0.0 else (end - i.toDouble() / RATE).coerceAtLeast(0.0)
        }
    }

    const val BEATS_PER_BAR = 4
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private const val VERSION = 1
    private const val QUIET = 0.1f
    private const val HALF = 0.5f
    private val DIR = Store.DIR.resolve("analysis")
    private val cache = ConcurrentHashMap<Identifier, Info>()
    private val queue = LinkedBlockingDeque<Identifier>()
    private val failed = ConcurrentHashMap.newKeySet<Identifier>()
    private val worker by lazy {
        Thread(::work, "Cue My Music analysis").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    var revision by mutableIntStateOf(0)
        private set

    fun get(track: Track): Info? {
        cache[track.location]?.let { return it }
        request(track)
        return null
    }

    fun peek(track: Track): Info? = cache[track.location]

    fun request(track: Track) {
        val location = track.location
        if (cache.containsKey(location) || location in failed) return
        queue.remove(location)
        queue.offerFirst(location)
        worker
    }

    fun clear() {
        cache.clear()
        failed.clear()
        queue.clear()
        revision++
    }

    /** Stores a result without decoding, for tests and previews. */
    fun put(location: Identifier, info: Info) {
        cache[location] = info
        revision++
    }

    private fun work() {
        while (true) {
            val location = queue.take()
            if (cache.containsKey(location)) continue
            try {
                val info = load(location) ?: analyze(location)?.also { save(location, it) }
                if (info == null) failed.add(location) else cache[location] = info
                revision++
            } catch (e: Exception) {
                failed.add(location)
                LOGGER.warn("Couldn't analyze {}", location, e)
            }
        }
    }

    private fun analyze(location: Identifier): Info? {
        val track = MusicLibrary.get(location) ?: return null
        var analyzer: BeatAnalyzer? = null
        val mono = FloatArray(MONO_CHUNK)
        var filled = 0
        val opened = decodeTrack(track) { rate, channels ->
            val beats = BeatAnalyzer(rate.toFloat())
            analyzer = beats
            var channel = 0
            var sum = 0f
            FloatConsumer { v ->
                sum += v
                if (++channel == channels) {
                    mono[filled++] = sum / channels
                    sum = 0f
                    channel = 0
                    if (filled == MONO_CHUNK) {
                        beats.feed(mono, filled)
                        filled = 0
                    }
                }
            }
        }
        val beats = analyzer
        if (!opened || beats == null) return null
        if (filled > 0) beats.feed(mono, filled)
        val r = beats.finish()
        return Info(r.seconds, r.bpm, r.firstBeat, r.key, r.low, r.mid, r.high)
    }

    private val SAFE_NAME = Regex("[^A-Za-z0-9._-]")
    private val B64_DEC = Base64.getDecoder()
    private val B64_ENC = Base64.getEncoder()

    private fun file(location: Identifier) = DIR.resolve(location.toString().replace(SAFE_NAME, "_") + ".json")

    private fun load(location: Identifier): Info? {
        val root = Store.read(file(location)) ?: return null
        if (root["analysis"]?.asInt != VERSION) return null
        return Info(
            root["seconds"].asDouble, root["bpm"].asDouble, root["firstBeat"].asDouble, root["key"]?.takeIf { !it.isJsonNull }?.asString,
            B64_DEC.decode(root["low"].asString), B64_DEC.decode(root["mid"].asString), B64_DEC.decode(root["high"].asString),
        )
    }

    private fun save(location: Identifier, info: Info) {
        Files.createDirectories(DIR)
        Store.write(file(location), JsonObject().apply {
            addProperty("analysis", VERSION)
            addProperty("seconds", info.seconds)
            addProperty("bpm", info.bpm)
            addProperty("firstBeat", info.firstBeat)
            info.key?.let { addProperty("key", it) }
            addProperty("low", B64_ENC.encodeToString(info.low))
            addProperty("mid", B64_ENC.encodeToString(info.mid))
            addProperty("high", B64_ENC.encodeToString(info.high))
        })
    }

    private const val MONO_CHUNK = 4096
    internal fun bpmWithin(a: Double, b: Double, share: Double): Boolean = a > 0 && b > 0 && min(a, b) / max(a, b) >= 1 - share
}
