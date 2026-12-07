package mix.cuemymusic.client.library

import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.Reader

class PackManifest(val tracks: Map<String, Song>, val playlists: List<Group>, val albums: List<Group>) {
    class Song(val title: String?, val artist: String?, val primaryArtist: String?, val album: String?, val cover: String?, val seconds: Double)

    class Group(val key: String, val name: String, val author: String?, val cover: String?, val tracks: List<String>)

    companion object {
        fun parse(reader: Reader): PackManifest {
            val root = Gson().fromJson(reader, JsonObject::class.java)
            val tracks = root.getAsJsonObject("tracks")?.entrySet().orEmpty().associate { (id, value) ->
                val song = value.asJsonObject
                id to Song(song.text("title"), song.text("artist"), song.text("primary_artist"), song.text("album"), song.text("cover"), song.get("duration")?.asDouble ?: Double.NaN)
            }
            fun groups(field: String, author: String, key: (JsonObject) -> String) = root.getAsJsonArray(field)?.map { value ->
                val group = value.asJsonObject
                Group(key(group), group.text("name")!!, group.text(author), group.text("cover"), group.getAsJsonArray("tracks").map { it.asString })
            }.orEmpty()
            return PackManifest(
                tracks,
                groups("collections", "author") { it.text("key")!! },
                groups("albums", "artist") { "album:${it.text("artist").orEmpty()}/${it.text("name")}" },
            )
        }

        private fun JsonObject.text(field: String): String? = get(field)?.asString?.takeIf { it.isNotBlank() }
    }
}
