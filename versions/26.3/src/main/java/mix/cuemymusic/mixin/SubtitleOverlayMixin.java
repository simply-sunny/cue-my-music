package mix.cuemymusic.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import mix.cuemymusic.CueLyrics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.SubtitleOverlay;

/** The line being sung, in the subtitles with the game's own. */
@Mixin(SubtitleOverlay.class)
public class SubtitleOverlayMixin {
    @Shadow
    @Final
    private List<?> subtitles;

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void cuemymusic$lyrics(GuiGraphicsExtractor g, CallbackInfo ci) {
        CueLyrics.updateSubtitles(subtitles);
    }
}
