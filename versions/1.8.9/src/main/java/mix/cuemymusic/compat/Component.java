package mix.cuemymusic.compat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

/**
 * Text that may be translated, with a colour and parts after it, as in the newer game. Turned into
 * a plain string to draw ({@link #getString()}), or into the game's text for chat ({@link #toText()}).
 */
public class Component {
    private final String literal;
    private final String key;
    private final Object[] args;
    private final List<Component> siblings = new ArrayList<>();
    private final List<ChatFormatting> styles = new ArrayList<>();
    private int color = -1;
    private File opens;

    Component(String literal, String key, Object[] args) {
        this.literal = literal;
        this.key = key;
        this.args = args;
    }

    public static Component literal(String text) {
        return new Component(text, null, null);
    }

    public static Component empty() {
        return literal("");
    }

    public static Component translatable(String key, Object... args) {
        return new Component(null, key, args);
    }

    /** True if the game's language has {@code key}. */
    public static boolean has(String key) {
        return !I18n.translate(key).equals(key);
    }

    public Component append(Component c) {
        siblings.add(c);
        return this;
    }

    public Component append(String s) {
        return append(literal(s));
    }

    public Component withStyle(ChatFormatting... formatting) {
        styles.addAll(List.of(formatting));
        return this;
    }

    /** An RGB colour, which only drawing with {@link Font} shows; chat gets the nearest formatting code it has. */
    public Component withColor(int rgb) {
        color = rgb & 0xFFFFFF;
        return this;
    }

    public int color() {
        return color;
    }

    /** Clicking it in chat opens {@code file}. */
    public Component opening(File file) {
        opens = file;
        return this;
    }

    public Component copy() {
        Component c = new Component(literal, key, args);
        c.siblings.addAll(siblings);
        c.styles.addAll(styles);
        c.color = color;
        c.opens = opens;
        return c;
    }

    public List<Component> siblings() {
        return siblings;
    }

    /** This part's own text, without the parts after it. */
    public String own() {
        if (literal != null) return literal;
        Object[] shown = new Object[args.length];
        for (int i = 0; i < args.length; i++) shown[i] = args[i] instanceof Component c ? c.getString() : args[i];
        String text = I18n.translate(key, shown);
        // 1.8.9's lookup falls back to the key; newer formats (%1$s) are already handled by String.format.
        return text;
    }

    public String getString() {
        StringBuilder b = new StringBuilder(own());
        for (Component s : siblings) b.append(s.getString());
        return b.toString();
    }

    /** As the game's text, for chat and the action bar. Parts given to a translation keep their own style. */
    public Text toText() {
        Text t;
        if (literal != null) {
            t = new LiteralText(literal);
        } else {
            // Translated here, where the mod's language files are, with a marker for each part put in.
            Object[] marks = new Object[args.length];
            for (int i = 0; i < args.length; i++) marks[i] = "\u0001" + i + "\u0001";
            String pattern = I18n.translate(key, marks);
            t = new LiteralText("");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\u0001(\\d+)\u0001").matcher(pattern);
            int last = 0;
            while (m.find()) {
                t.append(pattern.substring(last, m.start()));
                Object arg = args[Integer.parseInt(m.group(1))];
                t.append(arg instanceof Component c ? c.toText() : new LiteralText(String.valueOf(arg)));
                last = m.end();
            }
            t.append(pattern.substring(last));
        }
        Style style = new Style();
        for (ChatFormatting f : styles) {
            switch (f) {
                case BOLD -> style.setBold(true);
                case ITALIC -> style.setItalic(true);
                case UNDERLINE -> style.setUnderlined(true);
                case STRIKETHROUGH -> style.setStrikethrough(true);
                case OBFUSCATED -> style.setObfuscated(true);
                case RESET -> {
                }
                default -> style.setColor(Formatting.valueOf(f.name()));
            }
        }
        if (opens != null) {
            style.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, opens.getAbsolutePath())).setUnderlined(true);
        }
        t.setStyle(style);
        for (Component s : siblings) t.append(s.toText());
        return t;
    }

    @Override
    public String toString() {
        return getString();
    }
}
