package mix.cuemymusic.client.library

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?} else {
/*import net.minecraft.resource.Identifier*/
//?}
import org.polyfrost.compose.render.ImageLoader
import org.polyfrost.compose.render.PolyBitmap
import org.polyfrost.oneconfig.utils.v1.dsl.mc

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

        val NONE = Art("none", false) { null }

        fun texture(id: Identifier, pixelated: Boolean = true): Art = synchronized(textureCache) {
            textureCache.getOrPut(id) {
                Art("$id#$textureGeneration", pixelated) {
                    //? if > 1.8.9 {
                    mc.resourceManager.getResource(id).orElse(null)?.open()?.use { it.readBytes() }
                    //?} else {
                    /*runCatching { mc.resourceManager.getResource(id).asStream().use { it.readBytes() } }.getOrNull()*/
                    //?}
                }
            }
        }

        fun clearTextures() {
            synchronized(textureCache) {
                textureCache.clear()
                textureGeneration++
            }
        }

        fun block(path: String): Art {
            //? if > 1.8.9 {
            return texture(mcId("textures/$path.png"))
            //?} else {
            /*val mapped = when {
                path == "block/grass_block_side" -> "blocks/grass_side"
                path == "block/mossy_cobblestone" -> "blocks/cobblestone_mossy"
                path == "block/note_block" -> "blocks/noteblock"
                path == "block/end_stone_bricks" -> "blocks/end_stone"
                path.startsWith("block/") -> "blocks/${path.removePrefix("block/")}"
                path.startsWith("item/music_disc_") -> "items/record_${path.removePrefix("item/music_disc_")}"
                path.startsWith("item/") -> "items/${path.removePrefix("item/")}"
                else -> path
            }
            return texture(mcId("textures/$mapped.png"))*/
            //?}
        }

        fun image(key: String, bytes: ByteArray): Art = Art(key, false) { bytes }
    }
}
