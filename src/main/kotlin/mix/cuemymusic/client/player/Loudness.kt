package mix.cuemymusic.client.player

import com.google.gson.JsonObject
import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Track
//? if > 1.8.9 {
import net.minecraft.client.sounds.JOrbisAudioStream
//?} else {
/*import paulscode.sound.codecs.CodecJOrbis
import java.io.InputStream
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.nio.ByteBuffer
import java.nio.ByteOrder*/
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow

/** Measures how loud each song is once, so Normalize Loudness can bring them to one level. */
object Loudness {
    private class Entry(val db: Float, val peak: Float)

    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private val FILE = Store.file("loudness.json")
    private val cache = ConcurrentHashMap<String, Entry>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "cuemymusic-loudness").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private var loaded = false

    /** Multiplier for a song, 1 when it is off or not measured yet. */
    fun gain(track: Track): Float {
        if (!CueConfig.normalize) return 1f
        load()
        val entry = cache[track.location.toString()]
        if (entry == null) {
            measureLater(track)
            return 1f
        }
        val wanted = 10.0.pow(((TARGET_DB - entry.db) / DB_PER_AMPLITUDE).toDouble()).toFloat()
        val headroom = if (entry.peak > 0f) PEAK_LIMIT / entry.peak else wanted
        return min(wanted, headroom).coerceIn(MIN_GAIN, MAX_GAIN)
    }

    /** Measured level in dB and peak, for tests. */
    internal fun info(track: Track): Pair<Float, Float>? = cache[track.location.toString()]?.let { it.db to it.peak }

    fun warm() {
        if (CueConfig.normalize) MusicLibrary.all.forEach(::measureLater)
    }

    private fun measureLater(track: Track) {
        val key = track.location.toString()
        if (cache.containsKey(key) || !pending.add(key)) return
        worker.execute {
            try {
                measure(track)?.let {
                    cache[key] = it
                    save()
                }
            } catch (e: Exception) {
                LOGGER.warn("Couldn't measure loudness of {}", key, e)
            } finally {
                pending.remove(key)
            }
        }
    }

    private fun measure(track: Track): Entry? {
        //? if > 1.8.9 {
        val resource = mc.resourceManager.getResource(MusicLibrary.file(track.location)).orElse(null) ?: return null
        resource.open().use { input ->
            val stream = JOrbisAudioStream(input)
            val channels = stream.format.channels
            val block = (stream.format.sampleRate * BLOCK_SECONDS).toInt() * channels
            val powers = ArrayList<Double>()
            var sum = 0.0
            var count = 0
            var peak = 0f
            val sink = FloatConsumer { v ->
                sum += v * v.toDouble()
                if (abs(v) > peak) peak = abs(v)
                if (++count >= block) {
                    powers.add(sum / count)
                    sum = 0.0
                    count = 0
                }
            }
            while (stream.readChunk(sink)) Unit
            return level(powers, peak)
        }
        //?} else {
        /*val resource = runCatching { mc.resourceManager.getResource(MusicLibrary.file(track.location)) }.getOrNull() ?: return null
        resource.asStream().use { input ->
            val codec = CodecJOrbis()
            val url = URL(null, "cuemymusic://loudness", object : URLStreamHandler() {
                override fun openConnection(u: URL): URLConnection = object : URLConnection(u) {
                    override fun connect() {}
                    override fun getInputStream(): InputStream = input
                }
            })
            if (!codec.initialize(url)) return null
            try {
                val fmt = codec.audioFormat ?: return null
                val block = (fmt.sampleRate * BLOCK_SECONDS).toInt() * fmt.channels
                val powers = ArrayList<Double>()
                var sum = 0.0
                var count = 0
                var peak = 0f
                while (!codec.endOfStream()) {
                    val buf = codec.read() ?: break
                    val bytes = buf.audioData ?: continue
                    val order = if (fmt.isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
                    val bb = ByteBuffer.wrap(bytes).order(order)
                    while (bb.remaining() >= 2) {
                        val v = bb.getShort() / 32768f
                        sum += v * v.toDouble()
                        if (abs(v) > peak) peak = abs(v)
                        if (++count >= block) {
                            powers.add(sum / count)
                            sum = 0.0
                            count = 0
                        }
                    }
                }
                return level(powers, peak)
            } finally {
                codec.cleanup()
            }
        }*/
        //?}
    }

    private fun level(powers: List<Double>, peak: Float): Entry? {
        val audible = powers.filter { it > SILENCE }
        if (audible.isEmpty()) return null
        val first = audible.average()
        val gated = audible.filter { it > first * RELATIVE_GATE }
        val mean = (if (gated.isEmpty()) audible else gated).average()
        return Entry((DB_PER_POWER * log10(mean)).toFloat(), peak)
    }

    private fun load() {
        if (loaded) return
        loaded = true
        val root = Store.read(FILE) ?: return
        root.getAsJsonObject("tracks")?.entrySet()?.forEach { (key, value) ->
            val o = value.asJsonObject
            cache[key] = Entry(o["db"].asFloat, o["peak"].asFloat)
        }
    }

    @Synchronized
    private fun save() {
        val tracks = JsonObject()
        cache.forEach { (key, e) -> tracks.add(key, JsonObject().apply { addProperty("db", e.db); addProperty("peak", e.peak) }) }
        Store.write(FILE, JsonObject().apply { add("tracks", tracks) })
    }

    private const val TARGET_DB = -28f
    private const val DB_PER_POWER = 10f
    private const val DB_PER_AMPLITUDE = 20f
    private const val BLOCK_SECONDS = 0.4
    private const val SILENCE = 1e-7
    private const val RELATIVE_GATE = 0.1
    private const val PEAK_LIMIT = 0.97f
    private const val MIN_GAIN = 0.25f
    private const val MAX_GAIN = 6f
}
