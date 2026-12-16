package mix.cuemymusic.mixins.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.audio.Channel;
import mix.cuemymusic.client.player.CueStream;
import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Channel.class)
abstract class Mixin_Channel_DirectChannels {
    private static final int AL_DIRECT_CHANNELS_SOFT = 0x1033;
    private static final int AL_REMIX_UNMATCHED_SOFT = 0x0002;

    @Shadow @Final private int source;

    @ModifyExpressionValue(
            method = "attachBufferStream",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/audio/Channel;calculateBufferSize(Ljavax/sound/sampled/AudioFormat;I)I"),
            require = 0)
    private int cuemymusic$shortBuffers(int bytes, @Local(argsOnly = true) AudioStream stream) {
        return stream instanceof CueStream ? (bytes / 4) & ~7 : bytes;
    }

    @Inject(method = "attachBufferStream", at = @At("TAIL"))
    private void cuemymusic$directChannels(AudioStream stream, CallbackInfo ci) {
        if (!(stream instanceof CueStream) || stream.getFormat().getChannels() != 2) return;
        if (!AL10.alIsExtensionPresent("AL_SOFT_direct_channels")) return;
        int mode = AL10.alIsExtensionPresent("AL_SOFT_direct_channels_remix") ? AL_REMIX_UNMATCHED_SOFT : AL10.AL_TRUE;
        AL10.alSourcei(source, AL_DIRECT_CHANNELS_SOFT, mode);
    }
}
