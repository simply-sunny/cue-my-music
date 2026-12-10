package mix.cuemymusic.mixins.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mix.cuemymusic.client.library.Pools;
import mix.cuemymusic.client.player.Integrations;
import mix.cuemymusic.client.player.Scheduling;
import net.minecraft.client.sounds.MusicManager;
//? if >= 1.21.4 && < 1.21.11 {
/*import net.minecraft.client.sounds.MusicInfo;*/
//?}
//? if > 1.8.9 {
import net.minecraft.sounds.Music;
//?} else {
/*import java.util.Random;
import net.minecraft.client.sound.MusicManager.Music;
import net.minecraft.util.math.MathHelper;*/
//?}
//? if < 1.21.8 && > 1.8.9 {
/*import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;*/
//?} elif >= 1.21.8 && < 26.2 {
/*import net.minecraft.util.RandomSource;*/
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MusicManager.class)
abstract class Mixin_MusicManager_Pools {
    @Inject(method = "startPlaying", at = @At("HEAD"), cancellable = true)
    //? if >= 1.21.4 && < 1.21.11 {
    /*private void cuemymusic$emptyPool(MusicInfo info, CallbackInfo ci) {
        Music music = info.music();*/
    //?} else {
    private void cuemymusic$emptyPool(Music music, CallbackInfo ci) {
    //?}
        //? if >= 1.21.11 {
        if (Integrations.silenceGameMusic() || Pools.INSTANCE.silent(music.sound().value().location())) ci.cancel();
        //?} elif >= 1.21.8 {
        /*if (Integrations.silenceGameMusic() || Pools.INSTANCE.silent(music.event().value().location())) ci.cancel();*/
        //?} elif >= 1.21.4 {
        /*if (Integrations.silenceGameMusic() || Pools.INSTANCE.silent(music.getEvent().value().location())) ci.cancel();*/
        //?} elif > 1.8.9 {
        /*if (Integrations.silenceGameMusic() || Pools.INSTANCE.silent(music.getEvent().value().getLocation())) ci.cancel();*/
        //?} else {
        /*if (Integrations.silenceGameMusic() || Pools.INSTANCE.silent(music.getLocation())) ci.cancel();*/
        //?}
    }

    // The game caps the wait at the situation's own maximum, which would cut a long custom wait short.
    // The cap is raised to the custom maximum, not removed, so a stale huge wait can't stick.
    //? if >= 1.21.8 && < 26.2 {
    /*// Here the cap is a second roll of the frequency's own delay, every tick.
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager$MusicFrequency;getNextSongDelay(Lnet/minecraft/sounds/Music;Lnet/minecraft/util/RandomSource;)I", ordinal = 1))
    private int cuemymusic$customDelayCap(MusicManager.MusicFrequency frequency, Music music, RandomSource random, Operation<Integer> original) {
        return Scheduling.cap(original.call(frequency, music, random));
    }*/
    //?} else {
    //? if >= 26.2 {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/sounds/Music;maxDelay()I"))
    //?} elif > 1.8.9 {
    /*@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/sounds/Music;getMaxDelay()I"))*/
    //?} else {
    /*@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/MusicManager$Music;getMaxWaitTime()I"))*/
    //?}
    private int cuemymusic$customDelayCap(Music music, Operation<Integer> original) {
        return Scheduling.cap(original.call(music));
    }
    //?}

    //? if < 1.21.8 && > 1.8.9 {
    /*@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;nextInt(Lnet/minecraft/util/RandomSource;II)I"))
    private int cuemymusic$customDelay(RandomSource random, int min, int max, Operation<Integer> original) {
        return Scheduling.INSTANCE.delay(original.call(random, min, max));
    }*/
    //?} elif = 1.8.9 {
    /*@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/math/MathHelper;nextInt(Ljava/util/Random;II)I"))
    private int cuemymusic$customDelay(Random random, int min, int max, Operation<Integer> original) {
        return Scheduling.INSTANCE.delay(original.call(random, min, max));
    }*/
    //?}
}
