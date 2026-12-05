package mix.cuemymusic.mixins.client;

//? if > 1.8.9 {
import java.util.concurrent.CompletableFuture;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import mix.cuemymusic.client.player.CueStream;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundEngine;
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
            //?} else {
            /*at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getStream(Lnet/minecraft/resources/ResourceLocation;Z)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<AudioStream> cuemymusic$wrapTrack(SoundBufferLibrary library, ResourceLocation sound, boolean looping,
            Operation<CompletableFuture<AudioStream>> original, @Local(argsOnly = true) SoundInstance instance) {*/
            //?}
        CompletableFuture<AudioStream> stream = original.call(library, sound, looping);
        if (!(instance instanceof TrackSound track)) return stream;
        return stream.thenApplyAsync(s -> CueStream.wrap(s, track));
    }
}
//?} else {
/*import java.net.URL;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import mix.cuemymusic.client.library.MusicLibrary;
import mix.cuemymusic.client.player.CueCodec;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.SoundContainer;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundEngine;
import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;
import paulscode.sound.SoundSystemException;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_StartAtPosition {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void cuemymusic$registerCodec(CallbackInfo ci) {
        try {
            SoundSystemConfig.setCodec(CueCodec.EXTENSION, CueCodec.class);
        } catch (SoundSystemException ignored) {
        }
    }

    @WrapOperation(
            method = "play",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/system/SoundManager;get(Lnet/minecraft/resource/Identifier;)Lnet/minecraft/client/sound/SoundPool;"))
    private SoundPool cuemymusic$resolveTrackPool(SoundManager manager, Identifier id,
            Operation<SoundPool> original, @Local(argsOnly = true) SoundInstance instance) {
        if (!(instance instanceof TrackSound trackSound)) return original.call(manager, id);
        Identifier fileId = MusicLibrary.INSTANCE.file(trackSound.getTrack().getLocation());
        Sound entry = MusicLibrary.INSTANCE.sound(trackSound.getTrack().getLocation());
        double vol = entry != null ? entry.getVolume() : 1.0;
        double pitch = entry != null ? entry.getPitch() : 1.0;
        SoundPool pool = new SoundPool(trackSound.getLocation(), 1.0, 1.0, SoundCategory.MUSIC);
        Sound synthesized = new Sound(fileId, pitch, vol, true);
        pool.add(new SoundContainer<>() {
            @Override
            public int getWeight() {
                return 1;
            }

            @Override
            public Sound get() {
                return synthesized;
            }
        });
        return pool;
    }

    @WrapOperation(
            method = "play",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/system/SoundEngine$System;newStreamingSource(ZLjava/lang/String;Ljava/net/URL;Ljava/lang/String;ZFFFIF)V"))
    private void cuemymusic$wrapTrack(
            @Coerce SoundSystem sys,
            boolean priority,
            String sourcename,
            URL url,
            String identifier,
            boolean toLoop,
            float x,
            float y,
            float z,
            int attmodel,
            float distOrRoll,
            Operation<Void> original,
            @Local(argsOnly = true) SoundInstance instance) {
        if (instance instanceof TrackSound trackSound) {
            Identifier fileId = MusicLibrary.INSTANCE.file(trackSound.getTrack().getLocation());
            CueCodec.registerPending(trackSound, fileId);
            original.call(sys, priority, sourcename, url, identifier + "." + CueCodec.EXTENSION, toLoop, x, y, z, attmodel, distOrRoll);
            return;
        }
        original.call(sys, priority, sourcename, url, identifier, toLoop, x, y, z, attmodel, distOrRoll);
    }
}*/
//?}
