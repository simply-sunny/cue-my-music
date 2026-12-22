@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.library.isSoundActive
import mix.cuemymusic.client.rave.RaveManager
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.resources.sounds.SoundInstance
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.lang.reflect.Field
import java.lang.reflect.Method

object Integrations {
    private class Handle(val target: Any, val method: Method?, val field: Field?)

    private val uiSounds: Handle? by lazy {
        runCatching {
            val c = Class.forName("org.polyfrost.oneconfig.internal.ui.sound.UiSounds")
            val instance = c.getField("INSTANCE").get(null)
            Handle(instance, null, c.getDeclaredField("ambienceActive").apply { isAccessible = true })
        }.getOrNull()
    }

    private val uiConfig: Class<*>? by lazy { runCatching { Class.forName("org.polyfrost.oneconfig.internal.OneConfigConfig") }.getOrNull() }

    private val lobby: Handle? by lazy {
        runCatching {
            val c = Class.forName("org.polyfrost.polyplus.client.lobby.LobbyAmbience")
            Handle(c.getField("INSTANCE").get(null), c.getMethod("holdsMusic"), null)
        }.getOrNull()
    }

    private const val FADE_NS = 2_000_000_000L
    private var stopped = false
    private var stoppedAt = 0L

    @JvmStatic
    fun suppressUi(): Boolean = MusicPage.isShowing || CuePlayer.suppressesAmbience

    @JvmStatic
    fun suppressLobby(): Boolean = CuePlayer.suppressesAmbience

    private fun oneConfigScreenOpen(): Boolean =
        OneConfigScreens.current()?.javaClass?.name?.startsWith("org.polyfrost.oneconfig.") == true

    fun uiAmbienceOn(): Boolean {
        val handle = uiSounds ?: return false
        if (!oneConfigScreenOpen()) return false
        val active = runCatching { handle.field?.getBoolean(handle.target) == true }.getOrDefault(false)
        if (!active) return false
        val config = uiConfig ?: return true
        val enabled = runCatching { config.getField("enableUIAmbience").getBoolean(null) }.getOrDefault(true)
        val volume = runCatching { config.getField("uiAmbienceVolume").getFloat(null) }.getOrDefault(1f)
        return enabled && volume > 0f
    }

    private fun lobbyPlaying(): Boolean {
        val handle = lobby ?: return false
        return runCatching { handle.method?.invoke(handle.target) == true }.getOrDefault(false)
    }

    private val lobbyScreen: Class<*>? by lazy { runCatching { Class.forName("org.polyfrost.polyplus.client.gui.PolyPlusLobbyScreen") }.getOrNull() }

    private val lobbyScene: Handle? by lazy {
        runCatching {
            val c = Class.forName("org.polyfrost.polyplus.client.lobby.LobbyScene")
            Handle(c.getField("INSTANCE").get(null), c.getMethod("showing"), null)
        }.getOrNull()
    }

    val polyPlusLoaded: Boolean by lazy { FabricLoader.getInstance().isModLoaded("polyplus") }

    fun inLobby(): Boolean {
        if (!polyPlusLoaded || mc.level != null) return false
        //? if >= 26.2 {
        val screen = mc.gui.screen()
        //?} else {
        /*val screen = mc.screen*/
        //?}
        if (screen != null) {
            val name = screen.javaClass.name
            if (lobbyScreen?.isInstance(screen) == true || name.startsWith("org.polyfrost.polyplus.")) return true
        }
        val scene = lobbyScene ?: return false
        return runCatching { scene.method?.invoke(scene.target) == true }.getOrDefault(false)
    }

    private fun keyframe(name: String, getter: String): Handle? = runCatching {
        val c = Class.forName("org.polyfrost.keyframe.$name")
        Handle(c.getField("INSTANCE").get(null), c.getMethod(getter), null)
    }.getOrNull()

    private fun Handle?.isTrue(): Boolean = this != null && runCatching { method?.invoke(target) == true }.getOrDefault(false)

    private val replay: Handle? by lazy { keyframe("playback.Keyframe", "getActive") }
    private val export: Handle? by lazy { keyframe("export.Export", "getActive") }
    private val capture: Handle? by lazy { keyframe("export.AudioCapture", "getArmed") }
    private val editorOpen: Field? by lazy {
        runCatching { Class.forName("org.polyfrost.keyframe.editor.Editor").getDeclaredField("opened").apply { isAccessible = true } }.getOrNull()
    }

    fun inReplay(): Boolean =
        replay.isTrue() || export.isTrue() || runCatching { editorOpen?.getBoolean(null) == true }.getOrDefault(false)

    // An export records whatever the sound engine plays, at its own speed
    fun capturingAudio(): Boolean = capture.isTrue()

    @JvmStatic
    fun silenceGameMusic(): Boolean = RaveManager.active || inLobby() || inReplay()

    fun ambiencePlaying(): Boolean = (!suppressUi() && uiAmbienceOn()) || (!suppressLobby() && lobbyPlaying())

    fun externalMedia(): Boolean = CueConfig.pauseWhileMedia && mediaPlaying()

    private val mediaMethod: Method? by lazy {
        runCatching { Class.forName("mix.cuemymusic.client.compat.CueMediaBackend").getMethod("externalPlaying") }.getOrNull()
    }

    private fun mediaPlaying(): Boolean =
        mediaMethod?.let { runCatching { it.invoke(null) as Boolean }.getOrDefault(false) } == true

    fun tick() {
        if (suppressUi()) {
            if (!stopped) {
                stopped = true
                stoppedAt = System.nanoTime()
                call("releaseAmbience")
                setActive(true)
            } else if (System.nanoTime() - stoppedAt > FADE_NS) {
                uiAmbienceSound()?.let { mc.soundManager.stop(it) }
            }
        } else if (stopped) {
            stopped = false
            setActive(false)
            if (oneConfigScreenOpen()) call("acquireAmbience")
        }
    }

    private fun uiAmbienceSound(): SoundInstance? {
        val handle = uiSounds ?: return null
        return runCatching {
            val lazy = handle.target.javaClass.getDeclaredField("service\$delegate").apply { isAccessible = true }.get(handle.target) as Lazy<*>
            val service = lazy.value ?: return null
            val sound = service.javaClass.getDeclaredField("ambience").apply { isAccessible = true }.get(service) as? SoundInstance
            sound?.takeIf(::isSoundActive)
        }.getOrNull()
    }

    private fun setActive(value: Boolean) {
        val handle = uiSounds ?: return
        runCatching { handle.field?.setBoolean(handle.target, value) }
    }

    private fun call(name: String) {
        val handle = uiSounds ?: return
        runCatching { handle.target.javaClass.getMethod(name).invoke(handle.target) }
    }
}
