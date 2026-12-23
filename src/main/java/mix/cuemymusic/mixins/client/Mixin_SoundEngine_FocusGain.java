package mix.cuemymusic.mixins.client;

import java.util.Map;

import mix.cuemymusic.client.player.*;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
//? if = 1.8.9 {
/*import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.ListenerTransform;
import net.minecraft.client.resources.sounds.Sound;*/
//?}
import org.spongepowered.asm.mixin.*;
//? if > 1.8.9
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_FocusGain {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    //? if > 1.8.9 {
    @Invoker("calculateVolume")
    public abstract float cuemymusic$volume(SoundInstance sound);
    //?} else {
    /*@Shadow @Final private Map<SoundInstance, Sound> instanceToSound;

    @Shadow protected abstract float calculateVolume(SoundInstance sound, Sound song);

    @Unique
    private float cuemymusic$volume(SoundInstance sound) {
        return calculateVolume(sound, instanceToSound.get(sound));
    }*/
    //?}

    @Inject(method = "tick", at = @At("TAIL"))
    private void cuemymusic$updateFocusGain(boolean paused, CallbackInfo ci) {
        Focus.INSTANCE.tick();
        instanceToChannel.forEach((sound, handle) -> {
            if (sound instanceof TrackSound track) {
                TrackSound.keepFed(track, handle);
                track.engineVolume = cuemymusic$volume(sound);
                float volume = track.engineVolume * track.fadeGain();
                handle.execute(channel -> channel.setVolume(volume));
            }
        });
        //? if = 1.8.9
        //cuemymusic$ticked = System.nanoTime();
    }

    //? if = 1.8.9 {
    /*@Unique private long cuemymusic$ticked;

    @Shadow public abstract void tick(boolean paused);

    // a paused game stops ticking sound here but still moves the listener every frame
    @Inject(method = "updateSource", at = @At("HEAD"))
    private void cuemymusic$tickWhilePaused(ListenerTransform transform, CallbackInfo ci) {
        if (System.nanoTime() - cuemymusic$ticked > 100_000_000L) tick(true);
    }

    // the pause menu pauses every sound here, newer versions leave music playing
    @Inject(method = "pause", at = @At("TAIL"))
    private void cuemymusic$keepMusicPlaying(CallbackInfo ci) {
        instanceToChannel.forEach((sound, handle) -> {
            if (sound instanceof TrackSound) handle.execute(Channel::unpause);
        });
    }*/
    //?}
}
