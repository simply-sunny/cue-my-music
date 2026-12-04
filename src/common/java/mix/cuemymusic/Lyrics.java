package mix.cuemymusic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A song's lyrics: lines timed to the song, each with its words timed too, or
 * plain lines with no times when that's all there is. Read from LRC (with or
 * without word times), KuGou's KRC and lrc.red's lyrics files.
 */
public final class Lyrics {
    /** A word, with the space after it, and when it's sung, in milliseconds into the song. */
    public record Word(long ms, long endMs, String text) {
    }

    /** A line, its time, and its words; times are -1 when the lyrics aren't timed. */
    public record Line(long ms, long endMs, String text, List<Word> words) {
    }

    /** One song a lyrics site found: its name, length in seconds (NaN if unknown), and what it has. */
    public record Candidate(String title, String artist, double seconds, boolean instrumental, String synced, String plain) {
    }

    /** A pause in the singing. */
    public static final String BREAK = "♪";
    /** Songs further than this from the one playing, in seconds, are someone else's; a video often runs a little long. */
    public static final double MAX_SECONDS_OFF = 10;

    private static final Pattern LINE_TIME = Pattern.compile("\\[(\\d+):(\\d{1,2}(?:[.:]\\d{1,3})?)]");
    private static final Pattern WORD_TIME = Pattern.compile("<(\\d+):(\\d{1,2}(?:[.:]\\d{1,3})?)>");
    /** Words of a line, each with the spaces after it. */
    private static final Pattern WORDS = Pattern.compile("\\S+\\s*");
    /** What credit lines start with, before "by" and a colon: "Written by: …", "作词：…". */
    private static final Set<String> CREDITS = Set.of("lyrics", "lyricist", "words", "music", "written", "writer", "writers",
            "composed", "composer", "produced", "producer", "producers", "arranged", "arranger", "mixed", "mixing", "mastered",
            "mastering", "recorded", "词", "作词", "曲", "作曲", "编曲", "制作", "制作人", "混音", "录音", "监制");
    /** Words a video or a reissue adds to a song's name, as "(Official Video)" or "- 2011 Remaster". */
    private static final Set<String> RELEASE_NOTES = Set.of("official", "video", "music", "audio", "lyric", "lyrics", "visualizer",
            "visualiser", "hd", "hq", "4k", "mv", "remaster", "remastered", "version", "live", "mono", "stereo", "edit", "radio",
            "explicit", "clean", "deluxe", "bonus", "track", "anniversary", "edition");
    /** A last line with no end shows this long. */
    private static final long LAST_LINE_MS = 5000;
    // Words spread over a line without their own times: by their letters, each letter sung within these.
    private static final double MIN_LETTER_MS = 45, MAX_LETTER_MS = 160;

    private final List<Line> lines;
    private final boolean timed, wordTimed;
    private final String source;
    /** These lyrics with swears starred, made the first time they're asked for. */
    private volatile Lyrics censored;

    private Lyrics(List<Line> lines, boolean timed, boolean wordTimed, String source) {
        this.lines = lines;
        this.timed = timed;
        this.wordTimed = wordTimed;
        this.source = source;
    }

    /** Lyrics as saved earlier, from what {@link #lines()}, {@link #timed()}, {@link #wordTimed()} and {@link #source()} gave. */
    public static Lyrics saved(List<Line> lines, boolean timed, boolean wordTimed, String source) {
        return new Lyrics(List.copyOf(lines), timed, wordTimed, source);
    }

    public List<Line> lines() {
        return lines;
    }

    /** True when each line has its time, so the line being sung can be shown. */
    public boolean timed() {
        return timed;
    }

    /** True when the source timed each word; otherwise the words' times are spread over their line. */
    public boolean wordTimed() {
        return wordTimed;
    }

    /** The site the lyrics came from. */
    public String source() {
        return source;
    }

    /**
     * These lyrics with every swear starred the same way: its first letter, then a star for each
     * other letter, so words keep their length and their timing. Sites star some themselves, and
     * not always the same way ("f**k", "f*ck"); those are starred like the rest.
     */
    public Lyrics censored() {
        Lyrics c = censored;
        if (c != null) return c;
        List<Line> out = new ArrayList<>(lines.size());
        for (Line l : lines) {
            List<Word> ws = new ArrayList<>(l.words().size());
            for (Word w : l.words()) ws.add(new Word(w.ms(), w.endMs(), censor(w.text())));
            out.add(new Line(l.ms(), l.endMs(), censor(l.text()), ws));
        }
        c = new Lyrics(List.copyOf(out), timed, wordTimed, source);
        c.censored = c;
        censored = c;
        return c;
    }

    /** Swears anywhere in a word, such as "motherfucking" or "bullshit". */
    private static final List<String> SWEARS_INSIDE = List.of("fuck", "shit", "bitch", "cunt", "pussy", "whore", "slut", "nigga", "nigger", "faggot");
    /** Swears only as the whole word, as they're inside ordinary words too ("class", "Dickens", "cocktail"). */
    private static final Set<String> SWEARS_WHOLE = Set.of("ass", "asses", "asshole", "assholes", "dumbass", "jackass", "dick", "dicks",
            "dickhead", "cock", "cocks", "fag", "fags", "bastard", "bastards", "twat", "wanker", "hoe", "hoes");
    private static final Pattern WORD = Pattern.compile("[\\p{L}*]+(?:'[\\p{L}]+)?");

    /** {@code text} with each swear, and each word a site already starred, as its first letter and stars. */
    static String censor(String text) {
        if (text == null || text.isEmpty()) return text;
        Matcher m = WORD.matcher(text);
        StringBuilder out = null;
        int last = 0;
        while (m.find()) {
            String w = m.group();
            if (!swear(w)) continue;
            if (out == null) out = new StringBuilder(text.length());
            out.append(text, last, m.start()).append(star(w));
            last = m.end();
        }
        if (out == null) return text;
        return out.append(text, last, text.length()).toString();
    }

    private static boolean swear(String word) {
        String w = word.toLowerCase(java.util.Locale.ROOT);
        // Starred already, with a letter on at least one side of a star, such as "f**k", "sh*t" or "n****s".
        if (w.indexOf('*') >= 0) return w.matches(".*\\p{L}.*");
        String bare = w.endsWith("'") ? w.substring(0, w.length() - 1) : w;
        int apostrophe = bare.indexOf('\'');
        if (apostrophe > 0) bare = bare.substring(0, apostrophe);
        if (SWEARS_WHOLE.contains(bare)) return true;
        for (String s : SWEARS_INSIDE) if (bare.contains(s)) return true;
        return false;
    }

    /** The first letter, then a star for every other letter; what isn't a letter stays. */
    private static String star(String word) {
        StringBuilder b = new StringBuilder(word.length());
        boolean first = true;
        for (int i = 0; i < word.length(); i++) {
            char ch = word.charAt(i);
            boolean letter = Character.isLetter(ch) || ch == '*';
            if (letter && first && ch != '*') {
                b.append(ch);
                first = false;
            } else {
                b.append(letter ? '*' : ch);
                if (letter) first = false;
            }
        }
        return b.toString();
    }

    /** How good these are: words timed beats lines timed beats plain. */
    public int rank() {
        return wordTimed ? 2 : timed ? 1 : 0;
    }

    // ---------------------------------------------------------------- reading

    /** LRC, word times and all, or failing that plain text; null if both are empty. */
    public static Lyrics parse(String lrc, String plain, String source) {
        List<Line> lines = new ArrayList<>();
        boolean words = false;
        if (lrc != null) {
            for (String row : lrc.split("\\R")) {
                Matcher m = LINE_TIME.matcher(row);
                List<Long> times = new ArrayList<>();
                int end = 0;
                // A line can carry several times, when it's sung more than once.
                while (m.find() && m.start() == end) {
                    times.add(ms(m.group(1), m.group(2)));
                    end = m.end();
                }
                if (times.isEmpty()) continue;
                String rest = row.substring(end);
                List<Word> ws = lrcWords(rest);
                String text = ws.isEmpty() ? rest.trim() : join(ws);
                words |= !ws.isEmpty();
                for (long ms : times) lines.add(new Line(ms, -1, text, ws));
            }
        }
        if (!lines.isEmpty()) return timed(lines, words, source, null, null);
        if (plain == null || plain.isBlank()) return null;
        for (String row : plain.strip().split("\\R")) lines.add(new Line(-1, -1, row.trim(), List.of()));
        return new Lyrics(List.copyOf(lines), false, false, source);
    }

    /** "Enhanced" LRC's words: {@code <00:12.34>word <00:12.80>next}. Empty when the line has no word times. */
    private static List<Word> lrcWords(String rest) {
        Matcher m = WORD_TIME.matcher(rest);
        List<long[]> at = new ArrayList<>();
        while (m.find()) at.add(new long[] {ms(m.group(1), m.group(2)), m.start(), m.end()});
        List<Word> out = new ArrayList<>();
        for (int i = 0; i < at.size(); i++) {
            int to = i + 1 < at.size() ? (int) at.get(i + 1)[1] : rest.length();
            String text = rest.substring((int) at.get(i)[2], to);
            if (text.isBlank()) continue;
            out.add(new Word(at.get(i)[0], i + 1 < at.size() ? at.get(i + 1)[0] : -1, text));
        }
        return out;
    }

    /**
     * KuGou's KRC, unpacked: a line is {@code [start,length]} then its words,
     * each {@code <offset,length,0>word}, offset from the line's start.
     */
    public static Lyrics parseKrc(String krc, String title, String artist) {
        List<Line> lines = new ArrayList<>();
        for (String raw : krc.split("\\R")) {
            String row = raw.strip();
            long[] head = numbers(row, 0, '[', ']');
            if (head == null || head.length != 2) continue;
            long start = head[0], length = head[1];
            List<Word> ws = new ArrayList<>();
            int at = row.indexOf('<', row.indexOf(']'));
            while (at >= 0) {
                long[] time = numbers(row, at, '<', '>');
                int close = row.indexOf('>', at);
                if (time == null || time.length < 2) break;
                int next = row.indexOf('<', close + 1);
                String text = row.substring(close + 1, next < 0 ? row.length() : next);
                if (!text.isEmpty()) ws.add(new Word(start + time[0], start + time[0] + time[1], text));
                at = next;
            }
            String text = ws.isEmpty() ? row.substring(row.indexOf(']') + 1).strip() : join(ws);
            lines.add(new Line(start, start + length, text, ws));
        }
        return lines.isEmpty() ? null : timed(lines, lines.stream().anyMatch(l -> !l.words().isEmpty()), "KuGou", title, artist);
    }

    /** The whole numbers, comma-separated, between {@code open} at {@code from} in {@code s} and the next {@code close}; null if they aren't. */
    private static long[] numbers(String s, int from, char open, char close) {
        int end = s.indexOf(close, from);
        if (from >= s.length() || s.charAt(from) != open || end < 0) return null;
        String[] parts = s.substring(from + 1, end).split(",");
        long[] out = new long[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Long.parseLong(parts[i].strip());
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    /**
     * lrc.red's lyrics file: YAML with a {@code lines} list, each line and each
     * of its {@code words} having {@code text}, {@code start_ms} and {@code end_ms}.
     * Read by indentation, which is all this file needs: a line's items start
     * 2 in, its words' 6 in.
     */
    public static Lyrics parseLyricsFile(String yaml) {
        List<Line> lines = new ArrayList<>();
        Map<String, String> line = null, word = null;
        List<Word> ws = new ArrayList<>();
        boolean inLines = false;
        for (String row : yaml.split("\\R")) {
            String body = row.stripLeading();
            if (body.isEmpty() || body.startsWith("#")) continue;
            int indent = row.length() - body.length();
            boolean item = body.startsWith("- ");
            if (item) body = body.substring(2);
            int colon = body.indexOf(':');
            if (colon <= 0) continue;
            String key = body.substring(0, colon), value = body.substring(colon + 1).strip();
            if (indent == 0) {
                inLines = key.equals("lines");
                continue;
            }
            if (!inLines) continue;
            if (item && indent < 4) {
                if (word != null) addWord(ws, word);
                if (line != null) lines.add(yamlLine(line, ws));
                line = new HashMap<>();
                ws = new ArrayList<>();
                word = null;
            } else if (item) {
                if (word != null) addWord(ws, word);
                word = new HashMap<>();
            }
            Map<String, String> into = indent >= 6 ? word : line;
            if (into != null && !value.isEmpty()) into.put(key, unquote(value));
        }
        if (word != null) addWord(ws, word);
        if (line != null) lines.add(yamlLine(line, ws));
        lines.removeIf(l -> l.ms() < 0);
        return lines.isEmpty() ? null : timed(lines, lines.stream().anyMatch(l -> !l.words().isEmpty()), "lrc.red", null, null);
    }

    private static void addWord(List<Word> ws, Map<String, String> w) {
        try {
            ws.add(new Word(Long.parseLong(w.get("start_ms")), Long.parseLong(w.get("end_ms")), w.getOrDefault("text", "")));
        } catch (NumberFormatException e) {
            // A word without its times is left out; its line still has it in its text.
        }
    }

    private static Line yamlLine(Map<String, String> l, List<Word> ws) {
        long ms, end;
        try {
            ms = Long.parseLong(l.getOrDefault("start_ms", "-1"));
            end = Long.parseLong(l.getOrDefault("end_ms", "-1"));
        } catch (NumberFormatException e) {
            ms = end = -1;
        }
        return new Line(ms, end, l.containsKey("text") ? l.get("text") : join(ws), List.copyOf(ws));
    }

    /** A YAML scalar: "double quoted", 'single quoted' or plain. */
    private static String unquote(String v) {
        if (v.length() >= 2 && v.startsWith("'") && v.endsWith("'")) return v.substring(1, v.length() - 1).replace("''", "'");
        if (v.length() < 2 || !v.startsWith("\"") || !v.endsWith("\"")) return v;
        StringBuilder out = new StringBuilder();
        for (int i = 1; i < v.length() - 1; i++) {
            char c = v.charAt(i);
            if (c != '\\' || i + 1 >= v.length() - 1) {
                out.append(c);
                continue;
            }
            char e = v.charAt(++i);
            switch (e) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'u' -> {
                    out.append((char) Integer.parseInt(v.substring(i + 1, i + 5), 16));
                    i += 4;
                }
                default -> out.append(e);
            }
        }
        return out.toString();
    }

    /**
     * Timed lines, tidied: in order, credits and a first line naming the song
     * left out, breaks in a row made one, each line ending where the next
     * starts if it didn't say, and words spread over lines that have none.
     */
    private static Lyrics timed(List<Line> lines, boolean wordTimed, String source, String title, String artist) {
        lines.sort(Comparator.comparingLong(Line::ms));
        List<Line> kept = new ArrayList<>();
        for (Line l : lines) {
            String text = l.text().isBlank() ? BREAK : l.text().strip();
            if (isCredit(text)) continue;
            if (kept.isEmpty() && namesSong(text, title, artist)) continue;
            if (text.equals(BREAK) && !kept.isEmpty() && kept.getLast().text().equals(BREAK)) continue;
            kept.add(new Line(l.ms(), l.endMs(), text, l.words()));
        }
        if (kept.isEmpty()) return null;
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < kept.size(); i++) {
            Line l = kept.get(i);
            long next = i + 1 < kept.size() ? kept.get(i + 1).ms() : l.ms() + LAST_LINE_MS;
            long end = l.endMs() > l.ms() ? Math.min(l.endMs(), Math.max(next, l.ms() + 1)) : next;
            List<Word> ws = l.words().isEmpty() || l.text().equals(BREAK) ? spread(l.text(), l.ms(), end) : ends(l.words(), end);
            out.add(new Line(l.ms(), end, l.text(), ws));
        }
        return new Lyrics(List.copyOf(out), true, wordTimed, source);
    }

    /**
     * True for a line that only names the song: "Song", "Song - Artist", "Artist - Song" or
     * "Song by Artist", whatever its spacing, case and brackets, so "Luv(Sic) - Nujabes" names "Luv (sic)".
     */
    static boolean namesSong(String text, String title, String artist) {
        if (title == null || title.isBlank()) return false;
        String line = letters(text), t = letters(cleanTitle(title)), a = artist == null ? "" : letters(artist);
        if (t.isEmpty()) return false;
        if (line.equals(t) || line.equals(t + a) || line.equals(a + t) || line.equals(t + "by" + a)) return true;
        // "Title - Artist (name in another script)/Guest", either way round: the title on one side, the artist among the other.
        String[] sides = text.split("\\s+[-–—]\\s+", 2);
        if (sides.length < 2 || a.isEmpty()) return false;
        String left = letters(cleanTitle(sides[0])), right = letters(cleanTitle(sides[1]));
        return left.equals(t) && right.contains(a) || right.equals(t) && left.contains(a);
    }

    /** Only the letters and digits, lower case. */
    private static String letters(String s) {
        StringBuilder out = new StringBuilder();
        s.codePoints().filter(Character::isLetterOrDigit).forEach(c -> out.appendCodePoint(Character.toLowerCase(c)));
        return out.toString();
    }

    /** These lyrics without a first line that only names the song, as some sites start with. */
    public Lyrics withoutTitle(String title, String artist) {
        int first = 0;
        while (first < lines.size() && lines.get(first).text().equals(BREAK)) first++;
        if (first >= lines.size() || !namesSong(lines.get(first).text(), title, artist)) return this;
        List<Line> rest = new ArrayList<>(lines.subList(0, first));
        rest.addAll(lines.subList(first + 1, lines.size()));
        return rest.isEmpty() ? this : new Lyrics(List.copyOf(rest), timed, wordTimed, source);
    }

    /** True for a credit line: a role such as "Written by" or "作词", then a colon. */
    private static boolean isCredit(String text) {
        int colon = -1;
        for (int i = 0; i < Math.min(text.length(), 24); i++) {
            char c = text.charAt(i);
            if (c == ':' || c == '：') {
                colon = i;
                break;
            }
        }
        if (colon <= 0) return false;
        String role = text.substring(0, colon).strip().toLowerCase(Locale.ROOT);
        if (role.endsWith(" by")) role = role.substring(0, role.length() - 3).strip();
        return CREDITS.contains(role);
    }

    /** Words whose end wasn't given end where the next starts, the last where its line ends. */
    private static List<Word> ends(List<Word> ws, long lineEnd) {
        List<Word> out = new ArrayList<>();
        for (int i = 0; i < ws.size(); i++) {
            Word w = ws.get(i);
            long end = w.endMs() > w.ms() ? w.endMs() : i + 1 < ws.size() ? ws.get(i + 1).ms() : Math.max(lineEnd, w.ms() + 1);
            out.add(new Word(w.ms(), end, w.text()));
        }
        return List.copyOf(out);
    }

    /**
     * Times for a line's words when the lyrics only time lines: longer words
     * take longer, each letter sung for the same time, fitted to the line
     * within what singing allows; punctuation at a word's end is a short breath.
     * The last word holds to the line's end.
     */
    static List<Word> spread(String text, long start, long end) {
        List<String> words = new ArrayList<>();
        Matcher m = WORDS.matcher(text);
        while (m.find()) words.add(m.group());
        if (words.isEmpty()) return List.of();
        double[] letters = new double[words.size()];
        double total = 0;
        for (int i = 0; i < letters.length; i++) {
            String w = words.get(i).strip();
            long count = w.codePoints().filter(Character::isLetterOrDigit).count();
            // Short words still take a moment, and a word ending a phrase is followed by a breath.
            letters[i] = Math.max(2, count) + (Character.isLetterOrDigit(w.codePointBefore(w.length())) ? 0 : 2);
            total += letters[i];
        }
        double perLetter = Math.clamp((end - start) / total, MIN_LETTER_MS, MAX_LETTER_MS);
        List<Word> out = new ArrayList<>();
        double at = start;
        for (int i = 0; i < words.size(); i++) {
            long from = Math.min((long) at, end - 1);
            at += letters[i] * perLetter;
            long to = i == words.size() - 1 ? Math.max(end, from + 1) : Math.min((long) at, end);
            out.add(new Word(from, Math.max(to, from + 1), words.get(i)));
        }
        return List.copyOf(out);
    }

    private static long ms(String minutes, String seconds) {
        return Math.round((Long.parseLong(minutes) * 60 + Double.parseDouble(seconds.replace(':', '.'))) * 1000);
    }

    private static String join(List<Word> ws) {
        StringBuilder b = new StringBuilder();
        for (Word w : ws) b.append(w.text());
        return b.toString().strip();
    }

    // ---------------------------------------------------------------- reading along

    /** The line being sung at {@code ms} into the song: the last to have started, or -1 before the first or when not timed. */
    public int lineAt(long ms) {
        if (!timed) return -1;
        int lo = 0, hi = lines.size() - 1, at = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).ms() <= ms) {
                at = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return at;
    }

    /** How much of {@code w} has been sung at {@code ms}, from 0 to 1. */
    public static double sung(Word w, long ms) {
        if (ms <= w.ms()) return 0;
        if (ms >= w.endMs()) return 1;
        return (ms - w.ms()) / (double) (w.endMs() - w.ms());
    }

    // ---------------------------------------------------------------- finding

    /** The song's name without what a video or a reissue adds: "Song (Official Video)" and "Song - 2011 Remaster" are "Song". */
    public static String cleanTitle(String title) {
        String t = title.strip();
        // Bracketed notes, wherever they are.
        StringBuilder kept = new StringBuilder();
        int i = 0;
        while (i < t.length()) {
            char c = t.charAt(i);
            int close = c == '(' ? t.indexOf(')', i) : c == '[' ? t.indexOf(']', i) : -1;
            if (close > i && isReleaseNote(t.substring(i + 1, close))) {
                i = close + 1;
                continue;
            }
            kept.append(c);
            i++;
        }
        t = kept.toString().replaceAll("\\s{2,}", " ").strip();
        // A note after a dash at the end.
        int dash = dash(t, true);
        if (dash > 0 && isReleaseNote(t.substring(dash + 1))) t = t.substring(0, dash).strip();
        return t.isEmpty() ? title.strip() : t;
    }

    /** True for "Official Video", "2011 Remaster", "feat. Someone": nothing of the song's own name. */
    private static boolean isReleaseNote(String note) {
        String n = note.strip().toLowerCase(Locale.ROOT);
        if (n.startsWith("feat") || n.startsWith("ft.") || n.startsWith("ft ") || n.startsWith("with ")) return true;
        boolean any = false;
        for (String w : n.split("[^\\p{L}\\p{N}]+")) {
            if (w.isEmpty()) continue;
            if (!RELEASE_NOTES.contains(w) && !(w.length() == 4 && w.chars().allMatch(Character::isDigit))) return false;
            any = true;
        }
        return any;
    }

    /** Where the first or last " - " (or en or em dash) is, at its dash, or -1. */
    private static int dash(String s, boolean last) {
        int at = -1;
        for (int i = 1; i + 1 < s.length(); i++) {
            char c = s.charAt(i);
            if ((c == '-' || c == '–' || c == '—') && s.charAt(i - 1) == ' ' && s.charAt(i + 1) == ' ') {
                at = i;
                if (!last) break;
            }
        }
        return at;
    }

    /** The artist without what YouTube adds to a channel: "Band - Topic", "BandVEVO". */
    public static String cleanArtist(String artist) {
        if (artist == null) return "";
        String a = artist.strip();
        if (a.toLowerCase(Locale.ROOT).endsWith(" - topic")) a = a.substring(0, a.length() - 8);
        if (a.endsWith("VEVO")) a = a.substring(0, a.length() - 4);
        return a.strip();
    }

    /**
     * Title and artist to look for: cleaned, and a video named "Artist - Song"
     * split up when its artist is unknown or is the one before the dash.
     */
    public static String[] wanted(String title, String artist) {
        String t = cleanTitle(title), a = cleanArtist(artist);
        int dash = dash(t, false);
        if (dash > 0) {
            String before = t.substring(0, dash).strip(), after = t.substring(dash + 1).strip();
            if (!after.isEmpty() && (a.isEmpty() || before.equalsIgnoreCase(a))) return new String[] {after, before};
        }
        return new String[] {t, a};
    }

    /**
     * True when a site's song is the one wanted: the same name, and an artist in
     * common when both are known ("A & B" has A in common with "A feat. C").
     */
    public static boolean sameSong(String foundTitle, String foundArtist, String title, String artist) {
        if (foundTitle == null || !cleanTitle(foundTitle).equalsIgnoreCase(title)) return false;
        if (artist.isEmpty() || foundArtist == null || foundArtist.isBlank()) return true;
        List<String> found = artistNames(foundArtist);
        for (String a : artistNames(artist)) {
            if (found.contains(a)) return true;
        }
        return false;
    }

    /** The names in an artist credit: "A & B feat. C" is A, B and C. */
    private static List<String> artistNames(String artist) {
        String s = " " + cleanArtist(artist).toLowerCase(Locale.ROOT) + " ";
        for (String joiner : List.of(" feat. ", " feat ", " ft. ", " ft ", " featuring ", " with ", " and ", " x ")) s = s.replace(joiner, ",");
        List<String> out = new ArrayList<>();
        for (String a : s.split("[,&/;、]")) {
            if (!a.isBlank()) out.add(a.strip());
        }
        return out;
    }

    /** True when a site's song is close enough in length; any length counts when either is unknown. */
    public static boolean sameLength(double found, double seconds) {
        return Double.isNaN(found) || Double.isNaN(seconds) || Math.abs(found - seconds) <= MAX_SECONDS_OFF;
    }

    /**
     * The song among LRCLIB's {@code found} that's the one playing, or null:
     * close enough in length, then the same name, then the most timed.
     */
    public static Candidate pick(List<Candidate> found, String title, double seconds) {
        Candidate best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (Candidate c : found) {
            if (!sameLength(c.seconds(), seconds)) continue;
            boolean synced = c.synced() != null && !c.synced().isBlank(), plain = c.plain() != null && !c.plain().isBlank();
            if (!synced && !plain && !c.instrumental()) continue;
            double score = Double.isNaN(seconds) || Double.isNaN(c.seconds()) ? -MAX_SECONDS_OFF / 2 : -Math.abs(c.seconds() - seconds);
            if (c.title() != null && cleanTitle(c.title()).equalsIgnoreCase(title)) score += 10;
            if (synced) score += 5 + (c.synced().contains("<") ? 5 : 0);
            if (score > bestScore) {
                best = c;
                bestScore = score;
            }
        }
        return best;
    }
}
