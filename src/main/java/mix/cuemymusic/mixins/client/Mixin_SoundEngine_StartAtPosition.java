package mix.cuemymusic.mixins.client;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import mix.cuemymusic.client.library.SongStore;
import mix.cuemymusic.client.player.*;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundEngine;
//? if = 1.8.9 {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.sounds.WeighedSoundEvents;
import org.spongepowered.asm.mixin.injection.ModifyVariable;*/
//?}
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier;
//?} else {
/*import net.minecraft.resources.ResourceLocation;*/
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_StartAtPosition {
    @WrapOperation(
            method = "play",
            //? if >= 1.21.11 {
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getStream(Lnet/minecraft/resources/Identifier;Z)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<AudioStream> cuemymusic$wrapTrack(SoundBufferLibrary library, Identifier sound, boolean looping,
            Operation<CompletableFuture<AudioStream>> original, @Local(argsOnly = true) SoundInstance instance) {
            //?} elif > 1.8.9 {
            /*at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getStream(Lnet/minecraft/resources/ResourceLocation;Z)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<AudioStream> cuemymusic$wrapTrack(SoundBufferLibrary library, ResourceLocation sound, boolean looping,
            Operation<CompletableFuture<AudioStream>> original, @Local(argsOnly = true) SoundInstance instance) {*/
            //?} else {
            /*at = @At(value = "INVOKE", target = "Lio/github/moehreag/soundfix/sounds/SoundBufferLibrary;getStream"))
    private CompletableFuture<AudioStream> cuemymusic$wrapTrack(SoundBufferLibrary library, ResourceLocation sound, boolean looping,
            Operation<CompletableFuture<AudioStream>> original, @Local(argsOnly = true) SoundInstance instance) {*/
            //?}
        if (!(instance instanceof TrackSound track)) return original.call(library, sound, looping);
        File downloaded = SongStore.INSTANCE.file(track.getTrack().getLocation());
        CompletableFuture<AudioStream> stream = downloaded == null
                ? original.call(library, sound, looping)
                : CompletableFuture.supplyAsync(() -> {
                    try {
                        return new JOrbisAudioStream(new FileInputStream(downloaded));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
        return stream.thenApplyAsync(s -> CueStream.wrap(s, track));
    }

    //? if = 1.8.9 {
    /*@ModifyVariable(method = "play", at = @At("STORE"))
    private WeighedSoundEvents cuemymusic$ownSong(WeighedSoundEvents events, @Local(argsOnly = true) SoundInstance instance) {
        return instance instanceof TrackSound track ? track.events() : events;
    }

    // SoundFix never starts a silent sound, and a song may start while the window is muted
    @ModifyExpressionValue(method = "play", at = @At(value = "INVOKE", target = "Lio/github/moehreag/soundfix/sounds/SoundEngine;calculateVolume"))
    private float cuemymusic$startSilent(float volume, @Local(argsOnly = true) SoundInstance instance) {
        return instance instanceof TrackSound ? Math.max(volume, Float.MIN_VALUE) : volume;
    }*/
    //?}
}
