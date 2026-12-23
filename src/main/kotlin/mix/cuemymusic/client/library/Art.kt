package mix.cuemymusic.client.library

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import org.polyfrost.compose.render.*

class Art private constructor(val key: String, val pixelated: Boolean, private val load: () -> ByteArray?) {
    @Volatile
    private var loaded = false

    @Volatile
    private var cached: PolyBitmap? = null

    @Volatile
    private var raw: ByteArray? = null

    val bitmap: PolyBitmap?
        get() {
            ensure()
            return cached
        }

    val bytes: ByteArray?
        get() {
            ensure()
            return raw
        }

    private fun ensure() {
        if (loaded) return
        loaded = true
        raw = runCatching { load() }.getOrNull()
        cached = runCatching { raw?.let(ImageLoader::fromBytes) }.getOrNull()
    }

    override fun equals(other: Any?): Boolean = other is Art && other.key == key

    override fun hashCode(): Int = key.hashCode()

    companion object {
        private val textureCache = HashMap<Identifier, Art>()

        @Volatile
        private var textureGeneration = 0

        //? if = 1.8.9 {
        /*private val OLD_DISCS = listOf("13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal", "strad", "ward", "11", "wait")*/
        //?}

        val NONE = Art("none", false) { null }

        fun texture(id: Identifier, pixelated: Boolean = true, fallback: Identifier? = null, bundled: String? = null): Art = synchronized(textureCache) {
            textureCache.getOrPut(id) {
                Art("$id#$textureGeneration", pixelated) { read(id) ?: bundled?.let(::own) ?: fallback?.let(::read) }
            }
        }

        private fun own(name: String): ByteArray? = Art::class.java.getResourceAsStream("/assets/cuemymusic/textures/art/$name.png")?.use { it.readBytes() }

        private fun read(id: Identifier): ByteArray? = resource(id)?.open()?.use { it.readBytes() }

        fun clearTextures() {
            synchronized(textureCache) {
                textureCache.clear()
                textureGeneration++
            }
        }

        fun block(path: String): Art {
            //? if > 1.8.9 {
            return texture(mcId("textures/$path.png"), bundled = path.substringAfterLast('/'))
            //?} else {
            /*val old = when {
                path == "block/grass_block_side" -> "blocks/grass_side"
                path == "block/mossy_cobblestone" -> "blocks/cobblestone_mossy"
                path == "block/note_block" -> "blocks/noteblock"
                path == "block/end_stone_bricks" -> "blocks/end_stone"
                path.startsWith("item/music_disc_") -> "items/record_${path.removePrefix("item/music_disc_")}"
                else -> path.replace("block/", "blocks/").replace("item/", "items/")
            }
            // newer blocks and discs have no texture here, so a disc stands in for a disc and the note block for the rest
            val fallback = if (old.startsWith("items/record_")) "items/record_${OLD_DISCS[(path.hashCode() and Int.MAX_VALUE) % OLD_DISCS.size]}" else "blocks/noteblock"
            return texture(mcId("textures/$old.png"), fallback = mcId("textures/$fallback.png"), bundled = path.substringAfterLast('/'))*/
            //?}
        }

        fun image(key: String, bytes: ByteArray): Art = Art(key, false) { bytes }
    }
}
