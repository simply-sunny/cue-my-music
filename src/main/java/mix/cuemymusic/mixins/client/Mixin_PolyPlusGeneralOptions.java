package mix.cuemymusic.mixins.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.List;
import mix.cuemymusic.client.compat.PolyPlusSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "org.polyfrost.polyplus.client.gui.screens.settings.GeneralOptions", remap = false)
abstract class Mixin_PolyPlusGeneralOptions {
    @ModifyReturnValue(method = "sound", at = @At("RETURN"), require = 0, remap = false)
    private List<Object> cuemymusic$managedFrequency(List<Object> sections) {
        return PolyPlusSettings.manageFrequency(sections);
    }
}
