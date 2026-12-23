@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.media

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Art
import mix.cuemymusic.client.player.CuePlayer
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.abs

data class NowPlaying(val title: String, val artist: String, val album: String, val art: Path?, val seconds: Double, val position: Double, val playing: Boolean, val rate: Double)

sealed interface MediaAction {
    data object Play : MediaAction
    data object Pause : MediaAction
    data object Toggle : MediaAction
    data object Next : MediaAction
    data object Previous : MediaAction
    data class Seek(val seconds: Double) : MediaAction
}

interface MediaSession {
    fun show(playing: NowPlaying?)

    fun close()
}

object SystemMedia {
    private const val DRIFT = 1.5
    private const val NANOS = 1e9
    private const val ART_SIZE = 512
    private const val MENU_GRACE = 1_000_000_000L
    private val ART_DIR: Path = Path.of(System.getProperty("java.io.tmpdir"), "cuemymusic-art")

    private var session: MediaSession? = null
    private var failed = false
    private var shown: NowPlaying? = null
    private var shownAt = 0L
    private var artFor: Art? = null
    private var artFile: Path? = null
    private var menuAt = 0L
    private var inMenu = false

    @Volatile
    private var published: NowPlaying? = null

    fun publishes(title: String, artist: String): Boolean = published?.let { it.title == title && it.artist == artist } == true

    fun tick() {
        val menu = menuOpen()
        if (menu && !inMenu) menuAt = System.nanoTime()
        inMenu = menu
        if (!CueConfig.systemMedia) {
            failed = false
            return close()
        }
        val open = session ?: open() ?: return
        val now = current()
        if (!changed(now)) return
        shown = now
        shownAt = System.nanoTime()
        published = now
        runCatching { open.show(now) }.onFailure { close(); failed = true }
    }

    fun close() {
        session?.let { runCatching { it.close() } }
        session = null
        shown = null
        published = null
    }

    private fun open(): MediaSession? {
        if (failed) return null
        val os = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
        session = runCatching {
            when {
                os.startsWith("mac") -> MacNowPlaying(::act)
                os.startsWith("windows") -> WindowsSmtc(::act)
                os.contains("linux") -> LinuxMpris(::act)
                else -> null
            }
        }.getOrNull()
        if (session == null) failed = true
        return session
    }

    private fun current(): NowPlaying? {
        val track = CuePlayer.nowPlaying ?: return null
        return NowPlaying(track.title, track.artist, track.album, cover(track.art), track.seconds, CuePlayer.position, CuePlayer.sounding, TrackSettings.speed(track).toDouble())
    }

    private fun cover(art: Art): Path? {
        if (art != artFor) {
            artFor = art
            artFile = runCatching { write(art) }.getOrNull()
        }
        return artFile
    }

    private fun write(art: Art): Path? {
        val bytes = art.bytes ?: return null
        val file = ART_DIR.resolve("${art.key.hashCode().toUInt()}-${bytes.contentHashCode().toUInt()}.png")
        if (Files.exists(file)) return file
        Files.createDirectories(ART_DIR)
        if (!art.pixelated) return Files.write(file, bytes)
        // block textures are 16px (animated ones a tall strip), so take the first frame and scale it up sharp
        val image = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
        val side = minOf(image.width, image.height)
        val big = BufferedImage(ART_SIZE, ART_SIZE, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until ART_SIZE) for (x in 0 until ART_SIZE) big.setRGB(x, y, image.getRGB(x * side / ART_SIZE, y * side / ART_SIZE))
        ImageIO.write(big, "png", file.toFile())
        return file
    }

    private fun changed(now: NowPlaying?): Boolean {
        val last = shown ?: return now != null
        if (now == null) return true
        if (now.copy(position = 0.0) != last.copy(position = 0.0)) return true
        val expected = last.position + if (last.playing) (System.nanoTime() - shownAt) / NANOS * last.rate else 0.0
        return abs(now.position - expected) > DRIFT
    }

    private fun menuOpen() = mc.level != null && OneConfigScreens.current() != null

    // mods like PolyPlus pause the system's now-playing app when a menu opens, which is meant for Spotify, not us
    private fun menuJustOpened() = menuOpen() && (!inMenu || System.nanoTime() - menuAt < MENU_GRACE)

    private fun act(action: MediaAction) = mc.execute {
        when (action) {
            MediaAction.Play -> if (!CuePlayer.sounding) CuePlayer.toggle()
            MediaAction.Pause -> if (CuePlayer.sounding && !menuJustOpened()) CuePlayer.toggle()
            MediaAction.Toggle -> if (!menuJustOpened()) CuePlayer.toggle()
            MediaAction.Next -> CuePlayer.next()
            MediaAction.Previous -> CuePlayer.previous()
            is MediaAction.Seek -> CuePlayer.seek(action.seconds)
        }
    }
}
