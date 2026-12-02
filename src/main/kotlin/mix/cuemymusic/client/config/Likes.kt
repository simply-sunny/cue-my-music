package mix.cuemymusic.client.config

import androidx.compose.runtime.mutableStateListOf
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import mix.cuemymusic.client.library.Track
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory
import java.nio.file.Files

object Likes {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private val FILE = FabricLoader.getInstance().configDir.resolve("cuemymusic").resolve("liked.json")
    private val GSON = Gson()

    val ids = mutableStateListOf<String>()

    fun load() {
        if (!Files.exists(FILE)) return
        try {
            val saved: List<String>? = GSON.fromJson(Files.readString(FILE), object : TypeToken<List<String>>() {}.type)
            ids.clear()
            if (saved != null) ids.addAll(saved)
        } catch (e: Exception) {
            LOGGER.warn("Couldn't read liked songs", e)
        }
    }

    fun isLiked(track: Track): Boolean = track.id in ids

    fun toggle(track: Track) {
        if (!ids.remove(track.id)) {
            ids.add(0, track.id)
            if (Dislikes.has(track)) Dislikes.toggle(track)
        }
        save()
    }

    private fun save() {
        try {
            Files.createDirectories(FILE.parent)
            Files.writeString(FILE, GSON.toJson(ids.toList()))
        } catch (e: Exception) {
            LOGGER.warn("Couldn't save liked songs", e)
        }
    }
}
