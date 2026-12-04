package mix.cuemymusic.downloads;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.zip.GZIPInputStream;

import mix.cuemymusic.CueFiles;

/**
 * yt-dlp and ffmpeg, which downloading runs. The player never sees them: a copy already on the
 * computer is used where there is one, and otherwise the mod fetches its own into its folder the
 * first time a download asks, and keeps that copy up to date. ffmpeg must have libvorbis, the good
 * Vorbis encoder; one without it (as Homebrew's can be) is used only with oggenc, else the mod's own.
 *
 * <p>Found tools, or null for each that's missing. {@link #find} never fetches; {@link #ensure} does.
 */
record Tools(Path ytDlp, Path ffmpeg, Path oggenc) {
    static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac");
    private static final String ARCH = arch();
    private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15)).build();
    /** How often the mod's own yt-dlp asks for its update: sites change, and an old copy stops working. */
    private static final long UPDATE_EVERY_MS = 3L * 24 * 60 * 60 * 1000;
    private static final Object LOCK = new Object();
    private static Tools cached;
    private static long cachedAt;

    boolean ready() {
        return ytDlp != null && ffmpeg != null;
    }

    /** The tools found now, without fetching any; checked again every few seconds, as finding them touches the disk. */
    static Tools find() {
        synchronized (LOCK) {
            long now = System.nanoTime();
            if (cached == null || now - cachedAt > 3_000_000_000L) {
                cached = look();
                cachedAt = now;
            }
            return cached;
        }
    }

    /**
     * Both tools, fetching the mod's own copy of whatever is missing. {@code progress} hears how far the
     * fetch is, 0 to 1, as it goes. Throws with a reason in the player's words if it can't.
     */
    static Tools ensure(DoubleConsumer progress, BooleanSupplier cancelled) throws IOException {
        synchronized (LOCK) {
            Tools found = look();
            if (found.ready()) {
                cached = found;
                cachedAt = System.nanoTime();
                return found;
            }
            Path dir = dir();
            Files.createDirectories(dir);
            boolean needYtDlp = found.ytDlp() == null, needFfmpeg = found.ffmpeg() == null;
            double share = needYtDlp && needFfmpeg ? 0.5 : 1;
            try {
                if (needYtDlp) {
                    fetch(ytDlpUrl(), ownYtDlp(), false, f -> progress.accept(f * share), cancelled);
                    stamp(updatedStamp());
                }
                if (needFfmpeg) {
                    fetch(ffmpegUrl(), ownFfmpeg(), true, f -> progress.accept((needYtDlp ? 0.5 : 0) + f * share), cancelled);
                }
            } catch (IOException e) {
                DownloadsClient.LOG.warn("Couldn't fetch the download tools", e);
                throw new IOException(reason(e), e);
            }
            cached = look();
            cachedAt = System.nanoTime();
            if (!cached.ready()) throw new IOException(tr("cuemymusic_downloads.reason.setup"));
            return cached;
        }
    }

    /**
     * Makes sure yt-dlp is as new as it gets, when a download failed in a way an old copy would: the
     * mod's own copy updates itself, and where the computer's copy was in use, the mod's own takes over.
     * Returns true if anything changed, so the download is worth trying again.
     */
    static boolean freshen(BooleanSupplier cancelled) {
        synchronized (LOCK) {
            try {
                Path own = ownYtDlp();
                if (Files.isRegularFile(own)) {
                    if (System.currentTimeMillis() - stampAge(updatedStamp()) < 60_000) return false;
                    boolean updated = update(own);
                    stamp(updatedStamp());
                    return updated;
                }
                fetch(ytDlpUrl(), own, false, f -> {
                }, cancelled);
                stamp(updatedStamp());
                return true;
            } catch (IOException e) {
                DownloadsClient.LOG.warn("Couldn't update yt-dlp", e);
                return false;
            } finally {
                cached = null;
            }
        }
    }

    /** The mod's own yt-dlp asks for its update every few days, quietly, before a download. */
    static void keepFresh() {
        synchronized (LOCK) {
            Path own = ownYtDlp();
            if (!Files.isRegularFile(own) || !own.equals(find().ytDlp())) return;
            if (System.currentTimeMillis() - stampAge(updatedStamp()) < UPDATE_EVERY_MS) return;
            try {
                update(own);
            } catch (IOException e) {
                DownloadsClient.LOG.info("yt-dlp couldn't check for its update: {}", e.toString());
            }
            stamp(updatedStamp());
        }
    }

    /** True if {@code error} from yt-dlp reads like YouTube changed and an older yt-dlp can't keep up. */
    static boolean looksOutdated(String error) {
        String e = error == null ? "" : error.toLowerCase(Locale.ROOT);
        return e.contains("sign in to confirm") || e.contains("not a bot") || e.contains("unable to extract")
                || e.contains("nsig") || e.contains("requested format is not available") || e.contains("http error 403")
                || e.contains("precondition check failed") || e.contains("please report this issue")
                || e.contains("failed to parse json") || e.contains("unsupported url");
    }

    /** True while the mod's own copies are in use rather than the computer's. */
    static boolean own(Tools t) {
        return t.ytDlp() != null && t.ytDlp().equals(ownYtDlp());
    }

    // ------------------------------------------------------------------ finding

    private static Tools look() {
        Path ytDlp = first(ownYtDlp(), find("yt-dlp"));
        Path oggenc = find("oggenc");
        Path ffmpeg = find("ffmpeg");
        // A computer's ffmpeg without libvorbis makes songs that sound worse: oggenc stands in, else the mod's own ffmpeg.
        if (ffmpeg != null && oggenc == null && !hasLibVorbis(ffmpeg)) ffmpeg = null;
        if (ffmpeg == null) {
            Path own = ownFfmpeg();
            if (Files.isRegularFile(own)) ffmpeg = own;
        }
        return new Tools(ytDlp, ffmpeg, oggenc);
    }

    private static Path first(Path own, Path system) {
        if (Files.isRegularFile(own)) return own;
        return system;
    }

    private static Path find(String name) {
        if (Boolean.getBoolean("cuemymusic.tools.own")) return null;
        String file = WINDOWS ? name + ".exe" : name;
        for (Path dir : searchPath()) {
            Path p = dir.resolve(file);
            if (Files.isRegularFile(p) && Files.isExecutable(p)) return p;
        }
        return null;
    }

    private static Set<Path> searchPath() {
        Set<Path> dirs = new LinkedHashSet<>();
        String path = System.getenv("PATH");
        if (path != null) {
            for (String d : path.split(File.pathSeparator)) {
                if (!d.isBlank()) dirs.add(Path.of(d));
            }
        }
        String home = System.getProperty("user.home");
        if (WINDOWS) {
            String local = System.getenv("LOCALAPPDATA");
            if (local != null) dirs.add(Path.of(local, "Microsoft", "WinGet", "Links"));
        } else {
            for (String d : List.of("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin", "/snap/bin")) dirs.add(Path.of(d));
        }
        if (home != null) dirs.add(Path.of(home, ".local", "bin"));
        return dirs;
    }

    /** The mod's own tools: in its folder, which Prism instances share. A system property moves it, for tests. */
    static Path dir() {
        String set = System.getProperty("cuemymusic.tools.dir");
        return set != null ? Path.of(set) : CueFiles.dir().resolve("tools");
    }

    private static Path ownYtDlp() {
        return dir().resolve(WINDOWS ? "yt-dlp.exe" : "yt-dlp");
    }

    private static Path ownFfmpeg() {
        return dir().resolve(WINDOWS ? "ffmpeg.exe" : "ffmpeg");
    }

    private static Path updatedStamp() {
        return dir().resolve("yt-dlp.updated");
    }

    // ------------------------------------------------------------------ libvorbis

    private static Path libVorbisFor;
    private static boolean libVorbis;

    /** Whether this ffmpeg has libvorbis, checked once per ffmpeg. */
    static boolean hasLibVorbis(Path ffmpeg) {
        synchronized (LOCK) {
            if (!ffmpeg.equals(libVorbisFor)) {
                boolean found = false;
                try {
                    Process p = new ProcessBuilder(ffmpeg.toString(), "-hide_banner", "-encoders").redirectErrorStream(true).start();
                    try (BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = out.readLine()) != null) found |= line.contains(" libvorbis ");
                    }
                    p.waitFor();
                } catch (IOException e) {
                    DownloadsClient.LOG.warn("Couldn't ask {} what it encodes", ffmpeg, e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                libVorbis = found;
                libVorbisFor = ffmpeg;
            }
            return libVorbis;
        }
    }

    // ------------------------------------------------------------------ fetching

    /** The one-file yt-dlp for this computer, from its releases. */
    private static String ytDlpUrl() {
        String base = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/";
        if (WINDOWS) return base + (ARCH.equals("arm64") ? "yt-dlp_arm64.exe" : ARCH.equals("ia32") ? "yt-dlp_x86.exe" : "yt-dlp.exe");
        if (MAC) return base + "yt-dlp_macos";
        return base + (ARCH.equals("arm64") ? "yt-dlp_linux_aarch64" : "yt-dlp_linux");
    }

    /** A one-file ffmpeg with libvorbis for this computer, gzipped, from the ffmpeg-static releases. */
    private static String ffmpegUrl() {
        String os = WINDOWS ? "win32" : MAC ? "darwin" : "linux";
        String arch = WINDOWS ? "x64" : ARCH;
        return "https://github.com/eugeneware/ffmpeg-static/releases/latest/download/ffmpeg-" + os + "-" + arch + ".gz";
    }

    private static String arch() {
        String a = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (a.contains("aarch64") || a.contains("arm64")) return "arm64";
        if (a.equals("x86") || a.equals("i386") || a.equals("i686")) return "ia32";
        if (a.startsWith("arm")) return "arm";
        return "x64";
    }

    /** Downloads {@code url} to {@code to}, unzipping it if {@code gzipped}, then makes it runnable and checks it runs. */
    private static void fetch(String url, Path to, boolean gzipped, DoubleConsumer progress, BooleanSupplier cancelled) throws IOException {
        Path part = to.resolveSibling(to.getFileName() + ".part");
        try {
            HttpResponse<InputStream> r = HTTP.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMinutes(10)).header("User-Agent", "CueMyMusic").build(), HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " for " + url);
            long length = r.headers().firstValueAsLong("Content-Length").orElse(-1);
            try (InputStream raw = r.body(); OutputStream out = Files.newOutputStream(part)) {
                InputStream in = gzipped ? new GZIPInputStream(new Counting(raw, length, progress, cancelled)) : new Counting(raw, length, progress, cancelled);
                in.transferTo(out);
            }
            if (!WINDOWS) {
                Files.setPosixFilePermissions(part, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                        PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE));
            }
            Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
            if (!runs(to)) {
                Files.deleteIfExists(to);
                throw new IOException(to.getFileName() + " doesn't run on this computer");
            }
            progress.accept(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    /** Reads through to {@code in}, telling {@code progress} how far along the {@code length} bytes it is. */
    private static final class Counting extends InputStream {
        private final InputStream in;
        private final long length;
        private final DoubleConsumer progress;
        private final BooleanSupplier cancelled;
        private long read;

        Counting(InputStream in, long length, DoubleConsumer progress, BooleanSupplier cancelled) {
            this.in = in;
            this.length = length;
            this.progress = progress;
            this.cancelled = cancelled;
        }

        @Override
        public int read() throws IOException {
            int b = in.read();
            if (b >= 0) count(1);
            return b;
        }

        @Override
        public int read(byte[] buf, int off, int len) throws IOException {
            int n = in.read(buf, off, len);
            if (n > 0) count(n);
            return n;
        }

        private void count(int n) throws IOException {
            if (cancelled.getAsBoolean()) throw new IOException("Cancelled");
            read += n;
            if (length > 0) progress.accept(Math.min(0.99, read / (double) length));
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    /** True if the tool starts and says its version. */
    private static boolean runs(Path tool) {
        try {
            Process p = new ProcessBuilder(tool.toString(), tool.getFileName().toString().startsWith("ffmpeg") ? "-version" : "--version")
                    .redirectErrorStream(true).start();
            try (InputStream in = p.getInputStream()) {
                in.transferTo(OutputStream.nullOutputStream());
            }
            return p.waitFor() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Runs the one-file yt-dlp's own update. True if it got a newer one. */
    private static boolean update(Path ytDlp) throws IOException {
        List<String> out = new ArrayList<>();
        try {
            Process p = new ProcessBuilder(ytDlp.toString(), "-U").redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) out.add(line);
            }
            p.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        String text = String.join("\n", out).toLowerCase(Locale.ROOT);
        boolean updated = text.contains("updated yt-dlp to");
        if (updated) DownloadsClient.LOG.info("Updated yt-dlp");
        return updated;
    }

    private static void stamp(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, String.valueOf(System.currentTimeMillis()));
        } catch (IOException e) {
            DownloadsClient.LOG.info("Couldn't note when yt-dlp was updated: {}", e.toString());
        }
    }

    private static long stampAge(Path file) {
        try {
            return Files.isRegularFile(file) ? Long.parseLong(Files.readString(file).strip()) : 0;
        } catch (IOException | NumberFormatException e) {
            return 0;
        }
    }

    /** Why the tools couldn't be fetched, in the player's words. */
    private static String reason(IOException e) {
        String m = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
        if (m.contains("cancelled")) return tr("cuemymusic_downloads.list.cancelled");
        if (m.contains("doesn't run")) return tr("cuemymusic_downloads.reason.setup_run");
        return tr("cuemymusic_downloads.reason.setup");
    }

    private static String tr(String key, Object... args) {
        return net.minecraft.network.chat.Component.translatable(key, args).getString();
    }
}
