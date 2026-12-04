package mix.cuemymusic;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import mix.cuemymusic.library.MusicLibrary;
import mix.cuemymusic.library.Track;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.Vec3;

/** The playing song's lyrics: for the player's Lyrics page, and the line being sung in the game's subtitles. */
public final class CueLyrics {
    private static final Logger LOG = LoggerFactory.getLogger("cuemymusic");
    private static final String SUBTITLE = "net.minecraft.client.gui.components.SubtitleOverlay$Subtitle";

    private static Constructor<?> newSubtitle;
    private static boolean subtitlesBroken;
    /** About as wide as the game's own longest subtitles. */
    private static final int ROW_WIDTH = 160;

    /** Grey for a word not sung yet, and how wide the soft edge of the fill is. */
    private static final int UNSUNG = 0x8C;
    private static final double EDGE = 4;

    /** The rows in the subtitles this frame, bottom first; the line they show, and its words in rows. */
    private static final List<Object> shown = new ArrayList<>();
    private static Lyrics.Line shownLine;
    private static List<List<Lyrics.Word>> rows = List.of();

    private CueLyrics() {
    }

    /** The song's lyrics, looked up the first time they're asked for, starred when Censor lyrics is on. The game's own music has none. */
    public static LyricsLookup.Result of(Track t) {
        if (MusicLibrary.isGameMusic(t)) return LyricsLookup.Result.INSTRUMENTAL;
        LyricsLookup.Result r = LyricsLookup.get(t.location().toString(), t.title(), t.artist() == null ? "" : t.artist(), t.seconds());
        if (!CueConfig.INSTANCE.censorLyrics || r.lyrics() == null) return r;
        return new LyricsLookup.Result(r.status(), r.lyrics().censored(), r.at());
    }

    public static void retry(Track t) {
        LyricsLookup.retry(t.location().toString());
    }

    /** The line being sung shows in the game's subtitles. */
    public static boolean inSubtitles() {
        return CueConfig.INSTANCE.lyricsInSubtitles;
    }

    /** The song's lyrics show in EvergreenHUD's lyrics HUD: the setting, while EvergreenHUD is installed. */
    public static boolean inEvergreen() {
        return CueConfig.INSTANCE.lyricsInEvergreen && FabricLoader.getInstance().isModLoaded("evergreenhud");
    }

    /** The line being sung at {@code ms}, or null between songs, before the first line, or with untimed lyrics. */
    private static Lyrics.Line lineAt(long ms) {
        CuePlayer player = CuePlayer.INSTANCE;
        Track t = CueConfig.INSTANCE.vanilla ? null : player.current();
        if (t == null || !player.isPlaying()) return null;
        LyricsLookup.Result r = of(t);
        if (r.lyrics() == null || !r.lyrics().timed()) return null;
        int at = r.lyrics().lineAt(ms);
        return at < 0 ? null : r.lyrics().lines().get(at);
    }

    /**
     * Before the game draws its subtitles: the line being sung joins them, heard where you
     * stand so it has no arrow. It's always the bottom row, and a long line wraps onto rows
     * above it so the box stays narrow. Each word fills in with white as it's sung, a letter
     * at a time with a soft edge, as on the Lyrics page.
     */
    @SuppressWarnings("unchecked")
    public static void updateSubtitles(List<?> subtitles) {
        List<Object> list = (List<Object>) subtitles;
        list.removeAll(shown);
        shown.clear();
        if (!inSubtitles() || subtitlesBroken) return;
        long ms = (long) (CuePlayer.INSTANCE.smoothPosition() * 1000);
        Lyrics.Line line = lineAt(ms);
        if (line == null) return;
        if (line != shownLine) {
            shownLine = line;
            rows = wrap(line);
        }
        try {
            if (newSubtitle == null) {
                Class<?> c = Class.forName(SUBTITLE);
                newSubtitle = c.getDeclaredConstructor(Component.class, float.class, Vec3.class, boolean.class);
                newSubtitle.setAccessible(true);
            }
            Vec3 here = Minecraft.getInstance().getSoundManager().getListenerTransform().position();
            // The game draws its list from the bottom up, so the last row goes first.
            for (int i = rows.size() - 1; i >= 0; i--) {
                MutableComponent row = Component.literal(i == 0 ? "♪ " : "");
                for (Lyrics.Word w : rows.get(i)) fill(row, w.text(), w.ms() < 0 ? 1 : Lyrics.sung(w, ms));
                shown.add(newSubtitle.newInstance(row, 16f, here, false));
            }
            list.addAll(0, shown);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("Couldn't show lyrics in the subtitles", e);
            subtitlesBroken = true;
            shown.clear();
        }
    }

    /** A word's letters, grey to white as far as it's been sung, with a soft edge between. */
    private static void fill(MutableComponent row, String word, double sung) {
        Font font = Minecraft.getInstance().font;
        int total = font.width(word.stripTrailing()), x = 0;
        for (int i = 0; i < word.length(); ) {
            int cp = word.codePointAt(i);
            String letter = new String(Character.toChars(cp));
            int w = font.width(letter);
            double lit = total == 0 ? sung : Math.clamp((sung * total - (x + w / 2.0)) / EDGE + 0.5, 0, 1);
            int v = (int) Math.round(UNSUNG + (255 - UNSUNG) * lit);
            row.append(Component.literal(letter).withColor(v * 0x010101));
            x += w;
            i += Character.charCount(cp);
        }
    }

    /** The line's words in rows no wider than {@link #ROW_WIDTH}. A line without words of its own is one word. */
    private static List<List<Lyrics.Word>> wrap(Lyrics.Line line) {
        Font font = Minecraft.getInstance().font;
        List<Lyrics.Word> words = line.words().isEmpty()
                ? List.of(new Lyrics.Word(line.ms(), line.endMs(), line.text())) : line.words();
        List<List<Lyrics.Word>> out = new ArrayList<>();
        List<Lyrics.Word> row = new ArrayList<>();
        int x = font.width("♪ ");
        for (Lyrics.Word w : words) {
            int ww = font.width(w.text().stripTrailing());
            if (!row.isEmpty() && x + ww > ROW_WIDTH) {
                out.add(row);
                row = new ArrayList<>();
                x = 0;
            }
            row.add(w);
            x += font.width(w.text());
        }
        if (!row.isEmpty()) out.add(row);
        return out;
    }
}
