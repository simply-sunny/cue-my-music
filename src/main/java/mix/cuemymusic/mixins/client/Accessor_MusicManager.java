package mix.cuemymusic.mixins.client;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MusicManager.class)
public interface Accessor_MusicManager {
    @Accessor("currentMusic")
    SoundInstance getCurrentMusic();

    @Accessor("currentMusic")
    void setCurrentMusic(SoundInstance sound);

    //? if > 1.8.9 {
    @Accessor("nextSongDelay")
    int getNextSongDelay();
    //?} else {
    /*@Accessor("timeUntilNextSong")
    int getNextSongDelay();*/
    //?}
}
