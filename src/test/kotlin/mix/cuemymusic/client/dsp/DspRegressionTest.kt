package mix.cuemymusic.client.dsp

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class DspRegressionTest {
    @Test
    fun identityPassesSamplesThroughUnchanged() {
        val input = sine(2, 1.0, 440.0)
        assertArrayEquals(input, process(input, 2, 0.0, 1.0, 4096))
    }

    @Test
    fun lowPassMufflesHighsAndKeepsLows() {
        fun level(hz: Double, enabled: Boolean): Double {
            val b = Biquad(1, RATE.toDouble())
            b.lowPass(if (enabled) 900.0 else 0.0)
            val x = FloatArray((RATE * 2).toInt()) { (sin(2 * PI * hz * it / RATE) * 0.5).toFloat() }
            b.process(x, x.size)
            var sum = 0.0
            for (i in x.size / 2 until x.size) sum += x[i] * x[i]
            return sqrt(sum / (x.size / 2))
        }
        val lowKept = 20 * log10(level(200.0, true) / level(200.0, false))
        val highCut = 20 * log10(level(8000.0, true) / level(8000.0, false))
        assertTrue(abs(lowKept) < 1.0, "200 Hz changed by " + lowKept + " dB")
        assertTrue(highCut < -30.0, "8 kHz only cut by " + highCut + " dB")
    }

    @Test
    fun fasterShortensWithoutChangingPitch() = check(1, 0.0, 1.2, 440.0)

    @Test
    fun slowerLengthensWithoutChangingPitch() = check(1, 0.0, 0.8, 440.0)

    @Test
    fun pitchDownKeepsLength() = check(1, -2.0, 1.0, 440.0)

    @Test
    fun pitchUpKeepsLength() = check(1, 5.0, 1.0, 440.0)

    @Test
    fun octaveUpRetainsHighsBelowNyquistWithoutAliasing() {
        fun gain(cyclesPerSample: Double): Double {
            val input = FloatArray(48_000) { (0.5 * sin(2 * PI * cyclesPerSample * it)).toFloat() }
            val resampler = Resampler(1).apply { rate = 2.0 }
            val source = FloatFifo(1).apply { put(input, 0, input.size) }
            val result = FloatFifo(1)
            resampler.finish(source, result)
            assertEquals(input.size / 2, result.frames)
            val output = FloatArray(result.frames)
            result.take(output, 0, output.size)
            val steady = output.copyOfRange(output.size / 4, output.size * 3 / 4)
            return 20 * log10(rms(steady, 0) / rms(input, 0))
        }
        nearDb(gain(0.18), 0.0, 1.0)
        val nearCutoff = gain(0.295)
        val farAbove = gain(0.36)
        assertTrue(nearCutoff < -30.0, "Near-cutoff alias only cut by $nearCutoff dB")
        assertTrue(farAbove < -40.0, "High-frequency alias only cut by $farAbove dB")
    }

    @Test
    fun pitchDownWhileFaster() = check(2, -2.0, 1.2, 440.0)

    @Test
    fun pitchUpWhileSlower() = check(2, 3.0, 0.75, 330.0)

    @Test
    fun slightlyFasterKeepsPitch() = check(1, 0.0, 130.0 / 120, 440.0)

    @Test
    fun stereoChannelsStaySeparate() {
        val frames = (RATE * 4).toInt()
        val input = FloatArray(frames * 2)
        for (f in 0 until frames) {
            input[2 * f] = (sin(2 * PI * 440 * f / RATE) * 0.5).toFloat()
            input[2 * f + 1] = (sin(2 * PI * 660 * f / RATE) * 0.5).toFloat()
        }
        val output = process(input, 2, -2.0, 1.2, 1000)
        val ratio = PitchTempoProcessor.semitonesToRatio(-2.0)
        near(frequency(output, 2, 0), 440 * ratio, 0.02)
        near(frequency(output, 2, 1), 660 * ratio, 0.02)
    }

    @Test
    fun oddChunksAndLiveChangesStayFinite() {
        val p = PitchTempoProcessor(2, RATE)
        val input = sine(2, 6.0, 440.0)
        val buffer = FloatArray(8192)
        val frames = input.size / 2
        var pos = 0
        var chunk = 1
        var produced = 0L
        while (pos < frames) {
            val n = minOf(chunk, frames - pos)
            p.setParams(PitchTempoProcessor.semitonesToRatio(((pos / 9000) % 5 - 2).toDouble()), 0.8 + (pos / 7000 % 4) * 0.15)
            p.put(input, pos * 2, n)
            pos += n
            chunk = chunk * 7 % 3001 + 1
            while (true) {
                val got = p.take(buffer, 0, buffer.size / 2)
                if (got == 0) break
                for (i in 0 until got * 2) assertTrue(buffer[i].isFinite() && abs(buffer[i]) <= 1.01f, "bad sample")
                produced += got
            }
        }
        assertTrue(produced > frames / 2, "too little output: $produced")
    }

    @Test
    fun flatEqualizerLeavesSamplesAlone() {
        val input = sine(2, 1.0, 440.0)
        val output = input.copyOf()
        val eq = Equalizer(2, RATE.toDouble())
        eq.setGains(FloatArray(6))
        eq.process(output, 0, output.size / 2)
        assertArrayEquals(input, output)
    }

    @Test
    fun peakBoostNetsHalfAfterHeadroom() = near(eqGainDb(floatArrayOf(0f, 0f, 12f, 0f, 0f, 0f), 910.0), 6.0, 0.08)

    @Test
    fun peakBoostBarelyTouchesFarBelow() = near(eqGainDb(floatArrayOf(0f, 0f, 12f, 0f, 0f, 0f), 100.0), -6.0, 0.1)

    @Test
    fun peakCutCutsFully() = near(eqGainDb(floatArrayOf(0f, 0f, 0f, -12f, 0f, 0f), 3600.0), -12.0, 0.05)

    @Test
    fun lowShelfReachesFullGainBelowAndHalfAtCorner() {
        nearDb(eqGainDb(floatArrayOf(12f, 0f, 0f, 0f, 0f, 0f), 15.0), 6.0, 1.0)
        nearDb(eqGainDb(floatArrayOf(12f, 0f, 0f, 0f, 0f, 0f), 60.0), 0.0, 1.0)
    }

    @Test
    fun highShelfReachesFullGainAboveAndHalfAtCorner() {
        nearDb(eqGainDb(floatArrayOf(0f, 0f, 0f, 0f, 0f, 12f), 22000.0), 6.0, 1.0)
        nearDb(eqGainDb(floatArrayOf(0f, 0f, 0f, 0f, 0f, 12f), 14000.0), 0.0, 1.0)
    }

    @Test
    fun everyBandBoostedStaysStable() {
        val rng = Random(2)
        val noise = FloatArray(RATE.toInt() * 2) { rng.nextFloat() * 2 - 1 }
        val eq = Equalizer(2, RATE.toDouble())
        eq.setGains(FloatArray(6) { 12f })
        eq.process(noise, 0, noise.size / 2)
        for (v in noise) assertTrue(v.isFinite() && abs(v) < 20, "unstable: $v")
    }

    private fun check(channels: Int, semitones: Double, speed: Double, hz: Double) {
        val seconds = 6.0
        val output = process(sine(channels, seconds, hz), channels, semitones, speed, 4096)
        near(output.size / channels / RATE.toDouble(), seconds / speed, 0.04)
        near(frequency(output, channels, 0), hz * PitchTempoProcessor.semitonesToRatio(semitones), 0.015)
    }

    private fun process(input: FloatArray, channels: Int, semitones: Double, speed: Double, chunkFrames: Int): FloatArray {
        val p = PitchTempoProcessor(channels, RATE)
        p.setParams(PitchTempoProcessor.semitonesToRatio(semitones), speed)
        val output = FloatArray(input.size * 3 + 48000 * channels)
        var written = 0
        val frames = input.size / channels
        for (pos in 0 until frames step chunkFrames) {
            p.put(input, pos * channels, minOf(chunkFrames, frames - pos))
            written += p.take(output, written * channels, Int.MAX_VALUE)
        }
        p.finish()
        written += p.take(output, written * channels, Int.MAX_VALUE)
        return output.copyOf(written * channels)
    }

    private fun frequency(samples: FloatArray, channels: Int, channel: Int): Double {
        val frames = samples.size / channels
        var crossings = 0
        var first = -1
        var last = -1
        for (f in frames / 4 + 1 until frames * 3 / 4) {
            if (samples[(f - 1) * channels + channel] < 0 && samples[f * channels + channel] >= 0) {
                if (first < 0) first = f
                last = f
                crossings++
            }
        }
        return (crossings - 1) * RATE.toDouble() / (last - first)
    }

    private fun eqGainDb(gains: FloatArray, hz: Double): Double {
        val x = sine(1, 2.0, hz)
        val before = rms(x, x.size / 2)
        val eq = Equalizer(1, RATE.toDouble())
        eq.setGains(gains)
        eq.process(x, 0, x.size)
        return 20 * log10(rms(x, x.size / 2) / before)
    }

    private fun rms(x: FloatArray, from: Int): Double {
        var s = 0.0
        for (i in from until x.size) s += x[i] * x[i]
        return sqrt(s / (x.size - from))
    }

    private fun sine(channels: Int, seconds: Double, hz: Double): FloatArray {
        val frames = (seconds * RATE).toInt()
        val output = FloatArray(frames * channels)
        for (f in 0 until frames) {
            val v = (sin(2 * PI * hz * f / RATE) * 0.5).toFloat()
            for (c in 0 until channels) output[f * channels + c] = v
        }
        return output
    }

    private fun nearDb(actual: Double, expected: Double, tolerance: Double) =
        assertEquals(expected, actual, tolerance, "dB")

    private fun near(actual: Double, expected: Double, relative: Double) =
        assertEquals(expected, actual, max(abs(expected) * relative, 0.3))

    private companion object {
        const val RATE = 48000f
    }
}
