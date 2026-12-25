package mix.cuemymusic.client.compat

import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.media.SystemMedia
import mix.cuemymusic.client.player.CuePlayer
import org.polyfrost.evergreenhud.client.utils.media.*
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class CueMediaBackend(private val system: MediaBackend?) : MediaBackend {
    @Volatile
    private var outside: String? = null

    @Volatile
    private var outsidePlaying = false

    override fun poll(): MediaInfo? {
        val ours = if (CueConfig.media == MediaSource.OUTSIDE) null else current()
        val other = if (CueConfig.media == MediaSource.IN_GAME) null else system?.let { runCatching { it.poll() }.getOrNull() }?.takeUnless(::ours)
        other?.takeIf { it.player != PLAYER }?.let { outside = it.player }
        outsidePlaying = other?.playing == true
        if (ours?.playing == true) return ours
        return when {
            other?.playing == true -> other
            ours != null -> ours
            else -> other
        }
    }

    override fun send(player: String, command: MediaCommand) {
        val both = CueConfig.media == MediaSource.BOTH
        val inGame = CuePlayer.sounding
        // with only one of them playing, a toggle to both would swap them
        val one = both && command == MediaCommand.Toggle && inGame != outsidePlaying
        if (if (one) inGame else player == PLAYER || both) sendInGame(command)
        if (if (one) outsidePlaying else player != PLAYER || both) (if (player != PLAYER) player else outside)?.let { system?.send(it, command) }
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
            playing = CuePlayer.sounding,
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
        private val polling = AtomicBoolean()
        private val poller = Executors.newSingleThreadExecutor { Thread(it, "cuemymusic-media").apply { isDaemon = true } }
        private val connect by lazy { runCatching { MediaBackend.get() } }

        @JvmStatic
        fun externalPlaying(): Boolean {
            val now = System.currentTimeMillis()
            if (now - checkedAt >= CHECK_MS && polling.compareAndSet(false, true)) {
                checkedAt = now
                poller.execute {
                    if (backend == null) connect
                    playing = runCatching { backend?.poll() }.getOrNull()?.takeUnless(::ours)?.let { outsidePlays(it.playing, it.player) } == true
                    polling.set(false)
                }
            }
            return playing
        }

        // CMM's own system media entry would otherwise read as outside media and pause itself.
        private fun ours(info: MediaInfo) = SystemMedia.publishes(info.title, info.artist)

        @JvmStatic
        fun wrap(system: MediaBackend?): MediaBackend {
            backend = system
            return CueMediaBackend(system)
        }
    }
}
