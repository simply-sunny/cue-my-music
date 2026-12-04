package mix.cuemymusic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.platform.GlStateManager;

import mix.cuemymusic.compat.GuiGraphicsExtractor;
import mix.cuemymusic.compat.Identifier;
import mix.cuemymusic.compat.RenderPipelines;

/** A square button with the music note, opening the player over the screen it's on. */
public final class MusicButton extends ButtonWidget {
    private static final Identifier ICON = Identifier.fromNamespaceAndPath(CueMyMusicClient.MODID, "music");
    private final Screen screen;

    public MusicButton(int x, int y, Screen screen) {
        super(0xC0E, x, y, 20, 20, "");
        this.screen = screen;
    }

    @Override
    public void render(Minecraft minecraft, int mouseX, int mouseY) {
        super.render(minecraft, mouseX, mouseY);
        if (!visible) return;
        GlStateManager.color4f(1, 1, 1, 1);
        new GuiGraphicsExtractor(screen.width, screen.height).blitSprite(RenderPipelines.GUI_TEXTURED, ICON, x + 2, y + 2, 16, 16);
    }

    @Override
    public boolean mouseClicked(Minecraft minecraft, int mouseX, int mouseY) {
        if (!super.mouseClicked(minecraft, mouseX, mouseY)) return false;
        CueMyMusicClient.openPlayer(screen);
        return true;
    }
}
