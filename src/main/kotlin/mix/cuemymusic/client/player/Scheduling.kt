package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.mixins.client.Accessor_MusicManager
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.util.Random

object Scheduling {
    private const val TICKS = 20
    private const val MAX_SHOWN_TICKS = 2 * 60 * 60 * TICKS
    private val random = Random()

    fun delay(vanilla: Int): Int {
        if (!CueConfig.customFrequency) return vanilla
        val seconds = if (CueConfig.customRandom) {
            val low = minOf(CueConfig.minDelaySeconds, CueConfig.maxDelaySeconds)
            val high = maxOf(CueConfig.minDelaySeconds, CueConfig.maxDelaySeconds)
            low + random.nextFloat() * (high - low)
        } else {
            CueConfig.delaySeconds
        }
        return (seconds.coerceIn(0f, CueConfig.DELAY_MAX) * TICKS).toInt()
    }

    @JvmStatic
    fun cap(vanillaMax: Int): Int {
        if (!CueConfig.customFrequency) return vanillaMax
        val seconds = if (CueConfig.customRandom) maxOf(CueConfig.minDelaySeconds, CueConfig.maxDelaySeconds) else CueConfig.delaySeconds
        return maxOf(vanillaMax, (seconds.coerceIn(0f, CueConfig.DELAY_MAX) * TICKS).toInt())
    }

    fun apply() {
        //? if >= 1.21.8 {
        mc.musicManager.setMinutesBetweenSongs(mc.options.musicFrequency().get())
        //?}
    }

    val waitingSeconds: Int?
        get() {
            if (mc.level == null || CuePlayer.holdsMusic) return null
            val manager = mc.musicManager as? Accessor_MusicManager ?: return null
            if (manager.currentMusic != null) return null
            val ticks = manager.nextSongDelay
            if (ticks <= 0 || ticks > MAX_SHOWN_TICKS) return null
            return ticks / TICKS
        }
}
