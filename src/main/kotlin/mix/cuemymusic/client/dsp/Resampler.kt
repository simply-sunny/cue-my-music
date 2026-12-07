package mix.cuemymusic.client.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal class Resampler(private val channels: Int) {
    var rate = 1.0
    private var pos = 0.0
    private var kernelCutoff = 0.0
    private val kernel = FloatArray(PHASES * TAPS)

    fun process(input: FloatFifo, output: FloatFifo) {
        val available = input.frames
        var count = 0
        var p = pos
        while (p.toInt() + RIGHT < available) {
            p += rate
            count++
        }
        if (count == 0) return
        updateKernel()
        val dst = output.append(count)
        val src = input.array
        val base = input.offset
        val o = output.array
        for (k in 0 until count) {
            val center = pos.toInt()
            val phase = ((pos - center) * PHASES).toInt()
            val first = center - LEFT
            val startTap = maxOf(0, -first)
            val coefficient = phase * TAPS
            val start = base + first * channels
            for (c in 0 until channels) {
                var sample = 0f
                for (tap in startTap until TAPS) sample += src[start + tap * channels + c] * kernel[coefficient + tap]
                o[dst + k * channels + c] = sample
            }
            pos += rate
        }
        val drop = (pos.toInt() - LEFT).coerceAtLeast(0)
        input.consume(drop)
        pos -= drop
    }

    fun finish(input: FloatFifo, output: FloatFifo) {
        input.putSilence(RIGHT)
        process(input, output)
        input.clear()
        pos = 0.0
    }

    fun bypass(input: FloatFifo, output: FloatFifo) {
        input.consume(pos.toInt())
        input.moveAllTo(output)
        pos = 0.0
    }

    private fun updateKernel() {
        // Leave room for the filter's transition band before the output Nyquist limit.
        val cutoff = 0.47 / maxOf(1.0, rate)
        if (cutoff == kernelCutoff) return
        kernelCutoff = cutoff
        for (phase in 0 until PHASES) {
            val fraction = phase.toDouble() / PHASES
            val start = phase * TAPS
            var sum = 0.0
            for (tap in 0 until TAPS) {
                val distance = tap - LEFT - fraction
                val angle = PI * distance / RIGHT
                val window = 0.42 + 0.5 * cos(angle) + 0.08 * cos(2 * angle)
                val sinc = if (distance == 0.0) 2 * cutoff else sin(2 * PI * cutoff * distance) / (PI * distance)
                val weight = sinc * window
                kernel[start + tap] = weight.toFloat()
                sum += weight
            }
            for (tap in 0 until TAPS) kernel[start + tap] /= sum.toFloat()
        }
    }

    private companion object {
        const val TAPS = 32
        const val RIGHT = TAPS / 2
        const val LEFT = RIGHT - 1
        const val PHASES = 128
    }
}
