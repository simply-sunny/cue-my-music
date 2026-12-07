package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.player.CuePlayer;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier;
//?} elif > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation;*/
//?}
//? if > 1.8.9 {
import net.minecraft.sounds.SoundSource;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >= 1.21.8 {
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?}

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_ServerMusic {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    //? if >= 1.21.8 {
    private void cuemymusic$interceptServerMusic(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (instance instanceof TrackSound) return;
        if (CuePlayer.INSTANCE.onExternalMusic(instance)) {
            cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
            cir.cancel();
        }
    }
    //?} else {
    /*private void cuemymusic$interceptServerMusic(SoundInstance instance, CallbackInfo ci) {
        if (instance instanceof TrackSound) return;
        if (CuePlayer.INSTANCE.onExternalMusic(instance)) {
            ci.cancel();
        }
    }*/
    //?}

    //? if >= 1.21.11 {
    @Inject(method = "stop(Lnet/minecraft/resources/Identifier;Lnet/minecraft/sounds/SoundSource;)V", at = @At("HEAD"))
    private void cuemymusic$stopServerMusic(Identifier id, SoundSource source, CallbackInfo ci) {
        CuePlayer.INSTANCE.onExternalStop(id, source);
    }
    //?} elif > 1.8.9 {
    /*@Inject(method = "stop(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/sounds/SoundSource;)V", at = @At("HEAD"))
    private void cuemymusic$stopServerMusic(ResourceLocation id, SoundSource source, CallbackInfo ci) {
        CuePlayer.INSTANCE.onExternalStop(id, source);
    }*/
    //?}

    //? if > 1.8.9 {
    @Inject(method = "stopAll", at = @At("HEAD"))
    //?} else {
    /*@Inject(method = "stop()V", at = @At("HEAD"))*/
    //?}
    private void cuemymusic$stopAllServerMusic(CallbackInfo ci) {
        CuePlayer.INSTANCE.onExternalStop(null, null);
    }
}
