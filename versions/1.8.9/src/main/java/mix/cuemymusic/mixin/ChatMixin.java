package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;

import mix.cuemymusic.compat.ClientCommands;

/** The player's commands run here, on the client, and never reach the server. */
@Mixin(LocalClientPlayerEntity.class)
abstract class ChatMixin {
    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$command(String message, CallbackInfo ci) {
        if (ClientCommands.run(message)) ci.cancel();
    }
}
