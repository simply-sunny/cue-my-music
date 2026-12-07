package mix.cuemymusic.client.dsp

import kotlin.math.abs
import kotlin.math.pow

class PitchTempoProcessor(val channels: Int, sampleRate: Float) {
    private val stretcher = TimeStretcher(channels, sampleRate)
    private val resampler = Resampler(channels)
    private val input = FloatFifo(channels)
    private val stretched = FloatFifo(channels)
    private val output = FloatFifo(channels)
    private var pitch = 1.0
    private var tempo = 1.0

    val isIdentity: Boolean get() = abs(pitch - 1) < EPSILON && abs(tempo - 1) < EPSILON

    val isEmpty: Boolean get() = input.frames == 0 && stretched.frames == 0 && output.frames == 0

    val available: Int get() = output.frames

    fun setParams(pitch: Double, tempo: Double) {
        this.pitch = pitch
        this.tempo = tempo
    }

    fun put(interleaved: FloatArray, offset: Int, frames: Int) {
        input.put(interleaved, offset, frames)
        run(false)
    }

    fun finish() {
        run(true)
    }

    fun take(dst: FloatArray, offset: Int, maxFrames: Int): Int = output.take(dst, offset, maxFrames)

    private fun run(flush: Boolean) {
        val stretch = tempo / pitch
        if (abs(stretch - 1) > EPSILON) {
            if (stretcher.tempo != stretch) stretcher.tempo = stretch
            if (flush) stretcher.finish(input, stretched) else stretcher.process(input, stretched)
        } else {
            stretcher.reset()
            input.moveAllTo(stretched)
        }
        if (abs(pitch - 1) > EPSILON) {
            resampler.rate = pitch
            if (flush) resampler.finish(stretched, output) else resampler.process(stretched, output)
        } else {
            resampler.bypass(stretched, output)
        }
    }

    companion object {
        private const val EPSILON = 1e-4
        private const val SEMITONES = 12.0

        fun semitonesToRatio(semitones: Double): Double = 2.0.pow(semitones / SEMITONES)
    }
}
