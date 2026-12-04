package mix.cuemymusic.downloads;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Telling songs apart by their words, without the game: whether a match is the right song, when two
 * copies are the same song, what a video's title is without its upload noise, and why a download
 * failed, in words.
 */
final class Matching {
    /** Words that describe the upload, not the song: a title with or without them is the same song. */
    private static final Set<String> TITLE_NOISE = Set.of(
            "official", "video", "audio", "lyric", "lyrics", "visualizer", "visualiser", "music", "hd", "hq", "4k",
            "explicit", "clean", "remaster", "remastered", "topic");

    private Matching() {
    }

    /**
     * Whether the YouTube title names this song. Words in the Spotify title all
     * have to be there; extra words in the YouTube title ("Official Video") are
     * fine. A qualifier in brackets or after a dash ("Remix", "Live") has to
     * match too, so a remix isn't taken for the original.
     */
    static boolean titleMatches(String spotify, String youtube) {
        if (spotify.isBlank() || youtube.isBlank()) return false;
        String core = spotify.replaceAll("\\s*[\\[(].*$", "").replaceAll(
                "(?i)\\s+-\\s+(?:\\d{4}\\s+)?(?:remaster(?:ed)?|digital remaster|mono|stereo|single version|album version|radio edit|deluxe).*$", "");
        Set<String> want = words(core), have = words(youtube);
        if (want.isEmpty() || have.isEmpty()) return false;
        int found = 0;
        for (String word : want) if (have.contains(word)) found++;
        if (found < Math.ceil(want.size() * 0.8)) return false;

        String tail = spotify.substring(core.length());
        if (!tail.isBlank() && !tail.toLowerCase(Locale.ROOT).matches("^\\s*[\\[(]\\s*(feat|ft|featuring|with|prod)\\b.*")) {
            for (String word : words(tail)) {
                if (word.chars().allMatch(Character::isDigit)) continue;
                if (!have.contains(word)) return false;
            }
        }
        return true;
    }

    /** True when the Spotify artist is named in the YouTube artist, channel or title ("Kesha" in "KeshaVEVO"). */
    static boolean artistMatches(String spotify, String youtube) {
        String a = squash(spotify), b = squash(youtube);
        return a.length() >= 3 && b.contains(a);
    }

    /** True when a match is close enough to download without asking. */
    static boolean sure(String title, String artist, int seconds, String youtubeTitle, String youtubeArtist, double youtubeSeconds) {
        return titleMatches(title, youtubeTitle) && artistMatches(artist, youtubeArtist)
                && seconds > 0 && !Double.isNaN(youtubeSeconds) && Math.abs(seconds - youtubeSeconds) <= 20;
    }

    private static String squash(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    /**
     * The same for two copies of one song: its title's words without upload
     * noise, a featured artist or a "- Remastered" tail, and its main artist.
     * A remix or live take keeps its qualifier, so it stays a song of its own.
     */
    static String songKey(String title, String artist) {
        String t = title.replaceAll("(?i)\\s*[\\[(]\\s*(feat|ft|featuring|with|prod)\\b[^\\])]*[\\])]?", "")
                .replaceAll("(?i)\\s+-\\s+(?:\\d{4}\\s+)?(?:remaster(?:ed)?|digital remaster|single version|album version|radio edit).*$", "");
        // "x" only joins two names with spaces around it, so "X" and "X Ambassadors" stay whole.
        String main = artist;
        for (String part : artist.split("(?i)\\s*(?:,|&|\\bfeat\\.?|\\bft\\.?)\\s*|\\s+x\\s+")) {
            if (!part.isBlank()) {
                main = part;
                break;
            }
        }
        return String.join(" ", new TreeSet<>(words(t))) + "|" + String.join(" ", new TreeSet<>(words(main)));
    }

    static Set<String> words(String s) {
        Set<String> out = new HashSet<>();
        for (String word : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (!word.isBlank() && !TITLE_NOISE.contains(word)) out.add(word);
        }
        return out;
    }

    /**
     * A video's title as a song's: without "Artist - " in front, or a bracket of upload noise
     * ("[Official Audio]", "(Lyric Video)") at the end. A bracket that names a version, such as
     * "(Remix)" or "(feat. A)", stays.
     */
    static String cleanTitle(String title, String artist) {
        String t = title.strip();
        if (!artist.isBlank()) {
            String lead = artist.strip() + " - ";
            if (t.regionMatches(true, 0, lead, 0, lead.length())) t = t.substring(lead.length()).strip();
        }
        while (true) {
            var m = java.util.regex.Pattern.compile("\\s*[\\[(]([^\\[\\]()]*)[\\])]\\s*$").matcher(t);
            if (!m.find()) break;
            Set<String> inside = new HashSet<>(List.of(m.group(1).toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")));
            inside.remove("");
            if (inside.isEmpty() || !TITLE_NOISE.containsAll(inside)) break;
            t = t.substring(0, m.start()).strip();
        }
        return t.isEmpty() ? title.strip() : t;
    }

    /** "YouTube", "SoundCloud" or "Spotify" for a song's source id or link, or "" for anything else. */
    static String site(String sourceIdOrLink) {
        String s = sourceIdOrLink.toLowerCase(Locale.ROOT);
        if (s.startsWith("youtube") || s.contains("youtube.com") || s.contains("youtu.be")) return "YouTube";
        if (s.startsWith("soundcloud") || s.contains("soundcloud.com")) return "SoundCloud";
        if (s.contains("spotify.com")) return "Spotify";
        if (s.startsWith("bandcamp") || s.contains("bandcamp.com")) return "Bandcamp";
        return "";
    }

    /** Why a download failed, in words, from yt-dlp's last error line. */
    static String reason(String error) {
        String e = error == null ? "" : error.toLowerCase(Locale.ROOT);
        if (e.isBlank()) return "It didn't download";
        if (e.contains("country") || e.contains("geo restrict") || e.contains("geo-restrict")) return "Blocked in your country";
        if (e.contains("private video") || e.contains("is private")) return "It's private";
        if (e.contains("confirm your age") || e.contains("age-restricted") || e.contains("age restricted")) return "Age-restricted";
        if (e.contains("not a bot")) return "YouTube asked to sign in. Try again later";
        if (e.contains("members-only") || e.contains("join this channel") || e.contains("members only")) return "For channel members only";
        if (e.contains("429") || e.contains("too many requests")) return "Too many downloads. Try again later";
        if (e.contains("does not pass filter") || e.contains("live event") || e.contains("is live")) return "Too long, or live";
        if (e.contains("removed") || e.contains("unavailable") || e.contains("does not exist") || e.contains("terminated")
                || e.contains("404")) {
            return "No longer on " + (e.contains("soundcloud") ? "SoundCloud" : "YouTube");
        }
        if (e.contains("unable to download webpage") || e.contains("timed out") || e.contains("connection")
                || e.contains("network") || e.contains("resolve host")) {
            return "No connection";
        }
        if (e.contains("convert")) return "Couldn't convert it";
        String line = error.strip().replaceFirst("^\\[[^\\]]*\\]\\s*", "").replaceFirst("^[\\w-]{6,}:\\s*", "");
        return line.length() > 60 ? line.substring(0, 57).stripTrailing() + "..." : line;
    }
}
