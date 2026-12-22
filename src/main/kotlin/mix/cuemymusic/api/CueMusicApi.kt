package mix.cuemymusic.api

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.player.CuePlayer
import java.util.concurrent.CopyOnWriteArrayList

object CueMusicApi {
    class State(val track: Track?, val elapsedSeconds: Double, val totalSeconds: Double, val playing: Boolean, val held: Boolean)

    private val listeners = CopyOnWriteArrayList<(State) -> Unit>()
    private var last: Triple<Track?, Boolean, Boolean>? = null

    fun state(): State {
        val track = CuePlayer.nowPlaying
        return State(track, CuePlayer.position, track?.seconds ?: 0.0, CuePlayer.sounding, CuePlayer.held.isNotEmpty())
    }

    fun subscribe(listener: (State) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    val tracks: List<Track> get() = MusicLibrary.all

    var pitch: Float
        get() = CueConfig.pitch
        set(value) {
            CueConfig.pitch = value.coerceIn(CueConfig.PITCH_MIN, CueConfig.PITCH_MAX)
            CueConfig.save()
        }

    var speed: Float
        get() = CueConfig.speed
        set(value) {
            CuePlayer.settleClock()
            CueConfig.speed = value.coerceIn(CueConfig.SPEED_MIN, CueConfig.SPEED_MAX)
            CueConfig.save()
        }

    fun play(track: Track) = CuePlayer.playOne(track)

    fun toggle() = CuePlayer.toggle()

    fun next() = CuePlayer.next()

    fun previous() = CuePlayer.previous()

    fun seek(seconds: Double) = CuePlayer.seek(seconds)

    fun openPlayer() = MusicPage.open()

    internal fun tick() {
        if (listeners.isEmpty()) return
        val now = state()
        val key = Triple(now.track, now.playing, now.held)
        if (key == last) return
        last = key
        for (listener in listeners) listener(now)
    }
}
