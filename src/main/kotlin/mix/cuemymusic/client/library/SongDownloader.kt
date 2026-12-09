package mix.cuemymusic.client.library

import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Fetches game music from Mojang's public asset servers into one folder, the way a launcher does: the newest version's
 * asset index says which file is which, and every file is checked against its SHA-1 before it is kept.
 */
class SongDownloader(
    private val dir: File,
    private val manifestUrl: String = MANIFEST,
    private val objectsUrl: String = OBJECTS,
) {
    class Asset(val path: String, val hash: String, val size: Long)

    /** Where a song's file is once downloaded, whatever the game version. */
    fun file(asset: Asset): File = File(dir, "${asset.hash}.ogg")

    fun has(asset: Asset): Boolean = file(asset).let { it.isFile && it.length() == asset.size }

    /** The songs of the newest version and the sound events that play each one. */
    class Index(val songs: Map<String, Asset>, val events: Map<String, List<String>>)

    /** Every song in the newest version, keyed by its sound path (`music/game/key`, `records/flurry`). */
    fun index(): Map<String, Asset> = fetch().songs

    fun fetch(): Index {
        val manifest = JsonParser.parseString(read(manifestUrl)).asJsonObject
        val newest = manifest.getAsJsonArray("versions")[0].asJsonObject["url"].asString
        val indexUrl = JsonParser.parseString(read(newest)).asJsonObject.getAsJsonObject("assetIndex")["url"].asString
        val objects = JsonParser.parseString(read(indexUrl)).asJsonObject.getAsJsonObject("objects")
        val out = LinkedHashMap<String, Asset>()
        for ((key, value) in objects.entrySet()) {
            val sound = key.removePrefix("minecraft/sounds/")
            if (sound == key || !sound.endsWith(".ogg") || !(sound.startsWith("music/") || sound.startsWith("records/"))) continue
            val o = value.asJsonObject
            val path = sound.removeSuffix(".ogg")
            out[path] = Asset(path, o["hash"].asString, o["size"].asLong)
        }
        val events = HashMap<String, MutableList<String>>()
        objects["minecraft/sounds.json"]?.asJsonObject?.get("hash")?.asString?.let { hash ->
            val root = JsonParser.parseString(read("$objectsUrl${hash.substring(0, 2)}/$hash")).asJsonObject
            for ((event, value) in root.entrySet()) {
                if (!(event.startsWith("music.") || event.startsWith("music_disc.") || event.startsWith("records."))) continue
                for (entry in value.asJsonObject.getAsJsonArray("sounds") ?: continue) {
                    val name = (if (entry.isJsonObject) entry.asJsonObject["name"]?.asString else entry.asString)?.removePrefix("minecraft:") ?: continue
                    if (name in out) events.getOrPut(name) { ArrayList() }.add(event)
                }
            }
        }
        return Index(out, events)
    }

    /**
     * Downloads [assets] that aren't here yet, [threads] at a time. [onProgress] gets bytes done and total from any
     * thread; [cancelled] stops it between reads. A partly fetched file carries on from where it stopped next time.
     * Returns the assets that failed.
     */
    fun download(assets: List<Asset>, onProgress: (done: Long, total: Long) -> Unit, cancelled: () -> Boolean = { false }, threads: Int = 3): List<Asset> {
        dir.mkdirs()
        val todo = assets.filter { !has(it) }
        val total = todo.sumOf { it.size }
        val done = AtomicLong()
        val failed = Collections.synchronizedList(ArrayList<Asset>())
        val pool = Executors.newFixedThreadPool(threads) { r -> Thread(r, "cuemymusic-download").apply { isDaemon = true } }
        try {
            onProgress(0, total)
            val jobs = todo.map { asset ->
                pool.submit {
                    val ok = runCatching { fetch(asset, { done.addAndGet(it); onProgress(done.get(), total) }, cancelled) }.getOrDefault(false)
                    if (!ok) failed.add(asset)
                }
            }
            jobs.forEach { it.get() }
        } finally {
            pool.shutdown()
        }
        return failed
    }

    private fun fetch(asset: Asset, advance: (Long) -> Unit, cancelled: () -> Boolean): Boolean {
        val part = File(dir, "${asset.hash}.ogg.part")
        val have = if (part.isFile) part.length().coerceAtMost(asset.size) else 0L
        if (have > 0) advance(have)
        val connection = open("$objectsUrl${asset.hash.substring(0, 2)}/${asset.hash}")
        if (have > 0) connection.setRequestProperty("Range", "bytes=$have-")
        val resumed = have > 0 && connection.responseCode == HttpURLConnection.HTTP_PARTIAL
        if (connection.responseCode != HttpURLConnection.HTTP_OK && !resumed) throw IOException("HTTP ${connection.responseCode}")
        if (have > 0 && !resumed) {
            advance(-have)
            part.delete()
        }
        connection.inputStream.use { input ->
            java.io.FileOutputStream(part, resumed).use { output ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    if (cancelled()) return false
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    advance(n.toLong())
                }
            }
        }
        if (part.length() != asset.size || sha1(part) != asset.hash) {
            part.delete()
            return false
        }
        return part.renameTo(file(asset)) || file(asset).isFile
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT
        readTimeout = TIMEOUT
        setRequestProperty("User-Agent", "cuemymusic")
    }

    private fun read(url: String): String {
        val connection = open(url)
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode} for $url")
        return connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun sha1(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
        const val OBJECTS = "https://resources.download.minecraft.net/"
        private const val TIMEOUT = 15_000
        private const val BUFFER = 64 * 1024
    }
}
