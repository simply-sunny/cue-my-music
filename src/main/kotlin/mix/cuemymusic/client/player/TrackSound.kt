package mix.cuemymusic.client.player

import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Track
import net.minecraft.client.resources.sounds.AbstractSoundInstance
import net.minecraft.client.resources.sounds.Sound
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.client.sounds.SoundManager
import net.minecraft.client.sounds.WeighedSoundEvents
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundSource
import net.minecraft.util.valueproviders.ConstantFloat

class TrackSound(track: Track, val startSeconds: Double, event: Identifier = MUSIC) :
    AbstractSoundInstance(event, SoundSource.MUSIC, SoundInstance.createUnseededRandom()) {

    @Volatile
    var track: Track = track
        internal set

    @Volatile
    internal var bufferedUntilNanos = 0L

    init {
        relative = true
        attenuation = SoundInstance.Attenuation.NONE
    }

    override fun canStartSilent(): Boolean = true

    override fun getVolume(): Float = super.getVolume() * Focus.gain

    override fun getOrResolve(manager: SoundManager): WeighedSoundEvents {
        val entry = MusicLibrary.sound(track.location)
        val events = WeighedSoundEvents(identifier, null)
        soundEvent = events
        sound = Sound(
            track.location,
            entry?.volume ?: ConstantFloat.of(1f),
            entry?.pitch ?: ConstantFloat.of(1f),
            1,
            Sound.Type.FILE,
            true,
            false,
            entry?.attenuationDistance ?: 16,
        )
        return events
    }

    companion object {
        val MUSIC: Identifier = Identifier.withDefaultNamespace("music.game")
    }
}
