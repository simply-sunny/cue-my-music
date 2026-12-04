package mix.cuemymusic.downloads;

import mix.cuemymusic.flow.Flows;
import mix.cuemymusic.flow.Flows.SongEvent;
import mix.cuemymusic.flow.Flows.SongState;
import mix.cuemymusic.flow.Machine;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import mix.cuemymusic.CueConfig;

/**
 * Everything asked for, downloading one song at a time, in the order asked. Each download (a song,
 * or an album, playlist or artist) is a {@link Job}; its songs are {@link Item}s. One thread lists
 * each job's songs (a link's, or a Spotify playlist's matches on YouTube Music) while another
 * downloads them: yt-dlp fetches a song's audio, ffmpeg converts it to Ogg Vorbis, and it moves into
 * {@link DownloadPack}, playable at once. The tools come by themselves ({@link Tools}); the first
 * download says "Getting ready" while they do. Nothing waits for the player: a match to check, or a
 * song you have from elsewhere, waits on its own while the rest carry on.
 */
final class Downloader {
    private static final String PROGRESS = "CMMPROGRESS ";
    private static final String DONE = "CMMDONE ";
    /** Longer videos and live streams are skipped. An hour of Ogg is about 50 MB. */
    private static final String FILTER = "!is_live & duration <? 3600";
    /** The most songs taken from one playlist link. */
    static final int MAX_SONGS = 200;
    /** The most songs taken from one artist (channel) link. A discography is longer than a playlist. */
    static final int MAX_ARTIST_SONGS = 1000;
    /** Finished downloads kept in the list, newest last, so it doesn't grow all session. */
    private static final int KEPT = 30;

    /** Where a song is in its download: the state of its {@link Flows#SONG}, which moves it on. */
    enum State {
        QUEUED, RUNNING, CHECK, SAME, DONE, FAILED, CANCELLED;

        static {
            // The machine's states and these must be the same, as each mirrors the other.
            if (!java.util.Arrays.stream(values()).map(Enum::name).toList()
                    .equals(java.util.Arrays.stream(SongState.values()).map(Enum::name).toList())) {
                throw new IllegalStateException("Downloader.State and Flows.SongState differ");
            }
        }

        /** Still to happen, or waiting on the player. */
        boolean active() {
            return this == QUEUED || this == RUNNING || this == CHECK || this == SAME;
        }
    }

    /** What a download is, for what the list calls it. */
    enum Kind { SONG, ALBUM, PLAYLIST, ARTIST, LINK }

    /** Something asked for: a song, or an album, playlist or artist with its songs. */
    static final class Job {
        /** The link it downloads from, or null for songs listed on a page. */
        final String url;
        /** What it's found by: its link, or the page its songs were listed on. */
        final String key;
        final Kind kind;
        /** A playlist's sync: no questions asked, and no word when there's nothing new. */
        final boolean quiet;
        volatile String title, by, art;
        final List<Item> items = new CopyOnWriteArrayList<>();
        /** All its songs are known. Before that, {@link #note} says how far listing them has got. */
        volatile boolean resolved;
        volatile String note = "";
        /** Why its songs couldn't be listed at all. */
        volatile String reason;
        volatile boolean cancelled;
        /** Songs it has that were already yours, so weren't downloaded again. */
        volatile int had;
        /** For a playlist or album: what its playlist is called, and its songs in order (see {@link #sounds}). */
        volatile String playlist;
        volatile List<String> order;
        private volatile Process process;
        private volatile boolean finished;
        /** Open in the downloads list, showing its songs. */
        boolean open;

        Job(String url, String key, Kind kind, boolean quiet, String title, String by, String art) {
            this.url = url;
            this.key = key;
            this.kind = kind;
            this.quiet = quiet;
            this.title = title;
            this.by = by == null ? "" : by;
            this.art = art == null ? "" : art;
        }

        /** One song on its own, not an album or playlist. */
        boolean single() {
            return resolved && items.size() == 1 && (kind == Kind.SONG || kind == Kind.LINK);
        }

        long count(State s) {
            return items.stream().filter(i -> i.state == s).count();
        }

        /** Songs downloaded for it, not counting ones you had. */
        long fresh() {
            return items.stream().filter(i -> i.state == State.DONE && !i.had).count();
        }

        /** How much of it is done, 0 to 1. */
        double fraction() {
            if (items.isEmpty()) return resolved ? 1 : 0;
            double sum = 0;
            int n = 0;
            for (Item i : items) {
                if (i.state == State.CANCELLED) continue;
                n++;
                sum += i.state == State.DONE || i.state == State.FAILED ? 1 : i.state == State.RUNNING ? i.progress : 0;
            }
            return n == 0 ? 1 : sum / n;
        }

        /** Its state as a whole: running while any song is, waiting on the player while one asks, and so on. */
        State state() {
            if (cancelled && items.stream().noneMatch(i -> i.state.active())) return State.CANCELLED;
            if (reason != null) return State.FAILED;
            if (!resolved) return State.RUNNING;
            if (items.stream().anyMatch(i -> i.state == State.RUNNING)) return State.RUNNING;
            if (items.stream().anyMatch(i -> i.state == State.QUEUED)) {
                return items.stream().anyMatch(i -> !i.state.active()) ? State.RUNNING : State.QUEUED;
            }
            if (items.stream().anyMatch(i -> i.state == State.CHECK)) return State.CHECK;
            if (items.stream().anyMatch(i -> i.state == State.SAME)) return State.SAME;
            if (!items.isEmpty() && items.stream().allMatch(i -> i.state == State.CANCELLED)) return State.CANCELLED;
            return items.stream().anyMatch(i -> i.state == State.FAILED) && fresh() == 0 && had == 0 ? State.FAILED : State.DONE;
        }

        boolean active() {
            return !finished;
        }

        /** Stops it: the song downloading stops, and the rest won't start. Songs already done stay. */
        void cancel() {
            cancelled = true;
            Process p = process;
            if (p != null) kill(p);
            for (Item i : items) i.cancel();
            settle(this);
        }

        /** Lists its songs again, after that failed. */
        void retry() {
            if (reason == null) return;
            reason = null;
            resolved = false;
            cancelled = false;
            finished = false;
            items.clear();
            wake();
        }
    }

    /** One song of a {@link Job}. */
    static final class Item {
        final Job job;
        volatile String url, id, title, artist, album, source, art;
        volatile double seconds = Double.NaN;
        volatile State state = State.QUEUED;
        private final Machine.Run<SongState, SongEvent> flow = Flows.SONG.start();
        /** How far its download is, 0 to 1, while it runs. */
        volatile double progress;
        volatile String reason;
        /** Done without a download: it was already yours. */
        volatile boolean had;
        /** The song in the pack once it's done. */
        volatile String sound;
        /** What's happening before the download itself, such as the tools being fetched; "" otherwise. */
        volatile String note = "";
        /** A newer yt-dlp was already tried for it. */
        volatile boolean freshened;
        /** A Spotify song's match on YouTube Music: the one that downloads, and while checking, the one asked about. */
        volatile Search.Result match;
        /** The player's own search for a match being checked, and what it found. */
        volatile boolean searching, finding;
        volatile String search = "";
        volatile List<Search.Result> candidates = List.of();
        /** A song you have from elsewhere: yours, and the download waiting to replace it. */
        volatile DownloadPack.Song yours;
        private volatile Path waiting;
        private volatile Path waitingDir;
        private volatile String waitingId;
        private volatile Process process;

        Item(Job job, String url, String id, String title, String artist, String album, String source, String art, double seconds) {
            this.job = job;
            this.url = url;
            this.id = id;
            this.title = title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.source = source;
            this.art = art == null || art.isEmpty() ? job.art : art;
            this.seconds = seconds;
        }

        /** The id the pack keeps for it, or "" before it's known. */
        String sourceId() {
            return id == null || id.isEmpty() ? "" : "youtube_" + id;
        }

        /**
         * Moves the song on, if its state answers {@code event}. The fetch thread and the player both call this,
         * so a song cancelled as the thread picks it up stays cancelled.
         */
        synchronized boolean fire(SongEvent event) {
            if (!flow.fire(event)) return false;
            state = State.valueOf(flow.state().name());
            return true;
        }

        void cancel() {
            if (!fire(SongEvent.CANCEL)) return;
            Process p = process;
            if (p != null) kill(p);
            dropWaiting();
            settle(job);
        }

        /** Back in line after it failed or was cancelled. */
        void retry() {
            if (state != State.FAILED && state != State.CANCELLED) return;
            reason = null;
            progress = 0;
            if (!fire(SongEvent.RETRY)) return;
            job.cancelled = false;
            job.finished = false;
            wake();
        }

        /** The match asked about is the right one. */
        void keep() {
            if (!fire(SongEvent.KEEP)) return;
            searching = false;
            wake();
        }

        /** The match asked about isn't the song, and nothing else is wanted for it. */
        void skip() {
            if (!fire(SongEvent.SKIP)) return;
            searching = false;
            Search.Result m = match;
            if (m != null) dropRef(job, "yt:" + m.id());
            settle(job);
        }

        /** Searches YouTube Music for {@code query}, for the player to pick the right match from. */
        void search(String query) {
            search = query;
            searching = true;
            if (query.isBlank()) return;
            finding = true;
            Thread t = new Thread(() -> {
                try {
                    List<Search.Result> found = Search.query(query);
                    if (query.equals(search)) candidates = List.copyOf(found.subList(0, Math.min(5, found.size())));
                } catch (Exception e) {
                    DownloadsClient.LOG.warn("Couldn't search for {}", query, e);
                    if (query.equals(search)) candidates = List.of();
                } finally {
                    if (query.equals(search)) finding = false;
                }
            }, "Cue My Music match search");
            t.setDaemon(true);
            t.start();
        }

        /** Downloads {@code r} as this song, in place of the match asked about. */
        void use(Search.Result r) {
            if (state != State.CHECK) return;
            Search.Result old = match;
            match = r;
            url = r.url();
            id = r.id();
            if (r.art() != null && !r.art().isEmpty()) art = r.art();
            List<String> order = job.order;
            if (order != null && old != null) {
                List<String> next = new ArrayList<>(order);
                int at = next.indexOf("yt:" + old.id());
                if (at >= 0) next.set(at, "yt:" + r.id());
                job.order = next;
            }
            searching = false;
            // Last, once its new link is set: the fetch thread takes it as soon as it's queued.
            if (!fire(SongEvent.USE)) return;
            wake();
        }

        /** You had this song: the download replaces yours, in your playlists too. */
        void replace() {
            if (!fire(SongEvent.REPLACE)) return;
            wake();
        }

        /** You had this song: yours stays, and the download goes. */
        void keepYours() {
            if (state != State.SAME) return;
            DownloadPack.Song y = yours;
            had = true;
            sound = y != null ? y.sound() : null;
            if (!fire(SongEvent.KEEP_YOURS)) return;
            dropWaiting();
            settle(job);
        }

        private void dropWaiting() {
            Path dir = waitingDir;
            waiting = null;
            waitingDir = null;
            if (dir != null) delete(dir);
        }
    }

    private static final List<Job> JOBS = new CopyOnWriteArrayList<>();
    private static final Object LOCK = new Object();
    private static Thread lister, fetcher;

    private Downloader() {
    }

    /** Every download this session, oldest first, finished ones too until there are many. */
    static List<Job> jobs() {
        return List.copyOf(JOBS);
    }

    /** True while anything is downloading or waiting on the player. */
    static boolean running() {
        return JOBS.stream().anyMatch(Job::active);
    }

    /** The newest download of {@code key} (a link, or the page songs were listed on), or null. */
    static Job job(String key) {
        for (int i = JOBS.size() - 1; i >= 0; i--) {
            Job j = JOBS.get(i);
            if (key.equals(j.key) && j.state() != State.CANCELLED) return j;
        }
        return null;
    }

    /** The newest download of the song with this pack id ({@code youtube_...}), or null. */
    static Item item(String sourceId) {
        for (int i = JOBS.size() - 1; i >= 0; i--) {
            for (Item it : JOBS.get(i).items) {
                if (sourceId.equals(it.sourceId()) && it.state != State.CANCELLED) return it;
            }
        }
        return null;
    }

    /** Stops everything still to download. */
    static void cancelAll() {
        for (Job j : JOBS) if (j.active()) j.cancel();
    }

    /** Takes finished downloads out of the list. */
    static void clearFinished() {
        JOBS.removeIf(j -> !j.active());
    }

    /**
     * Downloads {@code link} (a video, playlist, artist, SoundCloud or Spotify link), after whatever's
     * already going, named {@code title} until its own name is known. Returns why it can't, or null.
     */
    static Component add(String link, String title, String by, String art) {
        return add(link, title, by, art, false);
    }

    private static Component add(String link, String title, String by, String art, boolean quiet) {
        link = link.strip();
        String lower = link.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://") && !lower.startsWith("http://") || link.contains(" ")) {
            return Component.translatable("cuemymusic_downloads.not_link");
        }
        boolean spotify = isSpotify(link);
        if (!spotify && lower.matches("https?://([a-z0-9-]+\\.)?spotify\\.com/.*")) {
            return Component.translatable("cuemymusic_downloads.spotify_unsupported");
        }
        Job running = job(link);
        if (running != null && running.active()) return null;
        String name = title == null || title.isBlank() ? tr("cuemymusic_downloads.list.link") : title;
        queue(new Job(link, link, kindOf(link), quiet, name, by, art));
        return null;
    }

    /**
     * Downloads songs listed on a page, such as an album's, as one download called {@code name}.
     * Songs you have are skipped. {@code key} names the page, for {@link #job}. Returns why it can't, or null.
     */
    static Component addSongs(String key, List<Search.Result> songs, String name, Kind kind, String by, String art) {
        if (songs.isEmpty()) return null;
        Job running = job(key);
        if (running != null && running.active()) return null;
        Job job = new Job(null, key, kind, false, name, by, art);
        for (Search.Result r : songs) {
            job.items.add(new Item(job, r.url(), r.id(), r.title(), r.artist(), r.album(), r.url(), r.art(), r.seconds()));
        }
        if (kind == Kind.ALBUM || kind == Kind.PLAYLIST) job.playlist = name;
        // Before the fetcher can start on one you have.
        skipHad(job);
        queue(job);
        return null;
    }

    /** Syncs a remembered playlist link: as {@link #add}, asking nothing when {@code quietly}. */
    static Component sync(String link, String name, boolean quietly) {
        return add(link, name, "", "", quietly);
    }

    private static void queue(Job job) {
        JOBS.add(job);
        // Finished ones go first once there are many.
        while (JOBS.size() > KEPT) {
            Job old = JOBS.stream().filter(j -> !j.active()).findFirst().orElse(null);
            if (old == null) break;
            JOBS.remove(old);
        }
        start();
        wake();
    }

    static Kind kindOf(String url) {
        String type = spotifyType(url);
        if (type != null) {
            return switch (type) {
                case "album" -> Kind.ALBUM;
                case "playlist" -> Kind.PLAYLIST;
                case "artist" -> Kind.ARTIST;
                default -> Kind.SONG;
            };
        }
        if (isArtist(url)) return Kind.ARTIST;
        if (isPlaylist(url)) return url.contains("list=OLAK5uy_") ? Kind.ALBUM : Kind.PLAYLIST;
        return Kind.LINK;
    }

    // ------------------------------------------------------------------ the two threads

    private static synchronized void start() {
        if (lister == null) {
            lister = new Thread(() -> loop(Downloader::nextToList, Downloader::list), "Cue My Music downloads list");
            lister.setDaemon(true);
            lister.start();
        }
        if (fetcher == null) {
            fetcher = new Thread(() -> loop(Downloader::nextToFetch, Downloader::fetch), "Cue My Music download");
            fetcher.setDaemon(true);
            fetcher.start();
        }
    }

    private static void wake() {
        synchronized (LOCK) {
            LOCK.notifyAll();
        }
    }

    private static <T> void loop(java.util.function.Supplier<T> next, Consumer<T> work) {
        while (true) {
            T t;
            synchronized (LOCK) {
                while ((t = next.get()) == null) {
                    try {
                        LOCK.wait(2000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
            try {
                work.accept(t);
            } catch (RuntimeException e) {
                DownloadsClient.LOG.warn("Download failed", e);
            }
        }
    }

    private static Job nextToList() {
        for (Job j : JOBS) if (!j.resolved && !j.cancelled && j.reason == null) return j;
        return null;
    }

    private static Item nextToFetch() {
        for (Job j : JOBS) {
            for (Item i : j.items) if (i.state == State.QUEUED) return i;
        }
        return null;
    }

    /** When a job has nothing left to do: its playlist made or synced, and a toast if the player's closed. */
    private static void settle(Job job) {
        if (!job.resolved && !job.cancelled && job.reason == null || job.finished) return;
        if (job.items.stream().anyMatch(i -> i.state.active())) return;
        job.finished = true;
        Minecraft.getInstance().execute(() -> finish(job));
    }

    // ------------------------------------------------------------------ listing a job's songs

    private static void list(Job job) {
        try {
            Tools tools = ready(job);
            if (tools == null) return;
            if (job.url == null) {
                skipHad(job);
            } else if (isSpotify(job.url)) {
                listSpotify(job);
            } else {
                listLink(job, tools);
            }
        } catch (Exception e) {
            if (!job.cancelled) {
                DownloadsClient.LOG.warn("Couldn't list {}", job.url, e);
                job.reason = Matching.reason(String.valueOf(e.getMessage()));
            }
        } finally {
            job.note = "";
            job.resolved = true;
            settle(job);
            wake();
        }
    }

    /**
     * The tools, fetched if they aren't there yet, with the job saying "Getting ready" meanwhile. Null,
     * with the job's reason set, if they can't be had; the job is kept for Try again.
     */
    private static Tools ready(Job job) {
        // Said first: another download may be fetching the tools already, which finding them waits on.
        job.note = tr("cuemymusic_downloads.list.getting_ready");
        try {
            Tools found = Tools.find();
            if (found.ready()) {
                Tools.keepFresh();
                return found;
            }
            return Tools.ensure(f -> job.note = tr("cuemymusic_downloads.list.getting_ready_pct", Math.round(f * 100)), () -> job.cancelled);
        } catch (IOException e) {
            if (!job.cancelled) job.reason = e.getMessage();
            return null;
        }
    }

    /** Songs listed on a page that you have already, from there or elsewhere, aren't downloaded again. */
    private static void skipHad(Job job) {
        Set<String> have = new HashSet<>(), keys = songsHad();
        for (DownloadPack.Song s : DownloadPack.songs()) have.add(s.sourceId());
        for (Item i : job.items) {
            if (!have.contains(i.sourceId()) && !keys.contains(Matching.songKey(i.title, i.artist))) continue;
            job.items.remove(i);
            job.had++;
        }
        if (job.playlist != null) {
            List<String> order = new ArrayList<>();
            for (Item i : job.items) order.add("yt:" + i.id);
            job.order = order;
        }
    }

    /** A YouTube, YouTube Music or SoundCloud link's songs, without downloading them. */
    private static void listLink(Job job, Tools tools) throws Exception {
        job.note = tr("cuemymusic_downloads.list.reading");
        int limit = job.kind == Kind.ARTIST ? MAX_ARTIST_SONGS : MAX_SONGS;
        List<String> errors = new ArrayList<>();
        String[] name = {null};
        List<Item> found = new ArrayList<>();
        int code = exec(List.of(tools.ytDlp().toString(), "--flat-playlist", "--playlist-items", "1-" + limit, "--no-warnings",
                "--print", "%(playlist_title)s\t%(id)s\t%(url,webpage_url)s\t%(title)s\t%(uploader,channel,creator)s\t%(duration)s\t%(ie_key,extractor_key)s",
                "--", job.url), line -> {
                    if (line.startsWith("ERROR:")) {
                        errors.add(line.substring("ERROR:".length()).strip());
                        return;
                    }
                    String[] f = line.split("\t", -1);
                    if (f.length < 7) return;
                    if (name[0] == null && !na(f[0])) name[0] = f[0].strip();
                    String by = na(f[4]) ? job.by : uploader(f[4]);
                    String site = f[6].toLowerCase(Locale.ROOT);
                    boolean youtube = site.startsWith("youtube") || na(f[6]);
                    String url = na(f[2]) ? job.url : f[2];
                    String art = youtube && !na(f[1]) ? "https://i.ytimg.com/vi/" + f[1] + "/hqdefault.jpg" : "";
                    Item i = new Item(job, url, youtube ? f[1] : "", Matching.cleanTitle(na(f[3]) ? f[1] : f[3], by), by, "", null, art,
                            na(f[5]) ? Double.NaN : parse(f[5]));
                    found.add(i);
                }, p -> job.process = p, () -> job.cancelled);
        job.process = null;
        if (job.cancelled) return;
        if (found.isEmpty()) {
            job.reason = Matching.reason(errors.isEmpty() ? (code == 0 ? "" : "yt-dlp exited with " + code) : errors.getLast());
            return;
        }
        if (name[0] != null && job.kind != Kind.LINK && job.kind != Kind.SONG) {
            // "Nujabes - Videos" for a channel: the artist's name is better.
            job.title = job.kind == Kind.ARTIST && !job.by.isBlank() ? job.by : name[0].replaceFirst(" - (Videos|Topic)$", "");
        }
        if (found.size() == 1 && (job.kind == Kind.LINK || job.kind == Kind.SONG)) {
            Item only = found.getFirst();
            job.title = only.title;
            job.by = only.artist;
        }
        if (job.art.isEmpty() && !found.getFirst().art.isEmpty()) job.art = found.getFirst().art;
        boolean list = job.kind == Kind.PLAYLIST || job.kind == Kind.ALBUM;
        if (list) {
            job.playlist = job.title;
            List<String> order = new ArrayList<>();
            for (Item i : found) if (!i.id.isEmpty()) order.add("yt:" + i.id);
            job.order = order;
        }
        Set<String> have = new HashSet<>();
        for (DownloadPack.Song s : DownloadPack.songs()) have.add(s.sourceId());
        for (Item i : found) {
            if (found.size() > 1 && have.contains(i.sourceId())) {
                job.had++;
                continue;
            }
            job.items.add(i);
        }
        wake();
    }

    /**
     * Reads a Spotify playlist, album, artist or track from Spotify's own page, then finds a YouTube Music
     * match for each song, which downloads at once. A match that isn't clear waits in the list for the
     * player to check. An artist's songs come from their page on YouTube Music.
     */
    private static void listSpotify(Job job) throws Exception {
        job.note = tr("cuemymusic_downloads.spotify.reading");
        String type = spotifyType(job.url);
        if ("artist".equals(type)) {
            listSpotifyArtist(job);
            return;
        }
        JsonArray tracks = embedTracks(job.url);
        if (job.cancelled) return;
        if (tracks == null) throw new IOException(tr("cuemymusic_downloads.reason.spotify_page"));

        boolean list = "playlist".equals(type) || "album".equals(type);
        if (list) {
            String name = firstTrack(tracks, "list_name", "album_name");
            if (!name.isBlank()) job.title = job.playlist = name;
        }

        List<String> order = new ArrayList<>();
        if (list) job.order = order;
        Set<String> ids = new HashSet<>();
        // A single song you have from elsewhere is asked about once it's downloaded; in a list, it's skipped.
        Set<String> had = tracks.size() > 1 ? songsHad() : new HashSet<>();
        int limit = "artist".equals(type) ? MAX_ARTIST_SONGS : MAX_SONGS;
        int count = Math.min(tracks.size(), limit), n = 0;
        if (tracks.size() > limit) DownloadsClient.LOG.info("The Spotify link has {} songs; taking the first {}.", tracks.size(), limit);
        for (JsonElement element : tracks) {
            if (job.cancelled) return;
            if (!(element instanceof JsonObject o)) continue;
            if (++n > limit) break;
            String title = text(o, "name"), by = text(o, "artist");
            int seconds = (int) number(o, "duration");
            if (title.isBlank() || by.isBlank()) continue;
            if (count == 1) {
                job.title = title;
                job.by = by;
            }
            // The same song on a single and its album: one is enough, and one already downloaded is kept.
            if (!had.add(Matching.songKey(title, by))) {
                order.add("key:" + Matching.songKey(title, by));
                job.had++;
                continue;
            }
            job.note = Component.translatable("cuemymusic_downloads.spotify.matching", n, count).getString();
            Search.Result match = best(title, by, seconds, job);
            if (job.cancelled) return;
            Item item = new Item(job, match == null ? "" : match.url(), match == null ? "" : match.id(), title, by,
                    text(o, "album_name"), text(o, "url"), match == null ? "" : match.art(), seconds);
            item.match = match;
            if (match == null) {
                DownloadsClient.LOG.warn("Couldn't find a YouTube match for {} - {}", by, title);
                item.reason = tr("cuemymusic_downloads.reason.no_match");
                item.fire(SongEvent.NO_MATCH);
                job.items.add(item);
                continue;
            }
            order.add("yt:" + match.id());
            if (!ids.add(match.id())) continue;
            if (!Matching.sure(title, by, seconds, match.title(), match.artist(), match.seconds())) {
                // A sync asks nothing: a match that isn't clear waits for a download by hand.
                if (job.quiet) {
                    order.removeLast();
                    continue;
                }
                item.fire(SongEvent.UNSURE);
            }
            job.items.add(item);
            wake();
        }
    }

    /**
     * A Spotify artist link: their name from Spotify's page, then every song on their page on YouTube
     * Music, as a link to their channel there would give.
     */
    private static void listSpotifyArtist(Job job) throws Exception {
        String name = embedName(job.url);
        if (job.cancelled) return;
        if (name.isBlank()) throw new IOException(tr("cuemymusic_downloads.reason.spotify_page"));
        job.title = job.by = name;
        job.note = tr("cuemymusic_downloads.list.reading");
        Search.Artist artist = Search.artist(Search.query(name), name);
        if (artist == null) throw new IOException(tr("cuemymusic_downloads.reason.no_match"));
        Browse.Page page = Browse.load(new Browse.Link(Browse.Kind.ARTIST, artist.id(), "", artist.name(), "", ""));
        if (job.cancelled) return;
        List<Search.Result> songs = page.songs();
        if (page.allSongs() != null) {
            Browse.Page all = Browse.load(new Browse.Link(Browse.Kind.PLAYLIST, page.allSongs().id(), page.allSongs().params(), name, "", page.art()));
            if (!all.songs().isEmpty()) songs = all.songs();
        }
        if (job.cancelled) return;
        if (job.art.isEmpty() && !page.art().isEmpty()) job.art = page.art();
        Set<String> have = new HashSet<>();
        for (DownloadPack.Song s : DownloadPack.songs()) have.add(s.sourceId());
        Set<String> keys = songsHad(), ids = new HashSet<>();
        int n = 0;
        for (Search.Result r : songs) {
            if (++n > MAX_ARTIST_SONGS) break;
            if (!ids.add(r.id())) continue;
            if (have.contains("youtube_" + r.id()) || keys.contains(Matching.songKey(r.title(), r.artist()))) {
                job.had++;
                continue;
            }
            job.items.add(new Item(job, r.url(), r.id(), r.title(), r.artist(), r.album(), r.url(), r.art(), r.seconds()));
        }
        wake();
    }

    /** The name of what a Spotify link is, from its embed page, or "". */
    private static String embedName(String url) {
        JsonObject entity = embedEntity(url);
        return entity == null ? "" : text(entity, "name");
    }

    /**
     * The tracks of a Spotify song, album or playlist from its embed page, as objects with name, artist,
     * duration, album_name, list_name and url, or null if the page can't be read.
     */
    private static JsonArray embedTracks(String url) {
        var m = java.util.regex.Pattern.compile("spotify\\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/([A-Za-z0-9]+)").matcher(url);
        if (!m.find()) return null;
        JsonObject entity = embedEntity(url);
        if (entity == null) return null;
        String name = text(entity, "name"), type = m.group(1);
        JsonArray list = type.equals("track") ? null : entity.getAsJsonArray("trackList");
        JsonArray out = new JsonArray();
        if (list == null) {
            // One song: the entity is the song, its artists in "artists".
            JsonObject t = new JsonObject();
            t.addProperty("name", name);
            String by = entity.has("artists") && entity.get("artists").isJsonArray() && !entity.getAsJsonArray("artists").isEmpty()
                    ? text(entity.getAsJsonArray("artists").get(0).getAsJsonObject(), "name") : text(entity, "subtitle");
            t.addProperty("artist", mainArtist(by));
            t.addProperty("duration", number(entity, "duration") / 1000);
            t.addProperty("album_name", "");
            t.addProperty("url", url);
            out.add(t);
            return out;
        }
        for (JsonElement e : list) {
            JsonObject o = e.getAsJsonObject();
            JsonObject t = new JsonObject();
            t.addProperty("name", text(o, "title"));
            t.addProperty("artist", mainArtist(text(o, "subtitle")));
            t.addProperty("duration", number(o, "duration") / 1000);
            t.addProperty("album_name", type.equals("album") ? name : "");
            t.addProperty("list_name", name);
            String uri = text(o, "uri");
            t.addProperty("url", uri.startsWith("spotify:track:") ? "https://open.spotify.com/track/" + uri.substring(14) : "");
            out.add(t);
        }
        return out;
    }

    /** What a Spotify link is, as its embed page describes it (name, trackList, artists...), or null if the page can't be read. */
    private static JsonObject embedEntity(String url) {
        var m = java.util.regex.Pattern.compile("spotify\\.com/(?:intl-[a-z-]+/)?(track|album|playlist|artist)/([A-Za-z0-9]+)").matcher(url);
        if (!m.find()) return null;
        try {
            java.net.http.HttpResponse<String> r = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
                    .connectTimeout(java.time.Duration.ofSeconds(8)).build()
                    .send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("https://open.spotify.com/embed/" + m.group(1) + "/" + m.group(2)))
                            .header("User-Agent", "Mozilla/5.0").timeout(java.time.Duration.ofSeconds(10)).build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) return null;
            var data = java.util.regex.Pattern.compile("<script id=\"__NEXT_DATA__\" type=\"application/json\">(.*?)</script>",
                    java.util.regex.Pattern.DOTALL).matcher(r.body());
            if (!data.find()) return null;
            return JsonParser.parseString(data.group(1)).getAsJsonObject().getAsJsonObject("props")
                    .getAsJsonObject("pageProps").getAsJsonObject("state").getAsJsonObject("data").getAsJsonObject("entity");
        } catch (Exception e) {
            DownloadsClient.LOG.info("Couldn't read Spotify's page for {}: {}", url, e.toString());
            return null;
        }
    }

    /** The first name in Spotify's "A, B" artist line. */
    private static String mainArtist(String by) {
        String first = by.replace(' ', ' ').split(",")[0].strip();
        return first.isEmpty() ? by.strip() : first;
    }

    /** The first non-empty one of these fields in any track. */
    private static String firstTrack(JsonArray tracks, String... fields) {
        for (JsonElement e : tracks) {
            if (!(e instanceof JsonObject o)) continue;
            for (String field : fields) {
                String value = text(o, field);
                if (!value.isBlank()) return value;
            }
        }
        return "";
    }

    /** The YouTube Music result that looks most like this Spotify track, or null if nothing was found. */
    private static Search.Result best(String title, String artist, int seconds, Job job) {
        for (int attempt = 1; ; attempt++) {
            try {
                Search.Result best = null;
                int bestScore = -1;
                for (Search.Result r : Search.query(artist + " " + title)) {
                    int score = score(title, artist, seconds, r);
                    if (score > bestScore) {
                        bestScore = score;
                        best = r;
                    }
                }
                return best;
            } catch (Exception e) {
                // YouTube Music rate-limits a long playlist's worth of searches,
                // so a failed search is usually worth trying again.
                DownloadsClient.LOG.warn("Couldn't match {} - {} (try {})", artist, title, attempt, e);
                if (job.cancelled || attempt >= 3) return null;
                try {
                    Thread.sleep(1500L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }
    }

    /** 0 to 6: the title, artist and length each match or don't. */
    private static int score(String title, String artist, int seconds, Search.Result r) {
        int score = 0;
        if (Matching.titleMatches(title, r.title())) score += 2;
        if (Matching.artistMatches(artist, r.artist())) score += 2;
        double length = r.seconds();
        if (seconds > 0 && !Double.isNaN(length)) {
            double difference = Math.abs(seconds - length);
            if (difference <= 5) score += 2;
            else if (difference <= 15) score += 1;
        }
        return score;
    }

    /** {@link Matching#songKey} of each song in the pack. */
    private static Set<String> songsHad() {
        Set<String> had = new HashSet<>();
        for (DownloadPack.Song s : DownloadPack.songs()) had.add(Matching.songKey(s.title(), s.artist()));
        return had;
    }

    /** {@link Matching#songKey}, for the pack's songs. */
    static String songKey(String title, String artist) {
        return Matching.songKey(title, artist);
    }

    // ------------------------------------------------------------------ downloading one song

    private static void fetch(Item item) {
        // Cancelled between being picked and now: it stays cancelled, and nothing downloads.
        if (!item.fire(SongEvent.START)) return;
        item.progress = 0;
        Path tmp = null;
        boolean keep = false;
        try {
            // A song you had from elsewhere, to replace now the player said so.
            if (item.waiting != null) {
                replaceYours(item);
                return;
            }
            Tools tools = ready(item);
            if (tools == null) return;
            tmp = Files.createTempDirectory("cuemymusic-download");
            List<String> errors = new ArrayList<>();
            JsonObject[] info = {null};
            int code = download(tools, tmp, item, errors, info);
            if (item.state != State.RUNNING) return;
            // YouTube changes under an old yt-dlp: a newer one is fetched, and the song tried once more.
            if (info[0] == null && !item.freshened && Tools.looksOutdated(errors.isEmpty() ? "" : errors.getLast())) {
                item.freshened = true;
                if (Tools.freshen(() -> item.state != State.RUNNING)) {
                    errors.clear();
                    code = download(Tools.find(), tmp, item, errors, info);
                }
            }
            if (item.state != State.RUNNING) return;
            if (info[0] == null) {
                if (!errors.isEmpty()) DownloadsClient.LOG.warn("yt-dlp couldn't download {}: {}", item.url, errors.getLast());
                fail(item, Matching.reason(errors.isEmpty() ? (code == 0 ? "does not pass filter" : "") : errors.getLast()));
                return;
            }
            item.progress = 0.92;
            Path ogg = convert(tools, tmp, Path.of(text(info[0], "filepath")), item);
            if (item.state != State.RUNNING) return;
            if (ogg == null) {
                fail(item, tr("cuemymusic_downloads.reason.convert"));
                return;
            }
            keep = save(item, info[0], ogg, tmp);
        } catch (Exception e) {
            if (item.state == State.RUNNING) {
                DownloadsClient.LOG.warn("Couldn't download {}", item.url, e);
                fail(item, Matching.reason(String.valueOf(e.getMessage())));
            }
        } finally {
            item.process = null;
            if (tmp != null && !keep) delete(tmp);
            settle(item.job);
        }
    }

    /** The tools for a song's download, fetched if need be, the song saying so meanwhile. Null, with the song failed, if they can't be had. */
    private static Tools ready(Item item) {
        item.note = tr("cuemymusic_downloads.list.getting_ready");
        try {
            Tools found = Tools.find();
            if (found.ready()) return found;
            return Tools.ensure(f -> item.note = tr("cuemymusic_downloads.list.getting_ready_pct", Math.round(f * 100)), () -> item.state != State.RUNNING);
        } catch (IOException e) {
            if (item.state == State.RUNNING) fail(item, e.getMessage());
            return null;
        } finally {
            item.note = "";
        }
    }

    /** Runs yt-dlp on the song's link, into {@code tmp}: its errors and the file's details come back in {@code errors} and {@code info}. */
    private static int download(Tools tools, Path tmp, Item item, List<String> errors, JsonObject[] info) throws IOException, InterruptedException {
        int code = exec(List.of(
                    tools.ytDlp().toString(),
                    "--format", "bestaudio/best",
                    "--ffmpeg-location", tools.ffmpeg().getParent().toString(),
                    "--no-playlist",
                    "--match-filters", FILTER,
                    "--newline", "--progress",
                    "--progress-template", "download:" + PROGRESS + "%(progress._percent_str)s",
                    "--print", "after_move:" + DONE
                            + "%(.{filepath,id,extractor_key,webpage_url,title,track,artist,creator,uploader,album})j",
                    "--no-simulate", "--no-warnings",
                    "--output", tmp.resolve("%(id)s.%(ext)s").toString(),
                    "--", item.url), line -> {
                        if (line.startsWith(PROGRESS)) {
                            int percent = percent(line.substring(PROGRESS.length()));
                            if (percent >= 0) item.progress = percent / 100.0 * 0.9;
                        } else if (line.startsWith(DONE)) {
                            if (JsonParser.parseString(line.substring(DONE.length())) instanceof JsonObject o) info[0] = o;
                        } else if (line.startsWith("ERROR:")) {
                            errors.add(line.substring("ERROR:".length()).strip());
                        }
                    }, p -> item.process = p, () -> item.state != State.RUNNING);
        item.process = null;
        return code;
    }

    private static void fail(Item item, String reason) {
        if (item.state != State.RUNNING) return;
        item.reason = reason;
        item.fire(SongEvent.FAIL);
    }

    /**
     * Moves a converted song into the pack, under the name the job gave it or the site's. A song you have
     * from elsewhere is kept out: in a list it's dropped, and on its own it waits for the player. Returns
     * true while the download is kept waiting.
     */
    private static boolean save(Item item, JsonObject info, Path ogg, Path tmp) throws IOException {
        String id = text(info, "id");
        boolean named = item.job.url == null || isSpotify(item.job.url);
        String title, artist, album, source;
        if (named) {
            title = item.title;
            artist = item.artist;
            album = item.album;
            source = item.source == null || item.source.isEmpty() ? text(info, "webpage_url") : item.source;
        } else {
            artist = first(text(info, "artist"), text(info, "creator"), uploader(text(info, "uploader")), item.artist);
            title = first(text(info, "track"), Matching.cleanTitle(text(info, "title"), artist), item.title, id);
            album = text(info, "album");
            source = first(text(info, "webpage_url"), item.url);
        }
        String sourceId = text(info, "extractor_key").toLowerCase(Locale.ROOT) + "_" + id;
        item.title = title;
        item.artist = artist;
        item.album = album;
        item.source = source;
        String key = Matching.songKey(title, artist);
        DownloadPack.Song same = DownloadPack.songs().stream()
                .filter(s -> !s.sourceId().equals(sourceId) && Matching.songKey(s.title(), s.artist()).equals(key))
                .findFirst().orElse(null);
        if (same != null) {
            if (item.job.single()) {
                item.yours = same;
                item.waiting = ogg;
                item.waitingDir = tmp;
                item.waitingId = sourceId;
                item.progress = 1;
                item.fire(SongEvent.YOURS);
                return true;
            }
            item.had = true;
            item.sound = same.sound();
            item.fire(SongEvent.LANDED);
            return false;
        }
        DownloadPack.Added added = DownloadPack.add(ogg, title, artist, album, source, sourceId);
        landed(item, added.song().sound());
        return false;
    }

    /** The download waiting on a song you had takes its place, and its place in your playlists. */
    private static void replaceYours(Item item) throws IOException {
        DownloadPack.Song old = item.yours;
        Path ogg = item.waiting;
        String sourceId = item.waitingId;
        DownloadPack.Added added = DownloadPack.add(ogg, item.title, item.artist, item.album, item.source, sourceId);
        item.dropWaiting();
        if (old != null) {
            DownloadPack.remove(old);
            String from = old.sound(), to = added.song().sound();
            Minecraft.getInstance().execute(() -> {
                CueConfig cfg = CueConfig.INSTANCE;
                cfg.playlists = cfg.playlists.stream().map(p -> new CueConfig.Playlist(p.id(), p.name(),
                        p.songs().stream().map(s -> s.equals(from) ? to : s).distinct().toList())).toList();
                cfg.save();
            });
        }
        landed(item, added.song().sound());
    }

    /** Done: it's in the pack, and in the player's library at once. */
    private static void landed(Item item, String sound) {
        item.sound = sound;
        item.progress = 1;
        item.fire(SongEvent.LANDED);
        Minecraft.getInstance().execute(() -> {
            DownloadPack.apply();
            DownloadPack.fillCovers();
        });
    }

    /** Converts one download to stereo Ogg Vorbis in {@code tmp}. Null if ffmpeg failed. */
    private static Path convert(Tools tools, Path tmp, Path download, Item item) throws IOException, InterruptedException {
        if (!Files.isRegularFile(download)) return null;
        Path ogg = tmp.resolve("song.ogg");
        List<String> decode = new ArrayList<>(List.of(
                tools.ffmpeg().toString(), "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-i", download.toString(), "-vn", "-map_metadata", "-1", "-ac", "2"));
        List<String> out = new ArrayList<>();
        Consumer<Process> track = p -> item.process = p;
        BooleanSupplier stop = () -> item.state != State.RUNNING;
        int code;
        String tool;
        if (Tools.hasLibVorbis(tools.ffmpeg())) {
            tool = "ffmpeg";
            decode.addAll(List.of("-c:a", "libvorbis", "-q:a", QUALITY, ogg.toString()));
            code = exec(decode, out::add, track, stop);
        } else if (tools.oggenc() != null) {
            // ffmpeg decodes to WAV, oggenc encodes it with libvorbis.
            Path wav = tmp.resolve("song.wav");
            decode.addAll(List.of("-c:a", "pcm_s16le", wav.toString()));
            tool = "ffmpeg";
            code = exec(decode, out::add, track, stop);
            if (code == 0) {
                tool = "oggenc";
                code = exec(List.of(tools.oggenc().toString(), "--quiet", "-q", QUALITY, "-o", ogg.toString(), wav.toString()),
                        out::add, track, stop);
            }
            Files.deleteIfExists(wav);
        } else {
            // ffmpeg's own Vorbis encoder, only if the mod's own ffmpeg somehow lacks libvorbis: it plays, but sounds worse.
            tool = "ffmpeg";
            decode.addAll(List.of("-c:a", "vorbis", "-strict", "experimental", "-q:a", "10", ogg.toString()));
            code = exec(decode, out::add, track, stop);
        }
        item.process = null;
        Files.deleteIfExists(download);
        if (code != 0 || !Files.isRegularFile(ogg)) {
            if (!stop.getAsBoolean()) DownloadsClient.LOG.warn("{} exited with {} on {}:\n{}", tool, code, download, String.join("\n", out));
            return null;
        }
        return ogg;
    }

    // ------------------------------------------------------------------ when a job is done

    /**
     * On the client thread: a playlist or album gets its Cue My Music playlist (kept synced when it came
     * from a link), and with the player closed, a toast says how it went.
     */
    private static void finish(Job job) {
        List<String> sounds = new ArrayList<>();
        for (Item i : job.items) if (i.state == State.DONE && i.sound != null) sounds.add(i.sound);
        long fresh = job.fresh(), failed = job.count(State.FAILED);
        String name = job.playlist;
        if (name != null && !job.cancelled) {
            boolean syncs = job.url != null && (isPlaylist(job.url) || "playlist".equals(spotifyType(job.url)) || "album".equals(spotifyType(job.url)));
            if (syncs && job.order != null) Synced.update(job.url, name, sounds(job.order));
            else if (!sounds.isEmpty() && sounds.size() + job.had > 1) Playlists.fill(name, sounds);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof mix.cuemymusic.CueScreen) return;
        if (fresh > 0) {
            toast(mc, Component.translatable("cuemymusic_downloads.toast.done", job.title),
                    fresh == 1 ? Component.translatable("cuemymusic_downloads.toast.one")
                            : Component.translatable("cuemymusic_downloads.toast.many", fresh));
        }
        if (job.reason != null && !job.quiet) {
            toast(mc, Component.translatable("cuemymusic_downloads.toast.list_failed", job.title), Component.literal(job.reason));
        } else if (failed > 0 && !job.quiet) {
            toast(mc, failed == 1 ? Component.translatable("cuemymusic_downloads.toast.failed_one")
                    : Component.translatable("cuemymusic_downloads.toast.failed_many", failed),
                    Component.translatable("cuemymusic_downloads.toast.try_again"));
        }
    }

    private static void toast(Minecraft mc, Component title, Component line) {
        mc.gui.toastManager().addToast(new SystemToast(SystemToast.SystemToastId.PERIODIC_NOTIFICATION, title, line));
    }

    /** The pack's songs for a playlist's refs: "yt:" and a video's id, or "key:" and a {@link Matching#songKey}. Ones not downloaded are left out. */
    private static List<String> sounds(List<String> refs) {
        Map<String, String> byRef = new HashMap<>();
        for (DownloadPack.Song s : DownloadPack.songs()) {
            if (s.sourceId().startsWith("youtube_")) byRef.putIfAbsent("yt:" + s.sourceId().substring("youtube_".length()), s.sound());
            byRef.putIfAbsent("key:" + Matching.songKey(s.title(), s.artist()), s.sound());
        }
        return refs.stream().map(byRef::get).filter(java.util.Objects::nonNull).distinct().toList();
    }

    private static void dropRef(Job job, String ref) {
        List<String> order = job.order;
        if (order == null) return;
        List<String> next = new ArrayList<>(order);
        next.remove(ref);
        job.order = next;
    }

    // ------------------------------------------------------------------ running the tools

    /**
     * Runs a tool, passing each line it prints to {@code lines}, and the process to {@code track} so
     * cancelling can stop it. Returns its exit code, or -1 if {@code stop} was already true.
     */
    private static int exec(List<String> cmd, Consumer<String> lines, Consumer<Process> track, BooleanSupplier stop)
            throws IOException, InterruptedException {
        if (stop.getAsBoolean()) return -1;
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        track.accept(p);
        if (stop.getAsBoolean()) kill(p);
        try (BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = out.readLine()) != null) lines.accept(line);
        }
        return p.waitFor();
    }

    private static void kill(Process p) {
        p.descendants().forEach(ProcessHandle::destroy);
        p.destroy();
    }

    /**
     * libvorbis's top quality, about 400 kbps. The source is already lossy (YouTube's Opus is about 130 kbps),
     * and each lossy step costs something, so this step should cost as little as it can: measured on a song,
     * q10 is 38.5 dB from the source, q7 only 29.8 dB. A 5-minute song is about 15 MB.
     */
    private static final String QUALITY = "10";

    // ------------------------------------------------------------------ links and fields

    /** " 42.7%" as 42, or -1 if yt-dlp didn't know the size. */
    private static int percent(String s) {
        try {
            return (int) Double.parseDouble(s.strip().replace("%", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static double parse(String s) {
        try {
            return Double.parseDouble(s.strip());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** yt-dlp's word for a field it doesn't have. */
    private static boolean na(String s) {
        return s == null || s.isBlank() || s.equals("NA");
    }

    /** YouTube's auto-made "Artist - Topic" channels are named after the artist. */
    private static String uploader(String s) {
        return s.endsWith(" - Topic") ? s.substring(0, s.length() - " - Topic".length()) : s;
    }

    private static String first(String... options) {
        for (String s : options) {
            if (s != null && !s.isBlank()) return s.strip();
        }
        return "";
    }

    private static String text(JsonObject o, String field) {
        JsonElement e = o.get(field);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    /** A numeric field, or -1 if it's missing. */
    private static double number(JsonObject o, String field) {
        JsonElement e = o.get(field);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : -1;
    }

    /**
     * True for a link to a YouTube channel or artist page rather than one video
     * or playlist: {@code @handle}, {@code /channel/}, {@code /c/},
     * {@code /user/}, and YouTube Music's {@code /browse/UC...}.
     */
    static boolean isArtist(String url) {
        String u = url.strip().toLowerCase(Locale.ROOT);
        if (!u.matches("https?://(www\\.|m\\.)?youtube\\.com/.*") && !u.matches("https?://music\\.youtube\\.com/.*")) return false;
        String path = u.substring(u.indexOf('/', u.indexOf("//") + 2));
        return path.startsWith("/@") || path.startsWith("/channel/") || path.startsWith("/c/")
                || path.startsWith("/user/") || path.startsWith("/browse/uc");
    }

    /** True for a YouTube or YouTube Music playlist page; a video played from a playlist is just the video. */
    static boolean isPlaylist(String url) {
        String u = url.strip().toLowerCase(Locale.ROOT);
        return u.matches("https?://((www\\.|m\\.)?youtube\\.com|music\\.youtube\\.com)/playlist\\?.*\\blist=.*");
    }

    /** True for a Spotify song, album, playlist or artist link, read from Spotify's own pages. */
    static boolean isSpotify(String url) {
        return spotifyType(url) != null;
    }

    /** "track", "album", "playlist" or "artist", or null for other Spotify links. */
    private static String spotifyType(String url) {
        var matcher = java.util.regex.Pattern
                .compile("https?://([a-z0-9-]+\\.)?spotify\\.com/(?:intl-[a-z-]+/)?(track|album|playlist|artist)/")
                .matcher(url.strip().toLowerCase(Locale.ROOT));
        return matcher.find() ? matcher.group(2) : null;
    }

    private static void delete(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException e) {
            DownloadsClient.LOG.warn("Couldn't clean up {}", dir, e);
        }
    }

    // ------------------------------------------------------------------ messages on the page

    /** The last message about a removal or a download that couldn't start, for the Downloads page, and whether it was a failure. */
    record Result(Component message, boolean failed, long at) {
    }

    /** How long a message stays on the page. */
    private static final long RESULT_MS = 8000;
    private static volatile Result result;

    /** The message to show, or null once it's been up long enough. */
    static Result result() {
        Result r = result;
        if (r != null && System.currentTimeMillis() - r.at() > RESULT_MS) {
            result = null;
            return null;
        }
        return r;
    }

    /** Shows a message on the Downloads page for a few seconds. */
    static void report(Component message, boolean failed) {
        result = new Result(message, failed, System.currentTimeMillis());
    }

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }
}
