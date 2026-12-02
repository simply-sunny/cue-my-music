package mix.cuemymusic.mixins.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mix.cuemymusic.client.library.Pools;
import mix.cuemymusic.client.player.Integrations;
import mix.cuemymusic.client.player.Scheduling;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MusicManager.class)
abstract class Mixin_MusicManager_Pools {
    @Inject(method = "startPlaying", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$emptyPool(Music music, CallbackInfo ci) {
        if (Integrations.silenceGameMusic() || Pools.INSTANCE.silent(music.sound().value().location())) ci.cancel();
    }

    // The game caps the wait at the situation's own maximum, which would cut a long custom wait short.
    // The cap is raised to the custom maximum, not removed, so a stale huge wait can't stick.
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/sounds/Music;maxDelay()I"))
    private int cuemymusic$customDelayCap(Music music, Operation<Integer> original) {
        return Scheduling.cap(original.call(music));
    }
}
