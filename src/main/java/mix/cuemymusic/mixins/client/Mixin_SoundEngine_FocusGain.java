package mix.cuemymusic.mixins.client;

import java.util.Map;

//? if > 1.8.9 {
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
//?} else {
/*import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;

import mix.cuemymusic.client.player.Efx;
import mix.cuemymusic.client.player.Focus;
import mix.cuemymusic.client.player.TrackSound;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundEngine;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import paulscode.sound.Library;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;
import paulscode.sound.Source;
import paulscode.sound.libraries.ChannelLWJGLOpenAL;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_FocusGain {
    private static final int AL_DIRECT_CHANNELS_SOFT = 0x1033;
    private static final int AL_REMIX_UNMATCHED_SOFT = 0x0002;
    private static final Field LIBRARY_FIELD = field(SoundSystem.class, "soundLibrary");
    private static final Field SYSTEM_FIELD = systemField();
    private static final Field SOURCES_FIELD = field(Library.class, "sourceMap");

    @Shadow @Final private Map<String, SoundInstance> eventsByChannel;
    @Shadow private Map<SoundInstance, Sound> sources;
    @Unique private final Set<Integer> cuemymusic$directApplied = new HashSet<>();

    @Invoker("getVolume")
    public abstract float cuemymusic$volume(SoundInstance sound, Sound entry, SoundCategory category);

    @Invoker("getPitch")
    public abstract float cuemymusic$pitch(SoundInstance sound, Sound entry);

    @Unique private long cuemymusic$applied;

    @Inject(method = "tick", at = @At("TAIL"))
    private void cuemymusic$updateFocusGain(CallbackInfo ci) {
        cuemymusic$apply();
    }

    // The game stops ticking sound while it is paused but still moves the listener every frame.
    @Inject(method = "update", at = @At("HEAD"))
    private void cuemymusic$updateWhilePaused(CallbackInfo ci) {
        if (System.nanoTime() - cuemymusic$applied > 100_000_000L) cuemymusic$apply();
    }

    // The pause menu pauses every sound. Music keeps playing there, as it does on newer versions.
    @Inject(method = "pause", at = @At("TAIL"))
    private void cuemymusic$keepMusicPlaying(CallbackInfo ci) {
        SoundSystem sys = soundSystem();
        if (sys == null) return;
        eventsByChannel.forEach((channel, sound) -> {
            if (sound instanceof TrackSound) sys.play(channel);
        });
    }

    @Unique
    private void cuemymusic$apply() {
        cuemymusic$applied = System.nanoTime();
        Focus.INSTANCE.tick();
        float highGain = Focus.INSTANCE.getHighGain();
        float focusPitch = Focus.INSTANCE.getPitch();
        SoundSystem sys = soundSystem();
        if (sys == null) return;
        Map<?, ?> sourceMap = sourceMap(sys);
        for (Map.Entry<String, SoundInstance> entry : eventsByChannel.entrySet()) {
            SoundInstance sound = entry.getValue();
            if (!(sound instanceof TrackSound)) continue;
            String channel = entry.getKey();
            Sound entrySound = sources.get(sound);
            float volume = cuemymusic$volume(sound, entrySound, SoundCategory.MUSIC);
            float pitch = cuemymusic$pitch(sound, entrySound) * focusPitch;
            sys.setVolume(channel, volume);
            sys.setPitch(channel, pitch);
            if (sourceMap == null) continue;
            synchronized (SoundSystemConfig.THREAD_SYNC) {
                Object srcObj = sourceMap.get(channel);
                if (srcObj instanceof Source src && src.channel instanceof ChannelLWJGLOpenAL alChannel
                        && alChannel.ALSource != null && alChannel.ALSource.capacity() > 0) {
                    int alSource = alChannel.ALSource.get(0);
                    if (alSource != 0) {
                        if (alChannel.ALformat == AL10.AL_FORMAT_STEREO16 && cuemymusic$directApplied.add(alSource)
                                && AL10.alIsExtensionPresent("AL_SOFT_direct_channels")) {
                            int mode = AL10.alIsExtensionPresent("AL_SOFT_direct_channels_remix")
                                    ? AL_REMIX_UNMATCHED_SOFT : AL10.AL_TRUE;
                            AL10.alSourcei(alSource, AL_DIRECT_CHANNELS_SOFT, mode);
                        }
                        Efx.apply(alSource, highGain);
                    }
                }
            }
        }
    }

    private SoundSystem soundSystem() {
        if (SYSTEM_FIELD == null) return null;
        try {
            return (SoundSystem) SYSTEM_FIELD.get(this);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    // Found by type, because the field's name is not the same once the game is obfuscated.
    private static Field systemField() {
        for (Field f : SoundEngine.class.getDeclaredFields()) {
            if (SoundSystem.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static Map<?, ?> sourceMap(SoundSystem sys) {
        if (LIBRARY_FIELD == null || SOURCES_FIELD == null) return null;
        try {
            Object lib = LIBRARY_FIELD.get(sys);
            if (lib == null) return null;
            return (Map<?, ?>) SOURCES_FIELD.get(lib);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Field field(Class<?> owner, String name) {
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }
}*/
//?}
