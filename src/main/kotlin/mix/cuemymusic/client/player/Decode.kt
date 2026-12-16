package mix.cuemymusic.client.player

import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.library.*
import net.minecraft.client.sounds.JOrbisAudioStream
import org.polyfrost.oneconfig.utils.v1.dsl.mc

internal fun decodeTrack(track: Track, begin: (rate: Int, channels: Int) -> FloatConsumer): Boolean {
    val downloaded = SongStore.file(track.location)
    val opened = if (downloaded != null) downloaded.inputStream() else mc.resourceManager.getResource(MusicLibrary.file(track.location)).orElse(null)?.open()
    (opened ?: return false).use { input ->
        val stream = JOrbisAudioStream(input)
        val sink = begin(stream.format.sampleRate.toInt(), stream.format.channels)
        while (stream.readChunk(sink)) Unit
    }
    return true
}
