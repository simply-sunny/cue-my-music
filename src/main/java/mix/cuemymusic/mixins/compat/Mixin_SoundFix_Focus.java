package mix.cuemymusic.mixins.compat;

//? if = 1.8.9 {
/*import java.util.Map;

import io.github.moehreag.soundfix.b3d_audio.Channel;
import io.github.moehreag.soundfix.sounds.ChannelAccess;
import mix.cuemymusic.client.player.Efx;
import mix.cuemymusic.client.player.Focus;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.sound.instance.SoundInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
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

    @Shadow @Final private ChannelAccess channelAccess;

    @Unique private long cuemymusic$applied;

    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private void cuemymusic$updateFocusGain(boolean paused, CallbackInfo ci) {
        cuemymusic$apply();
    }

    // The game stops ticking sound while it is paused but still moves the listener every frame.
    @Inject(method = "updateSource", at = @At("HEAD"), remap = false)
    private void cuemymusic$updateWhilePaused(CallbackInfo ci) {
        if (System.nanoTime() - cuemymusic$applied < 100_000_000L) return;
        cuemymusic$apply();
        // Keeps the song's buffers filled.
        channelAccess.scheduleTick();
    }

    // The pause menu pauses every sound. Music keeps playing there, as it does on newer versions.
    @Inject(method = "pause", at = @At("TAIL"), remap = false)
    private void cuemymusic$keepMusicPlaying(CallbackInfo ci) {
        instanceToChannel.forEach((sound, handle) -> {
            if (sound instanceof TrackSound) handle.execute(Channel::unpause);
        });
    }

    @Unique
    private void cuemymusic$apply() {
        cuemymusic$applied = System.nanoTime();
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
