package mix.cuemymusic.client.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class Biquad(private val channels: Int, private val rate: Double) {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val state = Array(channels) { DoubleArray(4) }
    var bypass = true
        private set

    fun highPass(frequency: Double) {
        if (frequency <= MIN_FREQUENCY) return off()
        val w = 2 * PI * frequency / rate
        val alpha = sin(w) / (2 * Q)
        val c = cos(w)
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun lowPass(frequency: Double) {
        if (frequency <= 0.0) return off()
        val w = 2 * PI * frequency / rate
        val alpha = sin(w) / (2 * Q)
        val c = cos(w)
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun lowShelf(frequency: Double, gainDb: Double) {
        if (gainDb == 0.0) return off()
        val a = 10.0.pow(gainDb / 40)
        val w = 2 * PI * frequency / rate
        val c = cos(w)
        val alpha = sin(w) / 2 * sqrt(2.0)
        val s = 2 * sqrt(a) * alpha
        set(
            a * ((a + 1) - (a - 1) * c + s), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - s),
            (a + 1) + (a - 1) * c + s, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - s,
        )
    }

    private fun off() {
        if (!bypass) for (s in state) s.fill(0.0)
        bypass = true
    }

    private fun set(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
        b0 = nb0 / na0
        b1 = nb1 / na0
        b2 = nb2 / na0
        a1 = na1 / na0
        a2 = na2 / na0
        bypass = false
    }

    fun process(samples: FloatArray, frames: Int) {
        if (bypass) return
        for (c in 0 until channels) {
            val s = state[c]
            var x1 = s[0]
            var x2 = s[1]
            var y1 = s[2]
            var y2 = s[3]
            for (f in 0 until frames) {
                val i = f * channels + c
                if (i >= samples.size) break
                val x = samples[i].toDouble()
                val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1
                x1 = x
                y2 = y1
                y1 = y
                samples[i] = y.toFloat()
            }
            s[0] = x1
            s[1] = x2
            s[2] = y1
            s[3] = y2
        }
    }

    private companion object {
        const val Q = 0.7071
        const val MIN_FREQUENCY = 25.0
    }
}
