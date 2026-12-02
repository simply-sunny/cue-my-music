package mix.cuemymusic.client.dsp

import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal class TimeStretcher(private val channels: Int, private val sampleRate: Float) {
    private val overlap = maxOf(MIN_OVERLAP, (sampleRate * OVERLAP_SECONDS).roundToInt())
    private val tail = FloatArray(overlap * channels)
    private var sequence = 0
    private var seek = 0
    private var skipCarry = 0.0
    private var primed = false

    var tempo = 1.0
        set(value) {
            field = value
            val t = value.coerceIn(MIN_TEMPO, MAX_TEMPO)
            val seqMs = (SEQUENCE_MS - SEQUENCE_SLOPE * (t - MIN_TEMPO)).coerceIn(MIN_SEQUENCE_MS, SEQUENCE_MS)
            val seekMs = (SEEK_MS - SEEK_SLOPE * (t - MIN_TEMPO)).coerceIn(MIN_SEEK_MS, SEEK_MS)
            sequence = maxOf(2 * overlap + 1, (seqMs * sampleRate / MILLIS).toInt())
            seek = maxOf(1, (seekMs * sampleRate / MILLIS).toInt())
        }

    init {
        tempo = 1.0
    }

    private fun needed(): Int = maxOf(sequence + seek, ceil((sequence - overlap) * tempo + skipCarry).toInt())

    fun process(input: FloatFifo, output: FloatFifo) {
        while (input.frames >= needed()) {
            val src = input.array
            val base = input.offset
            if (primed) {
                splice(src, base + bestOffset(src, base) * channels, output)
            } else {
                output.put(src, base, sequence - overlap)
                System.arraycopy(src, base + (sequence - overlap) * channels, tail, 0, tail.size)
                primed = true
            }
            val skip = (sequence - overlap) * tempo + skipCarry
            val whole = skip.toInt()
            skipCarry = skip - whole
            input.consume(whole)
        }
    }

    fun finish(input: FloatFifo, output: FloatFifo) {
        input.putSilence(needed())
        process(input, output)
        input.clear()
    }

    fun reset() {
        primed = false
        skipCarry = 0.0
    }

    private fun splice(src: FloatArray, at: Int, output: FloatFifo) {
        val dst = output.append(sequence - overlap)
        val o = output.array
        for (f in 0 until overlap) {
            val w = f.toFloat() / overlap
            for (c in 0 until channels) {
                val i = f * channels + c
                o[dst + i] = tail[i] * (1 - w) + src[at + i] * w
            }
        }
        val body = (sequence - 2 * overlap) * channels
        System.arraycopy(src, at + overlap * channels, o, dst + overlap * channels, body)
        System.arraycopy(src, at + (sequence - overlap) * channels, tail, 0, tail.size)
    }

    private fun bestOffset(src: FloatArray, base: Int): Int {
        var best = 0
        var bestScore = Double.NEGATIVE_INFINITY
        for (off in 0 until seek step COARSE_STEP) {
            val s = score(src, base + off * channels)
            if (s > bestScore) {
                bestScore = s
                best = off
            }
        }
        for (off in maxOf(0, best - REFINE)..minOf(seek - 1, best + REFINE)) {
            val s = score(src, base + off * channels)
            if (s > bestScore) {
                bestScore = s
                best = off
            }
        }
        return best
    }

    private fun score(src: FloatArray, at: Int): Double {
        var corr = 0.0
        var energy = MIN_ENERGY
        for (i in tail.indices) {
            val x = src[at + i]
            corr += tail[i] * x
            energy += x * x
        }
        return corr / sqrt(energy)
    }

    private companion object {
        const val MIN_OVERLAP = 16
        const val OVERLAP_SECONDS = 0.008f
        const val MIN_TEMPO = 0.5
        const val MAX_TEMPO = 2.0
        const val SEQUENCE_MS = 125.0
        const val MIN_SEQUENCE_MS = 40.0
        const val SEQUENCE_SLOPE = 50 / 1.5
        const val SEEK_MS = 25.0
        const val MIN_SEEK_MS = 15.0
        const val SEEK_SLOPE = 10 / 1.5
        const val MILLIS = 1000
        const val COARSE_STEP = 4
        const val REFINE = 3
        const val MIN_ENERGY = 1e-9
    }
}
