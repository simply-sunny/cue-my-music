package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.player.Ringing;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
//? if >= 1.21.8 {
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?} else {
/*import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;*/
//?}

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_Explosion {
    @Inject(method = "play", at = @At("HEAD"))
    //? if >= 1.21.8 {
    private void cuemymusic$ringOnExplosion(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
    //?} else {
    /*private void cuemymusic$ringOnExplosion(SoundInstance instance, CallbackInfo ci) {*/
    //?}
        //? if >= 1.21.11 {
        if ("entity.generic.explode".equals(instance.getIdentifier().getPath())) {
        //?} elif > 1.8.9 {
        /*if ("entity.generic.explode".equals(instance.getLocation().getPath())) {*/
        //?} else {
        /*if ("random.explode".equals(instance.getLocation().getPath())) {*/
        //?}
            Ringing.INSTANCE.onExplosion(instance.getX(), instance.getY(), instance.getZ());
        }
    }
}
