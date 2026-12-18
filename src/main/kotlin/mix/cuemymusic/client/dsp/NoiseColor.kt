package mix.cuemymusic.client.dsp

import java.util.SplittableRandom
import kotlin.math.sqrt

// levels are matched by ear weighting, so white and pink sit below brown
enum class NoiseColor(val label: String, private val level: Float) {
    WHITE("White", 0.09f),
    PINK("Pink", 0.125f),
    BROWN("Brown", 0.2f),
    BLACK("Black", 0.2f),
    GREEN("Green", 0.105f),
    BLUE("Blue", 0.1f),
    VIOLET("Violet", 0.105f);

    fun loop(frames: Int, rate: Int): ShortArray {
        val fade = rate / 4
        val out = ShortArray(frames * 2)
        for (side in 0..1) {
            val x = render(WARM_UP + frames + fade, rate, SplittableRandom(side + 1L))
            for (i in 0 until fade) {
                val t = i / fade.toFloat()
                x[WARM_UP + i] = x[WARM_UP + i] * sqrt(t) + x[WARM_UP + frames + i] * sqrt(1 - t)
            }
            var power = 0.0
            for (i in 0 until frames) power += x[WARM_UP + i] * x[WARM_UP + i].toDouble()
            val scale = level / sqrt(power / frames).toFloat()
            for (i in 0 until frames) out[i * 2 + side] = ((x[WARM_UP + i] * scale).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun render(frames: Int, rate: Int, random: SplittableRandom): FloatArray {
        val x = FloatArray(frames) { (random.nextDouble() * 2 - 1).toFloat() }
        fun filter(set: Biquad.() -> Unit) = Biquad(1, rate.toDouble()).apply(set).process(x, frames)
        when (this) {
            WHITE -> {}
            PINK -> pink(x)
            BROWN -> brown(x)
            BLACK -> { brown(x); filter { lowPass(120.0) } }
            GREEN -> { filter { highPass(300.0) }; filter { lowPass(800.0) } }
            BLUE -> { pink(x); differentiate(x) }
            VIOLET -> differentiate(x)
        }
        if (this == BROWN || this == BLACK) filter { highPass(30.0) }
        return x
    }

    // Paul Kellet's pink filter
    private fun pink(x: FloatArray) {
        val b = DoubleArray(6)
        var last = 0.0
        for (i in x.indices) {
            val w = x[i].toDouble()
            var sum = w * 0.5362 + last
            for (k in b.indices) {
                b[k] = PINK_POLES[k] * b[k] + w * PINK_GAINS[k]
                sum += b[k]
            }
            last = w * 0.115926
            x[i] = sum.toFloat()
        }
    }

    private fun brown(x: FloatArray) {
        var y = 0f
        for (i in x.indices) {
            y = y * 0.998f + x[i]
            x[i] = y
        }
    }

    private fun differentiate(x: FloatArray) {
        for (i in x.lastIndex downTo 1) x[i] -= x[i - 1]
    }

    companion object {
        private const val WARM_UP = 44100
        private val PINK_POLES = doubleArrayOf(0.99886, 0.99332, 0.96900, 0.86650, 0.55000, -0.7616)
        private val PINK_GAINS = doubleArrayOf(0.0555179, 0.0750759, 0.1538520, 0.3104856, 0.5329522, -0.0168980)

        fun of(name: String): NoiseColor? = entries.firstOrNull { it.name == name }
    }
}
