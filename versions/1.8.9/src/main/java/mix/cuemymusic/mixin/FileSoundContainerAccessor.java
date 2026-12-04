package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.system.FileSoundContainer;

@Mixin(FileSoundContainer.class)
public interface FileSoundContainerAccessor {
    @Accessor("sound")
    Sound cuemymusic$sound();
}
