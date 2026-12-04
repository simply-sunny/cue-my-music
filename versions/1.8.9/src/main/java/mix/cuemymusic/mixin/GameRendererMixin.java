package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.render.GameRenderer;

import mix.cuemymusic.compat.Toasts;

/** Toasts, over the game and any screen, as the newer game draws them. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "render(FJ)V", at = @At("TAIL"))
    private void cuemymusic$toasts(float tickDelta, long nanoTime, CallbackInfo ci) {
        Toasts.render();
    }
}
