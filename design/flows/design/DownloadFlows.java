package design;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import mix.cuemymusic.CueConfig;
import mix.cuemymusic.CueScreen;
import mix.cuemymusic.downloads.Stage;
import screencapture.Capture;
import screencapture.Flows.Book;

/**
 * Downloading, from design/DOWNLOADING.md's stories, as built. These download for real, into the
 * capture's own copy of the game, so they need the network. States that can't be had to order (a
 * song that failed, a match that isn't clear) are staged with real results, in {@link Stage}; the
 * player's every click from there runs the mod's own code.
 */
final class DownloadFlows {
    private static final String GROUP = "Downloading";
    private static final int SHORTCUT = System.getProperty("os.name").startsWith("Mac") ? InputConstants.MOD_SUPER : InputConstants.MOD_CONTROL;
    /** A video that isn't there, for a link that can't download. */
    private static final String DEAD_LINK = "https://www.youtube.com/watch?v=aaaaaaaaaaa";

    private DownloadFlows() {
    }

    static void define(Book book) {
        book.flow(GROUP, "Download a song",
                "As a player, I want one Download button, and to see the song come and play it once it's here.", (c, f) -> {
                    search(c, "joji glimpse of us");
                    Capture.Frame results = c.frame();
                    // The top result, drawn largest: other uploads share its title.
                    Capture.Text title = results.texts().stream().filter(t -> t.text().equals("Glimpse of Us"))
                            .max(java.util.Comparator.comparingInt(t -> t.y1() - t.y0())).orElseThrow();
                    f.step("Every result ends in the same ↓", results, "Open Glimpse of Us", title);
                    c.click(c.screen(), title.centerX(), title.centerY());
                    c.settle(800);
                    f.step("The song's page", c.frame(), "Click Download", c.find("↓ Download"));
                    c.click("↓ Download");
                    c.settle(1500);
                    Capture.Text pill = last(c.frame(), "1 downloading");
                    f.step("It starts at once. The button at the top right counts it", c.frame(), "Click 1 downloading", pill);
                    c.click(c.screen(), pill.centerX(), pill.centerY());
                    c.settle(500);
                    f.step("Every download in one list, with × to cancel", c.frame());
                    awaitDone(c);
                    f.step("Downloaded: it's in your library now, and plays from here in any mode", c.frame());
                });

        book.flow(GROUP, "Nothing to set up",
                "As a player, I want downloads to just work, so that I never install anything or read about tools.", (c, f) -> {
                    // The mod's own copies of what it runs, fetched fresh, so the fetch shows.
                    Path dir = Path.of(System.getProperty("user.home"), "Library", "Caches", "screens", "cue-tools");
                    if (Files.isDirectory(dir)) {
                        try (Stream<Path> files = Files.walk(dir)) {
                            files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                        }
                    }
                    System.setProperty("cuemymusic.tools.dir", dir.toString());
                    System.setProperty("cuemymusic.tools.own", "true");
                    try {
                        c.open(new CueScreen(null));
                        // The tools are looked for again every few seconds.
                        c.settle(3300);
                        f.step("A new computer, nothing installed. Paste a link", c.frame(), "Paste a song link", c.find("Filter, or paste a link"));
                        c.click("Filter, or paste a link");
                        c.type(c.screen(), "https://www.youtube.com/watch?v=qQzdAsjWGPg");
                        c.key(c.screen(), InputConstants.KEY_RETURN, 0);
                        c.await(fr -> fr.texts().stream().anyMatch(t -> t.text().startsWith("Getting ready ·")), 20000);
                        c.settle(1500);
                        c.move(-1, -1);
                        f.step("The first download fetches what it needs by itself, and says so", c.frame());
                        c.await(fr -> fr.texts().stream().noneMatch(t -> t.text().startsWith("Getting ready")), 600000);
                        awaitDone(c);
                        f.step("Then it downloads like any other. No setup, no restart", c.frame());
                    } finally {
                        System.clearProperty("cuemymusic.tools.dir");
                        System.clearProperty("cuemymusic.tools.own");
                    }
                });

        book.flow(GROUP, "Cancel one song",
                "As a player, I want to cancel one song in an album, so that I keep the rest.", (c, f) -> {
                    search(c, "nujabes modal soul");
                    c.click("Albums");
                    c.awaitGone("Searching", 15000);
                    c.settle(2000);
                    Capture.Text album = last(c.frame(), "Modal Soul");
                    c.click(c.screen(), album.centerX(), album.centerY());
                    c.awaitGone("Opening", 15000);
                    c.settle(1500);
                    c.move(-1, -1);
                    f.step("An album: one Download for all of it", c.frame(), "Click Download", c.find("↓ Download"));
                    c.click("↓ Download");
                    c.settle(2500);
                    Capture.Text pill = c.frame().texts().stream().filter(t -> t.text().endsWith("downloading")).reduce((a, b) -> b).orElseThrow();
                    c.click(c.screen(), pill.centerX(), pill.centerY());
                    c.settle(500);
                    Capture.Text row = last(c.frame(), "Modal Soul");
                    c.click(c.screen(), row.centerX(), row.centerY());
                    c.settle(500);
                    f.step("The album opens to its songs, each with its own ×", c.frame(), "Click × on Reflection Eternal",
                            c.find("Reflection Eternal"));
                    click(c, beside(c, "Reflection Eternal"));
                    c.settle(800);
                    f.step("That song is cancelled; the rest carry on", c.frame());
                    c.click("Cancel all");
                    c.settle(500);
                });

        book.flow(GROUP, "Paste a link anywhere",
                "As a player, I want to paste a link wherever I can type, so that I needn't remember which box takes links.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads. The filter takes links too", c.frame(), "Paste a playlist link", c.find("Filter, or paste a link"));
                    c.click("Filter, or paste a link");
                    c.type(c.screen(), "https://www.youtube.com/playlist?list=PLsbpM9RmWvKLBTU4IbIdr4h4f1TOIgXOW");
                    c.settle(300);
                    f.step("The link is offered as a download, saying what it is. Search takes links the same way", c.frame());
                });

        book.flow(GROUP, "Know when it's done",
                "As a player who closes the player mid-download, I want a toast when it finishes or fails, so that I can keep playing.", (c, f) -> {
                    Stage.Song song = firstNew(Stage.search("nujabes"), 1).getFirst();
                    Stage.download(song);
                    c.worldBackdrop = true;
                    c.open(new World());
                    c.await(fr -> fr.texts().stream().anyMatch(t -> t.text().endsWith(" downloaded")), 240000);
                    c.settle(600);
                    f.step("Playing, the player closed: one toast when a song is done", c.frame());
                    c.minecraft.gui.toastManager().clear();
                    Stage.link(DEAD_LINK);
                    c.await(fr -> fr.texts().stream().anyMatch(t -> t.text().contains("didn't download")), 60000);
                    c.settle(600);
                    f.step("A link that couldn't download says so, once, without chat", c.frame());
                    c.worldBackdrop = false;
                });

        book.flow(GROUP, "See which failed",
                "As a player, I want failed songs listed by name, with Try again and the reason in words, so that I never open latest.log.", (c, f) -> {
                    List<Stage.Song> songs = firstNew(Stage.search("nujabes"), 2);
                    Stage.failed(songs.get(0), "No longer on YouTube");
                    Stage.failed(songs.get(1), "Blocked in your country");
                    c.open(new CueScreen(null));
                    c.settle(300);
                    Capture.Text pill = last(c.frame(), "2 failed");
                    f.step("The button says what went wrong", c.frame(), "Click 2 failed", pill);
                    c.click(c.screen(), pill.centerX(), pill.centerY());
                    c.settle(500);
                    c.move(-1, -1);
                    Capture.Text again = c.find("Try again");
                    f.step("Each failure by name, why in words, and Try again", c.frame(), "Click Try again", again);
                    c.click(c.screen(), again.centerX(), again.centerY());
                    c.settle(400);
                    c.move(-1, -1);
                    f.step("Back in line", c.frame());
                    f.note("The two failures are staged, with real results: a download can't be made to fail to order.");
                });

        book.flow(GROUP, "Check a match where you are",
                "As a player downloading from Spotify, I want an unsure match shown in the downloads list with Keep, Skip and Search, so that the rest doesn't wait for me and a wrong match is easy to fix.", (c, f) -> {
                    Stage.unsure("Snowfall", "øneheart");
                    Stage.partWay("chill mix", firstNew(Stage.search("nujabes"), 6), 3);
                    c.open(new CueScreen(null));
                    c.settle(300);
                    Capture.Text pill = last(c.frame(), "1 to check");
                    c.click(c.screen(), pill.centerX(), pill.centerY());
                    c.settle(500);
                    c.move(-1, -1);
                    f.step("An unsure match waits in the list: Keep, Skip, or Search. The playlist keeps downloading", c.frame(),
                            "Click Search", c.find("Search"));
                    c.click("Search");
                    c.await(fr -> fr.find("Use") != null, 20000);
                    c.settle(1500);
                    c.move(-1, -1);
                    Capture.Text use = c.find("Use");
                    f.step("Your own search, from YouTube Music: pick the right one", c.frame(), "Click Use", use);
                    c.click(c.screen(), use.centerX(), use.centerY());
                    c.settle(400);
                    c.move(-1, -1);
                    f.step("That one downloads instead", c.frame());
                    f.note("The unsure match is staged, with a real search: Spotify's songs usually match at once.");
                });

        book.flow(GROUP, "One copy of each song",
                "As a player, I want a song I already have, downloaded again from another link, to be caught rather than added twice, so that my library stays clean.", (c, f) -> {
                    // Another upload of a song you have: the same title and artist, from a different video.
                    Stage.Song again = null;
                    for (Stage.Song r : Stage.search("nujabes feather")) {
                        if (!Stage.owned(r) && Stage.sameAs(r) != null) {
                            again = r;
                            break;
                        }
                    }
                    boolean staged = again == null;
                    if (staged) {
                        // No second upload on offer today: the state is staged, with a real result and your real song.
                        String yours = Stage.titles().getFirst();
                        again = Stage.search(yours).getFirst();
                        Stage.same(again, yours);
                    } else {
                        Stage.download(again);
                    }
                    CueConfig.INSTANCE.mode = "addons";
                    c.open(new CueScreen(null));
                    c.await(fr -> fr.texts().stream().anyMatch(t -> t.text().startsWith("You have this")), 240000);
                    c.settle(500);
                    if (c.frame().find("Keep yours") == null) {
                        Capture.Text pill = last(c.frame(), "1 to check");
                        c.click(c.screen(), pill.centerX(), pill.centerY());
                        c.settle(500);
                    }
                    c.move(-1, -1);
                    f.step(again.title() + " again, from another upload: asked, not added twice", c.frame(), "Click Keep yours", c.find("Keep yours"));
                    c.click("Keep yours");
                    c.settle(400);
                    c.move(-1, -1);
                    f.step("Nothing more downloads; one copy stays", c.frame());
                    if (staged) f.note("Staged, with a real result: YouTube Music offered no second upload of a song you have today.");
                });

        book.flow(GROUP, "Clean up by size",
                "As a player, I want to sort my downloads by size and delete many at once, so that I can free space.", (c, f) -> {
                    Path kept = Stage.keep();
                    try {
                        c.open(new CueScreen(null));
                        f.step("Downloads: how many, and the space they take", c.frame(), "Click Sort", c.find("Sort: Date added"));
                        c.click("Sort: Date added");
                        c.settle(200);
                        Capture.Text size = last(c.frame(), "Size");
                        f.step("Size is a sort", c.frame(), "Click Size", size);
                        c.click(c.screen(), size.centerX(), size.centerY());
                        c.settle(300);
                        Capture.Frame bySize = c.frame();
                        Capture.Text first = bySize.texts().stream().filter(t -> t.text().equals("1")).findFirst().orElseThrow();
                        f.step("Biggest first, each with its size", bySize, "Click the top three", first);
                        for (String n : new String[] {"1", "2", "3"}) {
                            Capture.Text t = c.frame().texts().stream().filter(x -> x.text().equals(n)).findFirst().orElseThrow();
                            c.click(c.screen(), t.centerX() + 60, t.centerY());
                        }
                        c.settle(200);
                        Capture.Frame chosen = c.frame();
                        Capture.Text delete = chosen.texts().stream().filter(t -> t.text().startsWith("Delete ")).findFirst().orElseThrow();
                        f.step("Three selected: the space they free, and Delete", chosen, "Click " + delete.text(), delete);
                        c.click(c.screen(), delete.centerX(), delete.centerY());
                        c.settle(200);
                        Capture.Text again = c.frame().find("Click again to delete");
                        f.step("It asks once more: deleting removes the files", c.frame(), "Click again", again);
                        c.click(c.screen(), again.centerX(), again.centerY());
                        c.settle(400);
                        c.move(-1, -1);
                        f.step("Deleted, and the space freed", c.frame());
                    } finally {
                        Stage.restore(kept);
                    }
                });

        book.flow(GROUP, "Synced playlists",
                "As a player, I want to see every playlist that follows a link, when it last synced and what changed, and stop following one, so that sync isn't a mystery.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads", c.frame(), "Click ⋯", c.find("⋯"));
                    c.click("⋯");
                    c.settle(200);
                    Capture.Text synced = c.frame().texts().stream().filter(t -> t.text().startsWith("Synced playlists")).findFirst().orElseThrow();
                    f.step("Synced playlists, with how many", c.frame(), "Click Synced playlists", synced);
                    c.click(c.screen(), synced.centerX(), synced.centerY());
                    c.settle(300);
                    c.move(-1, -1);
                    Capture.Frame page = c.frame();
                    if (page.find("No playlists follow a link yet") != null) {
                        f.step("Every synced playlist would be here: where it's from, when it synced, what changed", page);
                        f.note("This library has no playlist from a link yet.");
                        return;
                    }
                    Capture.Text name = firstSyncedName(page, scale(c));
                    double[] dots = beside(c, name);
                    f.step("Every synced playlist: where it's from, when it synced, what changed", page, "Click ⋯ on " + name.text(), dots);
                    click(c, dots);
                    c.settle(200);
                    c.move(-1, -1);
                    f.step("Sync it now, copy its link, or stop", c.frame(), "Click Stop syncing", c.find("Stop syncing"));
                    c.click("Stop syncing");
                    c.settle(300);
                    c.move(-1, -1);
                    f.step("Its songs stay; it just stops following the link", c.frame());
                });
    }

    // ------------------------------------------------------------------ setting up

    /** The player's Search, with {@code query} searched and its results in. */
    private static void search(Capture c, String query) throws Exception {
        c.open(new CueScreen(null));
        c.key(c.screen(), InputConstants.KEY_L, SHORTCUT | InputConstants.MOD_SHIFT);
        c.type(c.screen(), query);
        c.key(c.screen(), InputConstants.KEY_RETURN, 0);
        c.awaitGone("Searching", 15000);
        c.settle(2500);
        c.move(-1, -1);
    }

    /** Waits for every download in sight to finish. */
    private static void awaitDone(Capture c) throws Exception {
        c.await(fr -> fr.texts().stream().noneMatch(t -> t.text().startsWith("Downloading") || t.text().startsWith("Converting")
                || t.text().equals("Waiting") || t.text().startsWith("Getting ready")), 240000);
        c.settle(1500);
    }

    /** The first {@code n} songs by Nujabes in {@code found} that aren't yours yet. */
    private static List<Stage.Song> firstNew(List<Stage.Song> found, int n) {
        List<Stage.Song> out = new ArrayList<>();
        for (Stage.Song r : found) {
            if (Stage.owned(r) || Stage.sameAs(r) != null) continue;
            out.add(r);
            if (out.size() == n) break;
        }
        // Captures download for real, so after a few runs most results are yours: the rest fill in for a staged list.
        for (Stage.Song r : found) {
            if (out.size() >= n) break;
            if (!out.contains(r)) out.add(r);
        }
        if (out.size() < n) throw new IllegalStateException("YouTube Music found too few songs; these flows need the network");
        return out;
    }

    // ------------------------------------------------------------------ finding things

    /** The control furthest right on {@code label}'s row, such as its ↓, ×, or ⋯: drawn, not written. */
    static double[] beside(Capture c, String label) throws Exception {
        return beside(c, last(c.frame(), label));
    }

    static double[] beside(Capture c, Capture.Text t) throws Exception {
        float s = scale(c);
        double best = -1, bx = 0, by = 0;
        for (Object hit : (List<?>) Capture.get(c.screen(), "hits")) {
            int x0 = (int) Capture.get(hit, "x0"), y0 = (int) Capture.get(hit, "y0"), x1 = (int) Capture.get(hit, "x1"), y1 = (int) Capture.get(hit, "y1");
            double cy = (y0 + y1) / 2.0 * s, cx = (x0 + x1) / 2.0 * s;
            boolean small = (x1 - x0) * s < 40 * s;
            if (small && cx > t.x1() && Math.abs(cy - t.centerY() - 4 * s) < 10 * s && cx > best) {
                best = cx;
                bx = cx;
                by = cy;
            }
        }
        if (best < 0) throw new IllegalStateException("No control beside " + t.text());
        return new double[] {bx - 8 * s, by - 8 * s, bx + 8 * s, by + 8 * s};
    }

    /** The last text drawn as {@code label}, or starting with it: what's on top, such as a menu over its page. */
    static Capture.Text last(Capture.Frame frame, String label) {
        Capture.Text found = null;
        for (Capture.Text t : frame.texts()) {
            String s = t.text().strip().toLowerCase(java.util.Locale.ROOT);
            if (s.equals(label.toLowerCase(java.util.Locale.ROOT)) || s.startsWith(label.toLowerCase(java.util.Locale.ROOT))) found = t;
        }
        if (found == null) throw new IllegalStateException("No \"" + label + "\"");
        return found;
    }

    static void click(Capture c, double[] box) {
        c.click(c.screen(), (box[0] + box[2]) / 2, (box[1] + box[3]) / 2);
    }

    static float scale(Capture c) throws Exception {
        var scale = CueScreen.class.getDeclaredMethod("scale");
        scale.setAccessible(true);
        return (float) scale.invoke(c.screen());
    }

    /** The first playlist's name on the Synced playlists page: the text right of its cover, on the row under Sync all now. */
    private static Capture.Text firstSyncedName(Capture.Frame page, float s) {
        Capture.Text all = page.texts().stream().filter(t -> t.text().startsWith("Sync all now") || t.text().startsWith("Syncing"))
                .findFirst().orElseThrow();
        return page.texts().stream()
                .filter(t -> t.y0() > all.y1() && t.y0() < all.y1() + 40 * s && t.x0() > all.x0() + 20 * s && t.x0() < all.x0() + 60 * s)
                .min(java.util.Comparator.comparingInt(Capture.Text::y0)).orElseThrow();
    }

    /** The player's view with the player closed: only the game's toasts over the world. */
    private static final class World extends Screen {
        World() {
            super(Component.empty());
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
            var toasts = minecraft.gui.toastManager();
            toasts.update();
            toasts.extractRenderState(g);
        }
    }
}
