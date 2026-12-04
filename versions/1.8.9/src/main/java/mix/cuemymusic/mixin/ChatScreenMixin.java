package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.screen.game.ChatScreen;

import mix.cuemymusic.compat.ClientCommands;

/** Tab completes the player's commands from here, as the server completes its own. */
@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
    @Shadow private boolean completed;

    @Shadow
    public abstract void setMessageHistory(String[] messages);

    @Inject(method = "goThroughHistory(Ljava/lang/String;Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$complete(String text, String word, CallbackInfo ci) {
        String[] words = ClientCommands.complete(text);
        if (words == null) return;
        completed = true;
        setMessageHistory(words);
        ci.cancel();
    }
}
