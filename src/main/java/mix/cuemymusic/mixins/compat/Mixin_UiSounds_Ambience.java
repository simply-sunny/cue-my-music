package mix.cuemymusic.mixins.compat;

import mix.cuemymusic.client.player.Integrations;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "org.polyfrost.oneconfig.internal.ui.sound.UiSounds", remap = false)
abstract class Mixin_UiSounds_Ambience {
    @Inject(method = "startAmbienceIfEnabled", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$yieldToPlayer(CallbackInfo ci) {
        if (Integrations.suppressUi()) ci.cancel();
    }
}
