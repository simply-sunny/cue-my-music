package mix.cuemymusic.client.player

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import mix.cuemymusic.client.library.parseId

class ListKey private constructor(val saved: String) {
    val pool: Identifier? get() = if (saved.startsWith(POOL)) parseId(saved.removePrefix(POOL)) else null

    override fun equals(other: Any?): Boolean = other is ListKey && other.saved == saved
    override fun hashCode(): Int = saved.hashCode()
    override fun toString(): String = saved

    companion object {
        private const val POOL = "pool:"
        val SEARCH = ListKey("search")
        val GAME = ListKey("game")
        val LIKED = ListKey("liked")
        val DISLIKED = ListKey("disliked")

        fun playlist(id: String) = ListKey("playlist:$id")
        fun album(name: String) = ListKey("album:$name")
        fun pack(id: String) = ListKey("pack:$id")
        fun listed(key: String) = ListKey("list:$key")
        fun pool(event: String) = ListKey(POOL + event)
        fun artist(name: String) = ListKey("artist:$name")
        fun read(saved: String) = ListKey(saved)
    }
}
