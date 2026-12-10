package mix.cuemymusic.mixins.compat;

//? if = 1.8.9 {
/*import java.util.Map;

import io.github.moehreag.soundfix.sounds.ChannelAccess;
import mix.cuemymusic.client.player.Efx;
import mix.cuemymusic.client.player.Focus;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.sound.instance.SoundInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// SoundFix replaces the sound engine, so the focus, portal and muffle effects hook its tick instead of the game's.
@Pseudo
@Mixin(targets = "io.github.moehreag.soundfix.sounds.SoundEngine", remap = false)
abstract class Mixin_SoundFix_Focus {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    // Recomputes and applies the volume; SoundFix's own volume maths differs between its versions.
    @Shadow public abstract void setVolume(SoundInstance sound, float multiplier);

    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private void cuemymusic$updateFocusGain(boolean paused, CallbackInfo ci) {
        Focus.INSTANCE.tick();
        float highGain = Focus.INSTANCE.getHighGain();
        float pitch = Focus.INSTANCE.getPitch();
        instanceToChannel.forEach((sound, handle) -> {
            if (sound instanceof TrackSound) {
                setVolume(sound, 1f);
                handle.execute(channel -> {
                    channel.setPitch(pitch);
                    Efx.apply(((Accessor_SoundFix_Channel) channel).cuemymusic$source(), highGain);
                });
            }
        });
    }
}*/
//?}
