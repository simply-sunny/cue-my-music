package mix.cuemymusic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.network.chat.Component;

import mix.cuemymusic.mixin.SoundEngineAccessor;
import mix.cuemymusic.mixin.SoundManagerAccessor;

/**
 * Where music plays: the computer's output devices, the one playing now, and switching between them
 * from the player. Picking one sets the game's own Device option, so every sound moves with the
 * music and the song carries on from the same place through the engine's restart. Each device keeps
 * its own EQ, applied on switching, and the music pauses when the device it was on disconnects, so
 * headphones coming off don't put it on the speakers.
 */
public final class Devices {
    /** What the game puts before every device's name. */
    private static final String PREFIX = "OpenAL Soft on ";

    private static String lastDevice;
    private static CueConfig.DeviceEq lastEq;
    /** Devices to show in place of the computer's, where there's no sound engine, as when the player is drawn for its board; null for the real ones. */
    static List<String> stubDevices;
    static String stubCurrent;
    static boolean stubFollows = true;

    private Devices() {
    }

    /** Every output device, as the game names them, the one playing now first. */
    public static List<String> all() {
        List<String> out = new ArrayList<>();
        if (stubDevices != null) {
            out.add(stubCurrent);
            for (String d : stubDevices) if (!out.contains(d)) out.add(d);
            return out;
        }
        String now = current();
        if (now != null) out.add(now);
        for (String d : Minecraft.getInstance().getSoundManager().getAvailableSoundDevices()) {
            if (!out.contains(d)) out.add(d);
        }
        return out;
    }

    /** The device music plays on now, or null before the sound engine is up. */
    public static String current() {
        if (stubDevices != null) return stubCurrent;
        try {
            SoundEngine engine = ((SoundManagerAccessor) Minecraft.getInstance().getSoundManager()).cuemymusic$soundEngine();
            String name = ((SoundEngineAccessor) engine).cuemymusic$library().currentDeviceName();
            return name == null || name.isEmpty() ? null : name;
        } catch (RuntimeException e) {
            // No sound engine yet, or none at all, as when the player is drawn outside the game.
            return null;
        }
    }

    /** A device's name as the player reads it, without the game's prefix. */
    public static String display(String device) {
        if (device == null) return "";
        return device.startsWith(PREFIX) ? device.substring(PREFIX.length()) : device;
    }

    /** True while music follows the system's default device, as the game does unless told a device. */
    public static boolean followsSystem() {
        if (stubDevices != null) return stubFollows;
        return Options.isSoundDeviceDefault(Minecraft.getInstance().options.soundDevice().get());
    }

    /** Plays on {@code device} from now on, as the game's Device option: the song carries on from where it is. */
    public static void use(String device) {
        Minecraft mc = Minecraft.getInstance();
        if (stubDevices != null) {
            stubCurrent = device;
            stubFollows = false;
        } else {
            if (device.equals(mc.options.soundDevice().get())) return;
            mc.options.soundDevice().set(device);
            mc.options.save();
        }
        CueScreen.notice(Component.translatable("cuemymusic.device.switched", display(device)).getString());
    }

    /** Back to the system's default device, wherever that goes. */
    public static void followSystem() {
        Minecraft mc = Minecraft.getInstance();
        if (followsSystem()) return;
        if (stubDevices != null) {
            stubFollows = true;
            stubCurrent = stubDevices.getFirst();
        } else {
            mc.options.soundDevice().set("");
            mc.options.save();
        }
        CueScreen.notice(Component.translatable("cuemymusic.device.following").getString());
    }

    /**
     * The device music was playing on has gone: unplugged, or its Bluetooth dropped. With pause on
     * disconnect set, the song pauses before the engine moves everything to the next device, so it
     * doesn't play out loud. Called on the client thread, before the engine restarts.
     */
    public static void lost(String device) {
        CueConfig cfg = CueConfig.INSTANCE;
        if (cfg.vanilla || !cfg.pauseWhenDeviceGoes) return;
        CuePlayer player = CuePlayer.INSTANCE;
        if (!player.isPlaying()) return;
        player.togglePause();
        String title = Component.translatable("cuemymusic.device.lost", display(device)).getString();
        if (Minecraft.getInstance().gui.screen() instanceof CueScreen) {
            CueScreen.notice(title);
        } else {
            Minecraft mc = Minecraft.getInstance();
            mc.gui.toastManager().addToast(new SystemToast(SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                    Component.literal(title), Component.translatable("cuemymusic.device.lost.line")));
        }
    }

    /**
     * Each tick: the EQ follows the device. On a new device, its own EQ is applied where it has one;
     * where it hasn't, it takes the EQ as it is. A change to the EQ is kept for the device playing.
     */
    public static void tick() {
        String now = current();
        if (now == null) return;
        // Songs played outside the game, kept out of recordings, follow the device too.
        OutsideAudio.device(followsSystem() ? "" : display(now));
        CueConfig cfg = CueConfig.INSTANCE;
        CueConfig.DeviceEq live = new CueConfig.DeviceEq(cfg.eqGains, cfg.eqPreset, cfg.eqEnabled);
        if (!now.equals(lastDevice)) {
            lastDevice = now;
            CueConfig.DeviceEq saved = cfg.deviceEq.get(display(now));
            if (saved != null && !same(saved, live)) {
                cfg.eqGains = saved.gains().clone();
                cfg.eqPreset = saved.preset();
                cfg.eqEnabled = saved.enabled();
                cfg.save();
                live = saved;
            } else if (saved == null) {
                remember(now, live);
            }
            lastEq = live;
            return;
        }
        if (lastEq == null || !same(lastEq, live)) {
            remember(now, live);
            lastEq = live;
        }
    }

    /** The EQ {@code device} keeps, or null if it has none yet. */
    public static CueConfig.DeviceEq eqOf(String device) {
        return CueConfig.INSTANCE.deviceEq.get(display(device));
    }

    private static void remember(String device, CueConfig.DeviceEq eq) {
        CueConfig cfg = CueConfig.INSTANCE;
        Map<String, CueConfig.DeviceEq> next = new HashMap<>(cfg.deviceEq);
        next.put(display(device), new CueConfig.DeviceEq(eq.gains().clone(), eq.preset(), eq.enabled()));
        cfg.deviceEq = Map.copyOf(next);
        cfg.save();
    }

    private static boolean same(CueConfig.DeviceEq a, CueConfig.DeviceEq b) {
        return a.enabled() == b.enabled() && Arrays.equals(a.gains(), b.gains())
                && String.valueOf(a.preset()).equals(String.valueOf(b.preset()));
    }
}
