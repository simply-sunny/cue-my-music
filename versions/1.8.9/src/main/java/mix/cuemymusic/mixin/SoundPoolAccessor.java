package mix.cuemymusic.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundContainer;
import net.minecraft.client.sound.SoundPool;

/** A sound event's entries: files, and other events it plays from. */
@Mixin(SoundPool.class)
public interface SoundPoolAccessor {
    @Accessor("containers")
    List<SoundContainer<Sound>> cuemymusic$containers();
}
