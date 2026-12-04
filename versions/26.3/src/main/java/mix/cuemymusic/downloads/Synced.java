package mix.cuemymusic.downloads;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import mix.cuemymusic.CueConfig;
import mix.cuemymusic.CueFiles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

/**
 * Playlist links kept in step with their Cue My Music playlist. A YouTube, YouTube Music or
 * Spotify playlist (or album) downloaded once is remembered; syncing it fetches only the songs
 * added since, puts the playlist in the source's order, and takes out songs the source dropped.
 * Songs you added to the playlist yourself stay, after the source's. Deleting the playlist stops
 * the syncing.
 */
final class Synced {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * A remembered link: its playlist's id, the songs the last sync put in it, when that was (0 if
     * never known), and how many songs it added and took out.
     */
    record Link(String url, String playlist, List<String> songs, long at, int added, int removed) {
    }

    private static List<Link> links;

    private Synced() {
    }

    /** In the Downloads pack, so the links go wherever it's copied; in the mod's folder before it's made. */
    private static Path file() {
        Path pack = CueFiles.pack();
        return pack != null ? pack.resolve("cuemymusic-synced.json") : oldFile();
    }

    private static Path oldFile() {
        return CueFiles.dir().resolve("downloads-synced.json");
    }

    /** The links still synced: a link whose playlist was deleted is dropped. On the client thread. */
    static synchronized List<Link> links() {
        if (links == null) {
            links = new ArrayList<>();
            // The pack's links first, then any kept only in the mod's folder, as before the pack held them.
            for (Path f : new LinkedHashSet<>(List.of(file(), oldFile()))) {
                try {
                    if (!Files.isRegularFile(f)) continue;
                    List<Link> read = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8),
                            new TypeToken<List<Link>>() { }.getType());
                    if (read != null) read.stream().filter(l -> l != null && l.url() != null && l.playlist() != null)
                            .filter(l -> links.stream().noneMatch(k -> k.url().equals(l.url()))).forEach(links::add);
                } catch (IOException | RuntimeException e) {
                    DownloadsClient.LOG.warn("Couldn't read the synced playlists in {}", f, e);
                }
            }
            if (!file().equals(oldFile()) && Files.exists(oldFile())) {
                // Moved into the pack: the old file goes, so a link stopped later doesn't come back from it.
                write();
                try {
                    if (Files.exists(file())) Files.delete(oldFile());
                } catch (IOException e) {
                    DownloadsClient.LOG.warn("Couldn't remove {}", oldFile(), e);
                }
            }
        }
        if (links.removeIf(l -> CueConfig.INSTANCE.playlist(l.playlist()) == null)) write();
        return List.copyOf(links);
    }

    /**
     * Puts the playlist for {@code url} in step with the source: {@code sounds} in the source's order,
     * then songs added by hand. Makes the playlist, named {@code name}, on the first sync. Returns its id.
     * On the client thread.
     */
    static synchronized String update(String url, String name, List<String> sounds) {
        CueConfig cfg = CueConfig.INSTANCE;
        Link link = links().stream().filter(l -> l.url().equals(url)).findFirst().orElse(null);
        String id = link != null ? link.playlist()
                : cfg.playlists.stream().filter(p -> p.name().equals(name)).map(CueConfig.Playlist::id).findFirst()
                        .orElseGet(() -> cfg.createPlaylist(name));
        CueConfig.Playlist p = cfg.playlist(id);
        Set<String> synced = link != null ? Set.copyOf(link.songs()) : Set.of();
        int added = (int) sounds.stream().filter(s -> !synced.contains(s)).count();
        int removed = link == null ? 0 : (int) link.songs().stream().filter(s -> !sounds.contains(s)).count();
        Set<String> next = new LinkedHashSet<>(sounds);
        for (String s : p.songs()) {
            // A song from an earlier sync that the source no longer has goes; one added by hand stays.
            if (!synced.contains(s)) next.add(s);
        }
        List<String> songs = List.copyOf(next);
        if (!songs.equals(p.songs())) {
            cfg.playlists = cfg.playlists.stream().map(q -> q.id().equals(id) ? new CueConfig.Playlist(id, q.name(), songs) : q).toList();
            cfg.save();
        }
        links.removeIf(l -> l.url().equals(url));
        links.add(new Link(url, id, List.copyOf(sounds), System.currentTimeMillis(), link == null ? 0 : added, removed));
        write();
        return id;
    }

    /** Syncs every remembered link, one after another, with the downloads. False if there are none or they're already syncing. */
    static boolean syncAll(boolean quiet) {
        return sync(links(), quiet);
    }

    /** Syncs the link {@code playlist} was downloaded from, as {@link #syncAll}. */
    static boolean syncOne(String playlist) {
        return sync(links().stream().filter(l -> l.playlist().equals(playlist)).toList(), false);
    }

    static boolean isLinked(String playlist) {
        return links().stream().anyMatch(l -> l.playlist().equals(playlist));
    }

    /** The link {@code playlist} follows, or null. */
    static Link of(String playlist) {
        return links().stream().filter(l -> l.playlist().equals(playlist)).findFirst().orElse(null);
    }

    /** Stops {@code playlist} following its link. The playlist and its songs stay. */
    static synchronized void stop(String playlist) {
        links();
        if (links.removeIf(l -> l.playlist().equals(playlist))) write();
    }

    private static boolean sync(List<Link> all, boolean quiet) {
        List<Link> waiting = all.stream().filter(l -> !syncing(l)).toList();
        if (waiting.isEmpty()) return false;
        for (Link l : waiting) {
            CueConfig.Playlist p = CueConfig.INSTANCE.playlist(l.playlist());
            Component error = Downloader.sync(l.url(), p == null ? "" : p.name(), quiet);
            if (error != null) {
                if (!quiet) Downloader.report(error, true);
                return false;
            }
        }
        return true;
    }

    /** True while {@code link} is syncing. */
    static boolean syncing(Link link) {
        Downloader.Job j = Downloader.job(link.url());
        return j != null && j.active();
    }

    static boolean isSyncing() {
        return links().stream().anyMatch(Synced::syncing);
    }

    private static void write() {
        try {
            Path tmp = file().resolveSibling(file().getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(links), StandardCharsets.UTF_8);
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            DownloadsClient.LOG.warn("Couldn't save the synced playlists", e);
        }
    }
}
