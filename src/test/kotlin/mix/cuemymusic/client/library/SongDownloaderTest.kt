package mix.cuemymusic.client.library

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest

class SongDownloaderTest {
    private lateinit var server: HttpServer
    private val files = HashMap<String, ByteArray>()
    private var broken = false
    private val flurry = ByteArray(300_000) { (it * 7).toByte() }
    private val key = ByteArray(1000) { it.toByte() }

    @TempDir
    lateinit var dir: File

    private fun sha1(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }

    @BeforeEach
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        files["/manifest"] = """{"versions":[{"id":"new","url":"$base/version"},{"id":"old","url":"$base/none"}]}""".toByteArray()
        files["/version"] = """{"assetIndex":{"url":"$base/index"}}""".toByteArray()
        files["/index"] = """{"objects":{
            "minecraft/sounds/records/flurry.ogg":{"hash":"${sha1(flurry)}","size":${flurry.size}},
            "minecraft/sounds/music/game/key.ogg":{"hash":"${sha1(key)}","size":${key.size}},
            "minecraft/sounds/mob/cow.ogg":{"hash":"00","size":1},
            "minecraft/lang/en_us.json":{"hash":"00","size":1}}}""".toByteArray()
        for (b in listOf(flurry, key)) files["/objects/${sha1(b).substring(0, 2)}/${sha1(b)}"] = b
        server.createContext("/") { ex ->
            val body = files[ex.requestURI.path]
            if (body == null || (broken && ex.requestURI.path.startsWith("/objects/"))) {
                ex.sendResponseHeaders(404, -1)
            } else {
                val range = ex.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
                val out = if (range != null) body.copyOfRange(range, body.size) else body
                ex.sendResponseHeaders(if (range != null) 206 else 200, out.size.toLong())
                ex.responseBody.use { it.write(out) }
            }
            ex.close()
        }
        server.start()
    }

    @AfterEach
    fun stop() = server.stop(0)

    private fun downloader(): SongDownloader {
        val base = "http://127.0.0.1:${server.address.port}"
        return SongDownloader(File(dir, "songs"), "$base/manifest", "$base/objects/")
    }

    @Test
    fun indexesOnlyMusicFromTheNewestVersion() {
        assertEquals(setOf("records/flurry", "music/game/key"), downloader().index().keys)
    }

    @Test
    fun downloadsAndVerifies() {
        val d = downloader()
        val index = d.index().values.toList()
        var last = 0L
        val failed = d.download(index, { done, _ -> last = maxOf(last, done) })
        assertTrue(failed.isEmpty())
        assertEquals((flurry.size + key.size).toLong(), last)
        assertTrue(index.all { d.has(it) })
        assertEquals(emptyList<SongDownloader.Asset>(), d.download(index, { _, _ -> }))
    }

    @Test
    fun resumesAPartialFile() {
        val d = downloader()
        val asset = d.index().getValue("records/flurry")
        File(dir, "songs").mkdirs()
        File(dir, "songs/${asset.hash}.ogg.part").writeBytes(flurry.copyOf(100_000))
        assertTrue(d.download(listOf(asset), { _, _ -> }).isEmpty())
        assertEquals(flurry.toList(), d.file(asset).readBytes().toList())
    }

    @Test
    fun rejectsACorruptFile() {
        val d = downloader()
        val asset = d.index().getValue("music/game/key")
        files["/objects/${asset.hash.substring(0, 2)}/${asset.hash}"] = ByteArray(key.size)
        assertEquals(listOf(asset), d.download(listOf(asset), { _, _ -> }))
        assertTrue(!d.has(asset) && !File(dir, "songs/${asset.hash}.ogg.part").exists())
    }

    @Test
    fun reportsFailures() {
        val d = downloader()
        val index = d.index().values.toList()
        broken = true
        assertEquals(2, d.download(index, { _, _ -> }).size)
    }
}
