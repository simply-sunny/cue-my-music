package mix.cuemymusic.client.config

import androidx.compose.runtime.mutableStateListOf
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import mix.cuemymusic.client.library.Track

object Dislikes {
    private val FILE = Store.file("disliked.json")

    val ids = mutableStateListOf<String>()

    fun load() {
        val root = Store.read(FILE) ?: return
        ids.clear()
        root.getAsJsonArray("ids")?.forEach { ids.add(it.asString) }
    }

    fun has(track: Track): Boolean = track.id in ids

    fun toggle(track: Track): Boolean {
        val now = if (ids.remove(track.id)) false else {
            ids.add(0, track.id)
            if (Likes.isLiked(track)) Likes.toggle(track)
            true
        }
        Store.write(FILE, JsonObject().apply { add("ids", JsonArray().apply { ids.forEach { add(it) } }) })
        return now
    }
}
