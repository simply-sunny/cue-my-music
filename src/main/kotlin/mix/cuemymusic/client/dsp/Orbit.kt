package mix.cuemymusic.client.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class OrbitPattern(val label: String, val code: Int) {
    CIRCLE("Circle", 0) {
        override fun x(angle: Double) = sin(angle)
        override fun z(angle: Double) = cos(angle)
    },
    EIGHT("Figure 8", 1) {
        override fun x(angle: Double) = sin(angle)
        override fun z(angle: Double) = sin(2 * angle)
    },
    EARS("Ear to Ear", 3) {
        override fun x(angle: Double) = sin(angle)
        override fun z(angle: Double) = 0.0
    },
    ;

    abstract fun x(angle: Double): Double
    abstract fun z(angle: Double): Double

    companion object {
        fun of(code: Int): OrbitPattern = entries.find { it.code == code } ?: CIRCLE
    }
}

class Hold(val x: Float, val z: Float, val weight: Float) {
    companion object {
        val NONE = Hold(0f, 0f, 0f)
    }
}

data class OrbitSettings(
    val on: Boolean,
    val seconds: Float,
    val reverse: Boolean,
    val pattern: OrbitPattern = OrbitPattern.CIRCLE,
    val room: Float = DEFAULT_ROOM,
) {
    fun describe(): String = if (on) "${pattern.label}, %.1f s".format(seconds) else "Off"

    fun angle(at: Double): Double = (if (reverse) -1 else 1) * (at / seconds % 1) * 2 * PI

    companion object {
        const val DEFAULT_ROOM = 0.5f
    }
}

class Orbit(private val channels: Int, private val rate: Double) {
    private val ring = Array(2) { FloatArray(RING) }
    private val low = FloatArray(2)
    private val dry = FloatArray(2)
    private var at = 0
    private var mix = 0f
    private var x = 0f
    private var z = 0f
    private var away = 0f
    private var placed = false
    private val glide = (1 / (GLIDE_SECONDS * rate)).toFloat()

    private val ease = (1 / (EASE_SECONDS * rate)).toFloat()
    private val behindCut = (1 - exp(-2 * PI * BEHIND_HZ / rate)).toFloat()
    private val earDelay = (EAR_DELAY_SECONDS * rate).toFloat()
    private val rooms = Array(2) { Room(rate, it * EAR_SPREAD) }

    fun process(samples: FloatArray, frames: Int, settings: OrbitSettings, start: Double = 0.0, hold: Hold = Hold.NONE) {
        if (channels != 2 || (!settings.on && hold.weight == 0f && mix == 0f)) return
        val target = if (settings.on) 1f else hold.weight
        val room = settings.room.coerceIn(0f, 1f) * ROOM
        for (frame in 0 until frames) {
            mix += (target - mix).coerceIn(-ease, ease)
            val angle = settings.angle(start + frame / rate)
            val fromX = if (settings.on) settings.pattern.x(angle).toFloat() else 0f
            val fromZ = if (settings.on) settings.pattern.z(angle).toFloat() else 1f
            val toX = fromX + (hold.x - fromX) * hold.weight
            val toZ = fromZ + (hold.z - fromZ) * hold.weight
            x = if (placed) x + (toX - x) * glide else toX
            z = if (placed) z + (toZ - z) * glide else toZ
            away = if (placed) away + (hold.weight - away) * glide else hold.weight
            placed = true
            val pan = x * (REACH + (1 - REACH) * away)
            val behind = max(max(0f, -z) * REACH, away * AWAY_DULL)
            val left = samples[frame * 2]
            val right = samples[frame * 2 + 1]
            val mid = (left + right) / 2
            val side = (left - right) / 2 * (1 - NARROW * REACH)
            dry[0] = left
            dry[1] = right
            for (ear in 0..1) {
                ring[ear][at] = if (ear == 0) mid + side else mid - side
                val far = max(0f, if (ear == 0) pan else -pan)
                val delay = min(far * earDelay, (RING - 2).toFloat())
                val whole = delay.toInt()
                val part = delay - whole
                val x = ring[ear][(at - whole) and MASK] * (1 - part) + ring[ear][(at - whole - 1) and MASK] * part
                low[ear] += behindCut * (x - low[ear])
                val direct = (x + (low[ear] - x) * behind) * (1 - FAR_LOSS * far) * (1 - BEHIND_LOSS * behind) * (1 - AWAY_LOSS * away)
                val wet = direct * DIRECT + rooms[ear].next(mid) * room * (1 - AWAY_DRY * away)
                samples[frame * 2 + ear] = dry[ear] + (wet - dry[ear]) * mix
            }
            at = (at + 1) and MASK
        }
        if (mix == 0f) rooms.forEach(Room::clear)
    }

    private companion object {
        const val RING = 128
        const val MASK = RING - 1
        const val EASE_SECONDS = 0.05
        const val GLIDE_SECONDS = 0.02
        const val BEHIND_HZ = 3500.0
        const val EAR_DELAY_SECONDS = 0.00063
        const val REACH = 0.7f
        const val NARROW = 0.7f
        const val AWAY_DULL = 1.1f
        const val AWAY_LOSS = 0.45f
        const val AWAY_DRY = 0.7f
        const val FAR_LOSS = 0.85f
        const val BEHIND_LOSS = 0.2f
        const val DIRECT = 0.9f
        const val ROOM = 0.05f
        const val EAR_SPREAD = 23
    }
}

private class Room(private val rate: Double, private val spread: Int) {
    private fun line(samples: Int) = FloatArray(((samples + spread) * rate / 44100).toInt())

    private val combs = intArrayOf(1116, 1188, 1277, 1356).map(::line)
    private val passes = intArrayOf(556, 441).map(::line)
    private val combAt = IntArray(combs.size)
    private val passAt = IntArray(passes.size)
    private val damped = FloatArray(combs.size)

    fun next(input: Float): Float {
        var out = 0f
        for (i in combs.indices) {
            val buffer = combs[i]
            val p = combAt[i]
            val echo = buffer[p]
            damped[i] += (echo - damped[i]) * (1 - DAMP)
            buffer[p] = input + damped[i] * FEEDBACK
            combAt[i] = if (p + 1 == buffer.size) 0 else p + 1
            out += echo
        }
        for (i in passes.indices) {
            val buffer = passes[i]
            val p = passAt[i]
            val held = buffer[p]
            buffer[p] = out + held * 0.5f
            passAt[i] = if (p + 1 == buffer.size) 0 else p + 1
            out = held - out * 0.5f
        }
        return out
    }

    fun clear() {
        combs.forEach { it.fill(0f) }
        passes.forEach { it.fill(0f) }
        damped.fill(0f)
    }

    private companion object {
        const val FEEDBACK = 0.8f
        const val DAMP = 0.3f
    }
}
