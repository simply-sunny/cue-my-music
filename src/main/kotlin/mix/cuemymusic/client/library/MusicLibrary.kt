package mix.cuemymusic.client.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.mixins.client.Accessor_WeighedSoundEvents
import net.minecraft.client.resources.sounds.Sound
import net.minecraft.locale.Language
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.PackResources
import org.polyfrost.oneconfig.api.event.v1.eventHandler
import org.polyfrost.oneconfig.api.event.v1.events.ResourceFinishedLoading
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

object MusicLibrary {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private const val VANILLA = "vanilla"

    private var tracks: Map<Identifier, Track> = emptyMap()
    private var sounds: Map<Identifier, Sound> = emptyMap()
    private val measured = ConcurrentHashMap<Identifier, Double>()
    private val packCache = HashMap<String, PackInfo>()

    var revision by mutableIntStateOf(0)
        private set

    var all: List<Track> = emptyList()
        get() {
            if (tracks.isEmpty()) refresh()
            return field
        }
        private set

    var packs: List<PackInfo> = emptyList()
        private set

    fun initialize() {
        eventHandler { _: ResourceFinishedLoading -> mc.execute { refresh() } }
    }

    fun get(location: Identifier): Track? {
        if (tracks.isEmpty()) refresh()
        return tracks[location]
    }

    fun sound(location: Identifier): Sound? = sounds[location]

    fun tracks(ids: List<String>): List<Track> = ids.mapNotNull { id -> Identifier.tryParse(id)?.let(::get) }

    fun byAlbum(album: String): List<Track> = all.filter { it.packId == null && it.album == album }

    fun byPack(packId: String): List<Track> = all.filter { it.packId == packId }

    fun file(location: Identifier): Identifier = location.withPath { "sounds/$it.ogg" }

    fun refresh() {
        Analysis.clear()
        val manager = mc.soundManager
        val resources = mc.resourceManager
        val found = LinkedHashMap<Identifier, Sound>()
        for (event in manager.availableSounds) {
            if (!event.path.startsWith("music.")) continue
            val weighed = manager.getSoundEvent(event) ?: continue
            for (entry in (weighed as Accessor_WeighedSoundEvents).list) {
                if (entry !is Sound || entry.type != Sound.Type.FILE) continue
                found.putIfAbsent(entry.location, entry)
            }
        }
        val sources = found.keys.mapNotNull { id -> resources.getResource(file(id)).orElse(null)?.let { id to it } }.toMap(HashMap())
        val next = LinkedHashMap<Identifier, Track>()
        for ((path, entry) in Catalog.TRACKS) {
            val id = Identifier.withDefaultNamespace(path)
            if (sources[id]?.sourcePackId() != VANILLA) continue
            next[id] = Track(id, entry.title, entry.artist, entry.album.name, Art.block(entry.album.texture), null, entry.seconds)
            sources.remove(id)
        }
        val nextPacks = LinkedHashMap<String, PackInfo>()
        val rest = sources.keys.sortedWith(compareBy<Identifier>({ sources.getValue(it).sourcePackId() != VANILLA }, { sources.getValue(it).sourcePackId() }, { it.toString() }))
        for (id in rest) {
            val resource = sources.getValue(id)
            val title = Catalog.titleFromPath(id.path)
            val seconds = measured[id] ?: Double.NaN
            next[id] = if (resource.sourcePackId() == VANILLA) {
                Track(id, title, Catalog.UNKNOWN_ARTIST, Catalog.UNKNOWN_ALBUM.name, Art.block(Catalog.UNKNOWN_ALBUM.texture), null, seconds)
            } else {
                val pack = pack(resource.source())
                nextPacks.putIfAbsent(pack.id, pack)
                Track(id, title, pack.author ?: Catalog.UNKNOWN_ARTIST, pack.name, pack.art, pack.id, seconds)
            }
        }
        tracks = next
        sounds = found
        all = next.values.toList()
        packs = nextPacks.values.toList()
        for (track in all) if (track.seconds.isNaN()) measure(track)
        Pools.rebuild()
        CuePlayer.restoreSession()
        CuePlayer.release(CuePlayer.Hold.RELOAD)
        revision++
    }

    private fun pack(source: PackResources): PackInfo = packCache.getOrPut(source.packId()) {
        val pack = mc.resourcePackRepository.getPack(source.packId())
        val raw = pack?.title?.string ?: source.location().title().string
        val name = PackNames.prettify(raw.ifBlank { source.packId() })
        val author = pack?.description?.string?.let(PackNames::author)
        val icon = runCatching { source.getRootResource("pack.png")?.get()?.use { it.readAllBytes() } }.getOrNull()
        PackInfo(source.packId(), name, author, icon?.let { Art.image("pack/${source.packId()}", it) } ?: Art.NONE)
    }

    private fun measure(track: Track) {
        val file = file(track.location)
        CompletableFuture.runAsync {
            val resource = mc.resourceManager.getResource(file).orElse(null) ?: return@runAsync
            try {
                val seconds = resource.open().use { OggDuration.seconds(it.readAllBytes()) }
                if (!seconds.isNaN()) {
                    measured[track.location] = seconds
                    track.seconds = seconds
                }
            } catch (e: Exception) {
                LOGGER.warn("Couldn't measure {}", file, e)
            }
        }
    }
}
