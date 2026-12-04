package mix.cuemymusic.client.config

import androidx.compose.runtime.mutableStateMapOf
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken

/** What one output device keeps: its equalizer and volume. */
data class DeviceProfile(
    val eqEnabled: Boolean = false,
    val eq: List<Float> = List(EqPresets.BANDS) { 0f },
    val volume: Double = 1.0,
)

/** Output devices' profiles, by the device's name without the game's prefix. */
object DeviceProfiles {
    private val FILE = Store.file("devices.json")

    val profiles = mutableStateMapOf<String, DeviceProfile>()

    fun load() {
        val root = Store.read(FILE) ?: return
        profiles.clear()
        val type = object : TypeToken<Map<String, DeviceProfile>>() {}.type
        val read: Map<String, DeviceProfile> = runCatching { Store.GSON.fromJson<Map<String, DeviceProfile>>(root.getAsJsonObject("profiles"), type) }.getOrNull() ?: return
        read.forEach { (name, profile) -> if (profile.eq.size == EqPresets.BANDS) profiles[name] = profile }
    }

    operator fun get(device: String): DeviceProfile? = profiles[device]

    fun put(device: String, profile: DeviceProfile) {
        profiles[device] = profile
        save()
    }

    fun forget(device: String) {
        profiles.remove(device)
        save()
    }

    private fun save() {
        Store.write(FILE, JsonObject().apply { add("profiles", Store.GSON.toJsonTree(profiles.toMap())) })
    }
}
