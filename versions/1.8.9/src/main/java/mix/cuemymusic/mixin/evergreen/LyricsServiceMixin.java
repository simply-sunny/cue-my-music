package mix.cuemymusic.mixin.evergreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import mix.cuemymusic.EvergreenMedia;

/** EvergreenHUD's lyrics of the player's song, only when the player's Lyrics setting picks EvergreenHUD. */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.utils.media.LyricsService", remap = false)
public class LyricsServiceMixin {
    @Inject(method = "lyricsFor(Lorg/polyfrost/evergreenhud/client/utils/media/MediaInfo;)Lorg/polyfrost/evergreenhud/client/utils/media/Lyrics;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void cuemymusic$elsewhere(CallbackInfoReturnable<Object> cir) {
        if (EvergreenMedia.hidesLyrics()) cir.setReturnValue(null);
    }
}
