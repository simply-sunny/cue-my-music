package mix.cuemymusic.mixins.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import mix.cuemymusic.client.compat.CueMediaBackend;
import org.polyfrost.evergreenhud.client.utils.media.MediaBackend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MediaBackend.Companion.class, remap = false)
abstract class Mixin_MediaBackend_AddCue {
    @ModifyReturnValue(method = "get", at = @At("RETURN"))
    private MediaBackend cuemymusic$addCue(MediaBackend system) {
        return CueMediaBackend.wrap(system);
    }
}
