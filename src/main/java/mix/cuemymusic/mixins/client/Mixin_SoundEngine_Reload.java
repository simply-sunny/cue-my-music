package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.player.CuePlayer;
import mix.cuemymusic.client.player.Ringing;
import mix.cuemymusic.client.player.Static;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_Reload {
    @Inject(method = "reload", at = @At("HEAD"))
    private void cuemymusic$holdForReload(CallbackInfo ci) {
        CuePlayer.INSTANCE.hold(CuePlayer.Hold.RELOAD);
        Ringing.INSTANCE.reset();
        Static.INSTANCE.reset();
    }

    @Inject(method = "reload", at = @At("RETURN"))
    private void cuemymusic$releaseAfterReload(CallbackInfo ci) {
        CuePlayer.INSTANCE.release(CuePlayer.Hold.RELOAD);
    }
}
