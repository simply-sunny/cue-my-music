package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.sound.MusicManager;
import net.minecraft.client.sound.instance.SoundInstance;

/** The game's own music, which it plays while Vanilla music is on. */
@Mixin(MusicManager.class)
public interface MusicManagerAccessor {
    @Accessor("currentMusic")
    SoundInstance cuemymusic$currentMusic();

    @Accessor("currentMusic")
    void cuemymusic$setCurrentMusic(SoundInstance music);

    @Accessor("timeUntilNextSong")
    int cuemymusic$nextSongDelay();

    @Accessor("timeUntilNextSong")
    void cuemymusic$setNextSongDelay(int ticks);
}
