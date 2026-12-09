package mix.cuemymusic.client.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BeatAnalyzerTest {
    private val rate = 44_100f

    private fun track(bpm: Double, offset: Double, seconds: Int, chord: List<Double>): FloatArray {
        val out = FloatArray((seconds * rate).toInt())
        val beat = 60.0 / bpm
        var t = offset
        var n = 0
        while (t < seconds) {
            val start = (t * rate).toInt()
            for (i in 0 until (0.25 * rate).toInt()) {
                if (start + i >= out.size) break
                val x = i / rate
                out[start + i] += (sin(2 * PI * 55 * x) * exp(-x * 18)).toFloat() * 0.9f
            }
            val off = start + (beat / 2 * rate).toInt()
            for (i in 0 until (0.03 * rate).toInt()) {
                if (off + i >= out.size) break
                out[off + i] += ((Math.random() - 0.5) * exp(-i / (0.006 * rate))).toFloat() * 0.4f
            }
            t += beat
            n++
        }
        for (i in out.indices) for (f in chord) out[i] += (sin(2 * PI * f * i / rate) * 0.08).toFloat()
        return out
    }

    private fun analyze(samples: FloatArray): BeatAnalyzer.Result {
        val a = BeatAnalyzer(rate)
        var i = 0
        while (i < samples.size) {
            val n = minOf(4096, samples.size - i)
            a.feed(samples.copyOfRange(i, i + n), n)
            i += n
        }
        return a.finish()
    }

    @Test
    fun findsTheTempoAndFirstBeat() {
        val problems = ArrayList<String>()
        for (bpm in listOf(96.0, 120.0, 128.0, 140.0)) {
            val r = analyze(track(bpm, 0.37, 40, listOf(220.0, 261.63, 329.63)))
            val period = 60 / bpm
            val error = abs(((r.firstBeat - 0.37) / period).let { it - Math.round(it) }) * period
            if (abs(r.bpm - bpm) >= 1.0 || error >= 0.04) problems.add("bpm=$bpm found ${r.bpm} first=${r.firstBeat} errorMs=${(error * 1000).toInt()}")
        }
        assertTrue(problems.isEmpty(), problems.joinToString("; "))
    }

    @Test
    fun findsTheKey() {
        assertEquals("8A", analyze(track(120.0, 0.0, 30, listOf(220.0, 261.63, 329.63))).key)
        assertEquals("8B", analyze(track(120.0, 0.0, 30, listOf(261.63, 329.63, 392.0))).key)
        assertEquals("9B", analyze(track(120.0, 0.0, 30, listOf(196.0, 246.94, 293.66, 392.0))).key)
    }

    @Test
    fun drawsThreeBands() {
        val r = analyze(track(120.0, 0.0, 20, listOf(220.0)))
        assertNotNull(r.low)
        assertEquals(r.low.size, r.mid.size)
        assertTrue(r.low.size in 399..401)
        assertTrue(r.low.maxOf { it.toInt() and 255 } > 150, "bass shows")
    }

    @Test
    fun camelotWheelCompatibility() {
        assertTrue(BeatAnalyzer.compatible("8A", "8B"))
        assertTrue(BeatAnalyzer.compatible("12B", "1B"))
        assertTrue(!BeatAnalyzer.compatible("8A", "10A"))
        assertEquals("8B", BeatAnalyzer.camelot(3, false))
    }
}
