package mix.cuemymusic.compat;

import java.util.ArrayDeque;
import java.util.List;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;

/**
 * Draws the player in 1.8.9, under the newer game's names: rectangles, gradients, text, textures,
 * a transform stack and nested clipping. Every call draws at once, in order.
 */
public final class GuiGraphicsExtractor {
    private final Minecraft mc = Minecraft.getInstance();
    private final int width, height;
    private final Pose pose = new Pose();
    private final ArrayDeque<int[]> scissors = new ArrayDeque<>();

    public GuiGraphicsExtractor(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public int guiWidth() {
        return width;
    }

    public int guiHeight() {
        return height;
    }

    public Pose pose() {
        return pose;
    }

    /** Translations and scales, in GL and kept here too so clipping can be worked out in window pixels. */
    public static final class Pose {
        private final ArrayDeque<float[]> stack = new ArrayDeque<>();
        /** x' = x * scale + tx. */
        private float tx, ty, sx = 1, sy = 1;

        public void pushMatrix() {
            stack.push(new float[] {tx, ty, sx, sy});
            GlStateManager.pushMatrix();
        }

        public void popMatrix() {
            float[] s = stack.pop();
            tx = s[0];
            ty = s[1];
            sx = s[2];
            sy = s[3];
            GlStateManager.popMatrix();
        }

        public void translate(float x, float y) {
            tx += x * sx;
            ty += y * sy;
            GlStateManager.translatef(x, y, 0);
        }

        public void scale(float x, float y) {
            sx *= x;
            sy *= y;
            GlStateManager.scalef(x, y, 1);
        }

        float x(float x) {
            return x * sx + tx;
        }

        float y(float y) {
            return y * sy + ty;
        }
    }

    public void fill(int x0, int y0, int x1, int y1, int color) {
        if (x0 == x1 || y0 == y1 || (color >>> 24) == 0) return;
        GuiElement.fill(x0, y0, x1, y1, color);
    }

    public void fillGradient(int x0, int y0, int x1, int y1, int top, int bottom) {
        GlStateManager.disableTexture();
        GlStateManager.enableBlend();
        GlStateManager.disableAlphaTest();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        Tesselator t = Tesselator.getInstance();
        BufferBuilder b = t.getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
        b.vertex(x1, y0, 0).color(r(top), g(top), bl(top), a(top)).nextVertex();
        b.vertex(x0, y0, 0).color(r(top), g(top), bl(top), a(top)).nextVertex();
        b.vertex(x0, y1, 0).color(r(bottom), g(bottom), bl(bottom), a(bottom)).nextVertex();
        b.vertex(x1, y1, 0).color(r(bottom), g(bottom), bl(bottom), a(bottom)).nextVertex();
        t.end();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.disableBlend();
        GlStateManager.enableAlphaTest();
        GlStateManager.enableTexture();
    }

    private static float a(int c) {
        return (c >>> 24) / 255f;
    }

    private static float r(int c) {
        return (c >> 16 & 0xFF) / 255f;
    }

    private static float g(int c) {
        return (c >> 8 & 0xFF) / 255f;
    }

    private static float bl(int c) {
        return (c & 0xFF) / 255f;
    }

    /** Text with nothing fainter than the game draws: 1.8.9 treats a near-zero alpha as opaque. */
    public void text(Font font, String text, int x, int y, int color, boolean shadow) {
        if ((color >>> 24) < 5 || text.isEmpty()) return;
        GlStateManager.enableBlend();
        font.renderer().draw(text, x, y, color, shadow);
        GlStateManager.disableBlend();
    }

    /** A text and the parts after it, each in its own colour where it has one. */
    public void text(Font font, Component text, int x, int y, int color, boolean shadow) {
        int at = x;
        at = part(font, text, at, y, color, shadow);
        for (Component s : text.siblings()) at = part(font, s, at, y, s.color() >= 0 ? (color & 0xFF000000) | s.color() : color, shadow);
    }

    private int part(Font font, Component c, int x, int y, int color, boolean shadow) {
        String own = c.own();
        int shown = c.color() >= 0 ? (color & 0xFF000000) | c.color() : color;
        text(font, own, x, y, shown, shadow);
        return x + font.width(own);
    }

    public void textWithWordWrap(Font font, Component text, int x, int y, int width, int color, boolean shadow) {
        textWithWordWrap(font, text.getString(), x, y, width, color, shadow);
    }

    public void textWithWordWrap(Font font, String text, int x, int y, int width, int color, boolean shadow) {
        List<String> lines = font.split(text, width);
        for (int i = 0; i < lines.size(); i++) text(font, lines.get(i), x, y + i * font.lineHeight, color, shadow);
    }

    /**
     * Part of a texture: {@code width} by {@code height} on screen, from the {@code regionWidth} by
     * {@code regionHeight} at {@code u, v} of a {@code textureWidth} by {@code textureHeight} texture.
     */
    public void blit(RenderPipelines pipeline, Identifier texture, int x, int y, float u, float v, int width, int height,
            int regionWidth, int regionHeight, int textureWidth, int textureHeight) {
        mc.getTextureManager().bind(Textures.mc(texture));
        GlStateManager.color4f(1, 1, 1, 1);
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GuiElement.drawTexture(x, y, u, v, regionWidth, regionHeight, width, height, textureWidth, textureHeight);
        GlStateManager.disableBlend();
    }

    public void blit(RenderPipelines pipeline, Identifier texture, int x, int y, float u, float v, int width, int height,
            int textureWidth, int textureHeight) {
        blit(pipeline, texture, x, y, u, v, width, height, width, height, textureWidth, textureHeight);
    }

    /** A GUI sprite, from the texture 1.8.9 keeps it in. */
    public void blitSprite(RenderPipelines pipeline, Identifier sprite, int x, int y, int width, int height) {
        Textures.Sprite s = Textures.sprite(sprite);
        blit(pipeline, s.texture(), x, y, s.u(), s.v(), width, height, s.width(), s.height(), s.textureWidth(), s.textureHeight());
    }

    /** Clips what's drawn to the rectangle, within any clip already set. */
    public void enableScissor(int x0, int y0, int x1, int y1) {
        int[] r = {Math.round(pose.x(x0)), Math.round(pose.y(y0)), Math.round(pose.x(x1)), Math.round(pose.y(y1))};
        int[] outer = scissors.peek();
        if (outer != null) {
            r[0] = Math.max(r[0], outer[0]);
            r[1] = Math.max(r[1], outer[1]);
            r[2] = Math.max(r[0], Math.min(r[2], outer[2]));
            r[3] = Math.max(r[1], Math.min(r[3], outer[3]));
        }
        scissors.push(r);
        apply(r);
    }

    public void disableScissor() {
        scissors.pop();
        int[] r = scissors.peek();
        if (r == null) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        else apply(r);
    }

    private void apply(int[] r) {
        int scale = new Window(mc).getScale();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        // GL counts up from the bottom of the window.
        GL11.glScissor(r[0] * scale, mc.height - r[3] * scale, Math.max(0, r[2] - r[0]) * scale, Math.max(0, r[3] - r[1]) * scale);
    }

    /** The newer game draws tooltips over everything after this; here everything already draws in order. */
    public void nextStratum() {
    }

    /** 1.8.9 has no cursor shapes. */
    public void requestCursor(Object cursor) {
    }
}
