package mix.cuemymusic.mixins.client;

import java.util.Map;

import mix.cuemymusic.client.player.Efx;
import mix.cuemymusic.client.player.Focus;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_FocusGain {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Invoker("calculateVolume")
    public abstract float cuemymusic$volume(SoundInstance sound);

    @Inject(method = "tick", at = @At("TAIL"))
    private void cuemymusic$updateFocusGain(boolean paused, CallbackInfo ci) {
        Focus.INSTANCE.tick();
        float highGain = Focus.INSTANCE.getHighGain();
        float pitch = Focus.INSTANCE.getPitch();
        // Music keeps streaming while paused, but vanilla only cleans up stopped channels.
        instanceToChannel.forEach((sound, handle) -> {
            if (sound instanceof TrackSound) {
                float volume = cuemymusic$volume(sound);
                handle.execute(channel -> {
                    channel.setVolume(volume);
                    channel.setPitch(pitch);
                    Efx.apply(((Accessor_Channel) channel).cuemymusic$source(), highGain);
                });
            }
        });
    }
}
