package mix.cuemymusic.client.library

import net.minecraft.resources.Identifier

class Track(
    val location: Identifier,
    val title: String,
    val artist: String,
    val album: String,
    val art: Art,
    val packId: String?,
    seconds: Double,
) {
    @Volatile
    var seconds: Double = seconds
        internal set

    val id: String get() = location.toString()

    override fun equals(other: Any?): Boolean = other is Track && other.location == location

    override fun hashCode(): Int = location.hashCode()
}

class PackInfo(val id: String, val name: String, val author: String?, val art: Art)
