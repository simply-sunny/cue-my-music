package mix.cuemymusic.mixins.client;

import java.util.List;

import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
//? if > 1.8.9 {
import net.minecraft.client.sounds.Weighted;
//?} else {
/*import net.minecraft.client.sound.SoundContainer;*/
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WeighedSoundEvents.class)
public interface Accessor_WeighedSoundEvents {
    @Accessor("list")
    //? if > 1.8.9 {
    List<Weighted<Sound>> getList();
    //?} else {
    /*List<SoundContainer<Sound>> getList();*/
    //?}
}
