package mix.cuemymusic.client.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.mixins.client.Accessor_SoundManager
//? if > 1.8.9 {
import mix.cuemymusic.mixins.client.Accessor_WeighedSoundEvents
import net.minecraft.client.resources.sounds.Sound
import net.minecraft.client.sounds.WeighedSoundEvents
import net.minecraft.server.packs.PackResources
import net.minecraft.server.packs.resources.Resource
//?} else {
/*import mix.cuemymusic.mixins.client.Accessor_SoundPool
import net.minecraft.client.resource.Resource
import net.minecraft.client.resource.metadata.ResourcePackMetadata
import net.minecraft.client.resource.pack.ResourcePack
import net.minecraft.client.resource.pack.ResourcePacks
import net.minecraft.client.sound.Sound
import net.minecraft.client.sound.SoundPool
import net.minecraft.client.sound.system.FileSoundContainer*/
//?}
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?} else {
/*import net.minecraft.resource.Identifier*/
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

object MusicLibrary {
    private data class PackTrack(val packId: String, val location: Identifier)

    private class CachedPack(val info: PackInfo, val icon: ByteArray?)

    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private const val VANILLA = "vanilla"

    private var tracks: Map<Identifier, Track> = emptyMap()
    private var sounds: Map<Identifier, Sound> = emptyMap()
    private val measured = ConcurrentHashMap<PackTrack, Double>()
    private val packCache = HashMap<String, CachedPack>()
    private val measureGeneration = AtomicInteger(0)
    private val measureExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "cuemymusic-duration").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private var loaded = false
    private var refreshing = false
    private var appliedOnce = false
    private var reloadToken = 0L

    @Volatile
    var reloadingResources = false
        private set

    var revision by mutableIntStateOf(0)
        private set

    var all: List<Track> = emptyList()
        get() {
            if (!loaded && !refreshing) refresh()
            return field
        }
        private set

    var packs: List<PackInfo> = emptyList()
        private set

    var lists: List<PackList> = emptyList()
        private set

    fun initialize() {}

    fun relist() {
        revision++
    }

    fun beginResourceReload(): Long {
        reloadToken++
        reloadingResources = true
        measureGeneration.incrementAndGet()
        Art.clearTextures()
        CuePlayer.hold(CuePlayer.Hold.RELOAD)
        return reloadToken
    }

    fun finishResourceReload() {
        appliedOnce = true
        reloadingResources = false
        refresh()
    }

    fun finishOrAbortReload(token: Long) {
        if (token != reloadToken || !reloadingResources) return
        reloadingResources = false
        CuePlayer.release(CuePlayer.Hold.RELOAD)
    }

    fun get(location: Identifier): Track? {
        if (!loaded && !refreshing) refresh()
        return tracks[location]
    }

    fun sound(location: Identifier): Sound? = sounds[location]

    fun tracks(ids: List<String>): List<Track> = ids.mapNotNull { id -> parseId(id)?.let(::get) }

    fun byAlbum(album: String): List<Track> = all.filter { it.packId == null && it.album == album }

    fun byPack(packId: String): List<Track> = all.filter { it.packId == packId }

    fun file(location: Identifier): Identifier =
        //? if > 1.8.9 {
        location.withPath { "sounds/$it.ogg" }
        //?} else {
        /*namespacedId(location.namespace, "sounds/${location.path}.ogg")*/
        //?}

    //? if = 1.8.9 {
    /*internal fun canonicalTrackId(soundLocation: Identifier): Identifier =
        namespacedId(soundLocation.namespace, soundLocation.path.removePrefix("sounds/").removeSuffix(".ogg"))*/
    //?}

    internal fun isDiscEvent(event: Identifier): Boolean =
        //? if = 1.8.9 {
        /*event.path.startsWith("records.")*/
        //?} else {
        event.path.startsWith("music_disc.")
        //?}

    private fun isLibraryEvent(event: Identifier): Boolean =
        event.path.startsWith("music.") || (CueConfig.musicDiscs && isDiscEvent(event))

    //? if > 1.8.9 {
    internal fun collectSounds(
        events: WeighedSoundEvents,
        seen: MutableSet<WeighedSoundEvents> = HashSet(),
        onSound: (Sound) -> Unit,
    ) {
        if (!seen.add(events)) return
        val manager = mc.soundManager
        for (entry in (events as Accessor_WeighedSoundEvents).list) {
            if (entry is Sound) {
                if (entry.type == Sound.Type.FILE) onSound(entry)
                else manager.getSoundEvent(entry.location)?.let { collectSounds(it, seen, onSound) }
                continue
            }
            val reference = entry.javaClass.declaredFields.firstOrNull { it.type == Identifier::class.java }?.let { field ->
                field.isAccessible = true
                field.get(entry) as? Identifier
            }
            reference?.let(manager::getSoundEvent)?.let { collectSounds(it, seen, onSound) }
        }
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        Analysis.clear()
        try {
            val gen = measureGeneration.incrementAndGet()
            Art.clearTextures()
            val manager = mc.soundManager
            val soundCache = (manager as Accessor_SoundManager).soundCache
            val resources = mc.resourceManager
            val found = LinkedHashMap<Identifier, Sound>()
            for (event in manager.availableSounds) {
                if (!isLibraryEvent(event)) continue
                val weighed = manager.getSoundEvent(event) ?: continue
                collectSounds(weighed) { entry -> found.putIfAbsent(entry.location, entry) }
            }
            val sources = HashMap<Identifier, Resource>(found.size)
            for (id in found.keys) {
                val path = file(id)
                val resource = soundCache[path] ?: resources.getResource(path).orElse(null) ?: continue
                sources[id] = resource
            }
            val next = LinkedHashMap<Identifier, Track>(sources.size)
            for ((path, entry) in Catalog.TRACKS) {
                val id = mcId(path)
                if (sources[id]?.sourcePackId() != VANILLA) continue
                next[id] = Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.texture ?: entry.album.texture), null, entry.seconds)
            }
            if (CueConfig.musicDiscs) {
                for ((path, entry) in Catalog.DISC_TRACKS) {
                    val id = mcId(path)
                    if (sources[id]?.sourcePackId() != VANILLA) continue
                    next[id] = Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.texture ?: entry.album.texture), null, entry.seconds)
                }
            }
            addDownloaded(next, sources.keys)
            val nextPacks = LinkedHashMap<String, PackInfo>()
            val manifests = manifests(sources)
            val order = albumOrder(manifests)
            val rest = sources.keys.filter { it !in next }.sortedWith(
                compareBy<Identifier>({ sources.getValue(it).sourcePackId() != VANILLA }, { sources.getValue(it).sourcePackId() }, { order[it.toString()] ?: Int.MAX_VALUE }, { it.toString() }),
            )
            val toMeasure = ArrayList<Triple<Track, Resource, String>>()
            for (id in rest) {
                val resource = sources.getValue(id)
                val packId = resource.sourcePackId()
                val song = manifests[id.namespace]?.takeIf { it.first == packId }?.second?.tracks?.get(id.toString())
                val title = song?.title ?: Catalog.titleFromPath(id.path)
                val seconds = measured[PackTrack(packId, id)] ?: song?.seconds ?: Double.NaN
                val track = if (packId == VANILLA) {
                    Track(id, title, Catalog.UNKNOWN_ARTIST, Catalog.UNKNOWN_ALBUM.name, Art.block(Catalog.UNKNOWN_ALBUM.texture), null, seconds)
                } else {
                    val pack = nextPacks.getOrPut(packId) { pack(resource.source()) }
                    val artist = song?.artist ?: pack.author ?: Catalog.UNKNOWN_ARTIST
                    Track(id, title, artist, song?.album ?: pack.name, cover(song?.cover) ?: pack.art, pack.id, seconds, song?.primaryArtist ?: artist)
                }
                next[id] = track
                if (measured[PackTrack(packId, id)] == null) toMeasure.add(Triple(track, resource, packId))
            }
            packCache.keys.retainAll(nextPacks.keys)
            measured.keys.retainAll { key -> sources[key.location]?.sourcePackId() == key.packId }
            tracks = next
            sounds = found
            all = next.values.toList()
            packs = nextPacks.values.toList()
            lists = buildLists(manifests, next)
            loaded = appliedOnce || next.isNotEmpty()
            for ((track, resource, packId) in toMeasure) measure(track, resource, packId, gen)
            Pools.rebuild(sources)
            CuePlayer.onLibraryRefreshed()
            if (loaded) CuePlayer.restoreSession()
            MusicPage.reconcileLibrary()
            revision++
            CuePlayer.release(CuePlayer.Hold.RELOAD)
        } finally {
            refreshing = false
        }
    }

    private fun pack(source: PackResources): PackInfo {
        val id = source.packId()
        val pack = mc.resourcePackRepository.getPack(id)
        val raw = pack?.title?.string ?: source.location().title().string
        val description = pack?.description?.string.orEmpty()
        val serverName = if (id.startsWith("server/") || raw == "World Specific Resources") PackNames.serverTitle(description) else null
        val name = serverName ?: PackNames.prettify(raw.ifBlank { id })
        val author = description.takeIf { it.isNotEmpty() }?.let(PackNames::author)
        val icon = runCatching { source.getRootResource("pack.png")?.get()?.use { it.readBytes() } }.getOrNull()
        val cached = packCache[id]
        if (cached != null && cached.info.name == name && cached.info.author == author && bytesEqual(cached.icon, icon)) {
            return cached.info
        }
        val info = PackInfo(id, name, author, icon?.let { Art.image("pack/$id/${revision + 1}", it) } ?: Art.NONE)
        packCache[id] = CachedPack(info, icon)
        return info
    }
    //?} else {
    /*internal fun collectSounds(
        pool: SoundPool,
        seen: MutableSet<SoundPool> = HashSet(),
        onSound: (Sound, Int) -> Unit,
    ) {
        if (!seen.add(pool)) return
        val registry = (mc.soundManager as Accessor_SoundManager).registry
        for (container in (pool as Accessor_SoundPool).containers) {
            if (container is FileSoundContainer) {
                val entry = container.get()
                if (entry.location.path.isNotEmpty()) onSound(entry, container.weight)
                continue
            }
            val reference = container.javaClass.declaredFields.firstOrNull { it.type == Identifier::class.java }?.let { field ->
                field.isAccessible = true
                field.get(container) as? Identifier
            }
            reference?.let { registry.get(it) }?.let { collectSounds(it, seen, onSound) }
        }
    }

    internal fun isVanilla189(resource: Resource): Boolean = resource.sourceName == mc.resourcePacks.defaultPack.name

    fun refresh() {
        if (refreshing) return
        refreshing = true
        Analysis.clear()
        val unmeasured = HashSet<Resource>()
        try {
            val gen = measureGeneration.incrementAndGet()
            Art.clearTextures()
            val manager = mc.soundManager
            val registry = (manager as Accessor_SoundManager).registry
            val resources = mc.resourceManager
            val found = LinkedHashMap<Identifier, Sound>()
            for (event in registry.keySet()) {
                if (!isLibraryEvent(event)) continue
                val pool = registry.get(event) ?: continue
                collectSounds(pool) { entry, _ ->
                    val id = canonicalTrackId(entry.location)
                    found.putIfAbsent(id, entry)
                }
            }
            val sources = HashMap<Identifier, Resource>(found.size)
            val serverPack = mc.resourcePacks.serverResourcePack
            val selectedPacks = mc.resourcePacks.selectedPacks.associateBy { it.name }
            for (id in found.keys) {
                val path = file(id)
                val resource = runCatching { resources.getResource(path) }.getOrNull() ?: continue
                sources[id] = resource
                unmeasured.add(resource)
            }
            val next = LinkedHashMap<Identifier, Track>(sources.size)
            for ((path, entry) in Catalog.TRACKS) {
                val id = mcId(Catalog.resolveTrackPath(path))
                if (sources[id]?.let(::isVanilla189) != true) continue
                next[id] = Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.texture ?: entry.album.texture), null, entry.seconds)
            }
            for ((path, entry) in Catalog.TRACKS) {
                val id = mcId(path)
                if (id in next || sources[id]?.let(::isVanilla189) != true) continue
                next[id] = Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.texture ?: entry.album.texture), null, entry.seconds)
            }
            if (CueConfig.musicDiscs) {
                for ((path, entry) in Catalog.DISC_TRACKS) {
                    val id = mcId(path)
                    if (sources[id]?.let(::isVanilla189) != true) continue
                    next[id] = Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.texture ?: entry.album.texture), null, entry.seconds)
                }
            }
            addDownloaded(next, sources.keys)
            val nextPacks = LinkedHashMap<String, PackInfo>()
            val manifests = manifests(sources)
            val order = albumOrder(manifests)
            val rest = sources.keys.filter { it !in next }.sortedWith(
                compareBy<Identifier>({ !isVanilla189(sources.getValue(it)) }, { sources.getValue(it).sourceName }, { order[it.toString()] ?: Int.MAX_VALUE }, { it.toString() }),
            )
            val toMeasure = ArrayList<Triple<Track, Resource, String>>()
            for (id in rest) {
                val resource = sources.getValue(id)
                val vanilla = isVanilla189(resource)
                val packId = if (vanilla) VANILLA else resource.sourceName
                val song = if (vanilla) null else manifests[id.namespace]?.takeIf { it.first == packId }?.second?.tracks?.get(id.toString())
                val title = song?.title ?: Catalog.titleFromPath(id.path)
                val seconds = measured[PackTrack(packId, id)] ?: song?.seconds ?: Double.NaN
                val track = if (vanilla) {
                    Track(id, title, Catalog.UNKNOWN_ARTIST, Catalog.UNKNOWN_ALBUM.name, Art.block(Catalog.UNKNOWN_ALBUM.texture), null, seconds)
                } else {
                    val pack = nextPacks.getOrPut(packId) {
                        pack189(packId, selectedPacks[packId], serverPack?.takeIf { it.name == packId })
                    }
                    val artist = song?.artist ?: pack.author ?: Catalog.UNKNOWN_ARTIST
                    Track(id, title, artist, song?.album ?: pack.name, cover(song?.cover) ?: pack.art, pack.id, seconds, song?.primaryArtist ?: artist)
                }
                next[id] = track
                if (measured[PackTrack(packId, id)] == null) toMeasure.add(Triple(track, resource, packId))
            }
            packCache.keys.retainAll(nextPacks.keys)
            measured.keys.retainAll { key ->
                val source = sources[key.location] ?: return@retainAll false
                (if (isVanilla189(source)) VANILLA else source.sourceName) == key.packId
            }
            tracks = next
            sounds = found
            all = next.values.toList()
            packs = nextPacks.values.toList()
            lists = buildLists(manifests, next)
            loaded = appliedOnce || next.isNotEmpty()
            for ((track, resource, packId) in toMeasure) {
                measure(track, resource, packId, gen)
                unmeasured.remove(resource)
            }
            Pools.rebuild(sources)
            CuePlayer.onLibraryRefreshed()
            if (loaded) CuePlayer.restoreSession()
            MusicPage.reconcileLibrary()
            revision++
            CuePlayer.release(CuePlayer.Hold.RELOAD)
        } finally {
            unmeasured.forEach { runCatching { it.asStream().close() } }
            refreshing = false
        }
    }

    private fun pack189(id: String, entry: ResourcePacks.UnopenedPack?, server: ResourcePack?): PackInfo {
        val description = runCatching {
            server?.getMetadataSection<ResourcePackMetadata>(mc.resourcePacks.metadataSerializers, "pack")?.description?.string
                ?: entry?.description
        }.getOrNull().orEmpty()
        val name = (if (server != null) PackNames.serverTitle(description) else null) ?: PackNames.prettify(id)
        val author = PackNames.author(description)
        val icon = runCatching {
            (server ?: entry?.open())?.getResource(mcId("pack.png"))?.use { it.readBytes() }
        }.getOrNull()
        val cached = packCache[id]
        if (cached != null && cached.info.name == name && cached.info.author == author && bytesEqual(cached.icon, icon)) {
            return cached.info
        }
        val info = PackInfo(id, name, author, icon?.let { Art.image("pack/$id/${revision + 1}", it) } ?: Art.NONE)
        packCache[id] = CachedPack(info, icon)
        return info
    }*/
    //?}

    /** Songs fetched by [SongStore] for versions this game lacks, described like the game's own. */
    private fun addDownloaded(next: MutableMap<Identifier, Track>, game: Set<Identifier>) {
        val songs = SongStore.attach { path ->
            val canonical = Catalog.canonicalPath(path)
            mcId(canonical) in next || mcId(Catalog.resolveTrackPath(canonical)) in next || mcId(canonical) in game
        }
        for (song in songs) {
            val canonical = Catalog.canonicalPath(song.path)
            val id = mcId(canonical)
            val entry = Catalog.TRACKS[canonical] ?: Catalog.DISC_TRACKS[canonical]
            next[id] = if (entry != null) {
                Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.texture ?: entry.album.texture), null, entry.seconds)
            } else {
                Track(id, Catalog.titleFromPath(canonical), Catalog.UNKNOWN_ARTIST, Catalog.UNKNOWN_ALBUM.name, Art.block(Catalog.UNKNOWN_ALBUM.texture), null, Double.NaN)
            }
        }
    }

    private fun manifests(sources: Map<Identifier, Resource>): Map<String, Pair<String, PackManifest>> =
        sources.keys.map { it.namespace }.distinct().mapNotNull { namespace ->
            //? if > 1.8.9 {
            val resource = mc.resourceManager.getResource(namespacedId(namespace, "cmm.json")).orElse(null) ?: return@mapNotNull null
            val packId = resource.sourcePackId()
            if (packId == VANILLA) return@mapNotNull null
            runCatching { resource.openAsReader().use(PackManifest::parse) }
            //?} else {
            /*val resource = runCatching { mc.resourceManager.getResource(namespacedId(namespace, "cmm.json")) }.getOrNull() ?: return@mapNotNull null
            if (isVanilla189(resource)) {
                runCatching { resource.asStream().close() }
                return@mapNotNull null
            }
            val packId = resource.sourceName
            runCatching { resource.asStream().reader().use(PackManifest::parse) }*/
            //?}
                .onFailure { LOGGER.warn("Couldn't read {}:cmm.json", namespace, it) }
                .getOrNull()?.let { namespace to (packId to it) }
        }.toMap()

    private fun albumOrder(manifests: Map<String, Pair<String, PackManifest>>): Map<String, Int> {
        val order = HashMap<String, Int>()
        for ((_, manifest) in manifests.values) {
            for (album in manifest.albums) album.tracks.forEach { order.putIfAbsent(it, order.size) }
        }
        return order
    }

    private fun buildLists(manifests: Map<String, Pair<String, PackManifest>>, next: Map<Identifier, Track>): List<PackList> =
        manifests.values.flatMap { (packId, manifest) ->
            fun build(groups: List<PackManifest.Group>, album: Boolean) = groups.mapNotNull { group ->
                if (group.tracks.none { id -> parseId(id)?.let(next::get)?.packId == packId }) return@mapNotNull null
                PackList(packId, "$packId/${group.key}", group.name, group.author, cover(group.cover) ?: Art.NONE, group.tracks, album)
            }
            build(manifest.playlists, false) + build(manifest.albums, true)
        }

    private fun cover(id: String?): Art? = id?.let(::parseId)?.let { Art.texture(it, pixelated = false) }

    private fun bytesEqual(a: ByteArray?, b: ByteArray?): Boolean = when {
        a === b -> true
        a == null || b == null -> false
        else -> a.contentEquals(b)
    }

    private fun measure(track: Track, resource: Resource, packId: String, gen: Int) {
        measureExecutor.execute {
            try {
                //? if > 1.8.9 {
                if (gen != measureGeneration.get()) return@execute
                val seconds = resource.open().use { OggDuration.seconds(it) }
                //?} else {
                /*val seconds = resource.asStream().use {
                    if (gen != measureGeneration.get()) return@execute
                    OggDuration.seconds(it)
                }*/
                //?}
                if (!seconds.isNaN() && gen == measureGeneration.get()) {
                    measured[PackTrack(packId, track.location)] = seconds
                    mc.execute {
                        if (gen == measureGeneration.get()) track.seconds = seconds
                    }
                }
            } catch (e: Exception) {
                if (gen == measureGeneration.get()) LOGGER.warn("Couldn't measure {}", file(track.location), e)
            }
        }
    }
}
