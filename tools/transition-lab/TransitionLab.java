package lab;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import mix.cuemymusic.Automix;
import mix.cuemymusic.dsp.PitchTempoProcessor;

/**
 * Plays Cue My Music's automix in the browser, to judge it: every pair of songs that follow each other in a
 * playlist, blended by the mod's own {@link Automix} code exactly as the game blends them, with notes kept per
 * pair. Playlists come from the mod's settings (with its downloaded songs) and from links downloaded here with
 * yt-dlp (YouTube) or spotdl (Spotify).
 *
 * <p>Run {@code tools/transition-lab/run.sh}, then open http://localhost:8790.
 */
public final class TransitionLab {
    static final Path HOME = Path.of(System.getProperty("user.home"));
    static final Path LAB = Path.of(System.getProperty("lab.dir", "tools/transition-lab")).toAbsolutePath();
    static final Path DATA = LAB.resolve("data");
    static final Path NOTES = LAB.resolve("notes.json");
    /** Seconds of each song heard around a transition. */
    static final double LEAD = 12, TAIL = 12;
    /** As the game reads both songs through a transition. */
    static final int CHUNK = 2048;

    /** The mod's settings folders and download packs this machine has, newest first. */
    static final List<Path> CONFIGS = List.of(
            HOME.resolve("Library/Application Support/Polyfrost/OneClient-dev/clusters/26.3 Fabric/config/cuemymusic"),
            HOME.resolve("Library/Application Support/Polyfrost/OneClient/clusters/26.3 Fabric/config/cuemymusic"),
            HOME.resolve("Library/Application Support/PrismLauncher/cuemymusic"));
    static final List<Path> PACKS = List.of(
            HOME.resolve("Library/Application Support/Polyfrost/OneClient-dev/clusters/26.3 Fabric/resourcepacks/Cue My Music Downloads/assets/cuemymusic_dl"),
            HOME.resolve("Library/Application Support/Polyfrost/OneClient/clusters/26.3 Fabric/resourcepacks/Cue My Music Downloads/assets/cuemymusic_dl"),
            HOME.resolve("Library/Application Support/PrismLauncher/cuemymusic/downloads/assets/cuemymusic_dl"));

    record Song(String id, String title, String artist, Path file) {
    }

    record Playlist(String id, String name, String from, List<Song> songs) {
    }

    record Decoded(float rate, int channels, float[] samples) {
        long frames() {
            return samples.length / channels;
        }
    }

    static final Map<String, Song> SONGS = new ConcurrentHashMap<>();
    static final Map<String, Automix.Profile> PROFILES = new ConcurrentHashMap<>();
    static final Map<String, Object> RENDERS = new ConcurrentHashMap<>();
    static final Map<String, String> JOBS = new ConcurrentHashMap<>();
    static final ExecutorService WORK = Executors.newFixedThreadPool(2);

    public static void main(String[] args) throws IOException {
        Files.createDirectories(DATA.resolve("renders"));
        Files.createDirectories(DATA.resolve("profiles"));
        Files.createDirectories(DATA.resolve("imports"));
        int port = Integer.getInteger("lab.port", 8790);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.createContext("/", TransitionLab::handle);
        server.start();
        System.out.println("Transition lab on http://localhost:" + port);
    }

    // ------------------------------------------------------------------ web

    static void handle(HttpExchange x) throws IOException {
        try {
            String path = x.getRequestURI().getPath();
            Map<String, String> q = query(x.getRequestURI().getRawQuery());
            switch (path) {
                case "/" -> send(x, 200, "text/html; charset=utf-8", Files.readAllBytes(LAB.resolve("index.html")));
                case "/api/playlists" -> json(x, Json.write(playlistsJson()));
                case "/api/render" -> json(x, Json.write(render(q.get("a"), q.get("b"), q.getOrDefault("preset", "AUTO"))));
                case "/api/notes" -> {
                    if (x.getRequestMethod().equals("POST")) {
                        Map<String, Object> body = Json.object(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                        saveNote((String) body.get("key"), body);
                    }
                    json(x, Files.exists(NOTES) ? Files.readString(NOTES) : "{}");
                }
                case "/api/import" -> {
                    Map<String, Object> body = Json.object(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    json(x, Json.write(Map.of("job", startImport(((String) body.get("url")).trim()))));
                }
                case "/api/jobs" -> json(x, Json.write(new LinkedHashMap<>(JOBS)));
                default -> {
                    if (path.startsWith("/renders/") && path.endsWith(".wav")) {
                        Path f = DATA.resolve("renders").resolve(Path.of(path).getFileName().toString());
                        if (Files.exists(f)) sendFile(x, f);
                        else send(x, 404, "text/plain", "no such render".getBytes());
                    } else {
                        send(x, 404, "text/plain", "not found".getBytes());
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            send(x, 500, "application/json", Json.write(Map.of("error", String.valueOf(e.getMessage()))).getBytes(StandardCharsets.UTF_8));
        }
    }

    static Map<String, String> query(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null) return out;
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0) out.put(URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return out;
    }

    static void json(HttpExchange x, String body) throws IOException {
        send(x, 200, "application/json; charset=utf-8", body.getBytes(StandardCharsets.UTF_8));
    }

    static void send(HttpExchange x, int status, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(status, body.length);
        try (OutputStream o = x.getResponseBody()) {
            o.write(body);
        }
    }

    /** A file, with ranges, so the browser can seek in it. */
    static void sendFile(HttpExchange x, Path f) throws IOException {
        long size = Files.size(f);
        String range = x.getRequestHeaders().getFirst("Range");
        long from = 0, to = size - 1;
        if (range != null && range.startsWith("bytes=")) {
            String[] r = range.substring(6).split("-", 2);
            if (!r[0].isEmpty()) from = Long.parseLong(r[0]);
            if (r.length > 1 && !r[1].isEmpty()) to = Long.parseLong(r[1]);
        }
        x.getResponseHeaders().set("Content-Type", "audio/wav");
        x.getResponseHeaders().set("Accept-Ranges", "bytes");
        long length = to - from + 1;
        if (range != null) {
            x.getResponseHeaders().set("Content-Range", "bytes " + from + "-" + to + "/" + size);
            x.sendResponseHeaders(206, length);
        } else {
            x.sendResponseHeaders(200, length);
        }
        try (InputStream in = Files.newInputStream(f); OutputStream o = x.getResponseBody()) {
            in.skipNBytes(from);
            byte[] buf = new byte[1 << 16];
            long left = length;
            while (left > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) break;
                o.write(buf, 0, n);
                left -= n;
            }
        } catch (IOException e) {
            // The browser stopped reading, as when it seeks.
        }
    }

    // ------------------------------------------------------------------ playlists

    /** The mod's playlists, each with the songs found on disk, then the ones imported here. */
    static List<Playlist> playlists() throws IOException {
        Map<String, Map<String, Object>> credits = new LinkedHashMap<>();
        for (Path pack : PACKS) {
            Path c = pack.resolve("cuemymusic.json");
            if (!Files.exists(c)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> tracks = (Map<String, Map<String, Object>>) Json.object(Files.readString(c)).get("tracks");
            if (tracks != null) tracks.forEach(credits::putIfAbsent);
        }
        List<Playlist> out = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        for (Path config : CONFIGS) {
            Path c = config.resolve("config.json");
            if (!Files.exists(c)) continue;
            Object lists = Json.object(Files.readString(c)).get("playlists");
            if (!(lists instanceof List<?> l)) continue;
            for (Object o : l) {
                @SuppressWarnings("unchecked")
                Map<String, Object> p = (Map<String, Object>) o;
                String id = (String) p.get("id");
                if (seen.putIfAbsent(id, true) != null) continue;
                List<Song> songs = new ArrayList<>();
                for (Object s : (List<?>) p.get("songs")) {
                    String sound = (String) s;
                    Path file = downloaded(sound);
                    Map<String, Object> credit = credits.getOrDefault(sound, Map.of());
                    Song song = new Song(sound, (String) credit.getOrDefault("title", sound.substring(sound.lastIndexOf('/') + 1)),
                            (String) credit.getOrDefault("artist", ""), file);
                    songs.add(song);
                }
                out.add(new Playlist(id, (String) p.get("name"), config.toString().replace(HOME.toString(), "~"), songs));
            }
        }
        try (Stream<Path> dirs = Files.list(DATA.resolve("imports"))) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Path meta = dir.resolve("playlist.json");
                String name = Files.exists(meta) ? (String) Json.object(Files.readString(meta)).get("name") : dir.getFileName().toString();
                List<Song> songs = new ArrayList<>();
                try (Stream<Path> files = Files.list(dir)) {
                    for (Path f : files.filter(f -> f.toString().matches(".*\\.(opus|ogg|m4a|mp3|webm|flac|wav)$")).sorted().toList()) {
                        String base = f.getFileName().toString().replaceFirst("\\.[^.]+$", "");
                        String[] parts = base.replaceFirst("^\\d+ - ", "").split(" - ", 2);
                        String artist = parts.length == 2 ? parts[0] : "", title = parts.length == 2 ? parts[1] : parts[0];
                        songs.add(new Song("import:" + dir.getFileName() + "/" + f.getFileName(), title.replaceAll(" \\[[^]]+]$", ""), artist, f));
                    }
                }
                out.add(new Playlist("import:" + dir.getFileName(), name, "downloaded here", songs));
            }
        }
        for (Playlist p : out) for (Song s : p.songs()) SONGS.put(s.id(), s);
        return out;
    }

    static Path downloaded(String sound) {
        String name = sound.substring(sound.lastIndexOf('/') + 1) + ".ogg";
        for (Path pack : PACKS) {
            Path f = pack.resolve("sounds/music").resolve(name);
            if (Files.exists(f)) return f;
        }
        return null;
    }

    static List<Object> playlistsJson() throws IOException {
        List<Object> out = new ArrayList<>();
        for (Playlist p : playlists()) {
            List<Object> songs = new ArrayList<>();
            for (Song s : p.songs()) songs.add(Map.of("id", s.id(), "title", s.title(), "artist", s.artist(), "have", s.file() != null));
            out.add(Map.of("id", p.id(), "name", p.name(), "from", p.from(), "songs", songs));
        }
        return out;
    }

    // ------------------------------------------------------------------ importing

    /** Downloads a YouTube playlist with yt-dlp, or a Spotify one with spotdl, as a playlist of its own. */
    static String startImport(String url) {
        String job = Long.toString(System.currentTimeMillis(), 36);
        boolean spotify = url.contains("spotify.com");
        JOBS.put(job, "starting: " + url);
        WORK.execute(() -> {
            try {
                Path dir = DATA.resolve("imports").resolve(job);
                Files.createDirectories(dir);
                String name = spotify ? "Spotify " + url.replaceAll(".*/(playlist|album)/([^?]+).*", "$2") : title(url);
                Files.writeString(dir.resolve("playlist.json"), Json.write(Map.of("name", name, "url", url)));
                List<String> cmd = spotify
                        ? List.of("spotdl", "download", url, "--format", "opus", "--output", dir + "/{list-position} - {artists} - {title}.{output-ext}")
                        : List.of("yt-dlp", "-x", "--no-progress", "-o", dir + "/%(playlist_index)03d - %(artist,uploader)s - %(title)s [%(id)s].%(ext)s", url);
                Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                try (var lines = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = lines.readLine()) != null) {
                        if (!line.isBlank()) JOBS.put(job, name + ": " + line.strip());
                    }
                }
                JOBS.put(job, name + ": " + (p.waitFor() == 0 ? "done" : "finished with errors (exit " + p.exitValue() + ")"));
            } catch (Exception e) {
                JOBS.put(job, "failed: " + e.getMessage());
            }
        });
        return job;
    }

    static String title(String url) throws IOException, InterruptedException {
        Process p = new ProcessBuilder("yt-dlp", "--flat-playlist", "--print", "playlist_title", "--playlist-items", "1", url)
                .redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        p.waitFor();
        String line = out.lines().reduce((a, b) -> b).orElse("");
        return line.isEmpty() || line.equals("NA") || line.startsWith("ERROR") ? url : line;
    }

    // ------------------------------------------------------------------ notes

    static synchronized void saveNote(String key, Map<String, Object> body) throws IOException {
        Map<String, Object> notes = Files.exists(NOTES) ? Json.object(Files.readString(NOTES)) : new LinkedHashMap<>();
        Map<String, Object> note = new LinkedHashMap<>();
        for (String k : List.of("a", "b", "preset", "picked", "rating", "text")) if (body.get(k) != null) note.put(k, body.get(k));
        note.put("updated", java.time.Instant.now().toString());
        notes.put(key, note);
        Files.writeString(NOTES, Json.pretty(notes));
    }

    // ------------------------------------------------------------------ audio

    /** Decodes a song with ffmpeg to interleaved floats, at its own rate, in stereo as the mod's downloads are. */
    static Decoded decode(Path file) throws IOException, InterruptedException {
        Process probe = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=sample_rate",
                "-of", "csv=p=0", file.toString()).start();
        float rate = Float.parseFloat(new String(probe.getInputStream().readAllBytes()).strip().split("\\s+")[0]);
        probe.waitFor();
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-i", file.toString(), "-vn", "-ac", "2", "-f", "f32le", "-")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        byte[] raw = p.getInputStream().readAllBytes();
        p.waitFor();
        float[] samples = new float[raw.length / 4 / 2 * 2];
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(samples);
        return new Decoded(rate, 2, samples);
    }

    /** The song's profile, worked out as the game works it out, and kept. */
    static Automix.Profile profile(Song s, Decoded d) throws IOException {
        Automix.Profile cached = PROFILES.get(s.id());
        if (cached != null) return cached;
        Path saved = DATA.resolve("profiles").resolve(hash(s.file().toString() + Files.size(s.file())) + ".bin");
        if (Files.exists(saved)) {
            try (DataInputStream in = new DataInputStream(Files.newInputStream(saved))) {
                Automix.Profile p = Automix.Profile.read(in);
                if (p != null) {
                    PROFILES.put(s.id(), p);
                    return p;
                }
            }
        }
        Automix.Analyzer analyzer = new Automix.Analyzer(d.rate(), d.channels());
        // In blocks, as the game's decoder hands them over.
        for (int i = 0; i < d.samples().length; i += 8192) {
            int n = Math.min(8192, d.samples().length - i);
            analyzer.accept(Arrays.copyOfRange(d.samples(), i, i + n), n);
        }
        Automix.Profile p = analyzer.finish();
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(saved))) {
            p.write(out);
        }
        PROFILES.put(s.id(), p);
        return p;
    }

    /**
     * The transition from {@code a} into {@code b}, rendered once: {@link #LEAD} seconds of {@code a} before it,
     * the blend, and {@link #TAIL} seconds of {@code b} after, as the game would play it.
     */
    static Map<String, Object> render(String aId, String bId, String presetName) throws Exception {
        if (SONGS.isEmpty()) playlists();
        Song a = SONGS.get(aId), b = SONGS.get(bId);
        if (a == null || b == null || a.file() == null || b.file() == null) throw new IOException("song not on disk");
        Automix.Preset preset = Automix.Preset.valueOf(presetName);
        String key = hash(aId + ">" + bId + ">" + preset + ">" + Files.size(a.file()) + ">" + Files.size(b.file()) + ">v2");
        Path wav = DATA.resolve("renders").resolve(key + ".wav");
        Path meta = DATA.resolve("renders").resolve(key + ".json");
        Object lock = RENDERS.computeIfAbsent(key, k -> new Object());
        synchronized (lock) {
            if (Files.exists(meta) && Files.exists(wav)) return Json.object(Files.readString(meta));
            Decoded da = decode(a.file()), db = decode(b.file());
            Automix.Profile pa = profile(a, da), pb = profile(b, db);
            Map<String, Object> info = new LinkedHashMap<>();
            Automix.Plan plan;
            if (pa.blendsWith(pb)) {
                Automix.Transition t = preset == Automix.Preset.AUTO ? Automix.Transition.AUTO : Automix.Transition.AUTO.withPreset(preset);
                plan = Automix.plan(pa, pb, t);
            } else {
                // Different rates: the game crossfades for the Crossfade setting, 4 s unless it was changed.
                plan = Automix.crossfade(da.rate(), pa.start(), pa.end(), pb.start(), 4);
                info.put("fallback", "the songs' sample rates differ, so the game crossfades for 4 s instead");
            }
            float rate = da.rate();
            int ch = da.channels();
            long leadFrames = Math.min(plan.fadeStart(), Math.round(LEAD * rate));
            long fromA = plan.fadeStart() - leadFrames;
            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            // a alone, at its gain.
            writePcm(pcm, slice(da, fromA, plan.fadeStart()), (float) pa.gain());
            // The blend, frame for frame, b read from where it comes in, sped up or slowed down if beatmatched.
            Reader ra = new Reader(da, plan.fadeStart(), rate);
            Reader rb = new Reader(db, plan.enterAt(), rate);
            if (plan.stretch() != 1) rb.stretch(plan.stretch());
            Automix.Blend blend = new Automix.Blend(plan, ch, rate, pa.gain(), pb.gain(), pa.bpm(), Automix.loopFrames(pa, plan.fadeFrames()));
            while (!blend.done()) {
                float[] fa = ra.read(CHUNK), fb = rb.read(CHUNK);
                if (fa == null && fb == null) break;
                float[] out = new float[CHUNK * ch];
                blend.process(fa, fb, out, CHUNK);
                writePcm(pcm, out, 1);
            }
            // b alone, gliding back to its own speed.
            rb.glideHome(Math.round(Automix.GLIDE_SECONDS * rate));
            long tail = Math.round(TAIL * rate);
            for (long n = 0; n < tail; n += CHUNK) {
                float[] fb = rb.read(CHUNK);
                if (fb == null) break;
                writePcm(pcm, fb, (float) pb.gain());
            }
            writeWav(wav, pcm.toByteArray(), (int) rate, ch);
            info.put("url", "/renders/" + key + ".wav");
            info.put("preset", preset.name());
            info.put("picked", plan.preset().name());
            info.put("shape", plan.shape().toString());
            info.put("seconds", plan.fadeFrames() / (double) rate);
            info.put("at", leadFrames / (double) rate);
            info.put("aAt", plan.fadeStart() / (double) rate);
            info.put("aLength", da.frames() / (double) rate);
            info.put("bAt", plan.enterAt() / (double) rate);
            info.put("stretch", plan.stretch());
            info.put("bpmA", pa.bpm());
            info.put("bpmB", pb.bpm());
            info.put("keyA", pa.key());
            info.put("keyB", pb.key());
            Files.writeString(meta, Json.write(info));
            return info;
        }
    }

    static float[] slice(Decoded d, long from, long to) {
        return Arrays.copyOfRange(d.samples(), (int) (from * d.channels()), (int) (Math.min(to, d.frames()) * d.channels()));
    }

    static void writePcm(ByteArrayOutputStream out, float[] samples, float gain) {
        byte[] b = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            int v = Math.round(Math.clamp(samples[i] * gain, -1f, 1f) * 32767);
            b[i * 2] = (byte) v;
            b[i * 2 + 1] = (byte) (v >> 8);
        }
        out.writeBytes(b);
    }

    static void writeWav(Path f, byte[] pcm, int rate, int channels) throws IOException {
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVE".getBytes()).put("fmt ".getBytes()).putInt(16).putShort((short) 1)
                .putShort((short) channels).putInt(rate).putInt(rate * channels * 2).putShort((short) (channels * 2)).putShort((short) 16)
                .put("data".getBytes()).putInt(pcm.length);
        try (OutputStream o = Files.newOutputStream(f)) {
            o.write(h.array());
            o.write(pcm);
        }
    }

    static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** As the game's stream reader: exact frame counts, and a beatmatched song stretched without changing pitch. */
    static final class Reader {
        private final Automix.FrameReader frames;
        private final int channels;
        private final float rate;
        private PitchTempoProcessor stretcher;
        private boolean draining, finished;
        private double speed = 1, glideFrom = 1;
        private long glideFrames, glided;

        Reader(Decoded d, long from, float rate) {
            this.channels = d.channels();
            this.rate = rate;
            int[] at = {(int) Math.min(from * channels, d.samples().length)};
            this.frames = new Automix.FrameReader(() -> {
                if (at[0] >= d.samples().length) return null;
                int n = Math.min(CHUNK * channels, d.samples().length - at[0]);
                float[] block = Arrays.copyOfRange(d.samples(), at[0], at[0] + n);
                at[0] += n;
                return block;
            }, channels);
        }

        void stretch(double s) {
            stretcher = new PitchTempoProcessor(channels, rate);
            speed = s;
            stretcher.setParams(1, s);
        }

        void glideHome(long over) {
            if (speed == 1) return;
            glideFrom = speed;
            glideFrames = Math.max(1, over);
            glided = 0;
        }

        float[] read(int count) throws IOException {
            if (stretcher == null) return frames.read(count);
            if (glideFrames > 0) {
                glided = Math.min(glideFrames, glided + count);
                double f = glided / (double) glideFrames;
                speed = glided >= glideFrames ? 1 : glideFrom + (1 - glideFrom) * (0.5 - 0.5 * Math.cos(Math.PI * f));
                stretcher.setParams(1, speed);
                if (speed == 1) {
                    glideFrames = 0;
                    if (!finished) {
                        stretcher.finish();
                        draining = true;
                    }
                }
            }
            if (draining) {
                int k = Math.min(count, stretcher.available());
                float[] head = new float[k * channels];
                stretcher.take(head, 0, k);
                if (stretcher.available() == 0) {
                    stretcher = null;
                    draining = false;
                }
                if (k == count) return head;
                float[] rest = frames.read(count - k);
                if (rest == null) return k == 0 ? null : head;
                float[] out = Arrays.copyOf(head, head.length + rest.length);
                System.arraycopy(rest, 0, out, head.length, rest.length);
                return out;
            }
            while (stretcher.available() < count && !finished) {
                float[] in = frames.read(CHUNK);
                if (in == null) {
                    stretcher.finish();
                    finished = true;
                } else {
                    stretcher.put(in, 0, in.length / channels);
                }
            }
            int n = Math.min(count, stretcher.available());
            if (n == 0) return null;
            float[] out = new float[n * channels];
            stretcher.take(out, 0, n);
            return out;
        }
    }
}
