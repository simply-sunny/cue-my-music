package mix.cuemymusic.client.compat

import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.player.Devices
import org.polyfrost.oneconfig.utils.v1.dsl.mc

object PolyPlusSettings {
    private const val PACKAGE = "org.polyfrost.polyplus.client.gui.screens.settings."
    private const val MUSIC = "Music"
    private const val OUTPUT = "Output"

    @JvmStatic
    fun manageFrequency(sections: List<Any?>): List<Any?> = runCatching { replace(sections) }.getOrDefault(sections)

    private fun replace(sections: List<Any?>): List<Any?> {
        val actionClass = Class.forName(PACKAGE + "GeneralAction")
        val blockClass = Class.forName(PACKAGE + "GeneralSection")
        val sectionClass = Class.forName(PACKAGE + "SettingSection")
        return sections.map { block ->
            if (block == null) return@map block
            val section = block.javaClass.getMethod("getSection").invoke(block)
            val title = section.javaClass.getMethod("getTitle").invoke(section) as? String
            val managed = when (title) {
                MUSIC -> Managed("frequen", "cuemymusic.frequency", "Music Frequency", "Managed by Cue My Music. Click to open its settings.") { mc.execute { MusicPage.openSettings() } }
                OUTPUT -> Managed("device", "cuemymusic.device", "Output Device: " + (Devices.selected() ?: "System default"), "Managed by Cue My Music. Click to choose a device.") { mc.execute { MusicPage.openDevices() } }
                else -> return@map block
            }
            val rows = section.javaClass.getMethod("getRows").invoke(section) as List<*>
            val kept = rows.filterNot { row ->
                row ?: return@filterNot false
                listOf("getKey", "getLabel").any { (row.javaClass.getMethod(it).invoke(row) as? String).orEmpty().contains(managed.match, ignoreCase = true) }
            }
            if (kept.size == rows.size) return@map block
            val rebuilt = sectionClass.getConstructor(String::class.java, List::class.java).newInstance(title, kept)
            val action = actionClass.getConstructor(String::class.java, String::class.java, String::class.java, Boolean::class.javaPrimitiveType, Function0::class.java)
                .newInstance(managed.key, managed.label, managed.hint, true, managed.run)
            val existing = block.javaClass.getMethod("getActions").invoke(block) as List<*>
            blockClass.getConstructor(sectionClass, List::class.java).newInstance(rebuilt, existing + action)
        }
    }

    private class Managed(val match: String, val key: String, val label: String, val hint: String, val run: () -> Unit)
}
