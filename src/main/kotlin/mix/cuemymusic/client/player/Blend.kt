package mix.cuemymusic.client.player

import mix.cuemymusic.client.dsp.Biquad
import kotlin.math.pow

/** The overlap of two songs: the song going out, the song coming in, and what each lane does to them. */
internal class Blend(
    private val plan: Plan,
    private val channels: Int,
    private val rate: Float,
    val incoming: Feed,
    private val incomingGain: Float,
) {
    private val outBass = Biquad(channels, rate.toDouble())
    private val inBass = Biquad(channels, rate.toDouble())
    private val outLow = Biquad(channels, rate.toDouble())
    private val inLow = Biquad(channels, rate.toDouble())
    private val outHigh = Biquad(channels, rate.toDouble())
    private val lengthFrames = maxOf(1L, (plan.length * rate).toLong())
    private val tailFrames = (plan.tail * rate).toLong()
    private val t = plan.transition
    private val loopFrames = if (t.loop.beats > 0) (t.loop.beats * plan.beat * rate).toInt().coerceAtLeast(1) else 0
    private val loopBuffer = FloatArray(loopFrames * channels)
    private var loopWritten = 0
    private var loopRead = 0
    private val echoFrames = maxOf(1, (plan.beat * rate * ECHO_BEATS).toInt())
    private val echo = FloatArray(echoFrames * channels)
    private var echoAt = 0
    private var elapsed = 0L
    private var leftBuf = FloatArray(0)
    private var rightBuf = FloatArray(0)
    private var mixBuf = FloatArray(0)
    var outgoingDone = false
        private set

    val done: Boolean get() = elapsed >= lengthFrames + tailFrames

    /** How much of the outgoing song is still wanted: none once the overlap itself is over. */
    val outgoingFrames: Long get() = (lengthFrames - elapsed).coerceAtLeast(0)

    private fun copyInto(buf: FloatArray, src: FloatArray?, need: Int): FloatArray {
        val out = if (buf.size < need) FloatArray(need) else buf
        if (src == null) {
            out.fill(0f, 0, need)
        } else {
            val len = minOf(src.size, need)
            System.arraycopy(src, 0, out, 0, len)
            if (len < need) out.fill(0f, len, need)
        }
        return out
    }

    /** Mixes the next `frames` of both songs. A null outgoing chunk means that song has ended. */
    fun mix(outgoing: FloatArray?, frames: Int): FloatArray? {
        val inChunk = incoming.read(frames)
        val n = maxOf(outgoing?.size ?: 0, inChunk?.size ?: 0) / channels
        if (n == 0) return null
        val need = n * channels
        val left = copyInto(leftBuf, outgoing, need).also { leftBuf = it }
        val right = copyInto(rightBuf, inChunk, need).also { rightBuf = it }
        if (outgoing == null) outgoingDone = true
        val pMid = progress(elapsed + n / 2)
        loop(left, n, pMid)
        filters(left, right, n, pMid)
        val send = t.echoSend(pMid)
        val mixed = (if (mixBuf.size == need) mixBuf else FloatArray(need)).also { mixBuf = it }
        for (f in 0 until n) {
            val p = progress(elapsed + f)
            val gOut = if (elapsed + f >= lengthFrames) 0f else t.outGain(p)
            val gIn = t.inGain(p) * incomingGain
            for (c in 0 until channels) {
                val i = f * channels + c
                val dry = left[i]
                var wet = 0f
                if (t.effect == EffectMode.ECHO_OUT) {
                    val e = echoAt * channels + c
                    wet = echo[e]
                    echo[e] = dry * send * ECHO_SEND + wet * ECHO_FEEDBACK
                }
                mixed[i] = dry * gOut + wet * ECHO_WET + right[i] * gIn
            }
            if (t.effect == EffectMode.ECHO_OUT) echoAt = (echoAt + 1) % echoFrames
        }
        elapsed += n
        return mixed
    }

    private fun progress(frame: Long): Float = (frame.toDouble() / lengthFrames).coerceIn(0.0, 1.0).toFloat()

    private fun loop(left: FloatArray, n: Int, p: Float) {
        if (loopFrames == 0) return
        val looping = p >= LOOP_FROM
        for (f in 0 until n) {
            for (c in 0 until channels) {
                val i = f * channels + c
                if (!looping) {
                    loopBuffer[(loopWritten % loopFrames) * channels + c] = left[i]
                } else {
                    left[i] = loopBuffer[(loopRead % loopFrames) * channels + c]
                }
            }
            if (!looping) loopWritten++ else loopRead++
        }
        if (!looping) loopRead = 0
    }

    private fun filters(left: FloatArray, right: FloatArray, n: Int, p: Float) {
        outBass.lowShelf(BASS_HZ, -BASS_CUT_DB * t.outBass(p))
        inBass.lowShelf(BASS_HZ, -BASS_CUT_DB * t.inBass(p))
        outLow.lowPass(sweep(t.outLowPass(p)))
        inLow.lowPass(sweep(t.inLowPass(p)))
        val h = t.outHighPass(p)
        outHigh.highPass(if (h <= OFF) 0.0 else HIGH_MIN * (HIGH_MAX / HIGH_MIN).pow(h.toDouble()))
        outBass.process(left, n)
        outLow.process(left, n)
        outHigh.process(left, n)
        inBass.process(right, n)
        inLow.process(right, n)
    }

    private fun sweep(amount: Float): Double = if (amount <= OFF) 0.0 else LOW_OPEN * (LOW_CLOSED / LOW_OPEN).pow(amount.toDouble())

    fun close() {
        incoming.close()
    }

    private companion object {
        const val BASS_HZ = 200.0
        const val BASS_CUT_DB = 28.0
        const val OFF = 0.002f
        const val LOW_OPEN = 20_000.0
        const val LOW_CLOSED = 260.0
        const val HIGH_MIN = 25.0
        const val HIGH_MAX = 2_400.0
        const val LOOP_FROM = 0.5f
        const val ECHO_BEATS = 0.75
        const val ECHO_FEEDBACK = 0.55f
        const val ECHO_SEND = 0.9f
        const val ECHO_WET = 0.8f
    }
}
