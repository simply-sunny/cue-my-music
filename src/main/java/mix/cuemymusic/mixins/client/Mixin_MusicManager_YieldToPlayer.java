package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.player.CuePlayer;
import net.minecraft.client.sounds.MusicManager;
//? if > 1.8.9 {
import net.minecraft.sounds.Music;
//?} else {
/*import net.minecraft.client.sound.MusicManager.Music;*/
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MusicManager.class)
abstract class Mixin_MusicManager_YieldToPlayer {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$holdWhilePlaying(CallbackInfo ci) {
        if (CuePlayer.INSTANCE.getHoldsMusic()) ci.cancel();
    }

    @Inject(method = "startPlaying", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$keepSong(Music music, CallbackInfo ci) {
        if (CuePlayer.INSTANCE.getHoldsMusic()) ci.cancel();
    }
}
