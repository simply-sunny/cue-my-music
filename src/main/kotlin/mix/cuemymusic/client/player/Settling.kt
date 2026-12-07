package mix.cuemymusic.client.player

import androidx.compose.runtime.mutableStateMapOf
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Track

object Settling {
    enum class Effect { PITCH, SPEED, EQ, ORBIT }

    private data class Pending(val track: Track?, val sound: TrackSound, val from: Long, val until: Long)
    private val pending = mutableStateMapOf<Effect, Pending>()

    fun mark(effect: Effect, track: Track? = null) {
        val sound = CuePlayer.audibleSound ?: return
        val playing = sound.track
        if (track != null && track != playing) return
        val override = TrackSettings.of(playing)
        if (track == null && when (effect) {
                Effect.PITCH -> override?.pitch != null
                Effect.SPEED -> override?.speed != null
                Effect.EQ -> override?.eq != null
                Effect.ORBIT -> override?.orbit != null
            }
        ) return
        val now = System.nanoTime()
        // The buffer deadline ages between refills rather than restarting at each edit.
        val until = sound.bufferedUntilNanos
        if (until == 0L || until <= now) {
            pending.remove(effect)
        } else {
            pending[effect] = Pending(track, sound, now, until)
        }
    }

    fun progress(effect: Effect, track: Track?): Float? {
        val work = pending[effect] ?: return null
        val now = System.nanoTime()
        if (work.track != track || now >= work.until || work.sound !== CuePlayer.audibleSound) return null
        return (now - work.from).toFloat() / (work.until - work.from)
    }
}
