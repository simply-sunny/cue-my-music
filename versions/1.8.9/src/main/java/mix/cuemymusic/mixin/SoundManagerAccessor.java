package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.client.sound.system.SoundRegistry;

/** Every sound event, so the library can find the music ones. */
@Mixin(SoundManager.class)
public interface SoundManagerAccessor {
    @Accessor("registry")
    SoundRegistry cuemymusic$registry();
}
