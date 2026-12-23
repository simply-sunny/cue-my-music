package mix.cuemymusic.client.library

import androidx.compose.runtime.*
import com.google.gson.*
import mix.cuemymusic.client.config.*
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.sounds.WeighedSoundEvents
import net.minecraft.server.packs.resources.Resource
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.util.Random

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
    private val random = Random()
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

    fun get(key: String): Pool? = parseId(key)?.let(byEvent::get)

    fun isEdited(pool: Pool): Boolean = edits[pool.key]?.let { it.removed.isNotEmpty() || it.added.isNotEmpty() } == true

    val edited: List<Pool> get() = all.filter(::isEdited)

    fun members(pool: Pool): List<Member> {
        val edit = edits[pool.key] ?: return pool.baseline
        val kept = pool.baseline.filter { it.location.toString() !in edit.removed }
        val have = kept.mapTo(HashSet()) { it.location.toString() }
        val added = edit.added.filter { it !in have }.mapNotNull { id ->
            val location = parseId(id) ?: return@mapNotNull null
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
        if (!Presets.active) return all.filterNot { SongStore.has(it.location) }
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

    fun addAll(pool: Pool, tracks: List<Track>): () -> Unit = edit(pool) { edit ->
        for (track in tracks) {
            val id = track.id
            if (!edit.removed.remove(id) && pool.baseline.none { it.location == track.location } && id !in edit.added) edit.added.add(id)
        }
    }

    fun removeAll(pool: Pool, tracks: List<Track>): () -> Unit = edit(pool) { edit ->
        for (track in tracks) if (!edit.added.remove(track.id)) edit.removed.add(track.id)
    }

    private fun edit(pool: Pool, change: (Edit) -> Unit): () -> Unit {
        val before = edits[pool.key]?.let { Edit(LinkedHashSet(it.removed), it.added.toMutableList()) }
        change(edits.getOrPut(pool.key, ::Edit))
        changed()
        return {
            if (before == null) edits.remove(pool.key) else edits[pool.key] = before
            changed()
        }
    }

    fun reset(pool: Pool) {
        edits.remove(pool.key)
        changed()
    }

    fun resetAll() {
        edits.clear()
        changed()
    }

    private val DISCS_POOL = namespacedId("cuemymusic", "music_discs")

    fun rebuild(knownSources: Map<Identifier, Resource> = emptyMap()) {
        val manager = mc.soundManager
        val next = ArrayList<Pool>()
        val discLeaves = LinkedHashMap<Identifier, Int>()
        for (event in MusicLibrary.soundEvents().sortedBy { it.toString() }) {
            if (CueConfig.musicDiscs && MusicLibrary.isDiscEvent(event)) {
                manager.getSoundEvent(event)?.let { flatten(it, discLeaves, HashSet()) }
                continue
            }
            if (!event.path.startsWith("music.")) continue
            if (event.namespace != "minecraft") continue
            val weighed = manager.getSoundEvent(event) ?: continue
            val leaves = LinkedHashMap<Identifier, Int>()
            flatten(weighed, leaves, HashSet())
            val members = leaves.map { (location, weight) -> member(location, weight, knownSources) }
            val (title, context) = label(event)
            next.add(Pool(event, title, context, members))
        }
        if (CueConfig.musicDiscs && discLeaves.isNotEmpty()) {
            val catalogOrder = Catalog.DISC_TRACKS.keys.withIndex().associate { it.value to it.index }
            val ordered = discLeaves.entries.sortedWith(
                compareBy(
                    { if (it.key.namespace == "minecraft") catalogOrder[it.key.path] ?: Int.MAX_VALUE else Int.MAX_VALUE },
                    { it.key.toString() },
                ),
            )
            val members = ordered.map { (location, weight) -> member(location, weight, knownSources) }
            next.add(Pool(DISCS_POOL, "Music Discs", "Other", members))
        }
        val extra = SongStore.members(next.mapTo(HashSet()) { it.event }, DISCS_POOL)
        next.replaceAll { pool -> extra[pool.event]?.let { Pool(pool.event, pool.title, pool.context, pool.baseline + it) } ?: pool }
        all = next.sortedWith(compareBy<Pool>({ CONTEXTS.indexOf(it.context).let { i -> if (i < 0) CONTEXTS.size else i } }, { it.title }))
        byEvent = next.associateBy { it.event }
        revision++
    }

    private fun flatten(events: WeighedSoundEvents, into: MutableMap<Identifier, Int>, seen: MutableSet<WeighedSoundEvents>) {
        MusicLibrary.collectSounds(events, seen) { location, _, weight -> into.merge(location, weight, Int::plus) }
    }

    private fun member(location: Identifier, weight: Int, knownSources: Map<Identifier, Resource>): Member {
        val resource = knownSources[location] ?: MusicLibrary.soundResource(location)
        //? if = 1.8.9
        /*if (resource != null && location !in knownSources) resource.open().close()*/
        val pack = resource?.let(MusicLibrary::packId)
        return when {
            resource == null -> Member(location, weight, Source.MISSING, null)
            pack == "vanilla" -> Member(location, weight, Source.VANILLA, null)
            pack != null && (FabricLoader.getInstance().isModLoaded(pack) || pack == "fabric" || pack.startsWith("fabric-")) ->
                Member(location, weight, Source.MOD, FabricLoader.getInstance().getModContainer(pack).map { it.metadata.name }.orElse(location.namespace))
            else -> Member(location, weight, Source.PACK, packTitle(pack))
        }
    }

    private fun packTitle(pack: String?): String? =
        //? if > 1.8.9 {
        mc.resourcePackRepository.getPack(pack ?: "")?.title?.string?.let(PackNames::prettify) ?: pack
        //?} else {
        /*pack?.let(PackNames::prettify)*/
        //?}

    private val ART = mapOf(
        "music.menu" to "block/grass_block_side",
        "music.game" to "block/grass_block_side",
        "music.nether" to "block/netherrack",
        "music.end" to "block/end_stone",
        "music.creative" to "block/crafting_table_front",
        "music.under_water" to "block/prismarine",
        "music.dragon" to "block/dragon_egg",
        "music.credits" to "block/end_stone_bricks",
        "music.game.nether" to "block/netherrack",
        "music.game.end" to "block/end_stone",
        "music.game.creative" to "block/crafting_table_front",
        "music.game.end.dragon" to "block/dragon_egg",
        "music.game.end.credits" to "block/end_stone_bricks",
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

    fun art(pool: Pool): Art? = when {
        pool.event == DISCS_POOL -> Art.block(Catalog.DISCS.texture)
        pool.event.namespace == "minecraft" -> ART[pool.event.path]?.let(Art::block)
        else -> null
    }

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
        "music.game.nether" to ("Nether" to "Dimension"),
        "music.game.end" to ("The End" to "Dimension"),
        "music.game.creative" to ("Creative mode" to "Game mode"),
        "music.game.end.dragon" to ("Ender Dragon fight" to "Special event"),
        "music.game.end.credits" to ("End credits" to "Special event"),
    )

    fun place(pool: Pool): String? = when {
        " · " in pool.title -> null
        pool.context == "Menu" -> "Plays on the title screen"
        pool.context == "Dimension" -> "Plays in " + (if (pool.title.startsWith("The ")) pool.title else "the " + pool.title)
        pool.context == "Biome" -> "Plays in the ${pool.title} biome"
        pool.title == "Underwater" -> "Plays underwater"
        pool.context == "Game mode" -> "Plays in ${pool.title}"
        pool.context == "Special event" -> "Plays during the ${pool.title}"
        else -> null
    }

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
        Store.read(FILE) { root ->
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
