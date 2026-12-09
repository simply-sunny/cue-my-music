package mix.cuemymusic.client.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private class Fft(private val n: Int) {
    val re = FloatArray(n)
    val im = FloatArray(n)
    private val cosT = FloatArray(n / 2) { cos(-2 * PI * it / n).toFloat() }
    private val sinT = FloatArray(n / 2) { sin(-2 * PI * it / n).toFloat() }

    fun transform() {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
            }
        }
        var len = 2
        while (len <= n) {
            val half = len / 2
            val step = n / len
            var i = 0
            while (i < n) {
                for (k in 0 until half) {
                    val wr = cosT[k * step]
                    val wi = sinT[k * step]
                    val a = i + k
                    val b = a + half
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
                i += len
            }
            len = len shl 1
        }
    }
}

/**
 * Finds the tempo, the first beat, the key and a three-band waveform of a song from its mono samples.
 * Samples are fed in order; `finish` returns the result. Tempo is taken as constant.
 */
class BeatAnalyzer(private val sampleRate: Float) {
    class Result(
        val bpm: Double,
        val firstBeat: Double,
        val key: String?,
        val low: ByteArray,
        val mid: ByteArray,
        val high: ByteArray,
        val seconds: Double,
    )

    private val window = FloatArray(FRAME) { (0.5 - 0.5 * cos(2 * PI * it / FRAME)).toFloat() }
    private val fft = Fft(FRAME)
    private val chromaFft = Fft(CHROMA_FRAME)
    private val chromaWindow = FloatArray(CHROMA_FRAME) { (0.5 - 0.5 * cos(2 * PI * it / CHROMA_FRAME)).toFloat() }
    private val chromaRing = FloatArray(CHROMA_FRAME)
    private var chromaFilled = 0
    private var sinceChroma = 0
    private val fluxLow = ArrayList<Float>()
    private val pending = FloatArray(FRAME)
    private var filled = 0
    private var previous = FloatArray(BINS)
    private val flux = ArrayList<Float>()
    private val frameEnergy = ArrayList<FloatArray>()
    private val chroma = DoubleArray(12)
    private val chromaPitchClass = IntArray(CHROMA_FRAME / 2) { k ->
        val f = k * sampleRate / CHROMA_FRAME
        if (f < CHROMA_LOW || f > CHROMA_HIGH) -1 else Math.floorMod(Math.round(12 * log2(f / 440.0)).toInt(), 12)
    }
    private var total = 0L

    fun feed(mono: FloatArray, count: Int) {
        var i = 0
        while (i < count) {
            val n = min(FRAME - filled, count - i)
            System.arraycopy(mono, i, pending, filled, n)
            filled += n
            i += n
            if (filled == FRAME) {
                frame()
                System.arraycopy(pending, HOP, pending, 0, FRAME - HOP)
                filled = FRAME - HOP
            }
        }
        feedChroma(mono, count)
        total += count
    }

    private fun feedChroma(mono: FloatArray, count: Int) {
        for (i in 0 until count) {
            if (chromaFilled < CHROMA_FRAME) {
                chromaRing[chromaFilled++] = mono[i]
            } else {
                System.arraycopy(chromaRing, 1, chromaRing, 0, CHROMA_FRAME - 1)
                chromaRing[CHROMA_FRAME - 1] = mono[i]
            }
            if (chromaFilled == CHROMA_FRAME && ++sinceChroma >= CHROMA_HOP) {
                sinceChroma = 0
                chromaFrame()
            }
        }
    }

    private fun chromaFrame() {
        for (i in 0 until CHROMA_FRAME) {
            chromaFft.re[i] = chromaRing[i] * chromaWindow[i]
            chromaFft.im[i] = 0f
        }
        chromaFft.transform()
        var loud = 0f
        val mags = FloatArray(CHROMA_FRAME / 2) { sqrt(chromaFft.re[it] * chromaFft.re[it] + chromaFft.im[it] * chromaFft.im[it]) }
        for (k in 1 until mags.size) loud += mags[k]
        if (loud < QUIET_CHROMA) return
        for (k in 1 until mags.size) {
            val pc = chromaPitchClass[k]
            if (pc >= 0) chroma[pc] += ln(1 + COMPRESS * mags[k] / CHROMA_FRAME * 8).toDouble()
        }
    }

    private fun frame() {
        for (i in 0 until FRAME) {
            fft.re[i] = pending[i] * window[i]
            fft.im[i] = 0f
        }
        fft.transform()
        val mag = FloatArray(BINS) { sqrt(fft.re[it] * fft.re[it] + fft.im[it] * fft.im[it]) }
        var up = 0f
        for (k in 1 until FLUX_BINS) up += max(0f, ln(1 + COMPRESS * mag[k]) - ln(1 + COMPRESS * previous[k]))
        flux.add(up)
        var bass = 0f
        for (k in 1 until LOW_BINS) bass += max(0f, ln(1 + COMPRESS * mag[k]) - ln(1 + COMPRESS * previous[k]))
        fluxLow.add(bass)
        var lo = 0f
        var mi = 0f
        var hi = 0f
        for (k in 1 until BINS) {
            val e = mag[k] * mag[k]
            when {
                k < LOW_BINS -> lo += e
                k < MID_BINS -> mi += e
                else -> hi += e
            }
        }
        frameEnergy.add(floatArrayOf(lo, mi, hi))
        previous = mag
    }

    fun finish(): Result {
        val seconds = total / sampleRate.toDouble()
        val frameRate = sampleRate.toDouble() / HOP
        val (low, mid, high) = waveform(frameRate, seconds)
        val (bpm, first) = tempo(frameRate)
        return Result(bpm, first, key(), low, mid, high, seconds)
    }

    private fun waveform(frameRate: Double, seconds: Double): Triple<ByteArray, ByteArray, ByteArray> {
        val n = max(1, ceilDiv(seconds * WAVE_RATE))
        val acc = Array(3) { DoubleArray(n) }
        val cnt = IntArray(n)
        for ((i, e) in frameEnergy.withIndex()) {
            val t = (i * HOP + FRAME / 2) / sampleRate.toDouble()
            val b = min(n - 1, (t * WAVE_RATE).toInt())
            for (c in 0..2) acc[c][b] += e[c].toDouble()
            cnt[b]++
        }
        val bands = Array(3) { c -> DoubleArray(n) { i -> if (cnt[i] == 0) 0.0 else sqrt(acc[c][i] / cnt[i]) } }
        return Triple(quantize(bands[0]), quantize(bands[1]), quantize(bands[2]))
    }

    private fun quantize(values: DoubleArray): ByteArray {
        val sorted = values.sortedArray()
        val ref = max(1e-9, if (sorted.isEmpty()) 1.0 else sorted[(sorted.size * 0.99).toInt().coerceAtMost(sorted.size - 1)])
        return ByteArray(values.size) { (min(1.0, values[it] / ref) * 255).roundToInt().toByte() }
    }

    private fun ceilDiv(v: Double): Int = Math.ceil(v).toInt()

    private fun tempo(frameRate: Double): Pair<Double, Double> {
        if (flux.size < frameRate * MIN_SECONDS) return 0.0 to 0.0
        val o = detrend(flux.toFloatArray(), frameRate)
        val minLag = frameRate * 60 / MAX_BPM
        val maxLag = frameRate * 60 / MIN_BPM
        var best = 0.0
        var bestScore = 0.0
        var lag = minLag
        val step = 0.25
        while (lag <= maxLag) {
            val bpm = frameRate * 60 / lag
            val prior = exp(-0.5 * (log2(bpm / PRIOR_BPM) / PRIOR_WIDTH).let { it * it })
            val s = (corr(o, lag) + 0.5 * corr(o, lag * 2) + 0.25 * corr(o, lag * 4)) * prior
            if (s > bestScore) {
                bestScore = s
                best = lag
            }
            lag += step
        }
        if (best == 0.0) return 0.0 to 0.0
        val bassOnsets = detrend(fluxLow.toFloatArray(), frameRate)
        val bassScale = percentile(bassOnsets)
        val wideScale = percentile(o)
        // The beat is where the low end hits; broadband onsets only break ties, so off-beat hats don't win.
        val phaseSource = FloatArray(o.size) {
            (if (bassScale > 0f) bassOnsets[it] / bassScale else 0f) + WIDE_SHARE * (if (wideScale > 0f) o[it] / wideScale else 0f)
        }
        // The coarse tempo is refined by how well a beat grid lines up with the onsets over the whole song.
        var period = best
        var phase = 0
        var phaseScore = -1.0
        var candidate = best * (1 - REFINE)
        while (candidate <= best * (1 + REFINE)) {
            for (p in 0..candidate.toInt()) {
                var s = 0.0
                var k = 0
                while (true) {
                    val idx = (p + k * candidate).roundToInt()
                    if (idx >= phaseSource.size) break
                    s += phaseSource[idx]
                    k++
                }
                if (k > 0) s /= k
                if (s > phaseScore) {
                    phaseScore = s
                    phase = p
                    period = candidate
                }
            }
            candidate += best * REFINE_STEP
        }
        val bpm = frameRate * 60 / period
        val first = (phase * HOP + FRAME / 2) / sampleRate.toDouble()
        return bpm to first % (60 / bpm)
    }

    private fun percentile(x: FloatArray): Float {
        if (x.isEmpty()) return 0f
        val s = x.sortedArray()
        return s[(s.size * 0.95).toInt().coerceAtMost(s.size - 1)]
    }

    private fun detrend(x: FloatArray, frameRate: Double): FloatArray {
        val w = max(1, (frameRate * 0.4).toInt())
        val out = FloatArray(x.size)
        var sum = 0.0
        val prefix = DoubleArray(x.size + 1)
        for (i in x.indices) {
            sum += x[i]
            prefix[i + 1] = sum
        }
        for (i in x.indices) {
            val a = max(0, i - w)
            val b = min(x.size, i + w + 1)
            val mean = (prefix[b] - prefix[a]) / (b - a)
            out[i] = max(0f, (x[i] - mean).toFloat())
        }
        return out
    }

    private fun corr(o: FloatArray, lag: Double): Double {
        val l0 = lag.toInt()
        val f = lag - l0
        var s = 0.0
        var n = 0
        for (i in 0 until o.size - l0 - 1) {
            s += o[i] * (o[i + l0] * (1 - f) + o[i + l0 + 1] * f)
            n++
        }
        return if (n == 0) 0.0 else s / n
    }

    private fun key(): String? {
        val sum = chroma.sum()
        if (sum <= 0.0) return null
        val c = DoubleArray(12) { chroma[it] / sum }
        var bestScore = -2.0
        var bestPc = 0
        var minor = false
        for (pc in 0 until 12) {
            for (isMinor in booleanArrayOf(false, true)) {
                val profile = if (isMinor) MINOR else MAJOR
                val rotated = DoubleArray(12) { c[(it + pc) % 12] }
                val score = pearson(rotated, profile)
                if (score > bestScore) {
                    bestScore = score
                    bestPc = pc
                    minor = isMinor
                }
            }
        }
        return camelot(bestPc, minor)
    }

    private fun pearson(a: DoubleArray, b: DoubleArray): Double {
        val ma = a.average()
        val mb = b.average()
        var sab = 0.0
        var saa = 0.0
        var sbb = 0.0
        for (i in a.indices) {
            sab += (a[i] - ma) * (b[i] - mb)
            saa += (a[i] - ma) * (a[i] - ma)
            sbb += (b[i] - mb) * (b[i] - mb)
        }
        return if (saa == 0.0 || sbb == 0.0) 0.0 else sab / sqrt(saa * sbb)
    }

    companion object {
        const val WAVE_RATE = 20
        private const val FRAME = 1024
        private const val HOP = 512
        private const val BINS = FRAME / 2
        private const val FLUX_BINS = 200
        private const val LOW_BINS = 6
        private const val MID_BINS = 58
        private const val COMPRESS = 10f
        private const val CHROMA_FRAME = 8192
        private const val CHROMA_HOP = 16384
        private const val QUIET_CHROMA = 1f
        private const val WIDE_SHARE = 0.35f
        private const val REFINE = 0.02
        private const val REFINE_STEP = 0.0004
        private const val CHROMA_LOW = 100f
        private const val CHROMA_HIGH = 1800f
        private const val MIN_SECONDS = 8.0
        private const val MIN_BPM = 60.0
        private const val MAX_BPM = 200.0
        private const val PRIOR_BPM = 120.0
        private const val PRIOR_WIDTH = 1.1
        private val MAJOR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
        private val MINOR = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

        /** Camelot code of a key, pitch class counted from A (0 = A). */
        fun camelot(pitchClassFromA: Int, minor: Boolean): String {
            val fromC = (pitchClassFromA + 9) % 12
            val relativeMajor = if (minor) (fromC + 3) % 12 else fromC
            var n = (7 * relativeMajor) % 12 + 8
            if (n > 12) n -= 12
            return n.toString() + if (minor) "A" else "B"
        }

        /** Two keys mix well when they are the same, a step apart on the wheel, or relative major and minor. */
        fun compatible(a: String?, b: String?): Boolean {
            if (a == null || b == null) return false
            val na = a.dropLast(1).toInt()
            val nb = b.dropLast(1).toInt()
            val sameLetter = a.last() == b.last()
            val step = abs(na - nb).let { min(it, 12 - it) }
            return (sameLetter && step <= 1) || (!sameLetter && step == 0)
        }
    }
}
