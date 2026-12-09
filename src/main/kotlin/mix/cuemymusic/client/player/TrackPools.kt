package mix.cuemymusic.client.player

//? if = 1.8.9 {
/*import mix.cuemymusic.client.library.MusicLibrary
import net.minecraft.client.sound.Sound
import net.minecraft.client.sound.SoundCategory
import net.minecraft.client.sound.SoundContainer
import net.minecraft.client.sound.SoundPool

/** A one-sound pool that points the game's sound engine at a song's file. */
internal object TrackPools {
    fun synthesize(track: TrackSound): SoundPool {
        val location = track.track.location
        val entry = MusicLibrary.sound(location)
        val synthesized = Sound(MusicLibrary.file(location), entry?.pitch ?: 1.0, entry?.volume ?: 1.0, true)
        val pool = SoundPool(track.location, 1.0, 1.0, SoundCategory.MUSIC)
        pool.add(object : SoundContainer<Sound> {
            override fun getWeight() = 1

            override fun get() = synthesized
        })
        return pool
    }
}*/
//?}
