package mix.cuemymusic.client.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class Equalizer(private val channels: Int, private val sampleRate: Double) {
    private val gains = DoubleArray(BANDS)
    private val coeffs = Array(BANDS) { DoubleArray(COEFFS) }
    private val state = Array(BANDS) { Array(channels) { DoubleArray(STATE) } }
    private var headroom = 1.0

    var isFlat = true
        private set

    init {
        for (band in 0 until BANDS) design(band)
    }

    fun setGains(db: FloatArray?) {
        var changed = false
        var maxBoost = 0.0
        var allZero = true
        for (band in 0 until BANDS) {
            val g = db?.getOrNull(band)?.toDouble()?.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB) ?: 0.0
            if (g != gains[band]) {
                gains[band] = g
                design(band)
                changed = true
            }
            maxBoost = maxOf(maxBoost, g)
            allZero = allZero && g == 0.0
        }
        if (!changed) return
        headroom = 10.0.pow(-maxBoost / 2 / DB)
        if (allZero && !isFlat) reset()
        isFlat = allZero
    }

    fun process(samples: FloatArray, offset: Int, frames: Int) {
        if (isFlat) return
        for (band in 0 until BANDS) {
            if (gains[band] != 0.0) {
                for (c in 0 until channels) filter(band, c, samples, offset, frames)
            }
        }
        if (headroom != 1.0) {
            val h = headroom.toFloat()
            for (i in offset until offset + frames * channels) samples[i] *= h
        }
    }

    fun reset() {
        for (band in state) for (s in band) s.fill(0.0)
    }

    private fun filter(band: Int, channel: Int, samples: FloatArray, offset: Int, frames: Int) {
        val k = coeffs[band]
        val s = state[band][channel]
        var x1 = s[0]
        var x2 = s[1]
        var y1 = s[2]
        var y2 = s[3]
        for (f in 0 until frames) {
            val i = offset + f * channels + channel
            val x = samples[i].toDouble()
            val y = k[0] * x + k[1] * x1 + k[2] * x2 - k[3] * y1 - k[4] * y2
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

    private fun design(band: Int) {
        val a = 10.0.pow(gains[band] / (2 * DB))
        val w0 = 2 * PI * min(FREQUENCIES[band], sampleRate * MAX_NYQUIST_SHARE) / sampleRate
        val cos = cos(w0)
        val shelf = band == 0 || band == BANDS - 1
        val alpha = sin(w0) / (2 * if (shelf) SHELF_Q else PEAK_Q)
        val k = if (shelf) shelf(a, cos, alpha, if (band == 0) 1.0 else -1.0) else peak(a, cos, alpha)
        val a0 = k[COEFFS]
        for (i in 0 until COEFFS) coeffs[band][i] = k[i] / a0
    }

    private fun shelf(a: Double, cos: Double, alpha: Double, sign: Double): DoubleArray {
        val sq = 2 * sqrt(a) * alpha
        return doubleArrayOf(
            a * ((a + 1) - sign * (a - 1) * cos + sq),
            sign * 2 * a * ((a - 1) - sign * (a + 1) * cos),
            a * ((a + 1) - sign * (a - 1) * cos - sq),
            -sign * 2 * ((a - 1) + sign * (a + 1) * cos),
            (a + 1) + sign * (a - 1) * cos - sq,
            (a + 1) + sign * (a - 1) * cos + sq,
        )
    }

    private fun peak(a: Double, cos: Double, alpha: Double): DoubleArray =
        doubleArrayOf(1 + alpha * a, -2 * cos, 1 - alpha * a, -2 * cos, 1 - alpha / a, 1 + alpha / a)

    companion object {
        val FREQUENCIES = doubleArrayOf(60.0, 230.0, 910.0, 3600.0, 7000.0, 14000.0)
        const val MAX_GAIN_DB = 12.0

        private const val BANDS = 6
        private const val COEFFS = 5
        private const val STATE = 4
        private const val DB = 20.0
        private const val PEAK_Q = 1.0
        private const val SHELF_Q = 0.7071067811865476
        private const val MAX_NYQUIST_SHARE = 0.45
    }
}
