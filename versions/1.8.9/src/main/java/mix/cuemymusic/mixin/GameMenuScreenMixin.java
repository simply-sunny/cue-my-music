package mix.cuemymusic.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;

import mix.cuemymusic.MusicButton;

/** The music button in the pause menu, right of Back to Game. */
@Mixin(GameMenuScreen.class)
abstract class GameMenuScreenMixin extends Screen {
    @Inject(method = "init", at = @At("TAIL"))
    private void cuemymusic$button(CallbackInfo ci) {
        List<ButtonWidget> buttons = this.buttons;
        for (ButtonWidget b : buttons) {
            // Back to Game.
            if (b.id == 4) {
                buttons.add(new MusicButton(b.x + b.getWidth() + 4, b.y, (GameMenuScreen) (Object) this));
                return;
            }
        }
    }
}
