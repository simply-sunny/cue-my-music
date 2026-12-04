package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.sound.MusicManager;

import mix.cuemymusic.CueConfig;
import mix.cuemymusic.CuePlayer;

/**
 * The game's music schedule, run by the player: the same breaks between songs and music that
 * changes with where the player is, but its songs are the player's, so its queue can show them.
 */
@Mixin(MusicManager.class)
abstract class MusicManagerMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$schedule(CallbackInfo ci) {
        if (CueConfig.INSTANCE.vanilla) return;
        CuePlayer.INSTANCE.gameTick();
        ci.cancel();
    }

    @Inject(method = "startPlaying", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$playPlanned(MusicManager.Music music, CallbackInfo ci) {
        if (CueConfig.INSTANCE.vanilla) return;
        CuePlayer.INSTANCE.playForGame(music);
        ci.cancel();
    }
}
