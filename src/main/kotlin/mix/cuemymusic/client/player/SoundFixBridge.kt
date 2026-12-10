package mix.cuemymusic.client.player

//? if = 1.8.9 {
/*import io.github.moehreag.soundfix.sounds.AudioStream
import io.github.moehreag.soundfix.sounds.FloatSampleSource
import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.library.SongStore
import paulscode.sound.ICodec
import paulscode.sound.SoundBuffer
import java.io.FileInputStream
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import io.github.moehreag.soundfix.sounds.JOrbisAudioStream as SoundFixOrbis

/** Song streams for SoundFix, which replaces the 1.8.9 sound engine, with the same processing the vanilla engine gets. */
internal object SoundFixBridge {
    /** The song's own file when it was downloaded, else what the engine opened. */
    fun open(track: TrackSound, fallback: () -> AudioStream): AudioStream {
        val downloaded = SongStore.file(track.track.location)
        val source = if (downloaded != null) SoundFixOrbis(FileInputStream(downloaded)) else fallback()
        if (source !is FloatSampleSource) return source
        val cue = CueStream.wrapCodec(Decoder(source), track) ?: return source
        return Processed(cue)
    }

    private class Processed(private val cue: CueStream) : FloatSampleSource {
        override fun getFormat(): AudioFormat = cue.output

        override fun readChunk(consumer: FloatConsumer): Boolean = cue.readChunk(consumer)

        override fun close() = cue.close()
    }

    private class Collector : FloatConsumer {
        var data = FloatArray(CHUNK)
        var size = 0

        override fun accept(value: Float) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = value
        }
    }

    private const val CHUNK = 4096

    /** Presents a SoundFix stream as the paulscode codec the 1.8.9 reader decodes from. */
    private class Decoder(private val stream: AudioStream) : ICodec {
        private val format: AudioFormat = stream.format
        private var done = false

        override fun reverseByteOrder(b: Boolean) {}

        override fun initialize(url: URL) = true

        override fun initialized() = true

        override fun read(): SoundBuffer? {
            val samples = Collector()
            while (!done && samples.size == 0) {
                if (!(stream as FloatSampleSource).readChunk(samples)) done = true
            }
            if (samples.size == 0) return null
            val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until samples.size) data.putShort((samples.data[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
            return SoundBuffer(data.array(), format)
        }

        override fun readAll(): SoundBuffer? = null

        override fun endOfStream() = done

        override fun cleanup() = stream.close()

        override fun getAudioFormat(): AudioFormat = format
    }
}*/
//?}
