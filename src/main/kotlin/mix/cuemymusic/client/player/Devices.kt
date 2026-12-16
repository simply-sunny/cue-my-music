package mix.cuemymusic.client.player

import androidx.compose.runtime.*
import com.google.gson.JsonParser
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.library.*
import mix.cuemymusic.mixins.client.*
import net.minecraft.client.Options
import org.polyfrost.oneconfig.api.notifications.v1.Notifications
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.util.concurrent.atomic.AtomicBoolean

object Devices {
    private const val PREFIX = "OpenAL Soft on "
    private const val CHECK_EVERY_TICKS = 20
    private const val NO_DEVICE = "(None)"

    private var lastDevice: String? = null
    private var lastLive: DeviceProfile? = null
    private var pausedFor: String? = null
    private val tried = mutableSetOf<String>()
    private var ticks = 0

    fun display(device: String): String = device.removePrefix(PREFIX)

    const val supported = true

    private fun engine() = (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine

    fun current(): String? = runCatching {
        //? if >= 26.1 {
        engine().library.currentDeviceName()
        //?} else {
        /*engine().library.currentDeviceName*/
        //?}
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun all(): List<String> = runCatching { mc.soundManager.availableSoundDevices.toList() }.getOrDefault(emptyList())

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

    private fun chosen(): String = if (followsSystem()) "" else mc.options.soundDevice().get()

    private fun bringTo(device: String) {
        if (mc.options.soundDevice().get() == device) engine().reloadEngine() else use(device)
    }

    private fun watch(now: String, available: List<String>) {}

    fun lost(device: String) {
        val name = display(device)
        if (!CueConfig.pauseOnDeviceLoss || !CuePlayer.holdFor(CuePlayer.Hold.DEVICE_LOST)) return
        pausedFor = name
        runCatching { Notifications.send("Cue My Music", "$name disconnected, so the music paused.") }
    }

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
