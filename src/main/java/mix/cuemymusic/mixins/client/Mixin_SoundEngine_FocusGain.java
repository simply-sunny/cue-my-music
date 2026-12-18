package mix.cuemymusic.mixins.client;

import java.util.Map;

import mix.cuemymusic.client.player.*;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.*;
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
        instanceToChannel.forEach((sound, handle) -> {
            if (sound instanceof TrackSound track) {
                TrackSound.keepFed(track, handle);
                track.engineVolume = cuemymusic$volume(sound);
                float volume = track.engineVolume * track.fadeGain();
                handle.execute(channel -> {
                    channel.setVolume(volume);
                    channel.setPitch(pitch);
                    Efx.apply(((Accessor_Channel) channel).cuemymusic$source(), highGain);
                });
            }
        });
    }
}
