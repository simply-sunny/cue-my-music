package mix.cuemymusic.mixins.compat;

import mix.cuemymusic.client.compat.HiddenConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "org.polyfrost.oneconfig.internal.ui.api.ConfigRegistry", remap = false)
abstract class Mixin_ConfigRegistry_HideCard {
    @Inject(method = {"shouldShowModCard", "shouldShowInSearch"}, at = @At("HEAD"), cancellable = true)
    private void cuemymusic$hide(@Coerce Object config, CallbackInfoReturnable<Boolean> cir) {
        if (HiddenConfig.matches(config)) cir.setReturnValue(false);
    }
}
