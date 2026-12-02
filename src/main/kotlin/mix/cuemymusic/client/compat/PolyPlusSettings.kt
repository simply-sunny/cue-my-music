package mix.cuemymusic.client.compat

import mix.cuemymusic.client.gui.MusicPage
import org.polyfrost.oneconfig.utils.v1.dsl.mc

object PolyPlusSettings {
    private const val PACKAGE = "org.polyfrost.polyplus.client.gui.screens.settings."
    private const val MUSIC = "Music"

    @JvmStatic
    fun manageFrequency(sections: List<Any?>): List<Any?> = runCatching { replace(sections) }.getOrDefault(sections)

    private fun replace(sections: List<Any?>): List<Any?> {
        val actionClass = Class.forName(PACKAGE + "GeneralAction")
        val blockClass = Class.forName(PACKAGE + "GeneralSection")
        val sectionClass = Class.forName(PACKAGE + "SettingSection")
        return sections.map { block ->
            if (block == null) return@map block
            val section = block.javaClass.getMethod("getSection").invoke(block)
            if (section.javaClass.getMethod("getTitle").invoke(section) != MUSIC) return@map block
            val rows = section.javaClass.getMethod("getRows").invoke(section) as List<*>
            val kept = rows.filterNot { row ->
                row ?: return@filterNot false
                listOf("getKey", "getLabel").any { (row.javaClass.getMethod(it).invoke(row) as? String).orEmpty().contains("frequen", ignoreCase = true) }
            }
            if (kept.size == rows.size) return@map block
            val rebuilt = sectionClass.getConstructor(String::class.java, List::class.java).newInstance(MUSIC, kept)
            val run: () -> Unit = { mc.execute { MusicPage.openSettings() } }
            val action = actionClass.getConstructor(String::class.java, String::class.java, String::class.java, Boolean::class.javaPrimitiveType, Function0::class.java)
                .newInstance("cuemymusic.frequency", "Music Frequency", "Managed by Cue My Music. Click to open its settings.", true, run)
            val existing = block.javaClass.getMethod("getActions").invoke(block) as List<*>
            blockClass.getConstructor(sectionClass, List::class.java).newInstance(rebuilt, existing + action)
        }
    }
}
