package mix.cuemymusic.mixins.client;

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
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_StartAtPosition {
    @WrapOperation(
            method = "play",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getStream(Lnet/minecraft/resources/Identifier;Z)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<AudioStream> cuemymusic$wrapTrack(SoundBufferLibrary library, Identifier sound, boolean looping,
            Operation<CompletableFuture<AudioStream>> original, @Local(argsOnly = true) SoundInstance instance) {
        CompletableFuture<AudioStream> stream = original.call(library, sound, looping);
        if (!(instance instanceof TrackSound track)) return stream;
        return stream.thenApplyAsync(s -> CueStream.wrap(s, track));
    }
}
