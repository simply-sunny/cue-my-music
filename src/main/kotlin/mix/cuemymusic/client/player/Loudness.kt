package mix.cuemymusic.client.player

import com.google.gson.JsonObject
import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.library.*
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow

object Loudness {
    private class Entry(val db: Float, val peak: Float)

    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private val FILE = Store.file("loudness.json")
    private val cache = ConcurrentHashMap<String, Entry>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "cuemymusic-loudness").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }

    @Volatile
    private var loaded = false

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

    internal fun info(track: Track): Pair<Float, Float>? = cache[track.location.toString()]?.let { it.db to it.peak }

    fun warm() {
        if (!CueConfig.normalize) return
        load()
        MusicLibrary.all.forEach(::measureLater)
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
        val powers = ArrayList<Double>()
        var sum = 0.0
        var count = 0
        var peak = 0f
        val opened = decodeTrack(track) { rate, channels ->
            val block = (rate * BLOCK_SECONDS).toInt() * channels
            FloatConsumer { v ->
                sum += v * v.toDouble()
                if (abs(v) > peak) peak = abs(v)
                if (++count >= block) {
                    powers.add(sum / count)
                    sum = 0.0
                    count = 0
                }
            }
        }
        return if (opened) level(powers, peak) else null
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
        synchronized(cache) {
            if (loaded) return
            Store.read(FILE) { root ->
                root.getAsJsonObject("tracks")?.entrySet()?.forEach { (key, value) ->
                    val o = value.asJsonObject
                    cache[key] = Entry(o["db"].asFloat, o["peak"].asFloat)
                }
            }
            loaded = true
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
