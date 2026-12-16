package mix.cuemymusic.client.player

import mix.cuemymusic.client.library.*
import net.minecraft.client.resources.sounds.*
import net.minecraft.client.sounds.*
import net.minecraft.sounds.SoundSource
import net.minecraft.util.valueproviders.ConstantFloat
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}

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

    //? if >= 26.4 {
    /*override fun resolveAndSelectSound(manager: SoundManager): Boolean {*/
    //?} elif >= 26.3 {
    override fun getOrResolve(manager: SoundManager): WeighedSoundEvents {
    //?} else {
    /*override fun resolve(manager: SoundManager): WeighedSoundEvents {*/
    //?}
        val entry = MusicLibrary.sound(track.location)
        //? if >= 26.4 {
        /*val events = WeighedSoundEvents(null)*/
        //?} elif >= 1.21.11 {
        val events = WeighedSoundEvents(identifier, null)
        //?} else {
        /*val events = WeighedSoundEvents(location, null)*/
        //?}
        //? if >= 26.3 {
        soundEvent = events
        //?}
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
        //? if >= 26.4 {
        /*return true*/
        //?} else {
        return events
        //?}
    }

    companion object {
        val MUSIC: Identifier = mcId("music.game")
    }
}
