package mix.cuemymusic.client.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.fabricmc.loader.api.FabricLoader
import org.polyfrost.oneconfig.api.notifications.v1.Notifications
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

object Store {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private const val VERSION = 1
    val GSON = GsonBuilder().setPrettyPrinting().create()!!
    val DIR: Path = FabricLoader.getInstance().configDir.resolve("cuemymusic")

    fun file(name: String): Path = DIR.resolve(name)

    fun read(file: Path): JsonObject? {
        if (!Files.exists(file)) return null
        return try {
            Files.newBufferedReader(file).use { JsonParser.parseReader(it).asJsonObject }
        } catch (e: Exception) {
            val broken = file.resolveSibling(file.fileName.toString() + ".broken-" + System.currentTimeMillis())
            LOGGER.warn("Couldn't read {}, moved it to {}", file, broken, e)
            runCatching { Files.move(file, broken, StandardCopyOption.REPLACE_EXISTING) }
            runCatching { Notifications.send("Cue My Music", "Couldn't read ${file.fileName}, so it was reset. The old file was kept as ${broken.fileName}.") }
            null
        }
    }

    fun write(file: Path, root: JsonObject) {
        try {
            root.addProperty("version", VERSION)
            Files.createDirectories(file.parent)
            val temp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(temp, GSON.toJson(root))
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            LOGGER.warn("Couldn't save {}", file, e)
        }
    }
}
