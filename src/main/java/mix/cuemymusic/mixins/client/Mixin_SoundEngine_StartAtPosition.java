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
import net.minecraft.client.sounds.*;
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
}
