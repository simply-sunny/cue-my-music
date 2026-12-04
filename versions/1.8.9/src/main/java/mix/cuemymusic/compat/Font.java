package mix.cuemymusic.compat;

import java.util.List;

import net.minecraft.client.render.TextRenderer;

/** The game's font, with the newer game's names for what the player measures. */
public final class Font {
    public final int lineHeight = 9;
    private final TextRenderer renderer;

    public Font(TextRenderer renderer) {
        this.renderer = renderer;
    }

    public TextRenderer renderer() {
        return renderer;
    }

    public int width(String text) {
        return renderer.getWidth(text);
    }

    public int width(Component text) {
        return renderer.getWidth(text.getString());
    }

    /** The longest start of {@code text} that fits in {@code width}. */
    public String plainSubstrByWidth(String text, int width) {
        return renderer.trim(text, width);
    }

    public List<String> split(String text, int width) {
        return renderer.split(text, Math.max(1, width));
    }

    public int wordWrapHeight(String text, int width) {
        return split(text, width).size() * lineHeight;
    }

    public int wordWrapHeight(Component text, int width) {
        return wordWrapHeight(text.getString(), width);
    }
}
