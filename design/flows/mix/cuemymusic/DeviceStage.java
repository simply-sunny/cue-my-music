package mix.cuemymusic;

import java.util.List;

import net.minecraft.client.resources.sounds.SoundInstance;

import mix.cuemymusic.library.Track;
import screencapture.Capture;

/**
 * For the board only: the player drawn without a sound engine has no output devices, so this gives
 * it the computer's own, as the system lists them. Everything else about devices runs the mod's code.
 */
public final class DeviceStage {
    private DeviceStage() {
    }

    /** Shows {@code devices}, the first playing and followed as the system's default. */
    public static void devices(List<String> devices) {
        Devices.stubDevices = List.copyOf(devices);
        Devices.stubCurrent = devices.getFirst();
        Devices.stubFollows = true;
    }

    /** The real devices again. */
    public static void reset() {
        Devices.stubDevices = null;
        Devices.stubCurrent = null;
        Devices.stubFollows = true;
    }

    /**
     * The song's stream has started, as the sound engine would report once it plays. The board's
     * player has no engine, so this stands in for that one call; the player's state is its own from here.
     */
    public static void streamStarted() throws Exception {
        CuePlayer player = CuePlayer.INSTANCE;
        Track t = player.current();
        SoundInstance ours = (SoundInstance) Capture.get(player, "ours");
        if (t != null && ours != null) player.streamStarted(1, t.location(), 0, ours);
    }

    /** The device playing went away, as when headphones disconnect. */
    public static void lost() {
        String was = Devices.stubCurrent;
        Devices.stubCurrent = Devices.stubDevices.size() > 1 ? Devices.stubDevices.get(1) : was;
        Devices.lost(was);
    }
}
