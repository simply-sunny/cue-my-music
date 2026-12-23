package mix.cuemymusic.client.library

import androidx.compose.runtime.*
import com.google.gson.*
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.player.CuePlayer
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.io.File
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}

object SongStore {
    enum class Phase { IDLE, CHECKING, READY, DOWNLOADING, DONE, FAILED }

    class Song(val path: String, val asset: SongDownloader.Asset, val events: List<String>)

    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private val DIR: File = Store.DIR.resolve("songs").toFile()
    private val INDEX = Store.file("songs/index.json")
    private val downloader = SongDownloader(DIR)

    private var songs: Map<String, Song> = emptyMap()
    private var served: Map<Identifier, File> = emptyMap()
    private var wanted: List<Song> = emptyList()

    @Volatile
    private var cancelled = false

    @Volatile
    private var opId = 0

    var phase by mutableStateOf(Phase.IDLE)
        private set
    var done by mutableLongStateOf(0)
        private set
    var total by mutableLongStateOf(0)
        private set

    var popup by mutableStateOf(false)

    val working: Boolean get() = phase == Phase.CHECKING || phase == Phase.DOWNLOADING

    val count: Int get() = wanted.size

    fun load() {
        Store.read(INDEX) { root ->
            val out = LinkedHashMap<String, Song>()
            for ((path, value) in root.getAsJsonObject("songs")?.entrySet().orEmpty()) {
                val o = value.asJsonObject
                out[path] = Song(path, SongDownloader.Asset(path, o["hash"].asString, o["size"].asLong), o.getAsJsonArray("events").map { it.asString })
            }
            songs = out
        }
    }

    fun file(location: Identifier): File? = served[location]

    fun has(location: Identifier): Boolean = location in served

    internal fun attach(have: (String) -> Boolean): List<Song> {
        val out = ArrayList<Song>()
        val map = HashMap<Identifier, File>()
        for (song in songs.values) {
            val file = downloader.file(song.asset)
            if (!downloader.has(song.asset) || have(song.path)) continue
            if (song.path.startsWith("records/") && !CueConfig.musicDiscs) continue
            map[mcId(Catalog.canonicalPath(song.path))] = file
            out.add(song)
        }
        served = map
        return out
    }

    internal fun members(pools: Set<Identifier>, discs: Identifier): Map<Identifier, List<Pools.Member>> {
        val out = LinkedHashMap<Identifier, MutableList<Pools.Member>>()
        for (song in songs.values) {
            val location = mcId(Catalog.canonicalPath(song.path))
            if (location !in served) continue
            val events = song.events.ifEmpty { listOf(if (song.path.startsWith("records/")) "music_disc." else "music.game") }
            for (event in events) {
                val target = when {
                    event.startsWith("music_disc.") || event.startsWith("records.") -> discs
                    mcId(event) in pools -> mcId(event)
                    else -> mcId("music.game")
                }
                if (target !in pools && target != discs) continue
                val list = out.getOrPut(target) { ArrayList() }
                if (list.none { it.location == location }) list.add(Pools.Member(location, 1, Pools.Source.VANILLA, null))
            }
        }
        return out
    }

    private fun missing(preset: String): List<String> = Presets.wanted(preset).filter { path ->
        (CueConfig.musicDiscs || !path.startsWith("records/")) && !owned(path)
    }

    private fun owned(path: String): Boolean {
        val canonical = Catalog.canonicalPath(path)
        if (mcId(canonical) in served) return true
        return MusicLibrary.get(mcId(canonical)) != null || MusicLibrary.get(mcId(Catalog.resolveTrackPath(canonical))) != null
    }

    fun offer(preset: String) {
        if (phase == Phase.DOWNLOADING) return
        val lacking = missing(preset)
        if (lacking.isEmpty()) {
            opId++
            phase = Phase.IDLE
            return
        }
        phase = Phase.CHECKING
        done = 0
        total = 0
        cancelled = false
        val op = ++opId
        Thread({
            try {
                val index = downloader.fetch()
                if (op != opId) return@Thread
                val next = LinkedHashMap<String, Song>()
                for ((path, asset) in index.songs) next[path] = Song(path, asset, index.events[path].orEmpty())
                songs = next
                save()
                wanted = lacking.mapNotNull(next::get).filter { !downloader.has(it.asset) }
                total = wanted.sumOf { it.asset.size }
                if (wanted.isEmpty()) {
                    phase = Phase.IDLE
                    return@Thread
                }
                phase = Phase.READY
                popup = true
            } catch (e: Exception) {
                LOGGER.info("Couldn't look up missing songs: {}", e.toString())
                if (op == opId) phase = Phase.IDLE
            }
        }, "cuemymusic-song-index").apply { isDaemon = true }.start()
    }

    fun start() {
        if (phase != Phase.READY && phase != Phase.FAILED) return
        phase = Phase.DOWNLOADING
        done = 0
        cancelled = false
        val op = ++opId
        Thread({
            val failed = downloader.download(wanted.map { it.asset }, { d, t ->
                done = d
                total = t
            }, { cancelled })
            if (op != opId) return@Thread
            val before = wanted.size
            wanted = wanted.filter { !downloader.has(it.asset) }
            total = wanted.sumOf { it.asset.size }
            phase = when {
                failed.isEmpty() -> Phase.DONE
                cancelled -> Phase.READY
                else -> Phase.FAILED
            }
            if (phase == Phase.FAILED) LOGGER.warn("{} songs didn't download", failed.size)
            if (wanted.size == before) return@Thread
            mc.execute {
                MusicLibrary.refresh()
                CuePlayer.refreshGame()
            }
        }, "cuemymusic-song-download").apply { isDaemon = true }.start()
    }

    fun dismiss() {
        popup = false
        if (phase == Phase.DONE || phase == Phase.FAILED) phase = Phase.IDLE
    }

    fun cancel() {
        cancelled = true
        popup = false
    }

    private fun save() {
        val root = JsonObject()
        root.add("songs", JsonObject().apply {
            for (song in songs.values) {
                add(song.path, JsonObject().apply {
                    addProperty("hash", song.asset.hash)
                    addProperty("size", song.asset.size)
                    add("events", JsonArray().apply { song.events.forEach(::add) })
                })
            }
        })
        Store.write(INDEX, root)
    }
}
