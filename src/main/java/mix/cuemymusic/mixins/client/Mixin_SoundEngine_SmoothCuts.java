package mix.cuemymusic.mixins.client;

import java.util.HashMap;
import java.util.Map;

import com.google.common.collect.Multimap;
import mix.cuemymusic.client.player.*;
//? if = 1.8.9
//import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_SmoothCuts {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Shadow @Final private Multimap<SoundSource, SoundInstance> instanceBySource;
    @Shadow @Final private ChannelAccess channelAccess;
    @Shadow @Final private Map<SoundInstance, Integer> soundDeleteTime;
    //? if = 1.8.9
    //@Shadow @Final private Map<SoundInstance, Sound> instanceToSound;
    @Unique private final Map<TrackSound, ChannelAccess.ChannelHandle> cuemymusic$kept = new HashMap<>();

    //? if > 1.8.9 {
    @Inject(method = "stop(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
    //?} else {
    /*@Inject(target = @Desc(value = "stop", args = SoundInstance.class), at = @At("HEAD"), cancellable = true)*/
    //?}
    private void cuemymusic$stop(SoundInstance instance, CallbackInfo ci) {
        if (!(instance instanceof TrackSound track)) return;
        ChannelAccess.ChannelHandle handle = instanceToChannel.get(instance);
        if (TrackSound.fadeStops && handle != null && !handle.isStopped()) {
            TrackSound.fadeOut(track, handle, TrackSound.RELOAD_FADE_NS);
            ci.cancel();
            return;
        }
        // a stop that lands before the stream attaches is a no-op in vanilla, so the stream ends itself
        track.stopped = true;
    }

    @Inject(method = "stopAll", at = @At("HEAD"))
    private void cuemymusic$keep(CallbackInfo ci) {
        if (!TrackSound.keepThroughStopAll) return;
        instanceToChannel.forEach((sound, handle) -> {
            if (sound instanceof TrackSound track && !track.stopped && !handle.isStopped()) cuemymusic$kept.put(track, handle);
        });
        // older versions stop every listed channel before clearing
        instanceToChannel.keySet().removeAll(cuemymusic$kept.keySet());
    }

    @Inject(method = "stopAll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/ChannelAccess;clear()V"))
    private void cuemymusic$detach(CallbackInfo ci) {
        ((Accessor_ChannelAccess) channelAccess).getChannels().removeAll(cuemymusic$kept.values());
    }

    @Inject(method = "stopAll", at = @At("TAIL"))
    private void cuemymusic$fade(CallbackInfo ci) {
        var channels = ((Accessor_ChannelAccess) channelAccess).getChannels();
        cuemymusic$kept.forEach((track, handle) -> {
            handle.execute(channel -> channels.add(handle));
            if (CuePlayer.INSTANCE.continues(track)) {
                instanceToChannel.put(track, handle);
                instanceBySource.put(SoundSource.MUSIC, track);
                soundDeleteTime.put(track, 0);
                //? if = 1.8.9
                //instanceToSound.put(track, track.events().get());
            } else {
                TrackSound.fadeOut(track, handle, TrackSound.TRAVEL_FADE_NS);
            }
        });
        cuemymusic$kept.clear();
    }
}
