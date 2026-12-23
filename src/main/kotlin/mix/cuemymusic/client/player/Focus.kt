package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.*
import net.minecraft.client.gui.screens.PauseScreen
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import kotlin.math.max
import kotlin.math.min

object Focus {
    @Volatile
    var gain = 1f
        private set

    @Volatile
    internal var windowActive: () -> Boolean = { mc.isWindowActive }

    private var level = 0f
    private var last = 0L
    private var pausedByFocus = false

    @OptIn(ExperimentalOneConfigUiApi::class)
    private fun away(): Boolean {
        val chosen = CueConfig.awayWhen
        if (chosen != AWAY_MENU && !windowActive()) return true
        if (chosen == AWAY_TABBED) return false
        return OneConfigScreens.current() is PauseScreen
    }

    fun tick() {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / NANOS).toFloat().coerceIn(0f, MAX_STEP)
        last = now
        val mode = CueConfig.unfocused
        val active = mode == UNFOCUSED_MUTE || mode == UNFOCUSED_PAUSE
        val goal = if (active && away()) 1f else 0f
        level = if (goal > level) min(goal, level + dt / FADE_IN) else max(goal, level - dt / FADE_OUT)
        val eased = level * level * (3 - 2 * level)
        pauseWhileAway(mode, goal > 0f, eased)
        val resumed = pausedByFocus && CuePlayer.Hold.FOCUS !in CuePlayer.held
        if (resumed) level = 0f
        gain = if (active && !resumed) 1 - eased else 1f
        Noise.update()
    }

    private fun pauseWhileAway(mode: Int, away: Boolean, eased: Float) {
        if (mode == UNFOCUSED_PAUSE && away) {
            if (!pausedByFocus && eased >= PAUSE_AT && CuePlayer.holdFor(CuePlayer.Hold.FOCUS)) pausedByFocus = true
        } else if (pausedByFocus) {
            pausedByFocus = false
            CuePlayer.release(CuePlayer.Hold.FOCUS)
        }
    }

    private const val PAUSE_AT = 0.97f
    private const val NANOS = 1e9
    private const val MAX_STEP = 0.1f
    private const val FADE_IN = 0.1f
    private const val FADE_OUT = 0.35f
}
