package mix.cuemymusic.client.config

import androidx.compose.runtime.mutableStateListOf
import com.google.gson.JsonArray
import mix.cuemymusic.client.library.Track

object Likes {
    private val FILE = Store.file("liked.json")

    val ids = mutableStateListOf<String>()

    fun load() = Store.readJson(FILE) { saved ->
        ids.clear()
        saved.asJsonArray.forEach { ids.add(it.asString) }
    }

    fun isLiked(track: Track): Boolean = track.id in ids

    fun toggle(track: Track) {
        if (!ids.remove(track.id)) {
            ids.add(0, track.id)
            if (Dislikes.has(track)) Dislikes.toggle(track)
        }
        save()
    }

    private fun save() = Store.writeJson(FILE, JsonArray().apply { ids.forEach { add(it) } })
}
