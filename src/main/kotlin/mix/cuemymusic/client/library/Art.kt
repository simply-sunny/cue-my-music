package mix.cuemymusic.client.library

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import org.polyfrost.compose.render.*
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

        fun texture(id: Identifier, pixelated: Boolean = true, fallback: Identifier? = null, bundled: String? = null): Art = synchronized(textureCache) {
            textureCache.getOrPut(id) {
                Art("$id#$textureGeneration", pixelated) { read(id) ?: bundled?.let(::own) ?: fallback?.let(::read) }
            }
        }

        private fun own(name: String): ByteArray? = Art::class.java.getResourceAsStream("/assets/cuemymusic/textures/art/$name.png")?.use { it.readBytes() }

        private fun read(id: Identifier): ByteArray? {
            return mc.resourceManager.getResource(id).orElse(null)?.open()?.use { it.readBytes() }
        }

        fun clearTextures() {
            synchronized(textureCache) {
                textureCache.clear()
                textureGeneration++
            }
        }

        fun block(path: String): Art {
            return texture(mcId("textures/$path.png"), bundled = path.substringAfterLast('/'))
        }

        fun image(key: String, bytes: ByteArray): Art = Art(key, false) { bytes }
    }
}
