package mix.cuemymusic.client.library

import com.google.gson.JsonParser
import mix.cuemymusic.client.config.CueConfig
//? if > 1.8.9 {
import net.minecraft.SharedConstants
//?}
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?} else {
/*import net.minecraft.resource.Identifier*/
//?}

object Presets {
    class Version(val id: String, val label: String)

    const val CURRENT = ""
    const val C418 = "c418"

    val versions: List<Version>
    private val added: Map<String, Int>

    init {
        val root = Presets::class.java.getResourceAsStream("/assets/cuemymusic/music_versions.json")?.reader()?.use { JsonParser.parseReader(it).asJsonObject }
        versions = root?.getAsJsonArray("versions")?.map { Version(it.asJsonObject["id"].asString, it.asJsonObject["label"].asString) }.orEmpty()
        val index = versions.withIndex().associate { it.value.id to it.index }
        added = root?.getAsJsonObject("tracks")?.entrySet()?.mapNotNull { (path, v) -> index[v.asString]?.let { path to it } }?.toMap().orEmpty()
    }

    val active: Boolean get() = CueConfig.poolPreset != CURRENT

    fun label(id: String): String = when (id) {
        CURRENT -> game().let { name -> versions.firstOrNull { it.id == name }?.label ?: name }
        C418 -> "C418 only"
        else -> versions.firstOrNull { it.id == id }?.label ?: label(CURRENT)
    }

    private fun game(): String {
        //? if >= 1.21.8 {
        return SharedConstants.getCurrentVersion().name()
        //?} elif > 1.8.9 {
        /*return SharedConstants.getCurrentVersion().name*/
        //?} else {
        /*return "1.8.9"*/
        //?}
    }

    val choices: List<String> get() {
        val game = runCatching { game() }.getOrNull()
        return listOf(CURRENT) + versions.map { it.id }.filter { it != game }.reversed() + C418
    }

    private fun version(): Int? = versions.indexOfFirst { it.id == CueConfig.poolPreset }.takeIf { it >= 0 }

    /** Every song path the formula [preset] plays, from music_versions.json. */
    fun wanted(preset: String): List<String> {
        val v = versions.indexOfFirst { it.id == preset }
        return if (v < 0) emptyList() else added.filterValues { it <= v }.keys.toList()
    }

    private fun before(id: String): Boolean {
        val v = version() ?: return false
        val at = versions.indexOfFirst { it.id == id }
        return at >= 0 && v < at
    }

    fun allows(track: Track): Boolean = when (val preset = CueConfig.poolPreset) {
        CURRENT -> !SongStore.has(track.location)
        C418 -> track.artist == "C418"
        else -> {
            val v = version()
            val at = if (track.location.namespace == "minecraft") added[Catalog.canonicalPath(track.location.path)] else null
            v == null || (at != null && at <= v)
        }
    }

    fun event(event: Identifier): Identifier {
        if (version() == null) return event
        val path = event.path
        val game = mcId("music.game")
        return when {
            before("1.7") -> game
            path.startsWith("music.overworld.") && before("1.18") -> game
            path.startsWith("music.nether.") && before("1.16") -> mcId("music.nether")
            path == "music.under_water" && before("1.13") -> game
            else -> event
        }
    }
}
