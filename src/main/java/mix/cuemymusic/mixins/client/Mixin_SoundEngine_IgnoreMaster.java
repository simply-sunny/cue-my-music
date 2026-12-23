package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.config.CueConfig;
import net.minecraft.client.Options;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
//? if >= 1.21.10 {
import com.llamalad7.mixinextras.injector.wrapoperation.*;
//?} else {
/*import java.util.Map;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;*/
//?}

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_IgnoreMaster {
    //? if >= 1.21.10 {
    @WrapOperation(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getFinalSoundSourceVolume(Lnet/minecraft/sounds/SoundSource;)F"))
    private float cuemymusic$ignoreMaster(Options options, SoundSource source, Operation<Float> original) {
        return source == SoundSource.MUSIC && CueConfig.INSTANCE.getIgnoreMaster() ? options.getSoundSourceVolume(source) : original.call(options, source);
    }
    //?} else {
    /*@Shadow @Final private Options options;
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    // Master lives in the listener gain here, so it moves onto every sound but music
    @ModifyArg(method = {"loadLibrary", "updateCategoryVolume"}, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/audio/Listener;setGain(F)V"))
    private float cuemymusic$listenerGain(float gain) {
        return CueConfig.INSTANCE.getIgnoreMaster() ? 1f : gain;
    }

    @ModifyReturnValue(method = "getVolume", at = @At("RETURN"))
    private float cuemymusic$masterPerSound(float volume, @Local(argsOnly = true) SoundSource source) {
        return CueConfig.INSTANCE.getIgnoreMaster() && source != SoundSource.MUSIC ? volume * options.getSoundSourceVolume(SoundSource.MASTER) : volume;
    }*/
    //?}

    //? if < 1.21.10 && > 1.8.9 {
    /*@Shadow protected abstract float calculateVolume(SoundInstance sound);

    @Inject(method = "updateCategoryVolume", at = @At("RETURN"))
    private void cuemymusic$refreshMaster(SoundSource source, float gain, CallbackInfo ci) {
        if (source != SoundSource.MASTER) return;
        instanceToChannel.forEach((sound, handle) -> {
            float volume = calculateVolume(sound);
            handle.execute(channel -> channel.setVolume(volume));
        });
    }*/
    //?} elif = 1.8.9 {
    /*@Shadow @Final private Map<SoundInstance, Sound> instanceToSound;
    @Unique private boolean cuemymusic$volumeMoved;

    @Shadow protected abstract float calculateVolume(SoundInstance sound, Sound song);

    // the game stores the new volume only after this returns, so the sounds follow on the next tick
    @Inject(method = "updateCategoryVolume", at = @At("RETURN"))
    private void cuemymusic$volumeMoved(SoundSource source, float gain, CallbackInfo ci) {
        cuemymusic$volumeMoved = true;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void cuemymusic$refreshVolumes(boolean paused, CallbackInfo ci) {
        if (!cuemymusic$volumeMoved) return;
        cuemymusic$volumeMoved = false;
        instanceToChannel.forEach((sound, handle) -> {
            float volume = calculateVolume(sound, instanceToSound.get(sound));
            handle.execute(channel -> channel.setVolume(volume));
        });
    }*/
    //?}
}
