package mix.cuemymusic.client.config

import androidx.compose.runtime.*
import com.google.gson.*
import mix.cuemymusic.client.library.*
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.util.UUID

object Playlists {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private val FILE = Store.file("playlists.json")
    private val COVERS = Store.file("covers")
    const val MAX_COVER_BYTES = 4 * 1024 * 1024

    class Playlist(val id: String, name: String, description: String, tracks: List<String>) {
        var name by mutableStateOf(name)
            internal set
        var description by mutableStateOf(description)
            internal set
        var cover by mutableStateOf(Art.NONE)
            internal set
        val tracks = mutableStateListOf<String>().apply { addAll(tracks) }
    }

    val all = mutableStateListOf<Playlist>()

    fun get(id: String?): Playlist? = id?.let { wanted -> all.firstOrNull { it.id == wanted } }

    fun tracks(playlist: Playlist?): List<Track> = playlist?.let { MusicLibrary.tracks(it.tracks) }.orEmpty()

    fun missing(playlist: Playlist): Int = playlist.tracks.count { id -> parseId(id)?.let(MusicLibrary::get) == null }

    fun create(name: String): Playlist = Playlist(UUID.randomUUID().toString(), name, "", emptyList()).also {
        all.add(it)
        save()
    }

    fun update(playlist: Playlist, name: String, description: String, cover: ByteArray?, removeCover: Boolean) {
        playlist.name = name
        playlist.description = description
        val file = COVERS.resolve(playlist.id + ".png")
        try {
            when {
                cover != null -> {
                    Files.createDirectories(COVERS)
                    Files.write(file, cover)
                    playlist.cover = Art.image("cover/${playlist.id}/${System.nanoTime()}", cover)
                }
                removeCover -> {
                    Files.deleteIfExists(file)
                    playlist.cover = Art.NONE
                }
            }
        } catch (e: Exception) {
            LOGGER.warn("Couldn't save the cover of {}", playlist.name, e)
        }
        save()
    }

    fun delete(playlist: Playlist): () -> Unit {
        val at = all.indexOf(playlist)
        val file = COVERS.resolve(playlist.id + ".png")
        val cover = runCatching { Files.readAllBytes(file) }.getOrNull()
        all.remove(playlist)
        runCatching { Files.deleteIfExists(file) }
        save()
        return {
            if (playlist !in all) {
                all.add(at.coerceIn(0, all.size), playlist)
                if (cover != null) runCatching {
                    Files.createDirectories(COVERS)
                    Files.write(file, cover)
                }
                save()
            }
        }
    }

    fun addAll(playlist: Playlist, tracks: List<Track>): () -> Unit = edit(playlist) { it.addAll(tracks.map(Track::id)) }

    fun remove(playlist: Playlist, index: Int) = removeAll(playlist, setOf(index))

    fun removeAll(playlist: Playlist, indices: Set<Int>): () -> Unit = edit(playlist) { ids ->
        for (i in indices.filter { it in ids.indices }.sortedDescending()) ids.removeAt(i)
    }

    private fun edit(playlist: Playlist, change: (MutableList<String>) -> Unit): () -> Unit {
        val before = playlist.tracks.toList()
        change(playlist.tracks)
        save()
        return {
            playlist.tracks.clear()
            playlist.tracks.addAll(before)
            save()
        }
    }

    fun move(playlist: Playlist, from: Int, to: Int) {
        if (from !in playlist.tracks.indices || to !in playlist.tracks.indices) return
        playlist.tracks.add(to, playlist.tracks.removeAt(from))
        save()
    }

    fun load() {
        Store.read(FILE) { root ->
            all.clear()
            root.getAsJsonArray("playlists")?.forEach { entry ->
                val o = entry.asJsonObject
                val playlist = Playlist(o["id"].asString, o["name"].asString, o["description"]?.asString.orEmpty(), o.getAsJsonArray("tracks").map { it.asString })
                val cover = COVERS.resolve(playlist.id + ".png")
                if (Files.exists(cover)) runCatching { playlist.cover = Art.image("cover/${playlist.id}", Files.readAllBytes(cover)) }
                all.add(playlist)
            }
        }
    }

    private fun save() {
        val list = JsonArray()
        for (p in all) list.add(JsonObject().apply {
            addProperty("id", p.id)
            addProperty("name", p.name)
            addProperty("description", p.description)
            add("tracks", JsonArray().apply { p.tracks.forEach(::add) })
        })
        Store.write(FILE, JsonObject().apply { add("playlists", list) })
    }
}
