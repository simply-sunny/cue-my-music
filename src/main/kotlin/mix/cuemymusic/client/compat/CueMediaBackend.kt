package mix.cuemymusic.client.compat

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.MEDIA_IN_GAME
import mix.cuemymusic.client.config.MEDIA_BOTH
import mix.cuemymusic.client.config.MEDIA_OUTSIDE
import mix.cuemymusic.client.player.CuePlayer
import org.polyfrost.evergreenhud.client.utils.media.MediaBackend
import org.polyfrost.evergreenhud.client.utils.media.MediaCommand
import org.polyfrost.evergreenhud.client.utils.media.MediaInfo
import org.polyfrost.oneconfig.utils.v1.dsl.mc

class CueMediaBackend(private val system: MediaBackend?) : MediaBackend {
    @Volatile
    private var outside: String? = null

    override fun poll(): MediaInfo? {
        val ours = if (CueConfig.mediaSource == MEDIA_OUTSIDE) null else current()
        val other = if (CueConfig.mediaSource == MEDIA_IN_GAME) null else system?.let { runCatching { it.poll() }.getOrNull() }
        other?.takeIf { it.player != PLAYER }?.let { outside = it.player }
        if (ours?.playing == true) return ours
        return when {
            other?.playing == true -> other
            ours != null -> ours
            else -> other
        }
    }

    override fun send(player: String, command: MediaCommand) {
        val both = CueConfig.mediaSource == MEDIA_BOTH
        if (player == PLAYER || both) sendInGame(command)
        if (player != PLAYER) system?.send(player, command)
        else if (both) outside?.let { system?.send(it, command) }
    }

    private fun sendInGame(command: MediaCommand) {
        mc.execute {
            when (command) {
                MediaCommand.Previous -> CuePlayer.previous()
                MediaCommand.Toggle -> CuePlayer.toggle()
                MediaCommand.Next -> CuePlayer.next()
            }
        }
    }

    override fun close() {
        system?.close()
    }

    private fun current(): MediaInfo? {
        val track = CuePlayer.nowPlaying ?: return null
        val seconds = track.seconds
        return MediaInfo(
            player = PLAYER,
            title = track.title,
            artist = track.artist,
            artUrl = null,
            playing = CuePlayer.isPlaying,
            positionMs = (CuePlayer.position * MILLIS).toLong(),
            lengthMs = if (seconds.isNaN()) 0L else (seconds * MILLIS).toLong(),
            canPrevious = true,
            canNext = true,
            canToggle = true,
            artBytes = track.art.bytes,
        )
    }

    companion object {
        const val PLAYER = IN_GAME_PLAYER
        private const val MILLIS = 1000.0
        private const val CHECK_MS = 1000L

        @Volatile
        private var backend: MediaBackend? = null

        @Volatile
        private var playing = false

        private var checkedAt = 0L

        /** Whether another app is playing audio, asked at most once a second. The widget may not be on screen to poll for us. */
        @JvmStatic
        fun externalPlaying(): Boolean {
            // The mixin gives us the system backend; nobody else adds the widget for us.
            if (backend == null) runCatching { MediaBackend.get() }
            val source = backend ?: return false
            val now = System.currentTimeMillis()
            if (now - checkedAt >= CHECK_MS) {
                checkedAt = now
                playing = runCatching { source.poll() }.getOrNull()?.let { outsidePlays(it.playing, it.player) } == true
            }
            return playing
        }

        @JvmStatic
        fun wrap(system: MediaBackend?): MediaBackend {
            backend = system
            return CueMediaBackend(system)
        }
    }
}
