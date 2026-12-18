package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.config.CueConfig;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundManager.class)
abstract class Mixin_SoundManager_SmoothCuts {
    @Inject(method = "stop()V", at = @At("HEAD"))
    private void cuemymusic$keepMusic(CallbackInfo ci) {
        TrackSound.keepThroughStopAll = CueConfig.INSTANCE.getSmoothCuts();
    }

    @Inject(method = "stop()V", at = @At("TAIL"))
    private void cuemymusic$keepMusicDone(CallbackInfo ci) {
        TrackSound.keepThroughStopAll = false;
    }
}
