package design;

import java.util.List;

import mix.cuemymusic.CueScreen;
import mix.cuemymusic.DeviceStage;
import screencapture.Capture;
import screencapture.Flows.Book;

/**
 * Choosing where music plays, from design/OUTPUT_DEVICE.md: the device button and its list, as
 * built. The player is drawn without a sound engine, so the computer's own devices are handed to it
 * by {@link DeviceStage}; the button, the list, switching, the EQ and the pause run the mod's code.
 * Music on its own device isn't built; {@link DeviceDesign} draws it.
 */
final class DeviceFlows {
    private static final String GROUP = "Output device";

    private DeviceFlows() {
    }

    static void define(Book book) {
        book.flow(GROUP, "See where it plays",
                "As a player, I want to see which device my music plays on, so that I know why I can't hear it.", (c, f) -> {
                    playing(c);
                    double[] button = deviceButton(c);
                    f.step("A device button in the bar, left of the volume", c.frame(), "Click the device button", button);
                    DownloadFlows.click(c, button);
                    c.move(-1, -1);
                    f.step("Where it plays now, in green, and the other devices", c.frame());
                });

        book.flow(GROUP, "Switch device",
                "As a player, I want to move my music to another device from the player, so that I don't dig through the game's sound options.", (c, f) -> {
                    List<String> devices = playing(c);
                    DownloadFlows.click(c, deviceButton(c));
                    c.move(-1, -1);
                    String other = devices.get(1);
                    f.step("The devices", c.frame(), "Click " + other, c.find(other));
                    c.click(other);
                    c.move(-1, -1);
                    f.step("The song carries on from the same place; the button turns green while it's not the usual device, and the EQ follows the device", c.frame());
                    f.note("Picking a device sets the game's own Device option, so every sound moves with the music. 1.8.9 has no Device option: there only the music moves.");
                });

        book.flow(GROUP, "Pause when headphones go",
                "As a player, I want the music to pause when my headphones disconnect, so that it doesn't suddenly play out loud.", (c, f) -> {
                    List<String> devices = playing(c);
                    DownloadFlows.click(c, deviceButton(c));
                    c.move(-1, -1);
                    String headphones = devices.getFirst();
                    f.step("Pause when headphones go, on by default", c.frame(), headphones + " disconnect");
                    DownloadFlows.click(c, deviceButton(c));
                    DeviceStage.lost();
                    c.move(-1, -1);
                    f.step("Paused, not playing from the speakers", c.frame());
                });

        book.flow("Output device, ideal", "Music on its own device",
                "As a player, I want music on one device and the game's sounds on another, so that I can stream or share a room.", (c, f) -> {
                    DeviceDesign ui = new DeviceDesign();
                    c.open(ui);
                    c.doubleClick("Feather");
                    c.move(-1, -1);
                    c.frame();
                    c.frame();
                    ui.open = true;
                    c.move(-1, -1);
                    f.step("The devices", c.frame(), "Click Music on its own device", c.find("Music on its own device"));
                    c.click("Music on its own device");
                    c.move(-1, -1);
                    String other = ui.devices.get(1).name();
                    f.step("Music can go elsewhere; game sounds stay", c.frame(), "Click " + other, c.find(other));
                    c.click(other);
                    c.move(-1, -1);
                    f.step("Music on " + other + ", the game on " + ui.devices.getFirst().name(), c.frame());
                    f.note("Not built: needs a second audio device opened just for music. See OUTPUT_DEVICE.md.");
                });
    }

    /** The player with a song playing, so the bar shows, and this computer's devices, the default first. Returns their names. */
    private static List<String> playing(Capture c) throws Exception {
        List<String> names = DeviceDesign.systemDevices().stream().map(DeviceDesign.Device::name).toList();
        DeviceStage.devices(names);
        c.open(new CueScreen(null));
        c.doubleClick("Feather");
        c.move(-1, -1);
        c.frame();
        DeviceStage.streamStarted();
        c.frame();
        return names;
    }

    /** The device button on screen: the bar's 13-wide button furthest right, left of the volume. */
    private static double[] deviceButton(Capture c) throws Exception {
        float s = DownloadFlows.scale(c);
        int barTop = (int) Capture.get(c.screen(), "centerY1");
        double best = -1;
        double[] out = null;
        for (Object h : (List<?>) Capture.get(c.screen(), "hits")) {
            int x0 = (int) Capture.get(h, "x0"), y0 = (int) Capture.get(h, "y0"), x1 = (int) Capture.get(h, "x1"), y1 = (int) Capture.get(h, "y1");
            if (y0 > barTop && x1 - x0 == 13 && y1 - y0 == 14 && x0 > best) {
                best = x0;
                out = new double[] {x0 * s, y0 * s, x1 * s, y1 * s};
            }
        }
        if (out == null) throw new IllegalStateException("No device button in the bar");
        return out;
    }
}
