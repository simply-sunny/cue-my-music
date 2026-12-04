package mix.cuemymusic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;

import net.minecraft.client.Minecraft;

import mix.cuemymusic.compat.Component;
import mix.cuemymusic.compat.Toasts;

/**
 * Where music plays: the computer's output devices, the one playing now, and switching between them
 * from the player, as in the newer game. 1.8.9 has no Device option and plays the player's songs on
 * their own audio line ({@link MusicOut}), so picking a device moves the music, and the game's other
 * sounds stay on the system's device. The song carries on from the same place. Each device keeps its
 * own EQ, applied on switching, and the music pauses when the device it was on disconnects, so
 * headphones coming off don't put it on the speakers.
 */
public final class Devices {
    /** What OpenAL Soft puts before a device's name in some versions. */
    private static final String PREFIX = "OpenAL Soft on ";
    /** How often the device list is read again, and checked for one that's gone. */
    private static final long CHECK_NANOS = 1_000_000_000L;

    private static String lastDevice;
    private static CueConfig.DeviceEq lastEq;
    private static List<String> devices = List.of();
    private static String systemDevice;
    private static long checked;

    private Devices() {
    }

    /** Every output device, the one playing now first. */
    public static List<String> all() {
        refresh(false);
        List<String> out = new ArrayList<>();
        String now = current();
        if (now != null) out.add(now);
        for (String d : devices) {
            if (!out.contains(d)) out.add(d);
        }
        return out;
    }

    /** The device music plays on now: the one picked, or the system's. Null if neither is known. */
    public static String current() {
        refresh(false);
        String picked = CueConfig.INSTANCE.musicDevice;
        if (picked != null && !picked.isEmpty()) return picked;
        return systemDevice;
    }

    /** A device's name as the player reads it, without OpenAL's prefix. */
    public static String display(String device) {
        if (device == null) return "";
        return device.startsWith(PREFIX) ? device.substring(PREFIX.length()) : device;
    }

    /** True while music follows the system's default device. */
    public static boolean followsSystem() {
        String picked = CueConfig.INSTANCE.musicDevice;
        return picked == null || picked.isEmpty();
    }

    /** Plays on {@code device} from now on: the song carries on from where it is. */
    public static void use(String device) {
        CueConfig cfg = CueConfig.INSTANCE;
        if (device.equals(cfg.musicDevice)) return;
        cfg.musicDevice = device;
        cfg.save();
        CuePlayer.INSTANCE.deviceChanged();
        CueScreen.notice(Component.translatable("cuemymusic.device.switched", display(device)).getString());
    }

    /** Back to the system's default device, wherever that goes. */
    public static void followSystem() {
        if (followsSystem()) return;
        CueConfig cfg = CueConfig.INSTANCE;
        cfg.musicDevice = "";
        cfg.save();
        CuePlayer.INSTANCE.deviceChanged();
        CueScreen.notice(Component.translatable("cuemymusic.device.following").getString());
    }

    /**
     * An audio line for music on the device it plays on now: the one picked, or the system's when
     * it follows the system or the one picked can't be opened.
     */
    static SourceDataLine line(AudioFormat format) throws LineUnavailableException {
        String picked = CueConfig.INSTANCE.musicDevice;
        if (picked != null && !picked.isEmpty()) {
            for (Mixer.Info info : AudioSystem.getMixerInfo()) {
                if (!info.getName().equals(picked)) continue;
                try {
                    return AudioSystem.getSourceDataLine(format, info);
                } catch (IllegalArgumentException e) {
                    // The device's microphone or its port, which share its name: on to its output.
                }
            }
        }
        return AudioSystem.getSourceDataLine(format);
    }

    /**
     * The device music was playing on has gone: unplugged, or its Bluetooth dropped. With pause on
     * disconnect set, the song pauses, so it doesn't play out loud from the next device.
     */
    private static void lost(String device) {
        CueConfig cfg = CueConfig.INSTANCE;
        if (cfg.vanilla || !cfg.pauseWhenDeviceGoes) return;
        CuePlayer player = CuePlayer.INSTANCE;
        if (!player.isPlaying()) return;
        player.togglePause();
        String title = Component.translatable("cuemymusic.device.lost", display(device)).getString();
        if (Minecraft.getInstance().screen instanceof CueScreen) {
            CueScreen.notice(title);
        } else {
            Toasts.add(title, Component.translatable("cuemymusic.device.lost.line").getString());
        }
    }

    /**
     * Each tick: the devices are read again once a second, and a device that's gone is let go of.
     * The EQ follows the device: on a new device, its own EQ is applied where it has one; where it
     * hasn't, it takes the EQ as it is. A change to the EQ is kept for the device playing.
     */
    public static void tick() {
        refresh(true);
        String now = current();
        if (now == null) return;
        OutsideAudio.device(followsSystem() ? "" : now);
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

    /** Reads the devices again if a second has passed; with {@code check}, lets go of a device that's gone. */
    private static void refresh(boolean check) {
        long now = System.nanoTime();
        if (checked != 0 && now - checked < CHECK_NANOS) return;
        checked = now;
        String wasSystem = systemDevice;
        devices = outputs();
        systemDevice = systemDevice();
        if (!check) return;
        CueConfig cfg = CueConfig.INSTANCE;
        String picked = cfg.musicDevice;
        if (picked != null && !picked.isEmpty() && !devices.contains(picked)) {
            // The device picked is gone: music goes back to the system's, as the newer game does.
            lost(picked);
            cfg.musicDevice = "";
            cfg.save();
            CuePlayer.INSTANCE.deviceChanged();
        } else if (followsSystem() && wasSystem != null && systemDevice != null && !wasSystem.equals(systemDevice)) {
            // The system's device changed: music follows it, unless the old one went and the song pauses.
            if (!devices.contains(wasSystem)) lost(wasSystem);
            CuePlayer.INSTANCE.deviceChanged();
        }
    }

    /** The computer's output devices that can play music, by name. */
    private static List<String> outputs() {
        List<String> out = new ArrayList<>();
        for (Mixer.Info info : AudioSystem.getMixerInfo()) {
            String name = info.getName();
            String lower = name.toLowerCase(Locale.ROOT);
            // Stand-ins for the system's device and volume ports aren't devices of their own.
            if (lower.startsWith("default") || lower.startsWith("port ") || lower.equals("primary sound driver")) continue;
            try {
                if (AudioSystem.getMixer(info).isLineSupported(new javax.sound.sampled.Line.Info(SourceDataLine.class)) && !out.contains(name)) {
                    out.add(name);
                }
            } catch (RuntimeException ignored) {
                // A device that can't be asked isn't one to play on.
            }
        }
        return out;
    }

    /** The system's default output device, by name, as OpenAL reports it; null if it can't say. */
    private static String systemDevice() {
        try {
            if (!org.lwjgl.openal.AL.isCreated()) return null;
            String name = org.lwjgl.openal.ALC10.alcGetString(null, org.lwjgl.openal.ALC11.ALC_DEFAULT_ALL_DEVICES_SPECIFIER);
            return name == null || name.isEmpty() ? null : display(name);
        } catch (Throwable e) {
            return null;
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
