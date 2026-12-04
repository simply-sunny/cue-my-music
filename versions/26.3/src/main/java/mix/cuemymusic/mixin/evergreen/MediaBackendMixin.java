package mix.cuemymusic.mixin.evergreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import mix.cuemymusic.EvergreenMedia;

/** EvergreenHUD picks its reader of the system's media players here, once; the player's song joins it. Skipped without EvergreenHUD. */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.utils.media.MediaBackend$Companion", remap = false)
public class MediaBackendMixin {
    @Inject(method = "get()Lorg/polyfrost/evergreenhud/client/utils/media/MediaBackend;", at = @At("RETURN"), cancellable = true, remap = false)
    private void cuemymusic$addPlayer(CallbackInfoReturnable<Object> cir) {
        cir.setReturnValue(EvergreenMedia.wrap(cir.getReturnValue()));
    }
}
