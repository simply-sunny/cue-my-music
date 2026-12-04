package mix.cuemymusic.compat;

import net.minecraft.client.gui.screen.Screen;

/**
 * A one-line text box, as the newer game's: a cursor and a selection, a hint while it's empty,
 * the usual editing keys and the clipboard. Drawn borderless, or with the game's black box.
 */
public final class EditBox {
    private final Font font;
    private int x, y, width, height;
    private String value = "";
    private int maxLength = 32;
    private int cursor, highlight;
    /** The first character shown, so the cursor stays in view. */
    private int scroll;
    private boolean focused, bordered = true, shadow = true;
    private Component hint;
    private long focusedAt;

    public EditBox(Font font, int x, int y, int width, int height, Component message) {
        this.font = font;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String text) {
        value = text.length() > maxLength ? text.substring(0, maxLength) : text;
        cursor = highlight = value.length();
        scroll = Math.min(scroll, value.length());
    }

    public void setMaxLength(int length) {
        maxLength = length;
        if (value.length() > length) setValue(value);
    }

    public void setX(int x) {
        this.x = x;
    }

    public void setY(int y) {
        this.y = y;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getWidth() {
        return width;
    }

    public void setFocused(boolean focused) {
        if (focused && !this.focused) focusedAt = System.currentTimeMillis();
        this.focused = focused;
    }

    public boolean isFocused() {
        return focused;
    }

    public void setBordered(boolean bordered) {
        this.bordered = bordered;
    }

    public void setTextShadow(boolean shadow) {
        this.shadow = shadow;
    }

    public void setHint(Component hint) {
        this.hint = hint;
    }

    public void moveCursorToEnd(boolean select) {
        cursor = value.length();
        if (!select) highlight = cursor;
    }

    public void setHighlightPos(int pos) {
        highlight = Math.clamp(pos, 0, value.length());
    }

    public boolean isMouseOver(double mx, double my) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    private int textX() {
        return bordered ? x + 4 : x;
    }

    private int textY() {
        return bordered ? y + (height - 8) / 2 : y;
    }

    private int innerWidth() {
        return bordered ? width - 8 : width;
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!isMouseOver(event.x(), event.y())) return false;
        setFocused(true);
        if (doubleClick) {
            highlight = 0;
            cursor = value.length();
            return true;
        }
        String shown = font.plainSubstrByWidth(value.substring(scroll), innerWidth());
        int at = scroll + font.plainSubstrByWidth(shown, (int) (event.x() - textX())).length();
        cursor = at;
        if (!InputConstants.shift()) highlight = at;
        return true;
    }

    private boolean hasSelection() {
        return cursor != highlight;
    }

    private String selected() {
        return value.substring(Math.min(cursor, highlight), Math.max(cursor, highlight));
    }

    private void insert(String text) {
        int a = Math.min(cursor, highlight), b = Math.max(cursor, highlight);
        int room = maxLength - (value.length() - (b - a));
        if (text.length() > room) text = text.substring(0, Math.max(0, room));
        value = value.substring(0, a) + text + value.substring(b);
        cursor = highlight = a + text.length();
    }

    /** The start of the word before {@code from}, or the end of the word after it. */
    private int word(int from, int dir) {
        int i = from;
        if (dir < 0) {
            while (i > 0 && value.charAt(i - 1) == ' ') i--;
            while (i > 0 && value.charAt(i - 1) != ' ') i--;
        } else {
            while (i < value.length() && value.charAt(i) == ' ') i++;
            while (i < value.length() && value.charAt(i) != ' ') i++;
        }
        return i;
    }

    private void move(int to, boolean select) {
        cursor = Math.clamp(to, 0, value.length());
        if (!select) highlight = cursor;
    }

    public boolean keyPressed(KeyEvent e) {
        if (!focused) return false;
        boolean word = e.hasControlDown() || e.hasAltDown();
        if (e.isSelectAll()) {
            highlight = 0;
            cursor = value.length();
        } else if (e.isCopy()) {
            Screen.setClipboard(selected());
        } else if (e.isCut()) {
            Screen.setClipboard(selected());
            insert("");
        } else if (e.isPaste()) {
            insert(Screen.getClipboard().replaceAll("[\\r\\n\\u00a7]", ""));
        } else if (e.key() == InputConstants.KEY_BACKSPACE) {
            if (!hasSelection()) highlight = word ? word(cursor, -1) : Math.max(0, cursor - 1);
            insert("");
        } else if (e.key() == InputConstants.KEY_DELETE) {
            if (!hasSelection()) highlight = word ? word(cursor, 1) : Math.min(value.length(), cursor + 1);
            insert("");
        } else if (e.key() == InputConstants.KEY_LEFT) {
            if (hasSelection() && !e.hasShiftDown()) move(Math.min(cursor, highlight), false);
            else move(word ? word(cursor, -1) : cursor - 1, e.hasShiftDown());
        } else if (e.key() == InputConstants.KEY_RIGHT) {
            if (hasSelection() && !e.hasShiftDown()) move(Math.max(cursor, highlight), false);
            else move(word ? word(cursor, 1) : cursor + 1, e.hasShiftDown());
        } else if (e.key() == InputConstants.KEY_HOME) {
            move(0, e.hasShiftDown());
        } else if (e.key() == InputConstants.KEY_END) {
            move(value.length(), e.hasShiftDown());
        } else {
            return false;
        }
        focusedAt = System.currentTimeMillis();
        return true;
    }

    public boolean charTyped(CharacterEvent e) {
        if (!focused || !e.isAllowedChatCharacter()) return false;
        insert(e.codepointAsString());
        focusedAt = System.currentTimeMillis();
        return true;
    }

    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (bordered) {
            g.fill(x - 1, y - 1, x + width + 1, y + height + 1, focused ? 0xFFFFFFFF : 0xFFA0A0A0);
            g.fill(x, y, x + width, y + height, 0xFF000000);
        }
        int w = innerWidth(), tx = textX(), ty = textY();
        // Keep the cursor in view.
        if (cursor < scroll) scroll = cursor;
        while (scroll < cursor && font.width(value.substring(scroll, cursor)) > w) scroll++;
        String shown = font.plainSubstrByWidth(value.substring(scroll), w);
        if (value.isEmpty() && hint != null && !focused) {
            g.text(font, hint, tx, ty, 0xFF707070, shadow);
        } else {
            g.text(font, shown, tx, ty, 0xFFE0E0E0, shadow);
        }
        int a = Math.clamp(Math.min(cursor, highlight) - scroll, 0, shown.length());
        int b = Math.clamp(Math.max(cursor, highlight) - scroll, 0, shown.length());
        if (focused && a != b) {
            g.fill(tx + font.width(shown.substring(0, a)), ty - 1, tx + font.width(shown.substring(0, b)), ty + 9, 0x803A6EFF);
        }
        boolean blink = (System.currentTimeMillis() - focusedAt) / 500 % 2 == 0;
        if (focused && blink) {
            int c = Math.clamp(cursor - scroll, 0, shown.length());
            int cx = tx + font.width(shown.substring(0, c));
            g.fill(cx, ty - 1, cx + 1, ty + 9, 0xFFD0D0D0);
        }
    }
}
