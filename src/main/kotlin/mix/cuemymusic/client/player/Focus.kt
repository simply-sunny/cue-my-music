package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.UNFOCUSED_MUFFLE
import mix.cuemymusic.client.config.UNFOCUSED_MUTE
import mix.cuemymusic.client.config.UNFOCUSED_PAUSE
import mix.cuemymusic.client.config.UNFOCUSED_PLAY
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object Focus {
    /** Volume multiplier. */
    @Volatile
    var gain = 1f
        private set

    /** Gain of the high frequencies, 1 = untouched. Drives the OpenAL low-pass filter. */
    @Volatile
    var highGain = 1f
        private set

    /** Cutoff for the software low-pass used when OpenAL has no filters, 0 = off. */
    @Volatile
    var cutoffHz = 0.0
        private set

    /** Replaced in tests, where the window is never in the background. */
    @Volatile
    internal var windowActive: () -> Boolean = { mc.isWindowActive }

    private var level = 0f
    private var last = 0L

    fun tick() {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / NANOS).toFloat().coerceIn(0f, MAX_STEP)
        last = now
        val mode = CueConfig.unfocused
        val goal = if (!windowActive() && mode != UNFOCUSED_PLAY) 1f else 0f
        level = if (goal > level) min(goal, level + dt / FADE_IN) else max(goal, level - dt / FADE_OUT)
        val eased = level * level * level * (level * (level * 6 - 15) + 10)
        val amount = CueConfig.muffleAmount / PERCENT
        pauseWhileAway(mode, goal > 0f, eased)
        when (mode) {
            UNFOCUSED_MUTE, UNFOCUSED_PAUSE -> {
                gain = 1 - eased
                highGain = 1f
                cutoffHz = 0.0
            }
            UNFOCUSED_MUFFLE -> {
                gain = 1 - eased * amount * MAX_CUT
                highGain = 1 - eased * amount * MAX_HIGH_CUT
                cutoffHz = if (eased * amount > MIN_EFFECT) OPEN_HZ * (CLOSED_HZ / OPEN_HZ).toDouble().pow((eased * amount).toDouble()) else 0.0
            }
            else -> {
                gain = 1f
                highGain = 1f
                cutoffHz = 0.0
            }
        }
    }

    private var pausedByFocus = false

    /** Pause mode: fade out, pause, and pick up again on return unless the player took over meanwhile. */
    private fun pauseWhileAway(mode: Int, away: Boolean, eased: Float) {
        if (mode == UNFOCUSED_PAUSE && away) {
            if (!pausedByFocus && eased >= PAUSE_AT && CuePlayer.pauseForFocus()) pausedByFocus = true
        } else if (pausedByFocus) {
            pausedByFocus = false
            CuePlayer.resumeAfterFocus()
        }
    }

    private const val PAUSE_AT = 0.97f
    private const val NANOS = 1e9
    private const val MAX_STEP = 0.1f
    private const val FADE_IN = 0.2f
    private const val FADE_OUT = 1.1f
    private const val PERCENT = 100f
    private const val MAX_CUT = 0.9f
    private const val MAX_HIGH_CUT = 0.95f
    private const val MIN_EFFECT = 0.002f
    private const val OPEN_HZ = 20_000.0
    private const val CLOSED_HZ = 600f
}
