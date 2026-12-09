package mix.cuemymusic.client.player

import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.SongStore
import mix.cuemymusic.client.library.Track
//? if > 1.8.9 {
import net.minecraft.client.sounds.JOrbisAudioStream
//?} else {
/*import paulscode.sound.codecs.CodecJOrbis
import java.io.InputStream
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.nio.ByteBuffer
import java.nio.ByteOrder*/
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.mc

/**
 * Decodes a whole song on the calling thread, handing every sample (interleaved) to the consumer that [begin] returns
 * for the song's sample rate and channel count. False when the song couldn't be opened.
 */
internal fun decodeTrack(track: Track, begin: (rate: Int, channels: Int) -> FloatConsumer): Boolean {
    //? if > 1.8.9 {
    val downloaded = SongStore.file(track.location)
    val opened = if (downloaded != null) downloaded.inputStream() else mc.resourceManager.getResource(MusicLibrary.file(track.location)).orElse(null)?.open()
    (opened ?: return false).use { input ->
        val stream = JOrbisAudioStream(input)
        val sink = begin(stream.format.sampleRate.toInt(), stream.format.channels)
        while (stream.readChunk(sink)) Unit
    }
    return true
    //?} else {
    /*val downloaded = SongStore.file(track.location)
    val opened = if (downloaded != null) downloaded.inputStream() else runCatching { mc.resourceManager.getResource(MusicLibrary.file(track.location)) }.getOrNull()?.asStream()
    (opened ?: return false).use { input ->
        val codec = CodecJOrbis()
        val url = URL(null, "cuemymusic://decode", object : URLStreamHandler() {
            override fun openConnection(u: URL): URLConnection = object : URLConnection(u) {
                override fun connect() {}
                override fun getInputStream(): InputStream = input
            }
        })
        if (!codec.initialize(url)) return false
        try {
            val fmt = codec.audioFormat ?: return false
            val sink = begin(fmt.sampleRate.toInt(), fmt.channels)
            val order = if (fmt.isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            while (!codec.endOfStream()) {
                val buf = codec.read() ?: break
                val bytes = buf.audioData ?: continue
                val bb = ByteBuffer.wrap(bytes).order(order)
                while (bb.remaining() >= 2) sink.accept(bb.getShort() / 32768f)
            }
        } finally {
            codec.cleanup()
        }
    }
    return true*/
    //?}
}
