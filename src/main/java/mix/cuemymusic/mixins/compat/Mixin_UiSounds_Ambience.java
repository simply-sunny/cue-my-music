package mix.cuemymusic.mixins.compat;

import mix.cuemymusic.client.player.Integrations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "org.polyfrost.oneconfig.internal.ui.sound.UiSounds", remap = false)
abstract class Mixin_UiSounds_Ambience {
    @Inject(method = "startAmbienceIfEnabled", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$yieldToPlayer(CallbackInfo ci) {
        if (Integrations.suppressUi()) ci.cancel();
    }
}
