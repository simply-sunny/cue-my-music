package mix.cuemymusic.downloads;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import mix.cuemymusic.downloads.Downloader.Item;
import mix.cuemymusic.downloads.Downloader.Job;
import mix.cuemymusic.downloads.Downloader.State;
import screencapture.Capture;

/**
 * For the board only: puts the real downloads into states that can't be had to order, such as a
 * song that failed, a Spotify match that isn't clear, or a song you have from elsewhere. The songs
 * and their results are real; only the state is set by hand. Everything the player does from there
 * runs the mod's own code.
 */
public final class Stage {
    private Stage() {
    }

    /** A song found on YouTube Music, as the flows see it. */
    public record Song(String title, String artist, Search.Result result) {
    }

    /** The YouTube Music results for {@code query}, as the mod searches. */
    public static List<Song> search(String query) throws Exception {
        List<Song> out = new ArrayList<>();
        for (Search.Result r : Search.query(query)) out.add(new Song(r.title(), r.artist(), r));
        return out;
    }

    /** True if {@code song} is in the pack already, by its video. */
    public static boolean owned(Song song) {
        return have().contains("youtube_" + song.result().id());
    }

    /** The pack's songs' ids ("youtube_..."), as the mod tells what's yours. */
    public static List<String> have() {
        List<String> out = new ArrayList<>();
        for (DownloadPack.Song s : DownloadPack.songs()) out.add(s.sourceId());
        return out;
    }

    /** The pack's song with the same title and artist as {@code r}, or null. */
    public static String sameAs(Song song) {
        Search.Result r = song.result();
        String key = Downloader.songKey(r.title(), r.artist());
        for (DownloadPack.Song s : DownloadPack.songs()) {
            if (!s.sourceId().equals("youtube_" + r.id()) && Downloader.songKey(s.title(), s.artist()).equals(key)) return s.title();
        }
        return null;
    }

    /** Downloads {@code r}, as the ↓ on its row does. */
    public static void download(Song song) {
        Search.Result r = song.result();
        Downloader.addSongs("song:" + r.id(), List.of(r), r.title(), Downloader.Kind.SONG, r.artist(), r.art());
    }

    /** Downloads {@code link}, as pasting it does. */
    public static void link(String link) {
        Downloader.add(link, null, "", "");
    }

    /** A song that failed, by name, with {@code reason} in words, as a download that went wrong. */
    public static void failed(Song song, String reason) throws Exception {
        Search.Result r = song.result();
        Job job = new Job(null, "stage:" + r.id(), Downloader.Kind.SONG, false, r.title(), r.artist(), r.art());
        Item item = new Item(job, r.url(), r.id(), r.title(), r.artist(), r.album(), r.url(), r.art(), r.seconds());
        item.state = State.FAILED;
        item.reason = reason;
        job.items.add(item);
        job.resolved = true;
        // Over, as a failed download is: Try again starts it afresh.
        Capture.set(job, "finished", true);
        add(job);
    }

    /**
     * {@code song} downloaded again when you have it from elsewhere, as the downloader finds once the
     * file is in: it waits for Keep yours or Replace. {@code yours} is the pack song it matches.
     */
    public static void same(Song song, String yours) throws Exception {
        Search.Result r = song.result();
        Job job = new Job(null, "stage:" + r.id(), Downloader.Kind.SONG, false, r.title(), r.artist(), r.art());
        Item item = new Item(job, r.url(), r.id(), r.title(), r.artist(), r.album(), r.url(), r.art(), r.seconds());
        for (DownloadPack.Song s : DownloadPack.songs()) if (s.title().equals(yours)) item.yours = s;
        item.progress = 1;
        item.state = State.SAME;
        job.items.add(item);
        job.resolved = true;
        add(job);
    }

    /** The titles of the pack's songs. */
    public static List<String> titles() {
        List<String> out = new ArrayList<>();
        for (DownloadPack.Song s : DownloadPack.songs()) out.add(s.title());
        return out;
    }

    /**
     * A Spotify song whose match on YouTube Music isn't clear: {@code title} by {@code artist}, with
     * the real second result asked about, as the downloader asks when a match isn't sure.
     */
    public static void unsure(String title, String artist) throws Exception {
        List<Search.Result> found = Search.query(artist + " " + title);
        if (found.size() < 2) throw new IllegalStateException("YouTube Music found too few songs; this flow needs the network");
        Search.Result match = found.get(1);
        Job job = new Job("https://open.spotify.com/track/staged", "https://open.spotify.com/track/staged", Downloader.Kind.SONG, false,
                title, artist, match.art());
        Item item = new Item(job, match.url(), match.id(), title, artist, "", "", match.art(), match.seconds());
        item.match = match;
        item.state = State.CHECK;
        job.items.add(item);
        job.resolved = true;
        add(job);
    }

    /** A playlist part way through, as one looks while it downloads: {@code done} songs in, the next going. */
    public static void partWay(String name, List<Song> songs, int done) throws Exception {
        Job job = new Job(null, "stage:" + name, Downloader.Kind.PLAYLIST, false, name, "", songs.isEmpty() ? "" : songs.getFirst().result().art());
        for (int i = 0; i < songs.size(); i++) {
            Search.Result r = songs.get(i).result();
            Item item = new Item(job, r.url(), r.id(), r.title(), r.artist(), r.album(), r.url(), r.art(), r.seconds());
            item.state = i < done ? State.DONE : i == done ? State.RUNNING : State.QUEUED;
            if (i == done) item.progress = 0.3;
            job.items.add(item);
        }
        job.resolved = true;
        add(job);
    }

    /** The real downloads that are going, so a staged one can be found. */
    @SuppressWarnings("unchecked")
    private static void add(Job job) throws Exception {
        List<Job> jobs = (List<Job>) Capture.get(Downloader.class, "JOBS");
        jobs.add(job);
    }

    /** True while any download is still going. */
    public static boolean running() {
        return Downloader.running();
    }

    /** The folder the pack keeps its songs in, in this capture's own copy of the game. */
    public static Path packDir() {
        return DownloadPack.root();
    }

    /** Copies the pack aside, so a flow that deletes songs can put them back. */
    public static Path keep() throws Exception {
        Path dir = Files.createTempDirectory("cue-pack");
        copy(packDir(), dir);
        return dir;
    }

    /** Puts the pack back as {@link #keep} found it, and has the player read it again. */
    public static void restore(Path kept) throws Exception {
        Path pack = packDir();
        try (Stream<Path> files = Files.walk(pack)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
        copy(kept, pack);
        Capture.set(DownloadPack.class, "songs", null);
        DownloadPack.apply();
    }

    private static void copy(Path from, Path to) throws Exception {
        if (!Files.isDirectory(from)) return;
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : (Iterable<Path>) files::iterator) {
                Path dest = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(dest);
                else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(p, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /** The synced playlists as read again from their file, after the config was put back. */
    public static void rereadSynced() throws Exception {
        Capture.set(Synced.class, "links", null);
    }
}
