package mix.cuemymusic.mixins.compat;

//? if = 1.8.9 {
/*import java.util.concurrent.CompletableFuture;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.moehreag.soundfix.sounds.AudioStream;
import io.github.moehreag.soundfix.sounds.SoundBufferLibrary;
import mix.cuemymusic.client.library.SongStore;
import mix.cuemymusic.client.player.SoundFixBridge;
import mix.cuemymusic.client.player.TrackPools;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// SoundFix replaces the sound engine, so songs reach it through its own play method.
@Pseudo
@Mixin(targets = "io.github.moehreag.soundfix.sounds.SoundEngine", remap = false)
abstract class Mixin_SoundFix_Stream {
    @WrapOperation(
            method = "play",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/unmapped/C_95503740;m_94760620(Lnet/minecraft/unmapped/C_22168528;)Lnet/minecraft/unmapped/C_86074376;", remap = false),
            remap = false, require = 0)
    private SoundPool cuemymusic$resolveTrackPool(SoundManager manager, Identifier id, Operation<SoundPool> original,
            @Local(argsOnly = true) SoundInstance instance) {
        if (!(instance instanceof TrackSound track)) return original.call(manager, id);
        return TrackPools.INSTANCE.synthesize(track);
    }

    // The same lookup under the development names.
    @WrapOperation(
            method = "play",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/system/SoundManager;get(Lnet/minecraft/resource/Identifier;)Lnet/minecraft/client/sound/SoundPool;", remap = false),
            remap = false, require = 0)
    private SoundPool cuemymusic$resolveTrackPoolNamed(SoundManager manager, Identifier id, Operation<SoundPool> original,
            @Local(argsOnly = true) SoundInstance instance) {
        if (!(instance instanceof TrackSound track)) return original.call(manager, id);
        return TrackPools.INSTANCE.synthesize(track);
    }

    @WrapOperation(
            method = "play",
            at = @At(value = "INVOKE", target = "Lio/github/moehreag/soundfix/sounds/SoundBufferLibrary;getStream", remap = false),
            remap = false)
    private CompletableFuture<AudioStream> cuemymusic$wrapTrack(SoundBufferLibrary library, Identifier sound, boolean looping,
            Operation<CompletableFuture<AudioStream>> original, @Local(argsOnly = true) SoundInstance instance) {
        if (!(instance instanceof TrackSound track)) return original.call(library, sound, looping);
        // A downloaded song isn't among the game's files, so SoundFix's own load of it would fail.
        CompletableFuture<AudioStream> stream = SongStore.INSTANCE.has(track.getTrack().getLocation())
                ? CompletableFuture.completedFuture(null)
                : original.call(library, sound, looping);
        return stream.thenApplyAsync(s -> SoundFixBridge.INSTANCE.open(track, () -> s));
    }
}*/
//?}
