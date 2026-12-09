package mix.cuemymusic.mixins.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mix.cuemymusic.client.player.CuePlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
//? if >= 26.4 {
/*import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
*///?}
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MusicManager.class)
abstract class Mixin_MusicManager_PlayTrack {
    //? if >= 26.4 {
    /*// 26.4 plays the song before it stores currentMusic, and stores null when nothing played
    @Unique
    private SoundInstance cuemymusic$played;

    @WrapOperation(
            method = "startPlaying",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundManager;play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;"))
    private SoundEngine.PlayResult cuemymusic$playTrack(SoundManager manager, SoundInstance sound, Operation<SoundEngine.PlayResult> original) {
        cuemymusic$played = CuePlayer.INSTANCE.forGame(sound);
        return original.call(manager, cuemymusic$played);
    }

    @WrapOperation(
            method = "startPlaying",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/sounds/MusicManager;currentMusic:Lnet/minecraft/client/resources/sounds/SoundInstance;", opcode = Opcodes.PUTFIELD))
    private void cuemymusic$keepTrack(MusicManager manager, SoundInstance sound, Operation<Void> original) {
        original.call(manager, sound == null ? null : cuemymusic$played);
    }
    *///?} else {
    @WrapOperation(
            method = "startPlaying",
            //? if > 1.8.9 {
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/sounds/MusicManager;currentMusic:Lnet/minecraft/client/resources/sounds/SoundInstance;", opcode = Opcodes.PUTFIELD))
            //?} else {
            /*at = @At(value = "FIELD", target = "Lnet/minecraft/client/sound/MusicManager;currentMusic:Lnet/minecraft/client/sound/instance/SoundInstance;", opcode = Opcodes.PUTFIELD))*/
            //?}
    private void cuemymusic$playTrack(MusicManager manager, SoundInstance sound, Operation<Void> original) {
        original.call(manager, CuePlayer.INSTANCE.forGame(sound));
    }
    //?}
}
