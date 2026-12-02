package mix.cuemymusic.mixins.compat;

import mix.cuemymusic.client.player.Integrations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "org.polyfrost.polyplus.client.lobby.LobbyAmbience", remap = false)
abstract class Mixin_LobbyAmbience_Ambience {
    @Inject(method = {"loops", "ownsMusic"}, at = @At("HEAD"), cancellable = true)
    private void cuemymusic$yieldToPlayer(CallbackInfoReturnable<Boolean> cir) {
        if (Integrations.suppressLobby()) cir.setReturnValue(false);
    }
}
