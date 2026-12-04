package mix.cuemymusic.compat;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;

/**
 * The newer game's system toast, which 1.8.9 doesn't have: a title and a line at the top right, over
 * the game and any screen, sliding in and out, for five seconds. Toasts that come together stack down.
 */
public final class Toasts {
    private static final long SHOWN_MS = 5000, SLIDE_MS = 600;
    private static final int HEIGHT = 32, MAX_SHOWN = 5;

    private record Toast(String title, String line, long[] since) {
    }

    private static final List<Toast> TOASTS = new ArrayList<>();

    private Toasts() {
    }

    /** Shows a toast. From any thread: it's drawn on the client thread. */
    public static void add(String title, String line) {
        synchronized (TOASTS) {
            TOASTS.add(new Toast(title, line, new long[] {-1}));
        }
    }

    /** Draws the toasts showing now. Called after the game and its screen have drawn. */
    public static void render() {
        List<Toast> shown;
        synchronized (TOASTS) {
            if (TOASTS.isEmpty()) return;
            shown = new ArrayList<>(TOASTS.subList(0, Math.min(MAX_SHOWN, TOASTS.size())));
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = new Font(mc.textRenderer);
        Window window = new Window(mc);
        GuiGraphicsExtractor g = new GuiGraphicsExtractor(window.getWidth(), window.getHeight());
        long now = System.currentTimeMillis();
        for (int i = 0; i < shown.size(); i++) {
            Toast t = shown.get(i);
            if (t.since()[0] < 0) t.since()[0] = now;
            long age = now - t.since()[0];
            if (age > SHOWN_MS) {
                synchronized (TOASTS) {
                    TOASTS.remove(t);
                }
                continue;
            }
            // Slides in from the right, and back out at the end.
            double in = Math.min(1, age / (double) SLIDE_MS), out = Math.min(1, (SHOWN_MS - age) / (double) SLIDE_MS);
            double visible = Math.min(in, out);
            int w = Math.max(160, 30 + Math.max(font.width(t.title()), font.width(t.line())));
            int x = g.guiWidth() - (int) Math.round(w * visible), y = i * HEIGHT;
            draw(g, font, t, x, y, w);
        }
    }

    /** As the newer game's system toast: a dark blue box with a light edge, a yellow mark, a yellow title and a white line. */
    private static void draw(GuiGraphicsExtractor g, Font font, Toast t, int x, int y, int w) {
        g.fill(x, y, x + w, y + HEIGHT, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + HEIGHT - 1, 0xFF2F5D7C);
        g.fill(x + 3, y + 3, x + w - 3, y + HEIGHT - 3, 0xFF0A2B4C);
        // The mark: an exclamation point.
        g.fill(x + 7, y + 7, x + 10, y + 19, 0xFFE8D800);
        g.fill(x + 7, y + 21, x + 10, y + 24, 0xFFE8D800);
        g.text(font, t.title(), x + 18, y + 7, 0xFFFFFF00, false);
        g.text(font, t.line(), x + 18, y + 18, 0xFFFFFFFF, false);
    }
}
