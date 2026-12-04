package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.player.Ringing;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_Explosion {
    @Inject(method = "play", at = @At("HEAD"))
    private void cuemymusic$ringOnExplosion(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if ("entity.generic.explode".equals(instance.getIdentifier().getPath())) {
            Ringing.INSTANCE.onExplosion(instance.getX(), instance.getY(), instance.getZ());
        }
    }
}
