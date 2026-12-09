package mix.cuemymusic.client.config

import mix.cuemymusic.client.dsp.OrbitPattern
import mix.cuemymusic.client.dsp.OrbitSettings
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Settling
import mix.cuemymusic.client.player.Settling.Effect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.concurrent.ConcurrentHashMap
import mix.cuemymusic.client.library.Track

object TrackSettings {
    /** A stretch of the song, in seconds, that repeats instead of playing on. */
    data class Loop(val start: Double, val end: Double)

    class Override(
        var pitch: Float? = null,
        var speed: Float? = null,
        var eq: FloatArray? = null,
        var orbit: OrbitSettings? = null,
        var loop: Loop? = null,
    ) {
        val empty: Boolean get() = pitch == null && speed == null && eq == null && orbit == null && loop == null
    }

    private val FILE = Store.file("tracks.json")
    private val overrides = ConcurrentHashMap<String, Override>()

    var revision by mutableIntStateOf(0)
        private set

    fun of(track: Track?): Override? = track?.let { overrides[it.id] }

    fun hasOverrides(track: Track): Boolean = overrides[track.id]?.empty == false

    fun pitch(track: Track?): Float = of(track)?.pitch ?: CueConfig.pitch

    fun speed(track: Track?): Float = of(track)?.speed ?: CueConfig.speed

    fun eq(track: Track?): FloatArray = of(track)?.eq ?: CueConfig.eqGains

    fun orbit(track: Track?): OrbitSettings = of(track)?.orbit ?: CueConfig.orbitSettings

    fun loop(track: Track?): Loop? = of(track)?.loop

    fun setOrbit(track: Track, value: OrbitSettings?) = edit(track, Effect.ORBIT) { it.orbit = value }

    fun setLoop(track: Track, value: Loop?) {
        edit(track, null) { it.loop = value }
        CuePlayer.loopChanged(track)
    }

    fun setPitch(track: Track, value: Float?) = edit(track, Effect.PITCH) { it.pitch = value }

    fun setSpeed(track: Track, value: Float?) {
        if (CuePlayer.current == track) CuePlayer.settleClock()
        edit(track, Effect.SPEED) { it.speed = value }
    }

    fun setEq(track: Track, value: FloatArray?) = edit(track, Effect.EQ) { it.eq = value?.copyOf() }

    fun summary(track: Track): String {
        val o = of(track) ?: return ""
        return listOfNotNull(
            o.pitch?.let { "%+.1f st".format(it) },
            o.speed?.let { "%.2f×".format(it) },
            o.eq?.let { EqPresets.name(it) ?: "Custom EQ" },
            o.orbit?.let { if (it.on) "8D" else "8D off" },
            o.loop?.let { "Loop ${clock(it.start)}\u2013${clock(it.end)}" },
        ).joinToString(" · ")
    }

    fun resetAll(track: Track) {
        overrides.remove(track.id)
        changed()
    }

    private fun clock(seconds: Double): String = "%d:%02d".format(seconds.toInt() / 60, seconds.toInt() % 60)

    private fun edit(track: Track, effect: Effect?, block: (Override) -> Unit) {
        val o = overrides.getOrPut(track.id, ::Override)
        block(o)
        if (o.empty) overrides.remove(track.id)
        changed()
        if (effect != null) Settling.mark(effect, track)
    }

    private fun changed() {
        revision++
        val tracks = JsonObject()
        for ((id, o) in overrides) {
            tracks.add(id, JsonObject().apply {
                o.pitch?.let { addProperty("pitch", it) }
                o.speed?.let { addProperty("speed", it) }
                o.eq?.let { gains -> add("eq", JsonArray().apply { gains.forEach { add(it) } }) }
                o.loop?.let { add("loop", JsonObject().apply { addProperty("start", it.start); addProperty("end", it.end) }) }
                o.orbit?.let { orbit ->
                    add("orbit", JsonObject().apply {
                        addProperty("on", orbit.on)
                        addProperty("seconds", orbit.seconds)
                        addProperty("reverse", orbit.reverse)
                        addProperty("pattern", orbit.pattern.code)
                        addProperty("room", orbit.room)
                    })
                }
            })
        }
        Store.write(FILE, JsonObject().apply { add("tracks", tracks) })
    }

    fun load() {
        val root = Store.read(FILE) ?: return
        overrides.clear()
        root.getAsJsonObject("tracks")?.entrySet()?.forEach { (id, value) ->
            val o = value.asJsonObject
            overrides[id] = Override(
                o.get("pitch")?.asFloat,
                o.get("speed")?.asFloat,
                o.getAsJsonArray("eq")?.map { it.asFloat }?.toFloatArray()?.takeIf { it.size == EqPresets.BANDS },
                o.getAsJsonObject("orbit")?.let {
                    OrbitSettings(
                        it.get("on").asBoolean,
                        it.get("seconds").asFloat,
                        it.get("reverse").asBoolean,
                        OrbitPattern.of(it.get("pattern")?.asInt ?: 0),
                        it.get("room")?.asFloat ?: OrbitSettings.DEFAULT_ROOM,
                    )
                },
                o.getAsJsonObject("loop")?.let { Loop(it.get("start").asDouble, it.get("end").asDouble) },
            )
        }
        revision++
    }
}

object EqPresets {
    const val BANDS = 6
    val FREQUENCIES = floatArrayOf(60f, 230f, 910f, 3600f, 7000f, 14000f)
    val LABELS = listOf("60", "230", "910", "3.6k", "7k", "14k")
    const val MAX_DB = 12f

    val ALL: List<Pair<String, FloatArray>> = listOf(
        "Flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f),
        "Acoustic" to floatArrayOf(4f, 2f, 0.5f, 1.5f, 2.5f, 3f),
        "Bass Booster" to floatArrayOf(6f, 4f, 1f, 0f, 0f, 0f),
        "Bass Reducer" to floatArrayOf(-6f, -4f, -1f, 0f, 0f, 0f),
        "Classical" to floatArrayOf(4f, 3f, -1f, 0f, 2.5f, 4f),
        "Dance" to floatArrayOf(5f, 2f, -1f, 1.5f, 3f, 1f),
        "Deep" to floatArrayOf(4f, 2f, 1f, -1f, -2.5f, -4f),
        "Electronic" to floatArrayOf(4f, 1.5f, -1.5f, 1f, 3f, 4.5f),
        "Hip-Hop" to floatArrayOf(5f, 3.5f, 0f, -0.5f, 1.5f, 2.5f),
        "Jazz" to floatArrayOf(3f, 1.5f, -1.5f, 1f, 2f, 3f),
        "Latin" to floatArrayOf(3f, 0f, -1.5f, -1f, 1.5f, 4f),
        "Loudness" to floatArrayOf(5f, 2f, -1f, -1f, 1.5f, 4f),
        "Lounge" to floatArrayOf(-2f, 1f, 2.5f, 1f, -1f, 0f),
        "Piano" to floatArrayOf(2f, 1f, 0f, 2f, 2.5f, 3f),
        "Pop" to floatArrayOf(-1f, 1.5f, 3.5f, 2f, -0.5f, -1.5f),
        "R&B" to floatArrayOf(5f, 4f, -1.5f, -1f, 2.5f, 3f),
        "Rock" to floatArrayOf(4.5f, 2.5f, -1f, 0f, 2.5f, 4f),
        "Small Speakers" to floatArrayOf(5f, 3.5f, 1.5f, 0f, -1.5f, -3.5f),
        "Spoken Word" to floatArrayOf(-3f, 0f, 3f, 3.5f, 2f, -1.5f),
        "Treble Booster" to floatArrayOf(0f, 0f, 0f, 1.5f, 3.5f, 5.5f),
        "Treble Reducer" to floatArrayOf(0f, 0f, 0f, -1.5f, -3.5f, -5.5f),
        "Vocal Booster" to floatArrayOf(-1.5f, -2.5f, 2.5f, 3.5f, 2f, -1f),
    )

    fun name(gains: FloatArray): String? = ALL.firstOrNull { it.second.contentEquals(gains) }?.first
}
