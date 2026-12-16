package mix.cuemymusic.mixins.client;

import java.util.Map;

import net.minecraft.client.sounds.*;
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier;
//?} else {
/*import net.minecraft.resources.ResourceLocation;*/
//?}
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundManager.class)
public interface Accessor_SoundManager {
    @Accessor("soundEngine")
    SoundEngine getSoundEngine();

    @Accessor("soundCache")
    //? if >= 1.21.11 {
    Map<Identifier, Resource> getSoundCache();
    //?} else {
    /*Map<ResourceLocation, Resource> getSoundCache();*/
    //?}
}
