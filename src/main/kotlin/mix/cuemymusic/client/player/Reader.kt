package mix.cuemymusic.client.player

import it.unimi.dsi.fastutil.floats.FloatConsumer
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

    var position = 0L
        private set

    fun read(frames: Int): FloatArray? {
        val wanted = FloatArray(frames * channels)
        var filled = 0
        while (filled < wanted.size) {
            if (offset >= buffered.size) {
                val block = if (done) null else decode()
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
        position += filled / channels
        return if (filled == wanted.size) wanted else wanted.copyOf(filled)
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
            val collected = Collector()
            while (collected.size == 0) {
                if (!stream.readChunk(collected)) break
            }
            return if (collected.size == 0) null else collected.data.copyOf(collected.size - collected.size % channels)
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

    private class Collector : FloatConsumer {
        var data = FloatArray(CHUNK_FRAMES * 2)
        var size = 0

        override fun accept(value: Float) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = value
        }
    }
}
