package mix.cuemymusic.client.library

import androidx.compose.runtime.mutableDoubleStateOf
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?} else {
/*import net.minecraft.resource.Identifier*/
//?}

class Track(
    val location: Identifier,
    val title: String,
    val artist: String,
    val album: String,
    val art: Art,
    val packId: String?,
    seconds: Double,
    val primaryArtist: String = artist,
) {
    private val secondsState = mutableDoubleStateOf(seconds)

    var seconds: Double
        get() = secondsState.doubleValue
        internal set(value) {
            secondsState.doubleValue = value
        }

    val id: String get() = location.toString()

    override fun equals(other: Any?): Boolean = other is Track && other.location == location

    override fun hashCode(): Int = location.hashCode()
}

class PackInfo(val id: String, val name: String, val author: String?, val art: Art)

class PackList(val packId: String, val key: String, val name: String, val author: String?, val art: Art, val ids: List<String>, val album: Boolean)
