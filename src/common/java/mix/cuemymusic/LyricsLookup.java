package mix.cuemymusic;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.zip.Inflater;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Finds songs' lyrics on three sites at once: LRCLIB (lrclib.net), lrc.red and
 * KuGou. The best found wins: words timed, then lines timed, then plain. Each
 * song is looked up once, in the background; a lookup that failed for want of
 * a connection is tried again 30 seconds later, while one that found nothing isn't.
 * What's found is saved in {@code config/cuemymusic/lyrics/}, so a song is only
 * looked up once; a song with no lyrics anywhere is looked up again after a week.
 *
 * <p>Asking these three, and trying again that way, follows EvergreenHUD by
 * Polyfrost (https://github.com/Polyfrost/EvergreenHUD), whose lyrics HUD
 * showed it works well. None of its code is used here.
 */
public final class LyricsLookup {
    public enum Status { LOADING, FOUND, INSTRUMENTAL, NONE, FAILED }

    /** Where a song's lookup is; {@code lyrics} only when found, {@code at} when it was decided. */
    public record Result(Status status, Lyrics lyrics, long at) {
        static final Result LOADING = new Result(Status.LOADING, null, 0);
        public static final Result INSTRUMENTAL = new Result(Status.INSTRUMENTAL, null, 0);
    }

    private static final Logger LOG = LoggerFactory.getLogger("cuemymusic");
    private static final long RETRY_MS = 30_000;
    // The sites ask apps to say who they are.
    private static final String AGENT = "Cue My Music (https://github.com/simply-sunny/cue-my-music)";
    private static final ExecutorService ASK = Executors.newVirtualThreadPerTaskExecutor();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).executor(ASK).build();
    /** KuGou's lyrics come XORed with this, after a 4 byte "krc1", then deflated: the KRC format's own key, as every reader of it has. */
    private static final byte[] KRC_KEY = {64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, (byte) 206, (byte) 210, 110, 105};
    private static final Map<String, Result> FOUND = new ConcurrentHashMap<>();

    private LyricsLookup() {
    }

    /** One site's answer: lyrics, null for nothing, or {@link #INSTRUMENTAL_FOUND}. Throws when it can't be reached. */
    private interface Site {
        Lyrics find(String title, String artist, double seconds) throws Exception;
    }

    /** Stands for "the site says the song has no words". */
    private static final Lyrics INSTRUMENTAL_FOUND = Lyrics.parse(null, Lyrics.BREAK, "instrumental");

    /** The lyrics of the song {@code key} names, starting the lookup the first time it's asked for, or again once a failure is old. */
    public static Result get(String key, String title, String artist, double seconds) {
        Result r = FOUND.get(key);
        if (r != null && !(r.status() == Status.FAILED && System.currentTimeMillis() - r.at() >= RETRY_MS)) return r;
        if (r == null ? FOUND.putIfAbsent(key, Result.LOADING) != null : !FOUND.replace(key, r, Result.LOADING)) return FOUND.get(key);
        String[] want = Lyrics.wanted(title, artist);
        ASK.execute(() -> {
            Result saved = load(key, title, artist);
            Result found = saved != null ? saved : find(want[0], want[1], seconds);
            if (saved == null) save(key, title, artist, found);
            FOUND.put(key, found);
        });
        return Result.LOADING;
    }

    /** Tries a failed lookup again now. */
    public static void retry(String key) {
        FOUND.computeIfPresent(key, (k, r) -> r.status() == Status.FAILED ? new Result(Status.FAILED, null, 0) : r);
    }

    // ---------------------------------------------------------------- saved

    private static final long NONE_KEPT_MS = 7L * 24 * 60 * 60 * 1000;
    private static final Gson GSON = new Gson();

    /** A song's lyrics as saved: what was found, for which title and artist, and when. */
    private record Saved(String song, String title, String artist, Status status, long at,
            List<Lyrics.Line> lines, boolean timed, boolean wordTimed, String source) {
    }

    /** The file a song's lyrics are saved in, named from its key, title and artist. */
    private static Path file(String key, String title, String artist) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest((key + "\n" + title + "\n" + artist).getBytes(StandardCharsets.UTF_8));
            return CueFiles.dir().resolve("lyrics").resolve(HexFormat.of().formatHex(hash, 0, 10) + ".json");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The saved lyrics, or null if there are none, they're for another song, or "none" was found over a week ago. */
    private static Result load(String key, String title, String artist) {
        Path p = file(key, title, artist);
        if (!Files.isRegularFile(p)) return null;
        try {
            Saved s = GSON.fromJson(Files.readString(p), Saved.class);
            if (s == null || !key.equals(s.song()) || !title.equals(s.title()) || !artist.equals(s.artist())) return null;
            return switch (s.status()) {
                case FOUND -> s.lines() == null || s.lines().isEmpty() ? null
                        : new Result(Status.FOUND, Lyrics.saved(s.lines(), s.timed(), s.wordTimed(), s.source()).withoutTitle(title, artist), s.at());
                case INSTRUMENTAL -> new Result(Status.INSTRUMENTAL, null, s.at());
                case NONE -> System.currentTimeMillis() - s.at() < NONE_KEPT_MS ? new Result(Status.NONE, null, s.at()) : null;
                default -> null;
            };
        } catch (Exception e) {
            LOG.warn("Couldn't read the saved lyrics {}: {}", p.getFileName(), e.toString());
            return null;
        }
    }

    /** Saves what a lookup found. A failure isn't saved: it's tried again. */
    private static void save(String key, String title, String artist, Result r) {
        if (r.status() == Status.FAILED || r.status() == Status.LOADING) return;
        Lyrics l = r.lyrics();
        Saved s = new Saved(key, title, artist, r.status(), r.at(), l == null ? null : l.lines(),
                l != null && l.timed(), l != null && l.wordTimed(), l == null ? null : l.source());
        Path p = file(key, title, artist);
        try {
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(s));
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            LOG.warn("Couldn't save the lyrics of {}: {}", title, e.toString());
        }
    }

    // ---------------------------------------------------------------- finding

    private static Result find(String title, String artist, double seconds) {
        List<Site> sites = List.of(LyricsLookup::lrclib, LyricsLookup::lrcRed, LyricsLookup::kugou);
        List<CompletableFuture<Lyrics>> asked = new ArrayList<>();
        for (Site s : sites) asked.add(CompletableFuture.supplyAsync(attempt(s, title, artist, seconds), ASK));
        Lyrics best = null;
        boolean instrumental = false;
        int failed = 0;
        // In the sites' order, so a tie goes to the first.
        for (CompletableFuture<Lyrics> f : asked) {
            Lyrics l;
            try {
                l = f.join();
            } catch (Exception e) {
                failed++;
                continue;
            }
            if (l == INSTRUMENTAL_FOUND) instrumental = true;
            else if (l != null && (best == null || l.rank() > best.rank())) best = l;
        }
        long now = System.currentTimeMillis();
        if (best != null) return new Result(Status.FOUND, best.withoutTitle(title, artist), now);
        if (instrumental) return new Result(Status.INSTRUMENTAL, null, now);
        return new Result(failed > 0 ? Status.FAILED : Status.NONE, null, now);
    }

    private static Supplier<Lyrics> attempt(Site site, String title, String artist, double seconds) {
        return () -> {
            try {
                return site.find(title, artist, seconds);
            } catch (Exception e) {
                LOG.warn("Couldn't look up the lyrics of {}: {}", title, e.toString());
                throw new IllegalStateException(e);
            }
        };
    }

    // ---------------------------------------------------------------- LRCLIB

    private static Lyrics lrclib(String title, String artist, double seconds) throws Exception {
        String base = "https://lrclib.net/api/search?";
        List<Lyrics.Candidate> found = lrclibSearch(base + (artist.isEmpty() ? "q=" + encode(title)
                : "track_name=" + encode(title) + "&artist_name=" + encode(artist)));
        // An artist named differently there still finds the song by its title and length.
        if (Lyrics.pick(found, title, seconds) == null && !artist.isEmpty()) found = lrclibSearch(base + "q=" + encode(title + " " + artist));
        Lyrics.Candidate c = Lyrics.pick(found, title, seconds);
        if (c == null) return null;
        if (c.instrumental()) return INSTRUMENTAL_FOUND;
        return Lyrics.parse(c.synced(), c.plain(), "LRCLIB");
    }

    private static List<Lyrics.Candidate> lrclibSearch(String url) throws Exception {
        List<Lyrics.Candidate> out = new ArrayList<>();
        for (JsonElement e : JsonParser.parseString(get(url)).getAsJsonArray()) {
            JsonObject o = e.getAsJsonObject();
            out.add(new Lyrics.Candidate(text(o, "trackName"), text(o, "artistName"), number(o, "duration"),
                    o.has("instrumental") && !o.get("instrumental").isJsonNull() && o.get("instrumental").getAsBoolean(),
                    text(o, "syncedLyrics"), text(o, "plainLyrics")));
        }
        return out;
    }

    // ---------------------------------------------------------------- lrc.red

    private static Lyrics lrcRed(String title, String artist, double seconds) throws Exception {
        JsonObject result = JsonParser.parseString(get("https://lrc.red/search.json?q=" + encode((title + " " + artist).trim())))
                .getAsJsonObject();
        JsonArray hits = result.has("hits") ? result.getAsJsonArray("hits") : new JsonArray();
        for (JsonElement e : hits) {
            JsonObject o = e.getAsJsonObject();
            String isrc = text(o, "isrc");
            if (isrc == null || !Lyrics.sameLength(number(o, "duration"), seconds)) continue;
            if (!Lyrics.sameSong(text(o, "title"), text(o, "artist"), title, artist)) continue;
            return Lyrics.parseLyricsFile(get("https://lrc.red/s/" + encode(isrc) + ".lyricsfile.yaml"));
        }
        return null;
    }

    // ---------------------------------------------------------------- KuGou

    private static Lyrics kugou(String title, String artist, double seconds) throws Exception {
        String keyword = artist.isEmpty() ? title : artist + " - " + title;
        String url = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=" + encode(keyword)
                + (Double.isNaN(seconds) ? "" : "&duration=" + Math.round(seconds * 1000));
        JsonObject result = JsonParser.parseString(get(url)).getAsJsonObject();
        if (!result.has("candidates")) return null;
        for (JsonElement e : result.getAsJsonArray("candidates")) {
            JsonObject c = e.getAsJsonObject();
            double length = number(c, "duration") / 1000;
            String id = text(c, "id"), key = text(c, "accesskey");
            if (id == null || key == null || !Lyrics.sameLength(length, seconds)) continue;
            if (!Lyrics.sameSong(text(c, "song"), text(c, "singer"), title, artist)) continue;
            JsonObject file = JsonParser.parseString(get("https://lyrics.kugou.com/download?ver=1&client=pc&id=" + encode(id)
                    + "&accesskey=" + encode(key) + "&fmt=krc&charset=utf8")).getAsJsonObject();
            String content = text(file, "content");
            if (content == null) continue;
            return Lyrics.parseKrc(krc(Base64.getDecoder().decode(content)), title, artist);
        }
        return null;
    }

    /** A KRC file unpacked to its text. */
    static String krc(byte[] file) throws Exception {
        if (file.length < 4 || !new String(file, 0, 4, StandardCharsets.US_ASCII).equals("krc1")) throw new IllegalStateException("not a KRC file");
        byte[] packed = new byte[file.length - 4];
        for (int i = 0; i < packed.length; i++) packed[i] = (byte) (file[i + 4] ^ KRC_KEY[i % KRC_KEY.length]);
        Inflater inflater = new Inflater();
        inflater.setInput(packed);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        while (!inflater.finished()) {
            int n = inflater.inflate(buf);
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break;
            out.write(buf, 0, n);
        }
        inflater.end();
        return out.toString(StandardCharsets.UTF_8);
    }

    // ---------------------------------------------------------------- web

    private static String get(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).header("User-Agent", AGENT).GET().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new IllegalStateException(URI.create(url).getHost() + " answered " + response.statusCode());
        return response.body();
    }

    private static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static double number(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? Double.NaN : e.getAsDouble();
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
