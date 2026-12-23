package mix.cuemymusic.client.library

import androidx.compose.runtime.*
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.TrackSound
import mix.cuemymusic.mixins.client.*
import net.minecraft.client.resources.sounds.Sound
import net.minecraft.client.sounds.WeighedSoundEvents
//? if > 1.8.9 {
import net.minecraft.server.packs.PackResources
//?} else {
/*import net.minecraft.client.resource.metadata.ResourcePackMetadata
import net.minecraft.client.sound.system.FileSoundContainer*/
//?}
import net.minecraft.server.packs.resources.Resource
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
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
        TrackSound.fadingStops { CuePlayer.hold(CuePlayer.Hold.RELOAD) }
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
        namespacedId(location.namespace, "sounds/${location.path}.ogg")

    internal fun soundResource(location: Identifier): Resource? =
        //? if > 1.8.9 {
        (mc.soundManager as Accessor_SoundManager).soundCache[file(location)] ?: resource(file(location))
        //?} else {
        /*resource(file(location))*/
        //?}

    internal fun packId(resource: Resource): String =
        //? if > 1.8.9 {
        resource.sourcePackId()
        //?} else {
        /*resource.sourceName.let { if (it == mc.resourcePacks.defaultPack.name) VANILLA else it }*/
        //?}

    internal fun soundEvents(): Collection<Identifier> =
        //? if > 1.8.9 {
        mc.soundManager.availableSounds
        //?} else {
        /*(mc.soundManager as Accessor_SoundManager).registry.keySet()*/
        //?}

    internal fun isDiscEvent(event: Identifier): Boolean =
        //? if > 1.8.9 {
        event.path.startsWith("music_disc.")
        //?} else {
        /*event.path.startsWith("records.")*/
        //?}

    private fun isLibraryEvent(event: Identifier): Boolean =
        event.path.startsWith("music.") || (CueConfig.musicDiscs && isDiscEvent(event))

    internal fun collectSounds(
        events: WeighedSoundEvents,
        seen: MutableSet<WeighedSoundEvents> = HashSet(),
        onSound: (location: Identifier, sound: Sound, weight: Int) -> Unit,
    ) {
        if (!seen.add(events)) return
        val manager = mc.soundManager
        for (entry in (events as Accessor_WeighedSoundEvents).list) {
            //? if > 1.8.9 {
            if (entry is Sound) {
                if (entry.type == Sound.Type.FILE) onSound(entry.location, entry, entry.weight)
                else manager.getSoundEvent(entry.location)?.let { collectSounds(it, seen, onSound) }
                continue
            }
            //?} else {
            /*if (entry is FileSoundContainer) {
                val sound = entry.get()
                val path = sound.location.path.removePrefix("sounds/").removeSuffix(".ogg")
                if (path.isNotEmpty()) onSound(namespacedId(sound.location.namespace, path), sound, entry.weight)
                continue
            }*/
            //?}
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
        try {
            val gen = measureGeneration.incrementAndGet()
            Art.clearTextures()
            val manager = mc.soundManager
            val found = LinkedHashMap<Identifier, Sound>()
            for (event in soundEvents()) {
                if (!isLibraryEvent(event)) continue
                val weighed = manager.getSoundEvent(event) ?: continue
                collectSounds(weighed) { location, sound, _ -> found.putIfAbsent(location, sound) }
            }
            val sources = HashMap<Identifier, Resource>(found.size)
            for (id in found.keys) sources[id] = soundResource(id) ?: continue
            //? if > 1.8.9 {
            finishRefresh(sources, found, ::packId, { _, resource -> pack(resource.source()) }, gen)
            //?} else {
            /*// a resource is an open file here, so the ones nothing reads have to be closed
            val unread = sources.values.toHashSet()
            try {
                finishRefresh(sources, found, ::packId, { id, _ -> pack(id) }, gen, unread)
            } finally {
                unread.forEach { runCatching { it.open().close() } }
            }*/
            //?}
        } finally {
            refreshing = false
        }
    }

    //? if > 1.8.9 {
    private fun pack(source: PackResources): PackInfo {
        val id = source.packId()
        val pack = mc.resourcePackRepository.getPack(id)
        val raw = pack?.title?.string ?: source.location().title().string
        val description = pack?.description?.string.orEmpty()
        val serverName = if (id.startsWith("server/") || raw == "World Specific Resources") PackNames.serverTitle(description) else null
        val name = serverName ?: PackNames.prettify(raw.ifBlank { id })
        val author = description.takeIf { it.isNotEmpty() }?.let(PackNames::author)
        val icon = runCatching { source.getRootResource("pack.png")?.get()?.use { it.readBytes() } }.getOrNull()
        return cachedPack(id, name, author, icon)
    }
    //?} else {
    /*private fun pack(id: String): PackInfo {
        val packs = mc.resourcePacks
        val server = packs.serverResourcePack?.takeIf { it.name == id }
        val entry = packs.selectedPacks.firstOrNull { it.name == id }
        val description = runCatching {
            server?.getMetadataSection<ResourcePackMetadata>(packs.metadataSerializers, "pack")?.description?.string ?: entry?.description
        }.getOrNull().orEmpty()
        val name = (if (server != null) PackNames.serverTitle(description) else null) ?: PackNames.prettify(id)
        val icon = runCatching { (server ?: entry?.open())?.getResource(mcId("pack.png"))?.use { it.readBytes() } }.getOrNull()
        return cachedPack(id, name, PackNames.author(description), icon)
    }*/
    //?}

    private fun cachedPack(id: String, name: String, author: String?, icon: ByteArray?): PackInfo {
        val cached = packCache[id]
        if (cached != null && cached.info.name == name && cached.info.author == author && bytesEqual(cached.icon, icon)) return cached.info
        return PackInfo(id, name, author, icon?.let { Art.image("pack/$id/${revision + 1}", it) } ?: Art.NONE).also {
            packCache[id] = CachedPack(it, icon)
        }
    }

    private fun addVanilla(next: MutableMap<Identifier, Track>, path: String, entry: Catalog.Entry, sources: Map<Identifier, Resource>, packIdOf: (Resource) -> String) {
        val id = mcId(path)
        if (id !in next && sources[id]?.let(packIdOf) == VANILLA) {
            next[id] = Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.texture ?: entry.album.texture), null, entry.seconds)
        }
    }

    private fun finishRefresh(
        sources: Map<Identifier, Resource>,
        found: Map<Identifier, Sound>,
        packIdOf: (Resource) -> String,
        packInfoOf: (String, Resource) -> PackInfo,
        gen: Int,
        unmeasured: MutableSet<Resource>? = null,
    ) {
        val next = LinkedHashMap<Identifier, Track>(sources.size)
        //? if = 1.8.9 {
        /*for ((path, entry) in Catalog.TRACKS) addVanilla(next, Catalog.resolveTrackPath(path), entry, sources, packIdOf)*/
        //?}
        for ((path, entry) in Catalog.TRACKS) addVanilla(next, path, entry, sources, packIdOf)
        if (CueConfig.musicDiscs) {
            for ((path, entry) in Catalog.DISC_TRACKS) addVanilla(next, path, entry, sources, packIdOf)
        }
        addDownloaded(next, sources.keys)
        val nextPacks = LinkedHashMap<String, PackInfo>()
        val manifests = manifests(sources)
        val order = albumOrder(manifests)
        val rest = sources.keys.filter { it !in next }.sortedWith(
            compareBy<Identifier>({ packIdOf(sources.getValue(it)) != VANILLA }, { packIdOf(sources.getValue(it)) }, { order[it.toString()] ?: Int.MAX_VALUE }, { it.toString() }),
        )
        val toMeasure = ArrayList<Triple<Track, Resource, String>>()
        for (id in rest) {
            val resource = sources.getValue(id)
            val packId = packIdOf(resource)
            val vanilla = packId == VANILLA
            val song = if (vanilla) null else manifests[id.namespace]?.takeIf { it.first == packId }?.second?.tracks?.get(id.toString())
            val title = song?.title ?: Catalog.titleFromPath(id.path)
            val seconds = measured[PackTrack(packId, id)] ?: song?.seconds ?: Double.NaN
            val track = if (vanilla) {
                Track(id, title, Catalog.UNKNOWN_ARTIST, Catalog.UNKNOWN_ALBUM.name, Art.block(Catalog.UNKNOWN_ALBUM.texture), null, seconds)
            } else {
                val pack = nextPacks.getOrPut(packId) { packInfoOf(packId, resource) }
                val artist = song?.artist ?: pack.author ?: Catalog.UNKNOWN_ARTIST
                Track(id, title, artist, song?.album ?: pack.name, cover(song?.cover) ?: pack.art, pack.id, seconds, song?.primaryArtist ?: artist)
            }
            next[id] = track
            if (measured[PackTrack(packId, id)] == null) toMeasure.add(Triple(track, resource, packId))
        }
        packCache.keys.retainAll(nextPacks.keys)
        measured.keys.retainAll { key -> sources[key.location]?.let(packIdOf) == key.packId }
        tracks = next
        sounds = found
        all = next.values.toList()
        packs = nextPacks.values.toList()
        lists = buildLists(manifests, next)
        loaded = appliedOnce || next.isNotEmpty()
        for ((track, resource, packId) in toMeasure) {
            measure(track, resource, packId, gen)
            unmeasured?.remove(resource)
        }
        Pools.rebuild(sources)
        CuePlayer.onLibraryRefreshed()
        if (loaded) CuePlayer.restoreSession()
        MusicPage.reconcileLibrary()
        revision++
        CuePlayer.release(CuePlayer.Hold.RELOAD)
    }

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
            val resource = resource(namespacedId(namespace, "cmm.json")) ?: return@mapNotNull null
            val packId = packId(resource)
            if (packId == VANILLA) return@mapNotNull null
            runCatching { resource.open().reader().use(PackManifest::parse) }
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
                //? if > 1.8.9
                if (gen != measureGeneration.get()) return@execute
                val seconds = resource.open().use { if (gen == measureGeneration.get()) OggDuration.seconds(it) else Double.NaN }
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
