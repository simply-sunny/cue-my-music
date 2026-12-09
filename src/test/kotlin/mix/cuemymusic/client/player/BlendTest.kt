package mix.cuemymusic.client.player

//? if > 1.8.9 {
import mix.cuemymusic.client.library.Art
import mix.cuemymusic.client.library.Track
import net.minecraft.client.sounds.AudioStream
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class BlendTest {
    private val rate = 44_100f
    private val channels = 2

    /** A song made of one bass tone and one tone up high, so each lane's effect can be told apart. */
    private fun stream(bass: Double, high: Double, seconds: Double): AudioStream {
        val frames = (seconds * rate).toInt()
        val bytes = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val v = (sin(2 * PI * bass * i / rate) * 0.4 + sin(2 * PI * high * i / rate) * 0.2)
            val s = (v * 32767).toInt().toShort()
            bytes.putShort(s)
            bytes.putShort(s)
        }
        bytes.flip()
        return object : AudioStream {
            override fun getFormat() = AudioFormat(rate, 16, channels, true, false)
            override fun read(size: Int): ByteBuffer {
                if (!bytes.hasRemaining()) return ByteBuffer.allocate(0)
                val n = minOf(size, bytes.remaining())
                val out = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
                val slice = bytes.slice().limit(n) as ByteBuffer
                out.put(slice)
                bytes.position(bytes.position() + n)
                out.flip()
                return out
            }
            override fun close() = Unit
        }
    }

    private fun track(name: String) = Track(Identifier.parse("test:$name"), name, "t", "t", Art.NONE, null, 40.0)

    private fun transition(base: Preset, bars: Int = 2) = Transitions.preset(base, bars)

    private class Run(val out: FloatArray, val length: Int)

    /** Plays the outgoing song into a blend of the given plan and returns the mixed left channel. */
    private fun run(t: Transition, ratio: Double = 1.0): Run {
        val from = track("a")
        val to = track("b")
        val beat = 0.5
        val plan = Plan(to, t, 0.0, t.bars * 4 * beat, 0.0, ratio, if (t.effect == EffectMode.ECHO_OUT) 2.0 else 0.0, beat)
        val outgoing = Reader(stream(60.0, 3000.0, 30.0), channels)
        val feed = Feed(Reader(stream(90.0, 5000.0, 30.0), channels), channels, channels, rate, ratio, (8 * rate).toLong())
        feed.hold((plan.length * rate).toLong())
        val blend = Blend(plan, channels, rate, feed, 1f)
        val result = ArrayList<Float>()
        while (!blend.done) {
            val want = minOf(CHUNK_FRAMES.toLong(), blend.outgoingFrames).toInt()
            val chunk = if (want > 0) outgoing.read(want) else null
            val mixed = blend.mix(chunk, CHUNK_FRAMES) ?: break
            for (f in 0 until mixed.size / channels) result.add(mixed[f * channels])
        }
        return Run(result.toFloatArray(), result.size)
    }

    private fun level(x: FloatArray, from: Int, to: Int, hz: Double): Double {
        var re = 0.0
        var im = 0.0
        for (i in from until minOf(to, x.size)) {
            re += x[i] * cos(2 * PI * hz * i / rate)
            im += x[i] * sin(2 * PI * hz * i / rate)
        }
        return sqrt(re * re + im * im) / maxOf(1, minOf(to, x.size) - from)
    }

    @Test
    fun crossfadeMovesFromOneSongToTheOther() {
        val r = run(transition(Preset.FADE))
        val n = r.length
        assertTrue(level(r.out, 0, n / 5, 60.0) > level(r.out, 0, n / 5, 90.0) * 3, "starts as the first song")
        assertTrue(level(r.out, n * 4 / 5, n, 90.0) > level(r.out, n * 4 / 5, n, 60.0) * 3, "ends as the second song")
    }

    @Test
    fun crossfadeKeepsTheLevelSteady() {
        val r = run(transition(Preset.FADE, 4))
        val window = 4096
        var min = Double.MAX_VALUE
        var max = 0.0
        var i = window
        while (i + window < r.length - window) {
            var sum = 0.0
            for (k in i until i + window) sum += r.out[k] * r.out[k]
            val rms = sqrt(sum / window)
            min = minOf(min, rms)
            max = maxOf(max, rms)
            i += window
        }
        assertTrue(min > max * 0.7, "level dips from $max to $min")
    }

    @Test
    fun centerBassSwapHandsTheBassOverInTheMiddle() {
        val r = run(transition(Preset.BLEND, 4))
        val n = r.length
        val early = level(r.out, n / 8, n / 4, 60.0) / level(r.out, n / 8, n / 4, 90.0)
        val late = level(r.out, n * 3 / 4, n * 7 / 8, 60.0) / level(r.out, n * 3 / 4, n * 7 / 8, 90.0)
        assertTrue(early > 3.0, "first song's bass leads early: $early")
        assertTrue(late < 0.35, "second song's bass leads late: $late")
    }

    @Test
    fun overlapKeepsBothSongsAtFullVolumeInTheMiddle() {
        val r = run(Transitions.preset(Preset.BLEND, 4).copy(eq = EqMode.NONE, filter = FilterMode.NONE))
        val n = r.length
        assertTrue(level(r.out, n * 2 / 5, n * 3 / 5, 5000.0) > 0.05, "second song's highs")
        assertTrue(level(r.out, n * 2 / 5, n * 3 / 5, 3000.0) > 0.05, "first song's highs")
    }

    @Test
    fun lowPassClosesTheFirstSongAtTheEnd() {
        val r = run(Transitions.preset(Preset.BLEND, 4).copy(volume = VolumeMode.OVERLAP, eq = EqMode.NONE))
        val n = r.length
        val early = level(r.out, n / 16, n / 6, 3000.0)
        val late = level(r.out, n * 5 / 6, n * 15 / 16, 3000.0)
        assertTrue(late < early * 0.2, "first song's highs close: $early -> $late")
    }

    @Test
    fun echoOutTailsPastTheOverlap() {
        val t = Transitions.preset(Preset.ECHO, 2)
        val r = run(t)
        assertTrue(r.length > (2 * 4 * 0.5 * rate).toInt(), "mix continues for the echo tail")
        val end = r.out.copyOfRange(r.length - 4096, r.length)
        assertTrue(end.any { abs(it) > 1e-4f }, "audio is still there")
    }

    @Test
    fun nothingClipsOrGoesBad() {
        for (p in Preset.entries) {
            if (p == Preset.CUSTOM) continue
            val r = run(Transitions.preset(p, 2))
            assertFalse(r.out.any { it.isNaN() || it.isInfinite() }, "$p has bad samples")
            assertTrue(r.out.maxOf { abs(it) } < 1.4f, "$p is too loud: ${r.out.maxOf { abs(it) }}")
        }
    }

    @Test
    fun beatmatchSpeedsTheSecondSongUp() {
        val fast = run(transition(Preset.BLEND, 2), 1.05)
        val plain = run(transition(Preset.BLEND, 2), 1.0)
        assertTrue(abs(plain.length - fast.length) < 8192, "overlap length stays the same")
        assertTrue(level(fast.out, fast.length * 3 / 4, fast.length - 1000, 90.0) > level(fast.out, fast.length * 3 / 4, fast.length - 1000, 94.5) * 2, "pitch of the tempo-matched song is unchanged by stretching")
    }
}
//?}
