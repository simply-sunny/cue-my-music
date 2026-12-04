package mix.cuemymusic.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;

/** The window's GUI scale, as the game works it out. */
public final class Windows {
    private Windows() {
    }

    /** The GUI scale the game draws at now. */
    public static int guiScale() {
        return new Window(Minecraft.getInstance()).getScale();
    }

    /** The biggest GUI scale the window takes: the game's Auto. */
    public static int maxScale() {
        Minecraft mc = Minecraft.getInstance();
        int s = 1;
        while (mc.width / (s + 1) >= 320 && mc.height / (s + 1) >= 240) s++;
        if (mc.isUnicode() && s % 2 != 0 && s != 1) s--;
        return s;
    }
}
