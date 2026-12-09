package mix.cuemymusic.mixins.compat;

//? if = 1.8.9 {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.moehreag.soundfix.sounds.AudioStream;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Quarter-second buffers, so a pitch or speed change is heard a second later instead of four.
@Pseudo
@Mixin(targets = "io.github.moehreag.soundfix.b3d_audio.Channel", remap = false)
abstract class Mixin_SoundFix_Buffers {
    @ModifyExpressionValue(
            method = "attachBufferStream",
            at = @At(value = "INVOKE", target = "Lio/github/moehreag/soundfix/b3d_audio/Channel;calculateBufferSize(Ljavax/sound/sampled/AudioFormat;I)I", remap = false),
            remap = false,
            require = 0)
    private int cuemymusic$shortBuffers(int bytes, @Local(argsOnly = true) AudioStream stream) {
        return stream.getClass().getName().startsWith("mix.cuemymusic.") ? (bytes / 4) & ~7 : bytes;
    }
}*/
//?}
