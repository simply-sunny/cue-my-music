package mix.cuemymusic.client.player

import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.library.*
import net.minecraft.client.sounds.JOrbisAudioStream

internal fun decodeTrack(track: Track, begin: (rate: Int, channels: Int) -> FloatConsumer): Boolean {
    val downloaded = SongStore.file(track.location)
    val opened = if (downloaded != null) downloaded.inputStream() else MusicLibrary.soundResource(track.location)?.open()
    (opened ?: return false).use { input ->
        val stream = JOrbisAudioStream(input)
        val sink = begin(stream.format.sampleRate.toInt(), stream.format.channels)
        while (stream.readChunk(sink)) { }
    }
    return true
}
