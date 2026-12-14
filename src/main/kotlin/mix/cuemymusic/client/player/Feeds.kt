package mix.cuemymusic.client.player

import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.dsp.FloatFifo
import mix.cuemymusic.client.dsp.Resampler
import mix.cuemymusic.client.dsp.TimeStretcher
import mix.cuemymusic.client.dsp.Upmix
//? if > 1.8.9 {
import net.minecraft.client.sounds.AudioStream
import net.minecraft.client.sounds.FloatSampleSource
//?} else {
/*import paulscode.sound.ICodec
import java.nio.ByteBuffer*/
//?}
import java.nio.ByteOrder

internal const val CHUNK_FRAMES = 2048
private const val SKIP_CHUNK = 32_768L
private const val SHORT_SCALE = 32768f

/** Decodes a song to interleaved floats and counts how far into it we are. */
//? if > 1.8.9 {
internal class Reader(private val stream: AudioStream, private val channels: Int) {
//?} else {
/*internal class Reader(private val codec: ICodec, private val channels: Int) {*/
//?}
    private var buffered = FloatArray(0)
    private var offset = 0
    private var done = false
    //? if > 1.8.9 {
    private val collector = Collector()
    //?}

    var position = 0L
        private set

    // Set when this song's sample rate differs from the stream's, so it can still be blended in.
    private var resampler: Resampler? = null
    private val raw = FloatFifo(channels)
    private val resampled = FloatFifo(channels)

    /** Reads at [ratio] source frames for each frame handed out. Call before reading. */
    fun resample(ratio: Double) {
        if (ratio != 1.0) resampler = Resampler(channels).also { it.rate = ratio }
    }

    // A repeating stretch: the first pass is copied into [store] as it plays, then [cycle] plays forever.
    private var loopStart = -1L
    private var loopEnd = -1L
    private var fade = 0
    private var store = ShortArray(0)
    private var stored = 0
    private var cycle = 0
    private var cyclePos = 0
    private var looping = false

    /** Repeats frames [start, end) once the song reaches [end], blending the seam over [fadeFrames]. Call before reading. */
    fun loop(start: Long, end: Long, fadeFrames: Int) {
        loopStart = start
        loopEnd = end
        fade = fadeFrames
    }

    fun read(frames: Int): FloatArray? {
        if (looping) return readCycle(frames)
        if (loopEnd < 0) return pull(frames)
        if (position >= loopEnd) {
            if (buildCycle()) return readCycle(frames)
            loopEnd = -1
            return pull(frames)
        }
        return pull(minOf(frames.toLong(), loopEnd - position).toInt())
    }

    private fun buildCycle(): Boolean {
        // The song carries on past the end for one more fade, which the restart blends in over.
        val before = stored
        pull(fade)
        val tail = (stored - before) / channels
        val length = (loopEnd - loopStart).toInt()
        if (stored < length * channels) return false
        val blend = if (tail >= fade) fade else 0
        for (i in 0 until blend) {
            val t = (i + 1f) / (blend + 1)
            for (c in 0 until channels) {
                val a = store[(length + i) * channels + c] * (1f - t)
                val b = store[i * channels + c] * t
                store[i * channels + c] = (a + b).toInt().toShort()
            }
        }
        cycle = length
        cyclePos = 0
        looping = true
        return true
    }

    private fun readCycle(frames: Int): FloatArray {
        val out = FloatArray(frames * channels)
        var i = 0
        while (i < frames) {
            val n = minOf(frames - i, cycle - cyclePos)
            for (k in 0 until n * channels) out[i * channels + k] = store[cyclePos * channels + k] / SHORT_SCALE
            i += n
            cyclePos = (cyclePos + n) % cycle
        }
        return out
    }

    private fun capture(chunk: FloatArray, firstFrame: Long) {
        val from = maxOf(loopStart, firstFrame)
        val to = minOf(loopEnd + fade, firstFrame + chunk.size / channels)
        if (to <= from) return
        val need = ((to - loopStart) * channels).toInt()
        if (need > store.size) store = store.copyOf(maxOf(need, store.size * 2))
        for (f in from until to) {
            for (c in 0 until channels) {
                val v = chunk[((f - firstFrame) * channels).toInt() + c]
                store[((f - loopStart) * channels).toInt() + c] = (v * (SHORT_SCALE - 1)).toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        stored = need
    }

    private fun pull(frames: Int): FloatArray? {
        val wanted = FloatArray(frames * channels)
        var filled = 0
        while (filled < wanted.size) {
            if (offset >= buffered.size) {
                val block = if (done) null else next()
                if (block == null) {
                    done = true
                    break
                }
                buffered = block
                offset = 0
                continue
            }
            val n = minOf(wanted.size - filled, buffered.size - offset)
            System.arraycopy(buffered, offset, wanted, filled, n)
            offset += n
            filled += n
        }
        if (filled == 0) return null
        val chunk = if (filled == wanted.size) wanted else wanted.copyOf(filled)
        if (loopEnd >= 0) capture(chunk, position)
        position += filled / channels
        return chunk
    }

    private fun next(): FloatArray? {
        val r = resampler ?: return decode()
        while (resampled.frames == 0) {
            val block = decode()
            if (block == null) {
                r.finish(raw, resampled)
                break
            }
            raw.put(block, 0, block.size / channels)
            r.process(raw, resampled)
        }
        if (resampled.frames == 0) return null
        val out = FloatArray(resampled.frames * channels)
        resampled.take(out, 0, resampled.frames)
        return out
    }

    fun skip(frames: Long): Long {
        var skipped = 0L
        while (skipped < frames) {
            val chunk = read(minOf(frames - skipped, SKIP_CHUNK).toInt()) ?: break
            skipped += chunk.size / channels
        }
        return skipped
    }

    fun close() {
        //? if > 1.8.9 {
        stream.close()
        //?} else {
        /*codec.cleanup()*/
        //?}
    }

    //? if > 1.8.9 {
    private fun decode(): FloatArray? {
        if (stream is FloatSampleSource) {
            collector.size = 0
            while (collector.size == 0) {
                if (!stream.readChunk(collector)) break
            }
            return if (collector.size == 0) null else collector.data.copyOf(collector.size - collector.size % channels)
        }
        val bytes = stream.read(CHUNK_FRAMES * channels * 2) ?: return null
        if (bytes.remaining() < channels * 2) return null
        bytes.order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(bytes.remaining() / 2 / channels * channels) { bytes.getShort() / SHORT_SCALE }
    }
    //?} else {
    /*private fun decode(): FloatArray? {
        while (true) {
            val buffer = codec.read() ?: return null
            val bytes = buffer.audioData ?: continue
            val samples = bytes.size / 2 / channels * channels
            if (samples == 0) continue
            val order = if (buffer.audioFormat.isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            val bb = ByteBuffer.wrap(bytes).order(order)
            return FloatArray(samples) { bb.getShort() / SHORT_SCALE }
        }
    }*/
    //?}

    //? if > 1.8.9 {
    private class Collector : FloatConsumer {
        var data = FloatArray(CHUNK_FRAMES * 2)
        var size = 0

        override fun accept(value: Float) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = value
        }
    }
    //?}
}

/**
 * A song as the stream plays it: straight from the decoder, or sped up or slowed down to meet the song before it
 * and then eased back to its own tempo.
 */
internal class Feed(val reader: Reader, private val sourceChannels: Int, private val channels: Int, rate: Float, private val ratio: Double, private val glideFrames: Long) {
    private val stretcher: TimeStretcher? = if (ratio == 1.0) null else TimeStretcher(channels, rate)
    private val input = FloatFifo(channels)
    private val output = FloatFifo(channels)
    private var produced = 0L
    private var holdFrames = 0L
    private var finished = false

    /** Frames during which the matched tempo is held before easing back. */
    fun hold(frames: Long) {
        holdFrames = frames
    }

    val position: Long get() = reader.position

    // Mono songs play as stereo, or 8D has no two ears to move them between.
    private fun pull(frames: Int): FloatArray? = reader.read(frames)?.let { if (sourceChannels == channels) it else Upmix.stereo(it) }

    fun read(frames: Int): FloatArray? {
        val st = stretcher ?: return pull(frames)
        while (output.frames < frames && !finished) {
            st.tempo = tempoNow()
            val chunk = pull(CHUNK_FRAMES)
            if (chunk == null) {
                st.finish(input, output)
                finished = true
            } else {
                input.put(chunk, 0, chunk.size / channels)
                st.process(input, output)
            }
        }
        if (output.frames == 0) return null
        val out = FloatArray(minOf(frames, output.frames) * channels)
        val n = output.take(out, 0, out.size / channels)
        produced += n
        return if (n * channels == out.size) out else out.copyOf(n * channels)
    }

    private fun tempoNow(): Double {
        if (produced <= holdFrames || glideFrames <= 0) return ratio
        val progress = ((produced - holdFrames).toDouble() / glideFrames).coerceIn(0.0, 1.0)
        return ratio + (1.0 - ratio) * progress
    }

    fun close() {
        reader.close()
    }
}
