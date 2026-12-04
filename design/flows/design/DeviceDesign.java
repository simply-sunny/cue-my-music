package design;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import mix.cuemymusic.CueScreen;
import screencapture.Capture;

/**
 * Design only, for the board: the player with a device button in its bar, as design/OUTPUT_DEVICE.md
 * plans. The real player draws everything; this draws the button and its list over it, after the bar.
 */
final class DeviceDesign extends Screen {
    static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000, DIM = 0xFFB3B3B3, FAINT = 0xFF6A6A6A, GREEN = 0xFF1ED760;
    static final int MENU_BG = 0xFF282828, LINE = 0xFF3A3A3A, HOVER = 0xFF3E3E3E;

    /** An output device, as the system names it, and the EQ preset it keeps. */
    record Device(String name, boolean headphones, String eq) {
    }

    final CueScreen inner = new CueScreen(null);
    final List<Device> devices = new ArrayList<>();
    /** Where music plays, and where game sounds play when music has its own device. */
    int music, game;
    boolean open, followSystem = true, pauseOnUnplug = true, ownDevice;
    private final List<int[]> boxes = new ArrayList<>();
    /** The device button, where it was last drawn, in the player's own scale. */
    private int[] button;
    private final List<Runnable> runs = new ArrayList<>();

    DeviceDesign() {
        super(Component.literal("Cue My Music"));
        devices.addAll(systemDevices());
    }

    @Override
    protected void init() {
        inner.init(width, height);
    }

    @Override
    public void resize(int w, int h) {
        super.resize(w, h);
        inner.resize(w, h);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        inner.extractBackground(g, mouseX, mouseY, a);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        inner.extractRenderState(g, mouseX, mouseY, a);
        float f = scale();
        g.pose().pushMatrix();
        g.pose().scale(f, f);
        boxes.clear();
        runs.clear();
        bar(g, (int) (mouseX / f), (int) (mouseY / f));
        g.pose().popMatrix();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        float f = scale();
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (e.x() / f >= b[0] && e.x() / f < b[2] && e.y() / f >= b[1] && e.y() / f < b[3]) {
                runs.get(i).run();
                return true;
            }
        }
        if (open) {
            open = false;
            return true;
        }
        return inner.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        return inner.mouseReleased(e);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        return inner.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        return inner.mouseScrolled(x, y, h, v);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        return inner.keyPressed(e);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ the bar

    /** The real device button in the bar; this draws only the list over it, with the toggle that isn't built. */
    private void bar(GuiGraphicsExtractor g, int mx, int my) {
        int[] b = deviceButton();
        if (b == null) return;
        click(b[0], b[1], b[2], b[3], () -> open = !open);
        button = b;
        if (open) list(g, b[0] + 7, b[1] - 4, mx, my);
    }

    /** The devices, above the button: where music plays now, the others a click away, and how it switches. */
    private void list(GuiGraphicsExtractor g, int anchorX, int bottom, int mx, int my) {
        Font font = this.font;
        int w = 220, rowH = 26, toggleH = 20;
        int h = 10 + 12 + rowH + 4 + 12 + (devices.size() - 1) * rowH + 8 + 3 * toggleH + (ownDevice ? 14 : 0) + 8;
        int x1 = Math.min(inner.width - 4, anchorX + 30), x0 = x1 - w, y0 = bottom - h;
        g.fill(x0 - 1, y0 - 1, x1 + 1, bottom + 1, LINE);
        g.fill(x0, y0, x1, bottom, MENU_BG);
        click(x0, y0, x1, bottom, () -> {
        });
        int y = y0 + 10;
        g.text(font, ownDevice ? "Music plays on" : "Playing on", x0 + 10, y, DIM, false);
        y += 12;
        row(g, devices.get(music), true, x0, y, x1, rowH, mx, my, null);
        y += rowH + 4;
        g.text(font, "Other devices", x0 + 10, y, DIM, false);
        y += 12;
        for (int i = 0; i < devices.size(); i++) {
            if (i == music) continue;
            int pick = i;
            row(g, devices.get(i), false, x0, y, x1, rowH, mx, my, () -> {
                music = pick;
                toast("Playing on " + devices.get(pick).name());
            });
            y += rowH;
        }
        g.fill(x0 + 8, y + 3, x1 - 8, y + 4, LINE);
        y += 8;
        y = toggle(g, "Follow the system's device", followSystem, x0, y, x1, toggleH, mx, my, () -> followSystem = !followSystem);
        y = toggle(g, "Pause when headphones go", pauseOnUnplug, x0, y, x1, toggleH, mx, my, () -> pauseOnUnplug = !pauseOnUnplug);
        y = toggle(g, "Music on its own device", ownDevice, x0, y, x1, toggleH, mx, my, () -> ownDevice = !ownDevice);
        if (ownDevice) g.text(font, "Game sounds stay on " + clip(devices.get(game).name(), w - 120), x0 + 10, y + 2, FAINT, false);
    }

    private void row(GuiGraphicsExtractor g, Device d, boolean current, int x0, int y, int x1, int h, int mx, int my, Runnable pick) {
        boolean hover = pick != null && mx >= x0 + 4 && mx < x1 - 4 && my >= y && my < y + h;
        if (hover) g.fill(x0 + 4, y, x1 - 4, y + h, HOVER);
        int color = current ? GREEN : WHITE;
        deviceIcon(g, x0 + 10, y + 6, current ? GREEN : DIM);
        g.text(font, clip(d.name(), x1 - x0 - 40), x0 + 28, y + 4, color, false);
        String under = (d.headphones() ? "Headphones" : "Speakers") + " · EQ: " + d.eq();
        g.text(font, under, x0 + 28, y + 14, DIM, false);
        if (pick != null) click(x0 + 4, y, x1 - 4, y + h, pick);
    }

    private int toggle(GuiGraphicsExtractor g, String label, boolean on, int x0, int y, int x1, int h, int mx, int my, Runnable flip) {
        g.text(font, label, x0 + 10, y + 6, WHITE, false);
        int sw = 18, sx = x1 - 10 - sw, sy = y + 4;
        g.fill(sx + 1, sy, sx + sw - 1, sy + 10, on ? GREEN : 0xFF5A5A5A);
        g.fill(sx, sy + 1, sx + sw, sy + 9, on ? GREEN : 0xFF5A5A5A);
        int kx = on ? sx + sw - 9 : sx + 1;
        g.fill(kx, sy + 1, kx + 8, sy + 9, on ? BLACK : WHITE);
        click(x0 + 4, y, x1 - 4, y + h, flip);
        return y + h;
    }

    /** A speaker with a small screen on top, as Spotify's devices button. */
    static void deviceIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x, y, x + 9, y + 1, color);
        g.fill(x, y + 12, x + 9, y + 13, color);
        g.fill(x, y, x + 1, y + 13, color);
        g.fill(x + 8, y, x + 9, y + 13, color);
        g.fill(x + 4, y + 2, x + 5, y + 3, color);
        g.fill(x + 3, y + 6, x + 6, y + 7, color);
        g.fill(x + 2, y + 7, x + 3, y + 10, color);
        g.fill(x + 6, y + 7, x + 7, y + 10, color);
        g.fill(x + 3, y + 10, x + 6, y + 11, color);
    }

    /** The device button on screen, for a flow's step to point at. */
    double[] buttonSpot() {
        float f = scale();
        return new double[] {button[0] * f, button[1] * f, button[2] * f, button[3] * f};
    }

    // ------------------------------------------------------------------ helpers

    private void click(int x0, int y0, int x1, int y1, Runnable run) {
        boxes.add(new int[] {x0, y0, x1, y1});
        runs.add(run);
    }

    /** The bar's device button, among the player's clicks: the 13-wide button furthest right, left of the volume. */
    private int[] deviceButton() {
        try {
            int barTop = (int) Capture.get(inner, "centerY1");
            int[] best = null;
            for (Object h : (List<?>) Capture.get(inner, "hits")) {
                int x0 = (int) Capture.get(h, "x0"), y0 = (int) Capture.get(h, "y0"), x1 = (int) Capture.get(h, "x1"), y1 = (int) Capture.get(h, "y1");
                if (y0 > barTop && x1 - x0 == 13 && y1 - y0 == 14 && (best == null || x0 > best[0])) best = new int[] {x0, y0, x1, y1};
            }
            return best;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The player's own message at the bottom of the page. */
    void toast(String text) {
        try {
            Method m = CueScreen.class.getDeclaredMethod("showToast", String.class);
            m.setAccessible(true);
            m.invoke(inner, text);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    float scale() {
        try {
            Method m = CueScreen.class.getDeclaredMethod("scale");
            m.setAccessible(true);
            return (float) m.invoke(inner);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private String clip(String s, int width) {
        if (font.width(s) <= width) return s;
        return font.plainSubstrByWidth(s, Math.max(0, width - font.width("..."))) + "...";
    }

    /** This computer's output devices, the system's default first. Speakers and headphones as a fallback. */
    static List<Device> systemDevices() {
        List<Device> out = new ArrayList<>();
        try {
            Process p = new ProcessBuilder("system_profiler", "SPAudioDataType", "-json").redirectErrorStream(true).start();
            JsonObject root = JsonParser.parseString(new String(p.getInputStream().readAllBytes())).getAsJsonObject();
            for (JsonElement top : root.getAsJsonArray("SPAudioDataType")) {
                JsonArray items = top.getAsJsonObject().getAsJsonArray("_items");
                if (items == null) continue;
                for (JsonElement e : items) {
                    JsonObject d = e.getAsJsonObject();
                    if (!d.has("coreaudio_device_output")) continue;
                    String name = d.get("_name").getAsString();
                    boolean headphones = d.has("coreaudio_device_transport")
                            && d.get("coreaudio_device_transport").getAsString().contains("bluetooth");
                    Device device = new Device(name, headphones, headphones ? "Bass Booster" : "Flat");
                    if (d.has("coreaudio_default_audio_output_device")) out.addFirst(device);
                    else out.add(device);
                }
            }
        } catch (Exception ignored) {
            // Not a Mac, or no system_profiler: the fallback below.
        }
        if (out.size() < 2) {
            out.clear();
            out.add(new Device("Speakers", false, "Flat"));
            out.add(new Device("Headphones", true, "Bass Booster"));
        }
        return out;
    }
}
