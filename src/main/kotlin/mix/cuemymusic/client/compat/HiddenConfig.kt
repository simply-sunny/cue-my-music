package mix.cuemymusic.client.compat

import mix.cuemymusic.client.config.FILE
import java.lang.reflect.Method

object HiddenConfig {
    private val getters = HashMap<Class<*>, Method?>()

    @JvmStatic
    fun matches(config: Any?): Boolean {
        config ?: return false
        val getter = getters.getOrPut(config.javaClass) { runCatching { config.javaClass.getMethod("getId") }.getOrNull() }
        return runCatching { getter?.invoke(config) == FILE }.getOrDefault(false)
    }
}
