package mix.cuemymusic.compat;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;

/**
 * A 1.8.9 screen that takes input and draws as the newer game's does: clicks, drags, releases and
 * scrolls in fractional GUI pixels, with double clicks; key presses apart from characters typed;
 * and drawing through {@link GuiGraphicsExtractor}. Esc calls {@link #onClose}.
 */
public abstract class Screen extends net.minecraft.client.gui.screen.Screen {
    private static final long DOUBLE_CLICK_MS = 250;

    protected final Component title;
    protected Font font;
    private int held = -1;
    private double lastX, lastY;
    private long lastClick;
    private int lastClickButton = -1;
    private double lastClickX, lastClickY;

    protected Screen(Component title) {
        this.title = title;
    }

    public Component getTitle() {
        return title;
    }

    @Override
    public void init(Minecraft minecraft, int width, int height) {
        this.font = new Font(minecraft.textRenderer);
        Keyboard.enableRepeatEvents(true);
        super.init(minecraft, width, height);
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public final void render(int mouseX, int mouseY, float partialTick) {
        GuiGraphicsExtractor g = new GuiGraphicsExtractor(guiWidth(), guiHeight());
        extractBackground(g, mouseX, mouseY, partialTick);
        extractRenderState(g, mouseX, mouseY, partialTick);
    }

    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        renderBackground();
    }

    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    /** The newer game keeps one focused widget; the player keeps track of its own text boxes, so nothing to do. */
    protected void setFocused(Object widget) {
    }

    /** Back to the screen before, or the game. */
    public void onClose() {
        minecraft.openScreen(null);
    }

    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public final boolean shouldPauseGame() {
        return isPauseScreen();
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return false;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return false;
    }

    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return false;
    }

    public boolean keyReleased(KeyEvent event) {
        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        return false;
    }

    /** The window in GUI pixels. A screen can lay itself out in other room, so not its own width and height. */
    private int guiWidth() {
        return new Window(minecraft).getWidth();
    }

    private int guiHeight() {
        return new Window(minecraft).getHeight();
    }

    /** Where the pointer is, in fractional GUI pixels. */
    private double mouseX() {
        return Mouse.getEventX() * (double) guiWidth() / minecraft.width;
    }

    private double mouseY() {
        int h = guiHeight();
        return h - Mouse.getEventY() * (double) h / minecraft.height - 1;
    }

    @Override
    public void handleMouse() {
        double x = mouseX(), y = mouseY();
        int button = Mouse.getEventButton();
        if (button != -1 && Mouse.getEventButtonState()) {
            long now = Minecraft.getTime();
            boolean dbl = button == lastClickButton && now - lastClick < DOUBLE_CLICK_MS
                    && Math.abs(x - lastClickX) < 2 && Math.abs(y - lastClickY) < 2;
            lastClick = now;
            lastClickButton = button;
            lastClickX = x;
            lastClickY = y;
            held = button;
            mouseClicked(new MouseButtonEvent(x, y, button), dbl);
        } else if (button != -1) {
            if (held == button) held = -1;
            mouseReleased(new MouseButtonEvent(x, y, button));
        } else if (held != -1 && (x != lastX || y != lastY)) {
            mouseDragged(new MouseButtonEvent(x, y, held), x - lastX, y - lastY);
        }
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            // LWJGL 2 counts 120 to a notch; some replacements count notches.
            double notches = Math.abs(wheel) >= 120 ? wheel / 120.0 : wheel;
            mouseScrolled(x, y, 0, notches);
        }
        lastX = x;
        lastY = y;
    }

    @Override
    public void handleKeyboard() {
        if (Keyboard.getEventKeyState()) {
            char c = Keyboard.getEventCharacter();
            int key = Keyboard.getEventKey();
            KeyEvent event = KeyEvent.now(key);
            if (key != Keyboard.KEY_NONE) keyPressed(event);
            // The character is its own event, as on newer versions, where a key handled doesn't stop it
            // being typed. Ctrl and Cmd keys are shortcuts, not text.
            if (c >= ' ' && c != 127 && !event.hasControlDownWithQuirk()) charTyped(new CharacterEvent(c));
        } else if (Keyboard.getEventKey() != Keyboard.KEY_NONE) {
            keyReleased(KeyEvent.now(Keyboard.getEventKey()));
        }
        // F11, screenshots and the like.
        minecraft.handleGuiKeyBindings();
    }

    @Override
    protected final void keyPressed(char chr, int key) {
    }
}
