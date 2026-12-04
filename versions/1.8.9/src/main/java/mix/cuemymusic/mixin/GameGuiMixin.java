package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GameGui;

import mix.cuemymusic.CueLyrics;

/** The line being sung, at the bottom right of the screen where later versions show subtitles. */
@Mixin(GameGui.class)
abstract class GameGuiMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void cuemymusic$lyrics(float tickDelta, CallbackInfo ci) {
        CueLyrics.renderHud();
    }
}
