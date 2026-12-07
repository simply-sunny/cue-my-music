package mix.cuemymusic.mixins.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mix.cuemymusic.client.player.CuePlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MusicManager.class)
abstract class Mixin_MusicManager_PlayTrack {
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
}
