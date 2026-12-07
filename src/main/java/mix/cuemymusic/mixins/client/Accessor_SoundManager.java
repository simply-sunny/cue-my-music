package mix.cuemymusic.mixins.client;

//? if > 1.8.9 {
import java.util.Map;

import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier;
//?} else {
/*import net.minecraft.resources.ResourceLocation;*/
//?}
import net.minecraft.server.packs.resources.Resource;
//?} else {
/*import net.minecraft.client.sound.system.SoundEngine;
import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.client.sound.system.SoundRegistry;*/
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundManager.class)
public interface Accessor_SoundManager {
    //? if > 1.8.9 {
    @Accessor("soundEngine")
    SoundEngine getSoundEngine();

    @Accessor("soundCache")
    //? if >= 1.21.11 {
    Map<Identifier, Resource> getSoundCache();
    //?} else {
    /*Map<ResourceLocation, Resource> getSoundCache();*/
    //?}
    //?} else {
    /*@Accessor("engine")
    SoundEngine getSoundEngine();

    @Accessor("registry")
    SoundRegistry getRegistry();*/
    //?}
}
