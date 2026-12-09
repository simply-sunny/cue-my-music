package mix.cuemymusic.client.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.fabricmc.loader.api.FabricLoader
import org.polyfrost.oneconfig.api.notifications.v1.Notifications
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.math.abs

object Store {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private const val VERSION = 1
    private const val LIMIT = 1.0e9
    val GSON = GsonBuilder().setPrettyPrinting().create()!!
    val DIR: Path = FabricLoader.getInstance().configDir.resolve("cuemymusic")

    fun file(name: String): Path = DIR.resolve(name)

    fun read(file: Path): JsonObject? {
        if (!Files.exists(file)) return null
        return try {
            val root = Files.newBufferedReader(file).use { JsonParser.parseReader(it).asJsonObject }
            if (!sane(root)) throw IllegalStateException("numbers out of range")
            root
        } catch (e: Exception) {
            val broken = file.resolveSibling(file.fileName.toString() + ".broken-" + System.currentTimeMillis())
            LOGGER.warn("Couldn't read {}, moved it to {}", file, broken, e)
            runCatching { Files.move(file, broken, StandardCopyOption.REPLACE_EXISTING) }
            runCatching { Notifications.send("Cue My Music", "Couldn't read ${file.fileName}, so it was reset. The old file was kept as ${broken.fileName}.") }
            null
        }
    }

    /** No number in a save file is NaN, infinite or beyond what any setting could hold, and its version is a whole number. */
    internal fun sane(root: JsonObject): Boolean {
        val version = root.get("version")
        if (version != null && !(version.isJsonPrimitive && version.asJsonPrimitive.isNumber && version.asDouble % 1.0 == 0.0)) return false
        return sane(root as JsonElement)
    }

    private fun sane(e: JsonElement): Boolean = when {
        e.isJsonObject -> e.asJsonObject.entrySet().all { sane(it.value) }
        e.isJsonArray -> e.asJsonArray.all(::sane)
        e.isJsonPrimitive && e.asJsonPrimitive.isNumber -> e.asDouble.let { it.isFinite() && abs(it) <= LIMIT }
        else -> true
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
