package mix.cuemymusic.client.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import mix.cuemymusic.client.config.Dislikes
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.mixins.client.Accessor_WeighedSoundEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.resources.sounds.Sound
import net.minecraft.client.sounds.WeighedSoundEvents
import net.minecraft.resources.Identifier
import net.minecraft.util.RandomSource
import mix.cuemymusic.client.config.CueConfig
import org.polyfrost.oneconfig.utils.v1.dsl.mc

object Pools {
    enum class Source { VANILLA, PACK, MOD, ADDED, MISSING }

    class Member(val location: Identifier, val weight: Int, val source: Source, val origin: String?) {
        val track: Track? get() = MusicLibrary.get(location)
    }

    class Pool(val event: Identifier, val title: String, val context: String, val baseline: List<Member>) {
        val key: String get() = event.toString()
    }

    private class Edit(val removed: MutableSet<String> = linkedSetOf(), val added: MutableList<String> = mutableListOf())

    private val FILE = Store.file("pools.json")
    private val random = RandomSource.create()
    private val edits = LinkedHashMap<String, Edit>()
    private val resumes = LinkedHashSet<String>()
    private var byEvent: Map<Identifier, Pool> = emptyMap()

    var revision by mutableIntStateOf(0)
        private set

    var all: List<Pool> = emptyList()
        private set

    fun get(event: Identifier): Pool? = byEvent[event]

    fun resumes(event: Identifier): Boolean =
        CueConfig.resumeMusic && (!CueConfig.resumePerPool || event.toString() in resumes)

    fun resumes(pool: Pool): Boolean = pool.key in resumes

    fun setResume(pool: Pool, on: Boolean) {
        if (on) resumes.add(pool.key) else resumes.remove(pool.key)
        changed()
    }

    fun get(key: String): Pool? = Identifier.tryParse(key)?.let(byEvent::get)

    fun isEdited(pool: Pool): Boolean = edits[pool.key]?.let { it.removed.isNotEmpty() || it.added.isNotEmpty() } == true

    val edited: List<Pool> get() = all.filter(::isEdited)

    fun members(pool: Pool): List<Member> {
        val edit = edits[pool.key] ?: return pool.baseline
        val kept = pool.baseline.filter { it.location.toString() !in edit.removed }
        val have = kept.mapTo(HashSet()) { it.location.toString() }
        val added = edit.added.filter { it !in have }.mapNotNull { id ->
            val location = Identifier.tryParse(id) ?: return@mapNotNull null
            val found = MusicLibrary.get(location) != null
            Member(location, DEFAULT_WEIGHT, if (found) Source.ADDED else Source.MISSING, null)
        }
        return kept + added
    }

    fun tracks(pool: Pool): List<Track> = members(pool).mapNotNull { it.track }

    fun effective(pool: Pool): Pool = if (Presets.active) byEvent[Presets.event(pool.event)] ?: pool else pool

    fun redirected(pool: Pool): Boolean = effective(pool) !== pool

    fun visibleMembers(pool: Pool): List<Member> {
        val all = members(effective(pool))
        if (!Presets.active) return all
        return all.filter(::visibleUnderPreset)
    }

    fun visibleTracks(pool: Pool): List<Track> = visibleMembers(pool).mapNotNull { it.track }

    fun hiddenMembers(pool: Pool): List<Member> =
        if (Presets.active) members(effective(pool)).filterNot(::visibleUnderPreset) else emptyList()

    private fun visibleUnderPreset(member: Member): Boolean =
        member.source == Source.MISSING ||
            (member.source == Source.ADDED && CueConfig.poolPreset != Presets.C418) ||
            member.track?.let(Presets::allows) == true

    sealed interface Pick {
        data object Vanilla : Pick
        data object Silent : Pick
        class Chosen(val location: Identifier) : Pick
    }

    fun playable(track: Track): Boolean = !Dislikes.has(track) && Presets.allows(track)

    fun playableIn(event: Identifier, track: Track): Boolean {
        val pool = byEvent[Presets.event(event)] ?: byEvent[event]
        return if (pool == null) playable(track) else members(pool).any { it.location == track.location && allowed(it) }
    }

    private fun allowed(member: Member): Boolean {
        if (member.source == Source.MISSING || member.weight <= 0) return false
        val track = member.track ?: return false
        if (Dislikes.has(track)) return false
        return (member.source == Source.ADDED && CueConfig.poolPreset != Presets.C418) || Presets.allows(track)
    }

    private fun filtering(pool: Pool): Boolean = isEdited(pool) || Dislikes.ids.isNotEmpty() || Presets.active

    fun silent(event: Identifier): Boolean = pick(event) == Pick.Silent

    fun pick(event: Identifier, excluding: Set<Identifier> = emptySet()): Pick {
        val pool = byEvent[Presets.event(event)] ?: byEvent[event] ?: return Pick.Vanilla
        if (excluding.isEmpty() && !filtering(pool)) return Pick.Vanilla
        val playable = members(pool).filter { it.location !in excluding && allowed(it) }
        val total = playable.sumOf { it.weight }
        if (total <= 0) return Pick.Silent
        var roll = random.nextInt(total)
        for (member in playable) {
            roll -= member.weight
            if (roll < 0) return Pick.Chosen(member.location)
        }
        return Pick.Chosen(playable.last().location)
    }

    fun contains(pool: Pool, track: Track): Boolean = members(pool).any { it.location == track.location }

    fun add(pool: Pool, track: Track) {
        val edit = edits.getOrPut(pool.key, ::Edit)
        val id = track.id
        if (!edit.removed.remove(id) && pool.baseline.none { it.location == track.location } && id !in edit.added) edit.added.add(id)
        changed()
    }

    fun remove(pool: Pool, location: Identifier) {
        val edit = edits.getOrPut(pool.key, ::Edit)
        val id = location.toString()
        if (!edit.added.remove(id)) edit.removed.add(id)
        changed()
    }

    fun reset(pool: Pool) {
        edits.remove(pool.key)
        changed()
    }

    fun resetAll() {
        edits.clear()
        changed()
    }

    fun rebuild() {
        val manager = mc.soundManager
        val next = ArrayList<Pool>()
        for (event in manager.availableSounds.sortedBy { it.toString() }) {
            if (!event.path.startsWith("music.") || event.path.startsWith("music_disc.")) continue
            // Only the game's own situations are pools. A pack's own music event is a playlist of its songs, not a pool.
            if (event.namespace != "minecraft") continue
            val weighed = manager.getSoundEvent(event) ?: continue
            val leaves = LinkedHashMap<Identifier, Int>()
            flatten(weighed, leaves, HashSet())
            val members = leaves.map { (location, weight) -> member(location, weight) }
            val (title, context) = label(event)
            next.add(Pool(event, title, context, members))
        }
        all = next.sortedWith(compareBy<Pool>({ CONTEXTS.indexOf(it.context).let { i -> if (i < 0) CONTEXTS.size else i } }, { it.title }))
        byEvent = next.associateBy { it.event }
        revision++
    }

    private fun flatten(events: WeighedSoundEvents, into: MutableMap<Identifier, Int>, seen: MutableSet<WeighedSoundEvents>) {
        if (!seen.add(events)) return
        val manager = mc.soundManager
        for (entry in (events as Accessor_WeighedSoundEvents).list) {
            if (entry is Sound) {
                if (entry.type == Sound.Type.FILE) into.merge(entry.location, entry.weight, Int::plus)
                else manager.getSoundEvent(entry.location)?.let { flatten(it, into, seen) }
                continue
            }
            val reference = entry.javaClass.declaredFields.firstOrNull { it.type == Identifier::class.java }?.let { field ->
                field.isAccessible = true
                field.get(entry) as? Identifier
            }
            reference?.let(manager::getSoundEvent)?.let { flatten(it, into, seen) }
        }
    }

    private fun member(location: Identifier, weight: Int): Member {
        val resource = mc.resourceManager.getResource(MusicLibrary.file(location)).orElse(null)
        val pack = resource?.sourcePackId()
        return when {
            resource == null -> Member(location, weight, Source.MISSING, null)
            pack == "vanilla" -> Member(location, weight, Source.VANILLA, null)
            pack != null && (FabricLoader.getInstance().isModLoaded(pack) || pack == "fabric" || pack.startsWith("fabric-")) ->
                Member(location, weight, Source.MOD, FabricLoader.getInstance().getModContainer(pack).map { it.metadata.name }.orElse(location.namespace))
            else -> Member(location, weight, Source.PACK, mc.resourcePackRepository.getPack(pack ?: "")?.title?.string?.let(PackNames::prettify) ?: pack)
        }
    }

    private val ART = mapOf(
        "music.menu" to "block/grass_block_side",
        "music.game" to "block/grass_block_side",
        "music.nether" to "block/netherrack",
        "music.end" to "block/end_stone",
        "music.creative" to "block/crafting_table_front",
        "music.under_water" to "block/prismarine",
        "music.dragon" to "block/dragon_egg",
        "music.credits" to "block/end_stone_bricks",
        "music.nether.basalt_deltas" to "block/basalt_side",
        "music.nether.crimson_forest" to "block/crimson_nylium_side",
        "music.nether.nether_wastes" to "block/netherrack",
        "music.nether.soul_sand_valley" to "block/soul_sand",
        "music.nether.warped_forest" to "block/warped_nylium_side",
        "music.overworld.badlands" to "block/red_sand",
        "music.overworld.bamboo_jungle" to "block/bamboo_block",
        "music.overworld.cherry_grove" to "block/cherry_leaves",
        "music.overworld.deep_dark" to "block/sculk",
        "music.overworld.desert" to "block/sand",
        "music.overworld.dripstone_caves" to "block/dripstone_block",
        "music.overworld.flower_forest" to "block/flowering_azalea_leaves",
        "music.overworld.forest" to "block/oak_log",
        "music.overworld.frozen_peaks" to "block/packed_ice",
        "music.overworld.grove" to "block/spruce_log",
        "music.overworld.jagged_peaks" to "block/stone",
        "music.overworld.jungle" to "block/jungle_log",
        "music.overworld.lush_caves" to "block/moss_block",
        "music.overworld.meadow" to "block/bee_nest_front",
        "music.overworld.old_growth_taiga" to "block/podzol_top",
        "music.overworld.snowy_slopes" to "block/snow",
        "music.overworld.sparse_jungle" to "block/melon_side",
        "music.overworld.stony_peaks" to "block/calcite",
        "music.overworld.sulfur_caves" to "block/sulfur",
        "music.overworld.swamp" to "block/mud",
    )

    fun art(pool: Pool): Art? = if (pool.event.namespace == "minecraft") ART[pool.event.path]?.let(Art::block) else null

    val CONTEXTS = listOf("Menu", "Dimension", "Biome", "Game mode", "Special event", "Other")

    private val NAMED = mapOf(
        "music.menu" to ("Title screen" to "Menu"),
        "music.game" to ("Overworld" to "Dimension"),
        "music.nether" to ("Nether" to "Dimension"),
        "music.end" to ("The End" to "Dimension"),
        "music.creative" to ("Creative mode" to "Game mode"),
        "music.under_water" to ("Underwater" to "Game mode"),
        "music.dragon" to ("Ender Dragon fight" to "Special event"),
        "music.credits" to ("End credits" to "Special event"),
    )

    private fun label(event: Identifier): Pair<String, String> {
        val path = event.path
        NAMED[path]?.let { return it }
        val prefix = if (event.namespace == "minecraft") "" else "${modName(event.namespace)} · "
        return when {
            path.startsWith("music.overworld.") -> (prefix + Catalog.titleFromPath(path.removePrefix("music.overworld."))) to "Biome"
            path.startsWith("music.nether.") -> (prefix + Catalog.titleFromPath(path.removePrefix("music.nether."))) to "Biome"
            else -> (prefix + Catalog.titleFromPath(path.removePrefix("music.").replace('.', ' '))) to "Other"
        }
    }

    private fun modName(namespace: String): String =
        FabricLoader.getInstance().getModContainer(namespace).map { it.metadata.name }.orElse(namespace)

    private fun changed() {
        revision++
        save()
    }

    fun load() {
        val root = Store.read(FILE) ?: return
        edits.clear()
        resumes.clear()
        root.getAsJsonArray("resume")?.forEach { resumes.add(it.asString) }
        root.getAsJsonObject("pools")?.entrySet()?.forEach { (key, value) ->
            val o = value.asJsonObject
            edits[key] = Edit(
                o.getAsJsonArray("removed")?.mapTo(linkedSetOf()) { it.asString } ?: linkedSetOf(),
                o.getAsJsonArray("added")?.mapTo(mutableListOf()) { it.asString } ?: mutableListOf(),
            )
        }
    }

    private fun save() {
        val pools = JsonObject()
        for ((key, edit) in edits) {
            if (edit.removed.isEmpty() && edit.added.isEmpty()) continue
            pools.add(key, JsonObject().apply {
                add("removed", JsonArray().apply { edit.removed.forEach(::add) })
                add("added", JsonArray().apply { edit.added.forEach(::add) })
            })
        }
        Store.write(FILE, JsonObject().apply {
            add("pools", pools)
            add("resume", JsonArray().apply { resumes.forEach(::add) })
        })
    }

    private const val DEFAULT_WEIGHT = 1
}
