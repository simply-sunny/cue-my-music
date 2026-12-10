package mix.cuemymusic.mixins.client;

//? if > 1.8.9 {
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.audio.Channel;
import mix.cuemymusic.client.player.CueStream;
import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Music goes straight to the left and right speakers. With spatial audio on (Directional Audio on
 * AirPods, or any HRTF output), OpenAL otherwise plays a stereo source through two virtual speakers
 * in front of the head, which makes full-range songs sound hollow. Sound effects keep their 3D sound.
 */
@Mixin(Channel.class)
abstract class Mixin_Channel_DirectChannels {
    // AL_SOFT_direct_channels and AL_SOFT_direct_channels_remix.
    private static final int AL_DIRECT_CHANNELS_SOFT = 0x1033;
    private static final int AL_REMIX_UNMATCHED_SOFT = 0x0002;

    @Shadow @Final private int source;

    // The game queues four buffers of a second each, so a pitch or speed change is heard four seconds late.
    // Quarter-second buffers make that one second; shorter ones starve the stream and the music glitches.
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
        // Remix, where there's an extension for it, mixes channels the output lacks (a mono device) instead of dropping them.
        int mode = AL10.alIsExtensionPresent("AL_SOFT_direct_channels_remix") ? AL_REMIX_UNMATCHED_SOFT : AL10.AL_TRUE;
        AL10.alSourcei(source, AL_DIRECT_CHANNELS_SOFT, mode);
    }
}
//?}
