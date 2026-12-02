package mix.cuemymusic.client.library

import net.minecraft.resources.Identifier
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
        val NONE = Art("none", false) { null }

        fun texture(id: Identifier): Art = Art(id.toString(), true) {
            mc.resourceManager.getResource(id).orElse(null)?.open()?.use { it.readAllBytes() }
        }

        fun block(path: String): Art = texture(Identifier.withDefaultNamespace("textures/$path.png"))

        fun image(key: String, bytes: ByteArray): Art = Art(key, false) { bytes }
    }
}
