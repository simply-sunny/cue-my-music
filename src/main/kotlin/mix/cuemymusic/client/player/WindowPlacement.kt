package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.WINDOW_ABOVE
import mix.cuemymusic.client.config.WINDOW_AUTO
import mix.cuemymusic.client.config.WINDOW_LEFT
import mix.cuemymusic.client.config.WINDOW_RIGHT
import net.minecraft.client.Minecraft
import org.slf4j.LoggerFactory
//? if >= 26.3 || = 1.8.9 {
import org.lwjgl.sdl.SDLVideo
import org.lwjgl.sdl.SDL_Rect
//?} else if > 1.8.9 {
/*import org.lwjgl.BufferUtils
import org.lwjgl.glfw.GLFW
*/
//?}
import kotlin.math.sqrt

/**
 * Where the game window sits relative to the listener, so 8D audio can hold the music there while the player is away:
 * on the next display to the left, the right, or above. Position 0,0 is straight ahead; z below zero is behind.
 */
object WindowPlacement {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private var checkedAt = 0L
    private var found = Pair(0f, 0f)
    private var logged = false

    /** x to the right, z in front, both -1 to 1. */
    fun spot(): Pair<Float, Float> = when (CueConfig.windowPlacement) {
        WINDOW_LEFT -> Pair(-1f, 0f)
        WINDOW_RIGHT -> Pair(1f, 0f)
        WINDOW_ABOVE -> Pair(0f, -1f)
        WINDOW_AUTO -> automatic()
        else -> Pair(0f, 0f)
    }

    private fun automatic(): Pair<Float, Float> {
        val now = System.nanoTime()
        if (now - checkedAt > REFRESH_NANOS) {
            checkedAt = now
            //? if > 1.8.9 {
            Minecraft.getInstance().execute { found = measure() }
            //?} else {
            /*// Focus ticks on the game thread here.
            found = measure()
            *///?}
        }
        return found
    }

    private fun measure(): Pair<Float, Float> {
        //? if >= 26.3 || = 1.8.9 {
        try {
            //? if >= 26.3 {
            // The game may draw with Vulkan, where SDL has no current GL window.
            val window = Minecraft.getInstance().window.handle()
            //?} else {
            /*val window = SDLVideo.SDL_GL_GetCurrentWindow()
            *///?}
            if (window == 0L) return Pair(0f, 0f)
            val here = SDL_Rect.calloc()
            val home = SDL_Rect.calloc()
            try {
                if (!SDLVideo.SDL_GetDisplayBounds(SDLVideo.SDL_GetDisplayForWindow(window), here)) return Pair(0f, 0f)
                if (!SDLVideo.SDL_GetDisplayBounds(SDLVideo.SDL_GetPrimaryDisplay(), home)) return Pair(0f, 0f)
                return direction(here.x() + here.w() / 2.0 - home.x() - home.w() / 2.0, here.y() + here.h() / 2.0 - home.y() - home.h() / 2.0)
            } finally {
                here.free()
                home.free()
            }
        } catch (e: Throwable) {
            LOGGER.info("Couldn't place the window: {}", e.toString())
        }
        //?} else if > 1.8.9 {
        /*try {
            //? if >= 26.2 {
            // The game may draw with Vulkan, where GLFW has no current context.
            val window = Minecraft.getInstance().window.handle()
            //?} else {
            /^val window = GLFW.glfwGetCurrentContext()
            ^///?}
            if (window == 0L) return Pair(0f, 0f)
            // Wayland hides window positions and reports an error on every ask; treat it as one display.
            if (GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_WAYLAND) return direction(0.0, 0.0)
            val x = BufferUtils.createIntBuffer(1)
            val y = BufferUtils.createIntBuffer(1)
            val w = BufferUtils.createIntBuffer(1)
            val h = BufferUtils.createIntBuffer(1)
            GLFW.glfwGetWindowPos(window, x, y)
            GLFW.glfwGetWindowSize(window, w, h)
            val cx = x[0] + w[0] / 2.0
            val cy = y[0] + h[0] / 2.0
            val monitors = GLFW.glfwGetMonitors() ?: return Pair(0f, 0f)
            val primary = GLFW.glfwGetPrimaryMonitor()
            fun center(monitor: Long): Pair<Double, Double>? {
                val mode = GLFW.glfwGetVideoMode(monitor) ?: return null
                GLFW.glfwGetMonitorPos(monitor, x, y)
                return Pair(x[0] + mode.width() / 2.0, y[0] + mode.height() / 2.0)
            }
            var home: Pair<Double, Double>? = null
            var game: Pair<Double, Double>? = null
            var best = Double.MAX_VALUE
            for (i in 0 until monitors.limit()) {
                val m = monitors[i]
                val c = center(m) ?: continue
                if (m == primary) home = c
                val d = (c.first - cx) * (c.first - cx) + (c.second - cy) * (c.second - cy)
                if (d < best) {
                    best = d
                    game = c
                }
            }
            if (home == null || game == null) return Pair(0f, 0f)
            return direction(game.first - home.first, game.second - home.second)
        } catch (e: Throwable) {
            LOGGER.info("Couldn't place the window: {}", e.toString())
        }
        *///?}
        return Pair(0f, 0f)
    }

    private fun direction(dx: Double, dy: Double): Pair<Float, Float> {
        val length = sqrt(dx * dx + dy * dy)
        if (!logged) {
            logged = true
            LOGGER.info("Game display is {},{} from the main one", dx.toInt(), dy.toInt())
        }
        return if (length < 1.0) Pair(0f, -1f) else Pair((dx / length).toFloat(), (dy / length).toFloat())
    }

    private const val REFRESH_NANOS = 1_000_000_000L
}
