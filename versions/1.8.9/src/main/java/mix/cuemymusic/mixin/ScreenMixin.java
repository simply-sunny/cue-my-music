package mix.cuemymusic.mixin;

import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.screen.Screen;

import mix.cuemymusic.CueMyMusicClient;

/** Key bindings only fire in game, so the player's keys are also taken on every other screen. */
@Mixin(Screen.class)
abstract class ScreenMixin {
    @Inject(method = "handleKeyboard", at = @At("HEAD"))
    private void cuemymusic$keys(CallbackInfo ci) {
        if (Keyboard.getEventKeyState()) CueMyMusicClient.screenKey((Screen) (Object) this, Keyboard.getEventKey());
    }
}
