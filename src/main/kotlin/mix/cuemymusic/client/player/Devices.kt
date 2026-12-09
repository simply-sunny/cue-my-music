package mix.cuemymusic.client.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonParser
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.DeviceProfile
import mix.cuemymusic.client.config.DeviceProfiles
import mix.cuemymusic.client.library.musicVolume
import mix.cuemymusic.client.library.setMusicVolume
//? if > 1.8.9 {
import mix.cuemymusic.mixins.client.Accessor_SoundEngine
import mix.cuemymusic.mixins.client.Accessor_SoundManager
import net.minecraft.client.Options
//?} else {
/*import org.lwjgl.openal.ALC10
import org.lwjgl.openal.ALC11
import org.lwjgl.openal.ALUtil
import org.lwjgl.openal.SOFTReopenDevice
import paulscode.sound.SoundSystemConfig
import org.slf4j.LoggerFactory*/
//?}
import org.polyfrost.oneconfig.api.notifications.v1.Notifications
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The computer's output devices and what the player does as they come and go. Picking one moves every
 * sound with the music: newer versions set the game's own Device option, 1.8.9 reopens the game's OpenAL device. Each device keeps a profile (EQ,
 * music volume, whether it pauses on disconnect, whether music moves to it when it connects).
 */
object Devices {
    private const val PREFIX = "OpenAL Soft on "
    private const val CHECK_EVERY_TICKS = 20
    /** What the game reports before a device is open. */
    private const val NO_DEVICE = "(None)"

    private var lastDevice: String? = null
    private var lastLive: DeviceProfile? = null
    private var pausedFor: String? = null
    private val tried = mutableSetOf<String>()
    private var ticks = 0

    /** Without the game's prefix. */
    fun display(device: String): String = device.removePrefix(PREFIX)

    //? if > 1.8.9 {
    const val supported = true

    private fun engine() = (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine

    /** The device playing now, or null before the sound engine is up. */
    fun current(): String? = runCatching {
        //? if >= 26.1 {
        engine().library.currentDeviceName()
        //?} else {
        /*engine().library.currentDeviceName*/
        //?}
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** Every output device as the game names them. */
    fun all(): List<String> = runCatching { mc.soundManager.availableSoundDevices.toList() }.getOrDefault(emptyList())

    /** The device chosen: the one set in the game's Device option, or the one playing while it follows the system. */
    fun selected(): String? {
        val chosen = mc.options.soundDevice().get()
        return if (isDefaultDevice(chosen)) current()?.let { display(it) } else display(chosen)
    }

    fun followsSystem(): Boolean = isDefaultDevice(mc.options.soundDevice().get())

    //? if >= 26.1 {
    private fun isDefaultDevice(device: String): Boolean = Options.isSoundDeviceDefault(device)
    //?} else {
    /*private fun isDefaultDevice(device: String): Boolean = device.isEmpty()*/
    //?}

    fun use(device: String) {
        if (device == mc.options.soundDevice().get()) return
        mc.options.soundDevice().set(device)
        mc.options.save()
    }

    fun followSystem() {
        if (followsSystem()) return
        mc.options.soundDevice().set("")
        mc.options.save()
    }

    /** The device set by name, or blank while the music follows the system. */
    private fun chosen(): String = if (followsSystem()) "" else mc.options.soundDevice().get()

    private fun bringTo(device: String) {
        if (mc.options.soundDevice().get() == device) engine().reloadEngine() else use(device)
    }

    /** The game itself watches for lost and changed devices. */
    private fun watch(now: String, available: List<String>) {}
    //?} else {
    /*const val supported = true

    private const val ALC_CONNECTED = 0x313
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private var lastDefault: String? = null

    private fun handle(): Long {
        val context = ALC10.alcGetCurrentContext()
        return if (context == 0L) 0L else ALC10.alcGetContextsDevice(context)
    }

    fun current(): String? {
        val device = handle()
        if (device == 0L) return null
        return ALC10.alcGetString(device, ALC11.ALC_ALL_DEVICES_SPECIFIER)?.takeIf { it.isNotEmpty() }
    }

    fun all(): List<String> =
        if (handle() == 0L) emptyList() else ALUtil.getStringList(0L, ALC11.ALC_ALL_DEVICES_SPECIFIER).orEmpty()

    private fun chosen(): String = CueConfig.outputDevice

    fun selected(): String? = chosen().ifEmpty { current().orEmpty() }.takeIf { it.isNotEmpty() }?.let { display(it) }

    fun followsSystem(): Boolean = chosen().isEmpty()

    fun use(device: String) {
        if (device == chosen()) return
        CueConfig.outputDevice = device
        CueConfig.save()
        reopen(device)
    }

    fun followSystem() {
        if (followsSystem()) return
        CueConfig.outputDevice = ""
        CueConfig.save()
        reopen(null)
    }

    private fun bringTo(device: String) = reopen(device)

    /** Moves the open device, and everything playing on it, to another output. Null is the system's default. */
    private fun reopen(device: String?) {
        synchronized(SoundSystemConfig.THREAD_SYNC) {
            val open = handle()
            if (open == 0L) return
            if (!ALC10.alcIsExtensionPresent(open, "ALC_SOFT_reopen_device")) {
                LOGGER.warn("This OpenAL can't switch output devices")
            } else if (!SOFTReopenDevice.alcReopenDeviceSOFT(open, device as CharSequence?, null as IntArray?)) {
                LOGGER.warn("Could not switch to {}", device ?: "the default device")
            }
        }
    }

    private fun watch(now: String, available: List<String>) {
        val gone = now !in available || ALC10.alcGetInteger(handle(), ALC_CONNECTED) == 0
        val default = ALC10.alcGetString(0L, ALC11.ALC_DEFAULT_ALL_DEVICES_SPECIFIER)
        if (gone) {
            lost(now)
            reopen(chosen().takeIf { it in available && it != now })
        } else if (default != lastDefault && lastDefault != null && followsSystem()) {
            reopen(null)
        }
        lastDefault = default
    }*/
    //?}

    /** The device music was on has gone. Called before the engine moves to the next one. */
    fun lost(device: String) {
        val name = display(device)
        if (!CueConfig.pauseOnDeviceLoss || !CuePlayer.holdFor(CuePlayer.Hold.DEVICE_LOST)) return
        pausedFor = name
        runCatching { Notifications.send("Cue My Music", "$name disconnected, so the music paused.") }
    }

    /** Battery percent of connected Bluetooth devices by name, where the computer reports it (macOS). */
    var batteries: Map<String, Int> by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    var systemDefault: String? by mutableStateOf<String?>(null)
        private set

    private val reading = AtomicBoolean(false)

    fun refreshBatteries() {
        if (!System.getProperty("os.name").lowercase().contains("mac") || !reading.compareAndSet(false, true)) return
        Thread {
            try {
                val audio = ProcessBuilder("system_profiler", "SPAudioDataType", "-json").redirectErrorStream(true).start().inputStream.bufferedReader().readText()
                JsonParser.parseString(audio).asJsonObject.getAsJsonArray("SPAudioDataType")[0].asJsonObject.getAsJsonArray("_items")?.forEach { item ->
                    val o = item.asJsonObject
                    if (o.get("coreaudio_default_audio_output_device")?.asString == "spaudio_yes") systemDefault = o.get("_name")?.asString
                }
                val p = ProcessBuilder("system_profiler", "SPBluetoothDataType", "-json").redirectErrorStream(true).start()
                val text = p.inputStream.bufferedReader().readText()
                val found = mutableMapOf<String, Int>()
                val connected = JsonParser.parseString(text).asJsonObject
                    .getAsJsonArray("SPBluetoothDataType")[0].asJsonObject.getAsJsonArray("device_connected")
                connected?.forEach { entry ->
                    entry.asJsonObject.entrySet().forEach { (name, info) ->
                        val o = info.asJsonObject
                        fun level(key: String) = o.get(key)?.asString?.removeSuffix("%")?.trim()?.toIntOrNull()
                        val sides = listOfNotNull(level("device_batteryLevelLeft"), level("device_batteryLevelRight"))
                        val value = level("device_batteryLevelMain") ?: sides.minOrNull()
                        if (value != null) found[name] = value
                    }
                }
                if (found != batteries) batteries = found
            } catch (_: Exception) {
            } finally {
                reading.set(false)
            }
        }.apply { isDaemon = true; name = "cuemymusic-battery" }.start()
    }

    fun openSystemSettings(pane: String) {
        runCatching { ProcessBuilder("open", "x-apple.systempreferences:$pane").start() }
    }

    fun tick() {
        val now = current()?.takeIf { display(it) != NO_DEVICE } ?: return
        keepProfile(now)
        if (++ticks % CHECK_EVERY_TICKS != 0) return
        val name = display(now)
        if (pausedFor != null && CuePlayer.Hold.DEVICE_LOST !in CuePlayer.held) pausedFor = null
        val available = all()
        watch(now, available)
        tried.retainAll(available.toSet())
        val wanted = chosen().takeIf { it.isNotEmpty() && it in available && it != now && it !in tried }
        if (wanted != null) {
            tried += wanted
            bringTo(wanted)
        } else if (pausedFor == name) {
            pausedFor = null
            CuePlayer.release(CuePlayer.Hold.DEVICE_LOST)
        }
    }

    /** A new device gets its own profile applied; changes to the sound are kept for the device playing. */
    private fun keepProfile(now: String) {
        if (!CueConfig.deviceProfiles) {
            lastDevice = null
            lastLive = null
            return
        }
        val name = display(now)
        val live = live()
        if (now != lastDevice) {
            lastDevice = now
            val saved = DeviceProfiles[name]
            if (saved == null) {
                DeviceProfiles.put(name, live)
            } else if (saved.eqEnabled != live.eqEnabled || saved.eq != live.eq || saved.volume != live.volume) {
                apply(saved)
                lastLive = live()
                return
            }
            lastLive = live
            return
        }
        if (live == lastLive) return
        lastLive = live
        val saved = DeviceProfiles[name] ?: return
        // A muted music volume is the mute key, not the device's level.
        val volume = if (live.volume > 0.0) live.volume else saved.volume
        DeviceProfiles.put(name, saved.copy(eqEnabled = live.eqEnabled, eq = live.eq, volume = volume))
    }

    private fun live() = DeviceProfile(
        CueConfig.eqEnabled,
        CueConfig.eqGainsRaw.toList(),
        musicVolume().toDouble(),
    )

    private fun apply(profile: DeviceProfile) {
        CueConfig.eqEnabled = profile.eqEnabled
        CueConfig.eqGainsRaw = profile.eq.toFloatArray()
        CueConfig.save()
        setMusicVolume(profile.volume)
        mc.options.save()
    }
}
