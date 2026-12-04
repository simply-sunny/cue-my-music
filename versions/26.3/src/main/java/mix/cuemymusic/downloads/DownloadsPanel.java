package mix.cuemymusic.downloads;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mojang.blaze3d.Blaze3D;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import mix.cuemymusic.api.CuePanel;
import mix.cuemymusic.api.PanelCanvas;
import mix.cuemymusic.api.PanelCanvas.ButtonStyle;
import mix.cuemymusic.library.Art;
import mix.cuemymusic.library.MusicLibrary;
import mix.cuemymusic.library.Track;

/**
 * Downloading in the player. The Downloads page lists and filters the songs saved in the pack;
 * finding songs lives on the player's own Search page, which draws {@link #drawOnline} under
 * the library's results: YouTube Music's songs, artist and album pages, and pasted links.
 */
public final class DownloadsPanel implements CuePanel {
    /** The one page, shared with the player's Search page, where finding songs lives. */
    public static final DownloadsPanel INSTANCE = new DownloadsPanel();

    private static final String SEARCH = "search";
    private static final String FILTER = "downloads_filter";
    private static final Art ICON = new Art.Texture(
            Identifier.fromNamespaceAndPath("cuemymusic_downloads", "textures/gui/download.png"), 16, 16);
    private static final int RED = 0xFFFF6B6B;
    private static final int DIM = 0xFFB3B3B3;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREEN = 0xFF1ED760;
    private static final int BLACK = 0xFF000000;
    /** The page behind everything, which round pictures are cut from. */
    private static final int PAGE = 0xFF121212;
    private static final int CARD_HOVER = 0xFF1E1E1E;
    /** How many past searches the Find songs tab offers. */
    private static final int RECENT = 5;
    /** The count at the start of YouTube Music's plays line, such as "287M". */
    private static final Pattern PLAYS = Pattern.compile("([\\d][\\d.,]*)\\s*([kmb])?");

    /** How the Find songs tab orders a search's results. */
    private enum Sort {
        RELEVANCE("cuemymusic_downloads.panel.sort.relevance"),
        PLAYS("cuemymusic_downloads.panel.sort.plays"),
        SHORTEST("cuemymusic_downloads.panel.sort.shortest"),
        TITLE("cuemymusic_downloads.panel.sort.title");

        private final String key;

        Sort(String key) {
            this.key = key;
        }

        Sort next() {
            Sort[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    private Sort sort = Sort.RELEVANCE;

    /** Which of a search's results show, as Spotify's chips above them. */
    private enum Tab {
        ALL("all"), SONGS("songs"), PLAYLISTS("playlists"), ALBUMS("albums"), ARTISTS("artists");

        final String key;

        Tab(String key) {
            this.key = "cuemymusic_downloads.panel.tab." + key;
        }
    }

    private Tab tab = Tab.ALL;
    /** On an artist's page: whether Popular shows all its songs, and which releases Discography shows. */
    private boolean popularOpen;
    private int discography;
    private final List<String> recent = new ArrayList<>();
    /**
     * Where browsing has gone from the search, in order: artist, album and
     * playlist pages ({@link Browse.Link}) and songs ({@link Search.Result}).
     * Empty shows the search's results.
     */
    private final List<Object> trail = new ArrayList<>();
    /** The Downloads page's own pages: your downloads, or the playlists that follow a link. */
    private enum Page { DOWNLOADS, SYNCED }

    private Page page = Page.DOWNLOADS;

    /** How the Downloads page orders your songs. Size lists them with their sizes, to pick and delete. */
    private enum Order {
        ADDED("added"), TITLE("title"), ARTIST("artist"), PLAYS("plays"), LENGTH("length"), SIZE("size");

        final String key;

        Order(String key) {
            this.key = "cuemymusic_downloads.panel.order." + key;
        }
    }

    private Order order = Order.ADDED;
    /** Songs picked on the Size list, by sound, to delete together. */
    private final Set<String> selected = new java.util.LinkedHashSet<>();
    /** The selection a first click on Delete was for: a second click deletes it. Null until then. */
    private Set<String> confirming;
    /** The space downloads take, worked out every few seconds rather than every frame, and when the count changes. */
    private long totalBytes;
    private long totalAt;
    private int totalOf = -1;

    @Override
    public String id() {
        return "cuemymusic_downloads";
    }

    @Override
    public String title() {
        return tr("cuemymusic_downloads.panel.title");
    }

    @Override
    public String subtitle() {
        long active = Downloader.jobs().stream().filter(Downloader.Job::active).count();
        return active > 0 ? tr("cuemymusic_downloads.list.downloading", active) : tr("cuemymusic_downloads.panel.subtitle");
    }

    @Override
    public Art icon() {
        return ICON;
    }

    @Override
    public String packId() {
        return DownloadPack.ID;
    }

    @Override
    public void draw(PanelCanvas c) {
        int top = c.y();
        if (page == Page.SYNCED) drawSynced(c);
        else drawDownloads(c);
        DownloadsList.button(c, top + 4);
        DownloadsList.popup(c);
    }

    /** Search typed into the player's Search page: searched on YouTube Music once it stops changing. */
    private String typed = "";
    private long typedAt;
    private String searched = "";
    private static final long TYPING_MS = 600;

    /** How many playlists downloaded from a link are kept synced. */
    public static int syncedPlaylists() {
        return Synced.links().size();
    }

    /** True while a playlist syncs. */
    public static boolean syncing() {
        return Synced.isSyncing();
    }

    /** Syncs every playlist downloaded from a link: new songs, the source's order, songs it dropped. */
    public static void syncNow() {
        Synced.syncAll(false);
    }

    /** True for a playlist downloaded from a link, which syncs with it. */
    public static boolean isSynced(String playlist) {
        return Synced.isLinked(playlist);
    }

    /** Syncs one playlist with the link it was downloaded from. */
    public static void syncNow(String playlist) {
        Synced.syncOne(playlist);
    }

    /** True for the pack downloaded songs are kept in. */
    public static boolean isDownloadsPack(String id) {
        return DownloadPack.ID.equals(id);
    }

    /** An artist whose page opens once the search for them is back. */
    private String openArtistFor;

    /** Searches for {@code name}, then opens their page, as the artist card's Open does. */
    public void openArtist(String name) {
        trail.clear();
        Browse.close();
        submit(name);
        openArtistFor = name.strip();
    }

    /** True while an artist, album or playlist page from the results is open, which takes the whole Search page. */
    public boolean browsing() {
        return !trail.isEmpty();
    }

    /** Enter on the player's Search page: downloads a link, or searches for anything else at once. */
    public void submit(String text) {
        if (text.isBlank()) return;
        if (isLink(text)) {
            report(Downloader.add(text.strip(), null, "", ""));
        } else {
            searched = text.strip();
            search(searched);
        }
    }

    /**
     * The online half of the player's Search page, for what's typed in its box: a link to download,
     * and YouTube Music's results, searched once typing stops. The downloads list hangs from the right.
     */
    public void drawOnline(PanelCanvas c, String text) {
        int top = c.y();
        Search.State asked = Search.state();
        if (openArtistFor != null && asked != null && !asked.running() && asked.query().equalsIgnoreCase(openArtistFor)) {
            openArtistFor = null;
            Search.Artist a = asked.artist();
            if (a != null) go(new Browse.Link(Browse.Kind.ARTIST, a.id(), "", a.name(), "", ""));
        }
        String q = text.strip();
        long now = System.currentTimeMillis();
        if (!q.equals(typed)) {
            typed = q;
            typedAt = now;
        } else if (!q.isEmpty() && !isLink(q) && !q.equalsIgnoreCase(searched) && now - typedAt >= TYPING_MS) {
            searched = q;
            search(q);
        }
        if (!Downloader.jobs().isEmpty()) c.space(26);
        Downloader.Result r = Downloader.result();
        if (r != null && r.failed()) c.text(r.message(), RED);
        if (isLink(q)) linkCard(c, q);
        else if (!trail.isEmpty()) drawTrail(c);
        else if (q.isEmpty() || Search.state() == null) drawRecent(c);
        else drawResults(c);
        c.space(2);
        c.text(Component.translatable("cuemymusic_downloads.panel.about"), 0xFF6A6A6A);
        DownloadsList.button(c, top);
        DownloadsList.popup(c);
    }

    /** Past searches as buttons, so the same search doesn't have to be typed again. */
    private void drawRecent(PanelCanvas c) {
        if (recent.isEmpty()) return;
        c.space(6);
        String clear = tr("cuemymusic_downloads.panel.clear_recent");
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int cw = font.width(clear), cy = c.y();
        boolean hover = c.mouseX() >= c.right() - cw - 2 && c.mouseX() < c.right() + 2 && c.mouseY() >= cy - 2 && c.mouseY() < cy + 10;
        g.text(font, clear, c.right() - cw, cy, hover ? WHITE : DIM, false);
        c.click(c.right() - cw - 2, cy - 2, c.right() + 2, cy + 10, recent::clear);
        c.text(Component.translatable("cuemymusic_downloads.panel.recent"), DIM);
        int x = c.left();
        for (String query : recent) {
            String label = shorten(query, 28);
            int w = c.buttonWidth(label);
            if (x > c.left() && x + w > c.right()) {
                c.space(c.buttonHeight() + 6);
                x = c.left();
            }
            x += c.button(x, label, ButtonStyle.SECONDARY, true, () -> {
                // Into the Search page's box too, so it shows what was searched.
                c.setText(SEARCH, query);
                typed = searched = query;
                search(query);
            }) + 6;
        }
        c.space(c.buttonHeight() + 8);
    }

    /**
     * Your downloads: how many and the space they take, a box to filter them (or paste a link), the
     * order, what's coming above them, greyed and filling, then the songs themselves.
     */
    private void drawDownloads(PanelCanvas c) {
        List<Track> songs = MusicLibrary.byPack(DownloadPack.ID);
        long now = System.currentTimeMillis();
        if (now - totalAt > 3000 || songs.size() != totalOf) {
            long sum = 0;
            for (DownloadPack.Song s : DownloadPack.songs()) sum += DownloadPack.bytes(s.sound());
            totalBytes = sum;
            totalAt = now;
            totalOf = songs.size();
        }
        c.header(ICON, tr("cuemymusic_downloads.panel.kind"), title(), songs.isEmpty() ? tr("cuemymusic_downloads.panel.no_songs")
                : tr("cuemymusic_downloads.panel.summary", songs.size(), size(totalBytes)), 0xFF1E3E7A);
        Downloader.Result r = Downloader.result();
        if (r != null) {
            c.text(r.message(), r.failed() ? RED : DIM);
            c.space(2);
        }

        String sortLabel = tr("cuemymusic_downloads.panel.sort_by", tr(order.key)), more = "⋯";
        int sw = c.buttonWidth(sortLabel), mw = c.buttonWidth(more), menuY = c.y() + c.buttonHeight();
        String filter = c.textField(FILTER, Component.translatable("cuemymusic_downloads.panel.filter_hint"),
                Math.max(60, c.right() - c.left() - sw - mw - 12), t -> {
                    if (isLink(t)) {
                        report(Downloader.add(t.strip(), null, "", ""));
                        c.setText(FILTER, "");
                    }
                });
        c.button(c.right() - mw - 6 - sw, sortLabel, ButtonStyle.SECONDARY, true, () -> {
            List<String> labels = new ArrayList<>();
            List<Runnable> runs = new ArrayList<>();
            for (Order o : Order.values()) {
                labels.add((o == order ? "✔ " : "") + tr(o.key));
                runs.add(() -> {
                    order = o;
                    selected.clear();
                });
            }
            c.menu(c.right() - mw - 6 - sw, menuY, labels, runs);
        });
        c.button(c.right() - mw, more, ButtonStyle.SECONDARY, true, () -> {
            int synced = Synced.links().size();
            c.menu(c.right() - 120, menuY, List.of(tr("cuemymusic_downloads.panel.synced", synced), tr("cuemymusic_downloads.panel.folder")),
                    List.of(() -> page = Page.SYNCED, () -> {
                        DownloadPack.refreshMeta();
                        Blaze3D.openPath(DownloadPack.root());
                    }));
        });
        c.space(c.buttonHeight() + 10);
        if (isLink(filter)) {
            linkCard(c, filter.strip());
            return;
        }
        boolean coming = drawComing(c);

        List<Track> shown = ordered(filtered(songs, filter));
        if (songs.isEmpty()) {
            if (!coming) c.text(Component.translatable("cuemymusic_downloads.panel.empty"), DIM);
        } else if (shown.isEmpty()) {
            c.text(Component.translatable("cuemymusic_downloads.panel.no_matches", filter.strip()), DIM);
        } else if (order == Order.SIZE) {
            drawSizes(c, shown);
        } else {
            String f = filter.strip().toLowerCase(Locale.ROOT);
            c.tracks("pack:" + DownloadPack.ID + (f.isEmpty() ? "" : ":filter:" + f) + ":" + order.name().toLowerCase(Locale.ROOT), shown);
        }
    }

    /** Your songs in the order picked. Date added is the pack's own order, newest first. */
    private List<Track> ordered(List<Track> songs) {
        List<Track> out = new ArrayList<>(songs);
        switch (order) {
            case TITLE -> out.sort(Comparator.comparing((Track t) -> t.title().toLowerCase(Locale.ROOT)));
            case ARTIST -> out.sort(Comparator.comparing((Track t) -> t.artist().toLowerCase(Locale.ROOT))
                    .thenComparing(t -> t.title().toLowerCase(Locale.ROOT)));
            case PLAYS -> out.sort(Comparator.comparingInt((Track t) -> plays(t)).reversed());
            case LENGTH -> out.sort(Comparator.comparingDouble((Track t) -> Double.isNaN(t.seconds()) ? 0 : t.seconds()).reversed());
            case SIZE -> out.sort(Comparator.comparingLong((Track t) -> DownloadPack.bytes(t.location().toString())).reversed());
            case ADDED -> {
            }
        }
        return out;
    }

    private static int plays(Track t) {
        var s = mix.cuemymusic.ListeningStats.INSTANCE.songs().get(t.location().toString());
        return s == null ? 0 : s.plays;
    }

    /**
     * What's coming, above your songs: each song still to download, greyed, filling as it does, three
     * of each download and a count of the rest. Returns false when nothing is.
     */
    private boolean drawComing(PanelCanvas c) {
        List<Object> rows = new ArrayList<>();
        for (Downloader.Job j : Downloader.jobs()) {
            if (!j.active()) continue;
            List<Downloader.Item> left = j.items.stream().filter(i -> i.state == Downloader.State.QUEUED || i.state == Downloader.State.RUNNING).toList();
            if (left.isEmpty() && !j.resolved) rows.add(j);
            rows.addAll(left.subList(0, Math.min(3, left.size())));
            if (left.size() > 3) rows.add(tr("cuemymusic_downloads.panel.more_from", left.size() - 3, j.title));
        }
        if (rows.isEmpty()) return false;
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        c.heading(tr("cuemymusic_downloads.panel.coming"));
        int n = 0, x0 = c.left() - 10, x1 = c.right() + 10, rowH = 20;
        for (Object row : rows) {
            int y = c.y();
            if (row instanceof String more) {
                g.text(font, more, x0 + 40, y + 2, 0xFF6A6A6A, false);
                c.space(14);
                continue;
            }
            boolean hover = c.mouseX() >= x0 + 4 && c.mouseX() < x1 - 4 && c.mouseY() >= y && c.mouseY() < y + rowH;
            if (hover) g.fill(x0 + 4, y, x1 - 4, y + rowH, 0xFF2A2A2A);
            String title, by, art, state;
            double fraction = -1;
            if (row instanceof Downloader.Job j) {
                title = j.title;
                by = j.by;
                art = j.art;
                state = j.note.isEmpty() ? tr("cuemymusic_downloads.list.getting_ready") : j.note;
            } else {
                Downloader.Item i = (Downloader.Item) row;
                title = i.title;
                by = i.artist;
                art = i.art;
                boolean running = i.state == Downloader.State.RUNNING;
                state = !i.note.isEmpty() ? i.note
                        : running ? tr("cuemymusic_downloads.list.downloading_pct", Math.round(Math.min(1, i.progress / 0.9) * 100))
                        : tr("cuemymusic_downloads.list.waiting");
                if (running) fraction = i.progress;
            }
            g.text(font, String.valueOf(++n), x0 + 10, y + 6, 0xFF6A6A6A, false);
            DownloadsList.cover(g, art, x0 + 21, y + 3, 14);
            g.fill(x0 + 21, y + 3, x0 + 35, y + 17, 0x99000000);
            int stateX = x0 + (x1 - x0) * 55 / 100;
            g.text(font, clip(font, title, stateX - x0 - 50), x0 + 40, y + 2, 0xFF6A6A6A, false);
            g.text(font, clip(font, by, stateX - x0 - 50), x0 + 40, y + 11, 0xFF6A6A6A, false);
            g.text(font, clip(font, state, x1 - 10 - stateX), stateX, y + 6, fraction >= 0 ? DIM : 0xFF6A6A6A, false);
            if (fraction >= 0) DownloadsList.bar(g, x0 + 40, y + rowH - 2, x1 - 10, fraction);
            c.click(x0 + 4, y, x1 - 4, y + rowH, () -> c.toast(tr("cuemymusic_downloads.panel.plays_when")));
            c.space(rowH);
        }
        c.space(8);
        c.heading(tr("cuemymusic_downloads.panel.downloaded_songs"));
        return true;
    }

    /** Your songs biggest first, each with its size and plays, to pick and delete together. */
    private void drawSizes(PanelCanvas c, List<Track> songs) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        Set<String> present = new HashSet<>();
        for (Track t : songs) present.add(t.location().toString());
        selected.retainAll(present);
        int x0 = c.left() - 10, x1 = c.right() + 10, rowH = 20;
        int playsX = x0 + (x1 - x0) * 60 / 100, sizeR = x1 - 10;
        g.text(font, "#", x0 + 10, c.y(), DIM, false);
        g.text(font, tr("cuemymusic_downloads.panel.col.title"), x0 + 40, c.y(), DIM, false);
        g.text(font, tr("cuemymusic_downloads.panel.col.plays"), playsX, c.y(), DIM, false);
        String sizeHead = tr("cuemymusic_downloads.panel.col.size");
        g.text(font, sizeHead, sizeR - font.width(sizeHead), c.y(), DIM, false);
        c.space(10);
        g.fill(x0 + 4, c.y(), x1 - 4, c.y() + 1, 0xFF2A2A2A);
        c.space(3);
        int n = 0;
        for (Track t : songs) {
            int y = c.y();
            String sound = t.location().toString();
            boolean on = selected.contains(sound);
            boolean hover = c.mouseX() >= x0 + 4 && c.mouseX() < x1 - 4 && c.mouseY() >= y && c.mouseY() < y + rowH;
            if (on || hover) g.fill(x0 + 4, y, x1 - 4, y + rowH, on ? 0xFF2B3A30 : 0xFF2A2A2A);
            g.text(font, String.valueOf(++n), x0 + 10, y + 6, DIM, false);
            DownloadsList.cover(g, DownloadPack.coverUrl(sound), x0 + 21, y + 3, 14);
            g.text(font, clip(font, t.title(), playsX - x0 - 50), x0 + 40, y + 2, WHITE, false);
            g.text(font, clip(font, t.artist(), playsX - x0 - 50), x0 + 40, y + 11, DIM, false);
            g.text(font, String.valueOf(plays(t)), playsX, y + 6, DIM, false);
            String mb = size(DownloadPack.bytes(sound));
            g.text(font, mb, sizeR - font.width(mb), y + 6, DIM, false);
            c.click(x0 + 4, y, x1 - 4, y + rowH, () -> {
                if (!selected.remove(sound)) selected.add(sound);
            });
            c.space(rowH);
        }
        if (selected.isEmpty()) return;
        // Pinned to the bottom of the page while songs are picked: how many, the space they free, and Delete.
        long sum = selected.stream().mapToLong(DownloadPack::bytes).sum();
        int bottom = Math.min(c.bottom(), c.y() + 40), bx0 = c.left() - 4, bx1 = c.right() + 4, y = bottom - 28;
        g.nextStratum();
        g.fill(bx0, y, bx1, bottom - 4, 0xFF2E2E2E);
        g.text(font, tr("cuemymusic_downloads.panel.selected", selected.size(), size(sum)), bx0 + 10, y + 9, WHITE, false);
        if (confirming != null && !confirming.equals(selected)) confirming = null;
        String del = confirming != null ? tr("cuemymusic.playlists.delete_confirm") : tr("cuemymusic_downloads.panel.delete_many", selected.size());
        int w = font.width(del) + 16, dx = bx1 - 8 - w;
        boolean hover = c.mouseX() >= dx && c.mouseX() < dx + w && c.mouseY() >= y + 4 && c.mouseY() < y + 20;
        g.fill(dx, y + 4, dx + w, y + 20, hover ? 0xFFFF8A8A : RED);
        g.text(font, del, dx + 8, y + 8, BLACK, false);
        c.click(bx0, y, bx1, bottom - 4, () -> {
        });
        c.click(dx, y + 4, dx + w, y + 20, () -> {
            // Deleting removes the files, so it asks once more, as resetting stats does.
            if (confirming == null) {
                confirming = new java.util.LinkedHashSet<>(selected);
                return;
            }
            confirming = null;
            List<Track> gone = songs.stream().filter(t -> selected.contains(t.location().toString())).toList();
            int count = gone.size();
            selected.clear();
            delete(gone);
            c.toast(tr("cuemymusic_downloads.panel.freed", count, size(sum)));
        });
    }

    /** "12.4 MB", or "1.2 GB" past a thousand megabytes. */
    private static String size(long bytes) {
        double mb = bytes / 1048576.0;
        return mb >= 1000 ? String.format(Locale.ROOT, "%.1f GB", mb / 1024) : String.format(Locale.ROOT, "%.1f MB", mb);
    }

    /** Every playlist that follows its link: where it's from, when it last synced, what changed, and a way to stop. */
    private void drawSynced(PanelCanvas c) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        c.button(c.left(), "‹ " + tr("cuemymusic_downloads.panel.title"), ButtonStyle.SECONDARY, true, () -> page = Page.DOWNLOADS);
        c.space(c.buttonHeight() + 10);
        big(g, font, tr("cuemymusic_downloads.synced.title"), c.left(), c.y(), WHITE);
        c.space(22);
        c.text(Component.translatable("cuemymusic_downloads.synced.about"), DIM);
        c.space(4);
        List<Synced.Link> links = Synced.links();
        if (links.isEmpty()) {
            c.text(Component.translatable("cuemymusic_downloads.synced.none"), DIM);
            return;
        }
        boolean busy = Synced.isSyncing();
        c.button(c.left(), tr(busy ? "cuemymusic_downloads.synced.syncing" : "cuemymusic_downloads.synced.all"), ButtonStyle.PRIMARY, !busy,
                () -> Synced.syncAll(false));
        c.space(c.buttonHeight() + 10);
        int x0 = c.left(), x1 = c.right(), h = 30;
        for (Synced.Link l : links) {
            mix.cuemymusic.CueConfig.Playlist p = mix.cuemymusic.CueConfig.INSTANCE.playlist(l.playlist());
            if (p == null) continue;
            int y = c.y();
            boolean hover = c.mouseX() >= x0 - 4 && c.mouseX() < x1 + 4 && c.mouseY() >= y && c.mouseY() < y + h;
            if (hover) g.fill(x0 - 4, y, x1 + 4, y + h, 0xFF2A2A2A);
            String art = p.songs().isEmpty() ? "" : DownloadPack.coverUrl(p.songs().getFirst());
            DownloadsList.cover(g, art, x0, y + 3, 24);
            int tx = x0 + 32;
            boolean syncing = Synced.syncing(l);
            String change = syncing ? tr("cuemymusic_downloads.synced.now")
                    : (l.added() > 0 ? tr("cuemymusic_downloads.synced.added", l.added()) : "")
                    + (l.added() > 0 && l.removed() > 0 ? " · " : "")
                    + (l.removed() > 0 ? tr("cuemymusic_downloads.synced.removed", l.removed()) : "");
            if (change.isEmpty()) change = tr("cuemymusic_downloads.synced.no_changes");
            int dx = x1 - 14, cx = dx - 10 - font.width(change);
            g.text(font, clip(font, p.name(), cx - tx - 8), tx, y + 4, WHITE, false);
            String site = Matching.site(l.url());
            String line = (site.isEmpty() ? "" : site + " · ") + tr("cuemymusic_downloads.synced.songs", p.songs().size())
                    + (l.at() > 0 ? " · " + tr("cuemymusic_downloads.synced.when", ago(l.at())) : "");
            g.text(font, clip(font, line, cx - tx - 8), tx, y + 16, DIM, false);
            g.text(font, change, cx, y + 11, l.added() > 0 && !syncing ? GREEN : DIM, false);
            for (int i = 0; i < 3; i++) g.fill(dx + 2 + i * 4, y + 14, dx + 4 + i * 4, y + 16, hover ? WHITE : DIM);
            c.click(x0 - 4, y, x1 + 4, y + h, () -> {
                // The playlist itself, as the player's own page.
            });
            c.click(dx - 2, y + 6, dx + 16, y + 24, () -> c.menu(dx - 90, y + 24,
                    List.of(tr("cuemymusic_downloads.synced.sync_now"), tr("cuemymusic_downloads.synced.copy"), tr("cuemymusic_downloads.synced.stop")),
                    List.of(() -> Synced.syncOne(l.playlist()), () -> c.copy(l.url()), () -> {
                        Synced.stop(l.playlist());
                        c.toast(tr("cuemymusic_downloads.synced.stopped", p.name()));
                    })));
            c.space(h + 2);
        }
    }

    /** "just now", "5 minutes ago", "3 hours ago", "yesterday", "4 days ago". */
    private static String ago(long at) {
        long minutes = (System.currentTimeMillis() - at) / 60000;
        if (minutes < 1) return tr("cuemymusic_downloads.ago.now");
        if (minutes < 60) return tr("cuemymusic_downloads.ago.minutes", minutes);
        long hours = minutes / 60;
        if (hours < 24) return tr("cuemymusic_downloads.ago.hours", hours);
        long days = hours / 24;
        return days == 1 ? tr("cuemymusic_downloads.ago.yesterday") : tr("cuemymusic_downloads.ago.days", days);
    }

    /** A link typed in any box: offered as a download, saying what it is. */
    private void linkCard(PanelCanvas c, String link) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        c.heading(tr("cuemymusic_downloads.panel.from_link"));
        Downloader.Kind kind = Downloader.kindOf(link);
        String site = Matching.site(link);
        String what = tr("cuemymusic_downloads.list.kind." + kind.name().toLowerCase(Locale.ROOT));
        int x0 = c.left(), x1 = c.right(), y = c.y(), rowH = 32;
        boolean hover = c.mouseX() >= x0 - 4 && c.mouseX() < x1 + 4 && c.mouseY() >= y && c.mouseY() < y + rowH;
        if (hover) g.fill(x0 - 4, y, x1 + 4, y + rowH, 0xFF2A2A2A);
        Downloader.Job j = Downloader.job(link);
        DownloadsList.cover(g, j == null ? "" : j.art, x0, y + 4, 24);
        int tx = x0 + 34, room = x1 - 30 - tx;
        g.text(font, clip(font, j != null ? j.title : (site.isEmpty() ? what : site + " " + what.toLowerCase(Locale.ROOT)), room), tx, y + 6, WHITE, false);
        g.text(font, clip(font, link, room), tx, y + 18, DIM, false);
        Downloader.State s = j == null ? null : j.active() ? j.state() : j.state() == Downloader.State.DONE ? Downloader.State.DONE : null;
        Runnable click = s == null ? () -> report(Downloader.add(link, null, "", "")) : () -> DownloadsList.open = true;
        DownloadsList.icon(c, x1 - 18, y + 8, s, j == null ? 0 : j.fraction(), hover, click);
        c.click(x0 - 4, y, x1 + 4, y + rowH, click);
        c.space(rowH + 6);
        if (kind == Downloader.Kind.PLAYLIST || kind == Downloader.Kind.ALBUM) {
            c.text(Component.translatable("cuemymusic_downloads.panel.link_syncs"), 0xFF6A6A6A);
        }
    }

    /** The songs whose title or artist hold the filter, or all of them when it's blank. */
    private static List<Track> filtered(List<Track> songs, String filter) {
        String f = filter.strip().toLowerCase(Locale.ROOT);
        if (f.isEmpty()) return songs;
        return songs.stream()
                .filter(t -> (t.title() + " " + t.artist()).toLowerCase(Locale.ROOT).contains(f))
                .toList();
    }

    @Override
    public Action deleteAction(List<Track> tracks) {
        String label = tracks.size() == 1 ? tr("cuemymusic_downloads.panel.delete")
                : tr("cuemymusic_downloads.panel.delete_many", tracks.size());
        return new Action(label, () -> delete(tracks));
    }

    private void search(String query) {
        tab = Tab.ALL;
        trail.clear();
        Browse.close();
        Search.start(query);
        remember(query);
    }

    private void remember(String query) {
        recent.removeIf(query::equalsIgnoreCase);
        recent.addFirst(query);
        while (recent.size() > RECENT) recent.removeLast();
    }

    private static boolean isLink(String text) {
        String t = text.strip().toLowerCase(Locale.ROOT);
        return t.startsWith("https://") || t.startsWith("http://");
    }

    /**
     * The latest search, laid out like Spotify's: chips for the kinds of result, then on All the
     * top result as a big card, a list mixing songs with playlists and albums, and a row each of
     * the artists, albums and playlists found. Songs lists every song found, in the chosen order.
     */
    private void drawResults(PanelCanvas c) {
        Search.State st = Search.state();
        if (st == null) return;
        c.space(4);
        List<String> tabs = new ArrayList<>();
        for (Tab t : Tab.values()) tabs.add(tr(t.key));
        int right = c.right();
        if (tab == Tab.SONGS) {
            String sortLabel = tr(sort.key);
            int sortW = c.buttonWidth(sortLabel);
            right -= sortW + 8;
            c.space(-1);
            c.button(c.right() - sortW, sortLabel, ButtonStyle.SECONDARY, true, () -> sort = sort.next());
            c.space(1);
        }
        chips(c, tabs, tab.ordinal(), i -> tab = Tab.values()[i], right);
        if (tab != Tab.ALL && tab != Tab.SONGS) {
            drawPlaces(c, tab);
            return;
        }
        if (st.running()) {
            c.progress(-1, tr("cuemymusic_downloads.panel.searching"));
            return;
        }
        if (st.results().isEmpty()) {
            c.text(st.error() != null ? Component.translatable("cuemymusic_downloads.panel.search_failed", st.error())
                    : Component.translatable("cuemymusic_downloads.panel.no_results"), st.error() != null ? RED : DIM);
            return;
        }
        Set<String> have = have();
        List<Search.Result> results = sorted(st.results());

        if (tab == Tab.SONGS) {
            songRows(c, results, have);
            if (st.results().size() >= st.limit() && st.limit() < Search.MAX_RESULTS) {
                c.space(4);
                String more = tr("cuemymusic_downloads.panel.show_more");
                int w = c.buttonWidth(more);
                c.button(c.left() + Math.max(0, (c.right() - c.left() - w) / 2), more, ButtonStyle.SECONDARY, true,
                        () -> Search.start(st.query(), Math.min(Search.MAX_RESULTS, st.limit() + Search.RESULTS)));
                c.space(c.buttonHeight() + 6);
            }
            return;
        }

        // The top result: the artist when the search is their name, else the first song.
        Search.Places p = Search.places();
        boolean placesHere = p != null && p.query().equals(st.query());
        Object top = results.getFirst();
        Search.Artist artist = st.artist();
        if (sort == Sort.RELEVANCE && placesHere && artist != null && artist.name().equalsIgnoreCase(st.query().strip())) {
            for (Browse.Link a : p.artists()) {
                if (a.id().equals(artist.id()) || a.name().equalsIgnoreCase(artist.name())) {
                    top = a;
                    break;
                }
            }
        }
        sectionHeading(c, tr(sort == Sort.RELEVANCE ? "cuemymusic_downloads.panel.top" : "cuemymusic_downloads.panel.first"), null);
        topCard(c, top, have);
        c.space(12);

        // Then songs, with a playlist and an album between them, as Spotify mixes them.
        List<Search.Result> songs = top instanceof Search.Result ? results.subList(1, results.size()) : results;
        List<Browse.Link> playlists = placesHere ? p.playlists() : List.of(), albums = placesHere ? p.albums() : List.of();
        List<Object> mixed = new ArrayList<>();
        int si = 0, pi = 0, ai = 0;
        String pattern = "SPSA";
        for (int k = 0; mixed.size() < 10; k++) {
            char want = pattern.charAt(k % pattern.length());
            if (want == 'P' && pi < playlists.size()) mixed.add(playlists.get(pi++));
            else if (want == 'A' && ai < albums.size()) mixed.add(albums.get(ai++));
            else if (si < songs.size()) mixed.add(songs.get(si++));
            else if (pi < playlists.size()) mixed.add(playlists.get(pi++));
            else if (ai < albums.size()) mixed.add(albums.get(ai++));
            else break;
        }
        int rowH = 32;
        for (Object item : mixed) {
            int y = c.y();
            boolean hover = c.mouseX() >= c.left() - 4 && c.mouseX() < c.right() + 4 && c.mouseY() >= y && c.mouseY() < y + rowH;
            if (hover) c.graphics().fill(c.left() - 4, y, c.right() + 4, y + rowH, 0xFF2A2A2A);
            itemRow(c, item, c.left(), y, c.right(), rowH, hover, have, () -> go(item));
            c.space(rowH);
        }

        if (!placesHere) return;
        placesRow(c, Tab.ARTISTS, p.artists());
        placesRow(c, Tab.ALBUMS, p.albums());
        placesRow(c, Tab.PLAYLISTS, p.playlists());
    }

    /** The top result, as Spotify's card: a big cover, the name big, what it is, and the green button. */
    private void topCard(PanelCanvas c, Object top, Set<String> have) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int x0 = c.left(), x1 = c.right(), y = c.y(), art = 64, cardH = 14 + art + 10 + 18 + 4 + 10 + 12;
        boolean hover = c.mouseX() >= x0 && c.mouseX() < x1 && c.mouseY() >= y && c.mouseY() < y + cardH;
        int bg = hover ? 0xFF282828 : 0xFF181818;
        pill(g, x0, y, x1, y + cardH, bg);
        boolean isArtist = top instanceof Browse.Link l && l.kind() == Browse.Kind.ARTIST;
        String name = top instanceof Search.Result r ? r.title() : ((Browse.Link) top).name();
        String coverUrl = top instanceof Search.Result r ? r.art() : ((Browse.Link) top).art();
        cover(g, coverUrl, x0 + 14, y + 14, art);
        if (isArtist) round(g, x0 + 14, y + 14, art, row -> bg);
        c.click(x0, y, x1, y + cardH, () -> go(top));

        int d = 36, cx = x1 - 14 - d, cy = y + cardH - 12 - d;
        int plusX = cx - 12 - 16, dotsX = plusX - 10 - 14;
        int tx = x0 + 14, ty = y + 14 + art + 10;
        int room = dotsX - 10 - tx;
        float scale = font.width(name) * 2 <= room ? 2 : 1.5f;
        g.pose().pushMatrix();
        g.pose().translate(tx, ty);
        g.pose().scale(scale, scale);
        g.text(font, clip(font, name, (int) (room / scale)), 0, 0, WHITE, false);
        g.pose().popMatrix();
        String type = typeOf(top), by = byline(top);
        int ly = ty + 22;
        g.text(font, type, tx, ly, DIM, false);
        if (!by.isEmpty()) {
            int bx = tx + font.width(type);
            g.text(font, " • ", bx, ly, DIM, false);
            bx += font.width(" • ");
            g.text(font, clip(font, by, room - (bx - tx)), bx, ly, WHITE, false);
        }

        // The big green button: download the song, or go to the artist.
        boolean circleHover = c.mouseX() >= cx && c.mouseX() < cx + d && c.mouseY() >= cy && c.mouseY() < cy + d;
        circle(g, cx, cy, d, circleHover ? 0xFF3BE477 : GREEN);
        if (top instanceof Search.Result r) {
            Downloader.State s = state(r, have);
            if (s == Downloader.State.DONE) check(g, cx + d / 2, cy + d / 2, BLACK);
            else if (s == Downloader.State.RUNNING) center(g, font, percent(fraction(r)), cx + d / 2, cy + d / 2, BLACK);
            else if (s != null) center(g, font, s == Downloader.State.QUEUED ? "…" : "!", cx + d / 2, cy + d / 2, BLACK);
            else arrow(g, cx + d / 2, cy + d / 2, BLACK);
            c.click(cx, cy, cx + d, cy + d, click(r, s));
        } else {
            for (int i = 0; i < 10; i++) {
                int half = 6 - (i + 1) / 2;
                g.fill(cx + d / 2 - 4 + i, cy + d / 2 - half, cx + d / 2 - 3 + i, cy + d / 2 + half, BLACK);
            }
            c.click(cx, cy, cx + d, cy + d, () -> go(top));
        }
        if (top instanceof Browse.Link l) linkIcon(c, l, have, plusX, cy + (d - 16) / 2, true);
        dots(c, top, have, dotsX, cy + (d - 14) / 2, true);
        c.space(cardH);
    }

    /**
     * A song, playlist or album on one line, as Spotify's lists and its search dropdown: cover, name,
     * what it is and who by, its length, then + and ⋯. A wide list puts what it is in its own column.
     */
    private void itemRow(PanelCanvas c, Object item, int x0, int y, int x1, int rowH, boolean hover, Set<String> have, Runnable open) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int size = 24;
        c.click(x0 - 4, y, x1 + 4, y + rowH, open);
        boolean isArtist = item instanceof Browse.Link l && l.kind() == Browse.Kind.ARTIST;
        String name = item instanceof Search.Result r ? r.title() : ((Browse.Link) item).name();
        cover(g, item instanceof Search.Result r ? r.art() : ((Browse.Link) item).art(), x0, y + (rowH - size) / 2, size);
        if (isArtist) {
            int behind = hover ? 0xFF3E3E3E : 0xFF282828;
            round(g, x0, y + (rowH - size) / 2, size, row -> behind);
        }

        int dotsX = x1 - 14, timeRight = dotsX - 10;
        String time = "";
        if (item instanceof Search.Result r) time = Double.isNaN(r.seconds()) ? "" : time(r.seconds());
        int timeW = font.width("00:00");
        int plusX = (time.isEmpty() && !(item instanceof Search.Result) ? timeRight : timeRight - timeW - 12) - 16;
        boolean column = c.right() - c.left() > 360 && rowH >= 32 && x1 - x0 > 360;
        int tagX = x0 + (x1 - x0) * 55 / 100;
        int textX = x0 + size + 10, textW = (column ? tagX : plusX) - 10 - textX;
        int[] owned = item instanceof Browse.Link l ? owned(l, have) : null;
        boolean downloaded = item instanceof Search.Result r ? have.contains(r.sourceId()) : owned != null && owned[0] >= owned[1];
        g.text(font, clip(font, name, textW), textX, y + rowH / 2 - 10, downloaded ? GREEN : WHITE, false);
        String type = typeOf(item), by = byline(item);
        String under = column ? by : by.isEmpty() ? type : type + " • " + by;
        if (owned != null && owned[0] > 0) {
            under += " • " + (owned[0] >= owned[1] ? tr("cuemymusic_downloads.panel.all_yours", owned[1])
                    : tr("cuemymusic_downloads.panel.some_yours", owned[0], owned[1]));
        }
        g.text(font, clip(font, under, textW), textX, y + rowH / 2 + 2, DIM, false);
        if (column) g.text(font, clip(font, type, plusX - 10 - tagX), tagX, y + (rowH - 8) / 2, DIM, false);
        if (!time.isEmpty()) g.text(font, time, timeRight - font.width(time), y + (rowH - 8) / 2, DIM, false);
        icon(c, item, have, plusX, y + (rowH - 16) / 2, hover);
        dots(c, item, have, dotsX, y + (rowH - 14) / 2, hover);
    }

    /** ⋯, shown on hover, for the menu of what else can be done with {@code item}. */
    private void dots(PanelCanvas c, Object item, Set<String> have, int x, int y, boolean shown) {
        if (!shown) return;
        GuiGraphicsExtractor g = c.graphics();
        int w = 14, h = 14;
        boolean hover = c.mouseX() >= x && c.mouseX() < x + w && c.mouseY() >= y && c.mouseY() < y + h;
        for (int i = 0; i < 3; i++) g.fill(x + 2 + i * 4, y + h / 2 - 1, x + 4 + i * 4, y + h / 2 + 1, hover ? WHITE : DIM);
        c.click(x - 2, y - 2, x + w + 2, y + h + 2, () -> menu(c, item, have, x, y + h));
    }

    /** What can be done with a song, playlist, album or artist, as Spotify's ⋯ menu. */
    private void menu(PanelCanvas c, Object item, Set<String> have, int x, int y) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        java.util.function.BiConsumer<String, Runnable> add = (key, action) -> {
            labels.add(tr("cuemymusic_downloads.panel.menu." + key));
            actions.add(action);
        };
        if (item instanceof Search.Result r) {
            if (!have.contains(r.sourceId()) && state(r, have) == null) add.accept("download", () -> download(r));
            if (!r.artistId().isEmpty()) add.accept("artist", () -> go(new Browse.Link(Browse.Kind.ARTIST, r.artistId(), "", r.artist(), "", "")));
            if (!r.albumId().isEmpty()) add.accept("album", () -> go(new Browse.Link(Browse.Kind.ALBUM, r.albumId(), "", r.album(), "", r.art())));
            add.accept("song", () -> go(r));
            add.accept("copy", () -> c.copy(r.url()));
        } else {
            Browse.Link l = (Browse.Link) item;
            String url = playlistUrl(l);
            add.accept("open", () -> go(l));
            add.accept("download", () -> download(l));
            String link = url != null ? url : l.kind() == Browse.Kind.ARTIST ? "https://music.youtube.com/channel/" + l.id()
                    : "https://music.youtube.com/browse/" + l.id();
            add.accept("copy", () -> c.copy(link));
        }
        c.menu(x, y, labels, actions);
    }

    /** What a result is, as Spotify tags it: Song, Playlist, Album, Single, EP or Artist. */
    private static String typeOf(Object item) {
        if (item instanceof Search.Result) return tr("cuemymusic_downloads.panel.song");
        Browse.Link l = (Browse.Link) item;
        return switch (l.kind()) {
            case ARTIST -> tr("cuemymusic_downloads.panel.artist");
            case PLAYLIST -> tr("cuemymusic_downloads.panel.type.playlist");
            case ALBUM -> {
                String first = l.subtitle().split(" • ", 2)[0].strip();
                yield first.equals("Single") || first.equals("EP") || first.equals("Album") ? first : tr("cuemymusic_downloads.panel.type.album");
            }
        };
    }

    /** Who a result is by, from YouTube Music's line under it, without what it is. */
    private static String byline(Object item) {
        if (item instanceof Search.Result r) return r.artist();
        Browse.Link l = (Browse.Link) item;
        if (l.kind() == Browse.Kind.ARTIST) return "";
        String[] parts = l.subtitle().split(" • ", 2);
        boolean typed = parts.length == 2 && List.of("Single", "EP", "Album", "Playlist").contains(parts[0].strip());
        return typed ? parts[1] : l.subtitle();
    }

    /** {@code s} centred on {@code (cx, cy)}. */
    private static void center(GuiGraphicsExtractor g, Font font, String s, int cx, int cy, int color) {
        g.text(font, s, cx - (font.width(s) - 1) / 2, cy - 4, color, false);
    }

    /** A tick centred on {@code (cx, cy)}, 9 pixels across. */
    private static void check(GuiGraphicsExtractor g, int cx, int cy, int color) {
        for (int i = 0; i < 4; i++) g.fill(cx - 4 + i, cy - 1 + i, cx - 2 + i, cy + 1 + i, color);
        for (int i = 0; i < 6; i++) g.fill(cx - 1 + i, cy + 2 - i, cx + 1 + i, cy + 4 - i, color);
    }

    // ----------------------------------------------------------------- browsing

    /** Opens a song's page, or an artist's, album's or playlist's, after the one shown. */
    private void go(Object place) {
        popularOpen = false;
        discography = 0;
        trail.add(place);
        if (place instanceof Browse.Link link) Browse.open(link);
    }

    /** Back one page; past the first, back to the search's results. */
    private void back() {
        if (trail.isEmpty()) return;
        trail.removeLast();
        // The page before a song's is reopened; it's kept, so this is instant.
        for (int i = trail.size() - 1; i >= 0; i--) {
            if (trail.get(i) instanceof Browse.Link link) {
                Browse.open(link);
                return;
            }
        }
        Browse.close();
    }

    /** Back, where browsing has been, and the page open. */
    private void drawTrail(PanelCanvas c) {
        c.space(8);
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        String back = "‹ " + tr("cuemymusic_downloads.panel.back");
        int bw = c.button(c.left(), back, ButtonStyle.SECONDARY, true, this::back);
        StringBuilder path = new StringBuilder(Search.state() != null ? Search.state().query() : tr("cuemymusic_downloads.panel.search"));
        for (Object place : trail) path.append("  ›  ").append(placeName(place));
        // Long trails keep their end: where you are matters more than where you started.
        String text = path.toString();
        int room = c.right() - c.left() - bw - 10;
        while (font.width(text) > room && text.length() > 4) text = "…" + text.substring(Math.min(text.length(), 6));
        g.text(font, text, c.left() + bw + 10, c.y() + (c.buttonHeight() - 8) / 2, DIM, false);
        c.space(c.buttonHeight() + 10);
        Object here = trail.getLast();
        if (here instanceof Search.Result song) drawSong(c, song);
        else drawPage(c, (Browse.Link) here);
    }

    private static String placeName(Object place) {
        return place instanceof Search.Result r ? r.title() : ((Browse.Link) place).name();
    }

    /** A song: its cover and details, pick and download, then a button for each of its artists and its album. */
    private void drawSong(PanelCanvas c, Search.Result r) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        Set<String> have = have();
        int y = c.y(), art = 72, bh = c.buttonHeight();
        cover(g, r.art(), c.left(), y, art);
        int tx = c.left() + art + 12, tw = c.right() - tx;
        g.text(font, tr("cuemymusic_downloads.panel.song"), tx, y + 2, DIM, false);
        big(g, font, clip(font, r.title(), (int) (tw / 1.5f)), tx, y + 14, have.contains(r.sourceId()) ? GREEN : WHITE);
        g.text(font, clip(font, line(r).substring(tr("cuemymusic_downloads.panel.song").length()).replaceFirst("^ · ", ""), tw),
                tx, y + 32, DIM, false);
        c.space(art - bh);
        downloadButtonAt(c, r, have, tx);
        c.space(bh + 14);

        if (!r.artists().isEmpty()) {
            g.text(font, tr(r.artists().size() == 1 ? "cuemymusic_downloads.panel.by" : "cuemymusic_downloads.panel.artists"),
                    c.left(), c.y(), WHITE, false);
            c.space(13);
            buttonRow(c, r.artists().stream().map(a -> new Browse.Link(Browse.Kind.ARTIST, a.id(), "", a.name(), "", "")).toList());
        }
        if (!r.albumId().isEmpty()) {
            g.text(font, tr("cuemymusic_downloads.panel.on_album"), c.left(), c.y(), WHITE, false);
            c.space(13);
            buttonRow(c, List.of(new Browse.Link(Browse.Kind.ALBUM, r.albumId(), "", r.album(), "", r.art())));
        }
    }

    /** Links as buttons that wrap, each opening its page. */
    private void buttonRow(PanelCanvas c, List<Browse.Link> links) {
        int x = c.left();
        for (Browse.Link l : links) {
            String label = shorten(l.name(), 32) + " ›";
            int w = c.buttonWidth(label);
            if (x > c.left() && x + w > c.right()) {
                c.space(c.buttonHeight() + 6);
                x = c.left();
            }
            x += c.button(x, label, ButtonStyle.SECONDARY, true, () -> go(l)) + 6;
        }
        c.space(c.buttonHeight() + 12);
    }

    /** An artist's, album's or playlist's page: its songs to pick from, and its rows of albums, singles and artists. */
    private void drawPage(PanelCanvas c, Browse.Link link) {
        Browse.State st = Browse.state();
        if (st == null || !st.link().key().equals(link.key())) {
            Browse.open(link);
            st = Browse.state();
        }
        if (st.running()) {
            c.progress(-1, tr("cuemymusic_downloads.panel.opening", link.name()));
            return;
        }
        if (st.page() == null) {
            c.text(Component.translatable("cuemymusic_downloads.panel.open_failed", link.name(), String.valueOf(st.error())), RED);
            c.button(c.left(), tr("cuemymusic_downloads.panel.retry"), ButtonStyle.SECONDARY, true, () -> {
                Browse.close();
                Browse.open(link);
            });
            c.space(c.buttonHeight() + 8);
            return;
        }
        Browse.Page page = st.page();
        if (link.kind() == Browse.Kind.ARTIST) {
            drawArtistPage(c, link, page);
            return;
        }
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        Set<String> have = have();
        int y = c.y(), art = 64, bh = c.buttonHeight();
        cover(g, page.art(), c.left(), y, art);
        int tx = c.left() + art + 12, tw = c.right() - tx;
        g.text(font, tr("cuemymusic_downloads.panel.kind." + link.kind().name().toLowerCase(Locale.ROOT)), tx, y + 2, DIM, false);
        big(g, font, clip(font, page.title(), (int) (tw / 1.5f)), tx, y + 14, WHITE);
        g.text(font, clip(font, page.subtitle(), tw), tx, y + 32, DIM, false);
        c.space(art - bh);
        List<Search.Result> songs = page.songs();
        if (!songs.isEmpty()) pageButton(c, link, page, have, tx);
        c.space(bh + 14);

        if (!songs.isEmpty()) {
            if (link.kind() == Browse.Kind.ARTIST) {
                String heading = tr("cuemymusic_downloads.panel.top_songs");
                g.text(font, heading, c.left(), c.y() + (bh - 8) / 2, WHITE, false);
                if (page.allSongs() != null) {
                    Browse.Link all = new Browse.Link(Browse.Kind.PLAYLIST, page.allSongs().id(), page.allSongs().params(),
                            tr("cuemymusic_downloads.panel.all_songs_of", page.title()), "", page.art());
                    String label = tr("cuemymusic_downloads.panel.show_all") + " ›";
                    c.button(c.right() - c.buttonWidth(label), label, ButtonStyle.SECONDARY, true, () -> go(all));
                }
                c.space(bh + 6);
            }
            songRows(c, songs, have);
            c.space(8);
        }
        for (Browse.Section section : page.sections()) {
            if (!section.title().isEmpty()) {
                g.text(font, section.title(), c.left(), c.y() + (bh - 8) / 2, WHITE, false);
                if (section.more() != null) {
                    String label = tr("cuemymusic_downloads.panel.show_all") + " ›";
                    Browse.Link more = new Browse.Link(Browse.Kind.PLAYLIST, section.more().id(), section.more().params(),
                            section.title() + " · " + page.title(), "", "");
                    c.button(c.right() - c.buttonWidth(label), label, ButtonStyle.SECONDARY, true, () -> go(more));
                }
                c.space(bh + 6);
            }
            for (Browse.Link item : section.items()) linkRow(c, item);
            c.space(10);
        }
    }

    // ------------------------------------------------------- the search box's dropdown

    /** What the dropdown's rows are, top to bottom: a search ({@code String}), a song or a playlist. */
    private final List<Object> suggestionRows = new ArrayList<>();
    /** The row ↑ ↓ are on, or -1 for none. */
    private int suggestionAt = -1;
    /** What the box held when the dropdown was put away, after a search; it's back once that changes. */
    private String suggestionsHiddenFor;

    /** Empties the search: its box, the results and the dropdown, as Spotify's ×. */
    public void clearSearch() {
        typed = searched = "";
        trail.clear();
        Browse.close();
        Search.clear();
        noSuggestions();
    }

    /** No dropdown, such as while the search box doesn't have the keyboard. */
    public void noSuggestions() {
        suggestionRows.clear();
        suggestionAt = -1;
    }

    /** Puts the dropdown away until what's typed changes, such as after Enter. */
    public void hideSuggestions(String text) {
        suggestionsHiddenFor = text.strip();
        noSuggestions();
    }

    /** ↑ or ↓ in the search box: moves through the dropdown. False when there's none. */
    public boolean moveSuggestion(int by) {
        if (suggestionRows.isEmpty()) return false;
        int last = suggestionRows.size() - 1;
        suggestionAt = suggestionAt < 0 ? (by > 0 ? 0 : last) : suggestionAt + by;
        if (suggestionAt < 0 || suggestionAt > last) suggestionAt = -1;
        return true;
    }

    /**
     * Enter in the search box with a row picked: a search gives its words, to search as if typed;
     * a song or playlist opens and gives "". Null when no row is picked.
     */
    public String chooseSuggestion() {
        if (suggestionAt < 0 || suggestionAt >= suggestionRows.size()) return null;
        Object row = suggestionRows.get(suggestionAt);
        if (row instanceof String query) return query;
        openSuggestion(row);
        return "";
    }

    private void openSuggestion(Object row) {
        trail.clear();
        Browse.close();
        go(row);
    }

    /**
     * Spotify's dropdown under the search box: how to use it, the searches YouTube Music suggests for
     * what's typed with the typed part bold, then songs and playlists, with + and ⋯ on each.
     */
    public void drawSuggestions(PanelCanvas c, int x0, int y, int x1, String text) {
        String q = text.strip();
        if (suggestionsHiddenFor != null && !q.equals(suggestionsHiddenFor)) suggestionsHiddenFor = null;
        if (q.isEmpty() || isLink(q) || suggestionsHiddenFor != null) {
            noSuggestions();
            return;
        }
        Search.suggest(q);
        Search.Suggestions s = Search.suggestions(q);
        if (s == null || s.queries().isEmpty() && s.rows().isEmpty()) {
            noSuggestions();
            return;
        }
        List<Object> rows = new ArrayList<>();
        for (List<Search.Run> runs : s.queries().subList(0, Math.min(6, s.queries().size()))) {
            StringBuilder b = new StringBuilder();
            for (Search.Run r : runs) b.append(r.text());
            rows.add(b.toString());
        }
        rows.addAll(s.rows().subList(0, Math.min(4, s.rows().size())));
        if (!rows.equals(suggestionRows)) {
            suggestionRows.clear();
            suggestionRows.addAll(rows);
            suggestionAt = -1;
        }

        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        Set<String> have = have();
        int headH = 18, queryH = 20, itemH = 30;
        int h = headH + 4;
        for (Object row : rows) h += row instanceof String ? queryH : itemH;
        g.nextStratum();
        g.fill(x0 + 2, y + 3, x1 + 2, y + h + 3, 0x66000000);
        g.fill(x0, y, x1, y + h, 0xFF3E3E3E);
        g.fill(x0 + 1, y + 1, x1 - 1, y + h - 1, 0xFF282828);
        // Clicks between the rows land on the dropdown, not what's under it.
        c.click(x0, y, x1, y + h, () -> {
        });

        String navigate = tr("cuemymusic_downloads.panel.suggest.navigate"), enter = tr("cuemymusic_downloads.panel.suggest.enter");
        int hx = x0 + 10, hy = y + (headH - 8) / 2 + 1;
        hx = key(g, font, "↑", hx, hy) + 2;
        hx = key(g, font, "↓", hx, hy) + 4;
        g.text(font, navigate, hx, hy, DIM, false);
        hx += font.width(navigate) + 12;
        hx = key(g, font, "Enter", hx, hy) + 4;
        g.text(font, enter, hx, hy, DIM, false);
        g.fill(x0 + 1, y + headH, x1 - 1, y + headH + 1, 0xFF3E3E3E);

        int ry = y + headH + 2;
        for (int i = 0; i < rows.size(); i++) {
            Object row = rows.get(i);
            int rowH = row instanceof String ? queryH : itemH;
            boolean hover = c.mouseX() >= x0 && c.mouseX() < x1 && c.mouseY() >= ry && c.mouseY() < ry + rowH;
            if (hover || i == suggestionAt) g.fill(x0 + 1, ry, x1 - 1, ry + rowH, 0xFF3E3E3E);
            if (row instanceof String query) {
                magnifier(g, x0 + 12, ry + (rowH - 9) / 2, DIM);
                int tx = x0 + 30;
                for (Search.Run r : s.queries().get(i)) {
                    String part = clip(font, r.text(), x1 - 10 - tx);
                    // Bold is drawn twice, a pixel apart, as the game's font has no bold of its own.
                    g.text(font, part, tx, ry + (rowH - 8) / 2, r.bold() ? WHITE : DIM, false);
                    if (r.bold()) g.text(font, part, tx + 1, ry + (rowH - 8) / 2, WHITE, false);
                    tx += font.width(part) + (r.bold() ? 1 : 0);
                    if (!part.equals(r.text())) break;
                }
                c.click(x0, ry, x1, ry + rowH, () -> {
                    c.setText(SEARCH, query);
                    typed = searched = query;
                    hideSuggestions(query);
                    search(query);
                });
            } else {
                itemRow(c, row, x0 + 10, ry, x1 - 10, rowH, hover || i == suggestionAt, have, () -> {
                    hideSuggestions(q);
                    openSuggestion(row);
                });
            }
            ry += rowH;
        }
    }

    /** A key's name in a box, as the dropdown's help shows ↑ ↓ and Enter. Returns where it ends. */
    private static int key(GuiGraphicsExtractor g, Font font, String name, int x, int y) {
        int w = font.width(name) + 6;
        g.fill(x, y - 2, x + w, y + 10, 0xFF4A4A4A);
        g.text(font, name, x + 3, y, WHITE, false);
        return x + w;
    }

    /** A magnifying glass, 9 pixels high, at {@code (x, y)}. */
    private static void magnifier(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x + 1, y, x + 5, y + 1, color);
        g.fill(x + 1, y + 6, x + 5, y + 7, color);
        g.fill(x, y + 1, x + 1, y + 6, color);
        g.fill(x + 5, y + 1, x + 6, y + 6, color);
        for (int i = 0; i < 3; i++) g.fill(x + 5 + i, y + 6 + i, x + 7 + i, y + 7 + i, color);
    }

    // ------------------------------------------------------- laid out like Spotify

    /** The link a YouTube playlist downloads from, or null for anything else. */
    private static String playlistUrl(Browse.Link link) {
        if (link.kind() != Browse.Kind.PLAYLIST || !link.id().startsWith("VL")) return null;
        return "https://music.youtube.com/playlist?list=" + link.id().substring(2);
    }

    /** Pill-shaped chips in a row, the picked one white, as Spotify's filters. */
    private static void chips(PanelCanvas c, List<String> labels, int pickedIndex, java.util.function.IntConsumer pick) {
        chips(c, labels, pickedIndex, pick, c.right());
    }

    private static void chips(PanelCanvas c, List<String> labels, int pickedIndex, java.util.function.IntConsumer pick, int right) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int x = c.left(), y = c.y(), h = 16;
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            int w = font.width(label) + 20;
            if (x > c.left() && x + w > right) {
                x = c.left();
                y += h + 6;
                c.space(h + 6);
            }
            boolean on = i == pickedIndex;
            boolean hover = !on && c.mouseX() >= x && c.mouseX() < x + w && c.mouseY() >= y && c.mouseY() < y + h;
            pill(g, x, y, x + w, y + h, on ? WHITE : hover ? 0xFF333333 : 0xFF2A2A2A);
            g.text(font, label, x + (w - font.width(label) + 1) / 2, y + (h - 7) / 2, on ? BLACK : WHITE, false);
            int index = i;
            if (!on) c.click(x, y, x + w, y + h, () -> pick.accept(index));
            x += w + 6;
        }
        c.space(h + 12);
    }

    /** A box with its corners cut, so it reads as round at the GUI's size. */
    private static void pill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0 + 2, y0, x1 - 2, y1, color);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, color);
        g.fill(x0, y0 + 2, x1, y1 - 2, color);
    }

    /** A filled circle. */
    private static void circle(GuiGraphicsExtractor g, int x, int y, int size, int color) {
        double r = size / 2.0;
        for (int i = 0; i < size; i++) {
            double dy = i + 0.5 - r;
            int half = (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
            g.fill(x + (int) r - half, y + i, x + (int) r + half, y + i + 1, color);
        }
    }

    /** Cuts a square picture round, as Spotify shows artists, by covering its corners with what's behind each row. */
    private static void round(GuiGraphicsExtractor g, int x, int y, int size, java.util.function.IntUnaryOperator behind) {
        double r = size / 2.0;
        for (int i = 0; i < size; i++) {
            double dy = i + 0.5 - r;
            int half = (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
            int edge = (int) r - half, color = behind.applyAsInt(y + i);
            if (edge <= 0) continue;
            g.fill(x, y + i, x + edge, y + i + 1, color);
            g.fill(x + size - edge, y + i, x + size, y + i + 1, color);
        }
    }

    /** A section's name, bigger, with Show all at the right when there's more. */
    private static void sectionHeading(PanelCanvas c, String title, Runnable showAll) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int y = c.y(), h = 14;
        String all = tr("cuemymusic_downloads.panel.show_all");
        int aw = font.width(all);
        int room = (showAll == null ? c.right() : c.right() - aw - 12) - c.left();
        big(g, font, clip(font, title, (int) (room / 1.5f)), c.left(), y, WHITE);
        if (showAll != null) {
            boolean hover = c.mouseX() >= c.right() - aw - 2 && c.mouseX() < c.right() + 2 && c.mouseY() >= y && c.mouseY() < y + h;
            g.text(font, all, c.right() - aw, y + 3, hover ? WHITE : DIM, false);
            c.click(c.right() - aw - 2, y - 2, c.right() + 2, y + h, showAll);
        }
        c.space(h + 8);
    }

    /** Cards across the page, as many as fit, in up to {@code rows} rows; all of them for 0. */
    private void cards(PanelCanvas c, List<Browse.Link> links, int rows) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int gap = 8, width = c.right() - c.left();
        int cols = Math.max(2, (width + gap) / (96 + gap));
        int cardW = (width - gap * (cols - 1)) / cols, art = cardW - 12, cardH = 6 + art + 8 + 10 + 10 + 6;
        int shown = rows == 0 ? links.size() : Math.min(links.size(), rows * cols);
        for (int i = 0; i < shown; i++) {
            Browse.Link l = links.get(i);
            int col = i % cols, x = c.left() + col * (cardW + gap), y = c.y();
            boolean hover = c.mouseX() >= x && c.mouseX() < x + cardW && c.mouseY() >= y && c.mouseY() < y + cardH;
            int bg = hover ? CARD_HOVER : PAGE;
            if (hover) g.fill(x, y, x + cardW, y + cardH, bg);
            cover(g, l.art(), x + 6, y + 6, art);
            boolean artist = l.kind() == Browse.Kind.ARTIST;
            if (artist) round(g, x + 6, y + 6, art, row -> bg);
            g.text(font, clip(font, l.name(), cardW - 12), x + 6, y + 6 + art + 8, WHITE, false);
            String under = artist ? tr("cuemymusic_downloads.panel.artist") : l.subtitle();
            g.text(font, clip(font, under, cardW - 12), x + 6, y + 6 + art + 18, DIM, false);
            c.click(x, y, x + cardW, y + cardH, () -> go(l));
            if (col == cols - 1 || i == shown - 1) c.space(cardH + gap);
        }
    }

    /** On All: one row of a kind of result, under its name, with Show all for that kind's chip. */
    private void placesRow(PanelCanvas c, Tab kind, List<Browse.Link> links) {
        if (links.isEmpty()) return;
        c.space(6);
        sectionHeading(c, tr(kind.key), () -> tab = kind);
        cards(c, links, 1);
    }

    /** A chip's playlists, albums or artists, as cards. */
    private void drawPlaces(PanelCanvas c, Tab kind) {
        Search.Places p = Search.places();
        List<Browse.Link> links = p == null ? List.of() : switch (kind) {
            case PLAYLISTS -> p.playlists();
            case ALBUMS -> p.albums();
            default -> p.artists();
        };
        if (links.isEmpty()) {
            if (p != null && p.running()) c.progress(-1, tr("cuemymusic_downloads.panel.searching"));
            else c.text(Component.translatable("cuemymusic_downloads.panel.no_results"), DIM);
            return;
        }
        cards(c, links, 0);
    }

    /**
     * An artist's page, as Spotify's: a header with their round picture and name over a fade,
     * the big green button (Download all) and Pick all, Popular songs numbered with their
     * plays, then Discography with its chips, then the rest of the page's rows.
     */
    private void drawArtistPage(PanelCanvas c, Browse.Link link, Browse.Page page) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        Set<String> have = have();
        int top = c.y(), headerH = 112, pic = 88, x0 = c.left() - 4, x1 = c.right() + 4;
        int fadeTop = 0xFF3A3A3A;
        g.fillGradient(x0, top, x1, top + headerH, fadeTop, PAGE);
        int px = c.left() + 6, py = top + (headerH - pic) / 2;
        cover(g, page.art(), px, py, pic);
        round(g, px, py, pic, row -> blend(fadeTop, PAGE, (row - top) / (double) headerH));
        int tx = px + pic + 16, tw = c.right() - tx;
        float scale = font.width(page.title()) * 3 <= tw ? 3 : 2;
        int nameY = py + pic / 2 - (int) (9 * scale) + 2;
        g.text(font, tr("cuemymusic_downloads.panel.artist"), tx, nameY - 12, WHITE, false);
        g.pose().pushMatrix();
        g.pose().translate(tx, nameY);
        g.pose().scale(scale, scale);
        g.text(font, clip(font, page.title(), (int) (tw / scale)), 0, 0, WHITE, false);
        g.pose().popMatrix();
        g.text(font, clip(font, page.subtitle(), tw), tx, nameY + (int) (9 * scale) + 6, DIM, false);
        c.space(headerH + 10);

        // The big green button downloads everything of theirs.
        List<Search.Result> songs = page.songs();
        int y = c.y(), d = 28;
        String url = "https://music.youtube.com/channel/" + link.id();
        Downloader.Job job = Downloader.job(url);
        boolean going = job != null && job.active();
        boolean hover = c.mouseX() >= c.left() && c.mouseX() < c.left() + d && c.mouseY() >= y && c.mouseY() < y + d;
        circle(g, c.left(), y, d, hover ? 0xFF3BE477 : GREEN);
        arrow(g, c.left() + d / 2, y + d / 2, BLACK);
        c.click(c.left(), y, c.left() + d, y + d, going ? () -> DownloadsList.open = true
                : () -> report(Downloader.add(url, page.title(), page.title(), page.art())));
        String label = going ? jobLine(job) : tr("cuemymusic_downloads.panel.download_all");
        g.text(font, label, c.left() + d + 12, y + (d - 8) / 2, going ? WHITE : DIM, false);
        c.space(d + 16);

        if (!songs.isEmpty()) {
            sectionHeading(c, tr("cuemymusic_downloads.panel.popular"), null);
            int shown = popularOpen ? songs.size() : Math.min(5, songs.size());
            popularRows(c, songs.subList(0, shown), have);
            c.space(4);
            if (songs.size() > 5) {
                String more = tr(popularOpen ? "cuemymusic_downloads.panel.see_less" : "cuemymusic_downloads.panel.see_more");
                int mw = font.width(more), my = c.y();
                boolean mHover = c.mouseX() >= c.left() && c.mouseX() < c.left() + mw + 4 && c.mouseY() >= my - 2 && c.mouseY() < my + 10;
                g.text(font, more, c.left() + 2, my, mHover ? WHITE : DIM, false);
                c.click(c.left(), my - 2, c.left() + mw + 4, my + 10, () -> popularOpen = !popularOpen);
                c.space(14);
            }
            if (page.allSongs() != null) {
                Browse.Link allSongs = new Browse.Link(Browse.Kind.PLAYLIST, page.allSongs().id(), page.allSongs().params(),
                        tr("cuemymusic_downloads.panel.all_songs_of", page.title()), "", page.art());
                String every = tr("cuemymusic_downloads.panel.all_songs_of", page.title()) + " ›";
                int ew = font.width(every), ey = c.y();
                boolean eHover = c.mouseX() >= c.left() && c.mouseX() < c.left() + ew + 4 && c.mouseY() >= ey - 2 && c.mouseY() < ey + 10;
                g.text(font, every, c.left() + 2, ey, eHover ? WHITE : DIM, false);
                c.click(c.left(), ey - 2, c.left() + ew + 4, ey + 10, () -> go(allSongs));
                c.space(14);
            }
            c.space(10);
        }

        // Discography: their albums and singles, with chips between them, as Spotify's.
        Browse.Section albums = null, singles = null;
        List<Browse.Section> rest = new ArrayList<>();
        for (Browse.Section s : page.sections()) {
            String t = s.title().toLowerCase(Locale.ROOT);
            if (albums == null && t.startsWith("album")) albums = s;
            else if (singles == null && t.startsWith("single")) singles = s;
            else rest.add(s);
        }
        if (albums != null || singles != null) {
            List<String> labels = new ArrayList<>();
            List<Browse.Section> picks = new ArrayList<>();
            List<Browse.Link> popular = new ArrayList<>();
            if (albums != null) popular.addAll(albums.items());
            if (singles != null) popular.addAll(singles.items());
            labels.add(tr("cuemymusic_downloads.panel.popular_releases"));
            picks.add(new Browse.Section("", popular, albums != null ? albums.more() : singles.more()));
            if (albums != null) {
                labels.add(tr("cuemymusic_downloads.panel.tab.albums"));
                picks.add(albums);
            }
            if (singles != null) {
                labels.add(tr("cuemymusic_downloads.panel.singles"));
                picks.add(singles);
            }
            int at = Math.min(discography, picks.size() - 1);
            Browse.Section shown = picks.get(at);
            Browse.Link more = shown.more() == null ? null : new Browse.Link(Browse.Kind.PLAYLIST, shown.more().id(), shown.more().params(),
                    labels.get(at) + " · " + page.title(), "", "");
            sectionHeading(c, tr("cuemymusic_downloads.panel.discography"), more == null ? null : () -> go(more));
            chips(c, labels, at, i -> discography = i);
            cards(c, shown.items(), 1);
            c.space(8);
        }
        for (Browse.Section s : rest) {
            if (s.title().isEmpty() || s.items().isEmpty()) continue;
            Browse.Link more = s.more() == null ? null : new Browse.Link(Browse.Kind.PLAYLIST, s.more().id(), s.more().params(),
                    s.title() + " · " + page.title(), "", "");
            sectionHeading(c, s.title(), more == null ? null : () -> go(more));
            cards(c, s.items(), 1);
            c.space(8);
        }
    }

    /** Spotify's Popular rows: number, cover, title and artists, plays, then pick, length and download. */
    private void popularRows(PanelCanvas c, List<Search.Result> songs, Set<String> have) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int bh = c.buttonHeight(), rowH = 32, size = 24, numW = font.width("10") + 12;
        int iconX = c.right() - 16, timeRight = iconX - 10, pickX = timeRight - font.width("00:00") - 10;
        boolean plays = c.right() - c.left() > 300;
        int playsRight = pickX - 16;
        for (int i = 0; i < songs.size(); i++) {
            Search.Result r = songs.get(i);
            int y = c.y();
            boolean hover = c.mouseX() >= c.left() - 4 && c.mouseX() < c.right() + 4 && c.mouseY() >= y && c.mouseY() < y + rowH;
            boolean downloaded = have.contains(r.sourceId());
            if (hover) g.fill(c.left() - 4, y, c.right() + 4, y + rowH, 0xFF2A2A2A);
            String n = String.valueOf(i + 1);
            g.text(font, n, c.left() + (numW - font.width(n)) / 2, y + (rowH - 8) / 2, DIM, false);
            cover(g, r.art(), c.left() + numW, y + 4, size);
            int textX = c.left() + numW + size + 10;
            String count = r.plays().replaceAll("(?i)\\s*plays?$", "");
            int textW = (plays ? playsRight - font.width(count) - 12 : pickX - 10) - textX;
            g.text(font, clip(font, r.title(), textW), textX, y + 6, downloaded ? GREEN : WHITE, false);
            g.text(font, clip(font, r.artist(), textW), textX, y + 18, DIM, false);
            if (plays && !count.isBlank()) g.text(font, count, playsRight - font.width(count), y + (rowH - 8) / 2, DIM, false);
            if (!Double.isNaN(r.seconds())) {
                String t = time(r.seconds());
                g.text(font, t, timeRight - font.width(t), y + (rowH - 8) / 2, DIM, false);
            }
            // The row opens the song's page; its buttons, drawn after, take their own clicks.
            c.click(c.left() - 4, y, c.right() + 4, y + rowH, () -> go(r));
            songIcon(c, r, have, iconX, y + (rowH - 16) / 2, hover);
            c.space(rowH);
        }
    }

    /** A down arrow centred on {@code (cx, cy)}, for the big download button. */
    private static void arrow(GuiGraphicsExtractor g, int cx, int cy, int color) {
        g.fill(cx - 1, cy - 6, cx + 1, cy + 1, color);
        for (int i = 0; i < 4; i++) g.fill(cx - 4 + i, cy - 2 + i, cx + 4 - i, cy - 1 + i, color);
        g.fill(cx - 5, cy + 4, cx + 5, cy + 6, color);
    }

    /** {@code a} to {@code b} by {@code t}, per channel. */
    private static int blend(int a, int b, double t) {
        t = Math.clamp(t, 0, 1);
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int ca = a >> shift & 0xFF, cb = b >> shift & 0xFF;
            out |= (int) Math.round(ca + (cb - ca) * t) << shift;
        }
        return out;
    }

    /** An album, single, playlist or artist to open: its cover, name, the line under it, and Open. */
    private void linkRow(PanelCanvas c, Browse.Link l) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int y = c.y(), rowH = 30, bh = c.buttonHeight();
        boolean hover = c.mouseX() >= c.left() - 4 && c.mouseX() < c.right() + 4 && c.mouseY() >= y && c.mouseY() < y + rowH;
        if (hover) g.fill(c.left() - 4, y, c.right() + 4, y + rowH, 0xFF2A2A2A);
        cover(g, l.art(), c.left(), y + 3, 24);
        String open = tr("cuemymusic_downloads.panel.open");
        int ow = c.buttonWidth(open), textW = c.right() - ow - 10 - (c.left() + 32);
        g.text(font, clip(font, l.name(), textW), c.left() + 32, y + 5, WHITE, false);
        g.text(font, clip(font, l.subtitle(), textW), c.left() + 32, y + 17, DIM, false);
        c.space((rowH - bh) / 2);
        c.button(c.right() - ow, open, ButtonStyle.SECONDARY, true, () -> go(l));
        c.space(y + rowH - c.y());
    }

    /** Song rows: cover, title, artist, album and length, then the download button. A row opens the song's page. */
    private void songRows(PanelCanvas c, List<Search.Result> songs, Set<String> have) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        boolean albums = c.right() - c.left() > 420;
        int rowH = 30, size = 24;
        int iconX = c.right() - 16, timeX = iconX - 10, albumX = c.left() + (c.right() - c.left()) * 50 / 100;
        for (Search.Result r : songs) {
            int y = c.y();
            boolean hover = c.mouseX() >= c.left() - 4 && c.mouseX() < c.right() + 4 && c.mouseY() >= y && c.mouseY() < y + rowH;
            if (hover) g.fill(c.left() - 4, y, c.right() + 4, y + rowH, 0xFF2A2A2A);
            cover(g, r.art(), c.left(), y + 3, size);
            int textX = c.left() + size + 8, textW = (albums ? albumX - 10 : timeX - font.width("00:00") - 10) - textX;
            boolean downloaded = have.contains(r.sourceId());
            g.text(font, clip(font, r.title(), textW), textX, y + 5, downloaded ? GREEN : WHITE, false);
            g.text(font, clip(font, r.artist(), textW), textX, y + 17, DIM, false);
            if (albums) g.text(font, clip(font, r.album(), timeX - font.width("00:00") - 10 - albumX), albumX, y + 11, DIM, false);
            if (!Double.isNaN(r.seconds())) {
                String t = time(r.seconds());
                g.text(font, t, timeX - font.width(t), y + 11, DIM, false);
            }
            c.click(c.left() - 4, y, c.right() + 4, y + rowH, () -> go(r));
            songIcon(c, r, have, iconX, y + (rowH - 16) / 2, hover);
            c.space(rowH);
        }
    }

    static Set<String> have() {
        Set<String> have = new HashSet<>();
        for (DownloadPack.Song s : DownloadPack.songs()) have.add(s.sourceId());
        return have;
    }

    private static void report(Component error) {
        if (error != null) Downloader.report(error, true);
    }

    private static void big(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(1.5f, 1.5f);
        g.text(font, s, 0, 0, color, false);
        g.pose().popMatrix();
    }

    /** The results in the chosen order. */
    private List<Search.Result> sorted(List<Search.Result> results) {
        List<Search.Result> out = new ArrayList<>(results);
        switch (sort) {
            case PLAYS -> out.sort(Comparator.comparingDouble((Search.Result r) -> plays(r.plays())).reversed());
            case SHORTEST -> out.sort(Comparator.comparingDouble(
                    r -> Double.isNaN(r.seconds()) ? Double.MAX_VALUE : r.seconds()));
            case TITLE -> out.sort(Comparator.comparing((Search.Result r) -> r.title().toLowerCase(Locale.ROOT)));
            case RELEVANCE -> {
            }
        }
        return out;
    }

    /** "287M plays" as 287,000,000, or -1 when YouTube Music didn't say. */
    private static double plays(String text) {
        Matcher m = PLAYS.matcher(text.toLowerCase(Locale.ROOT));
        if (!m.find()) return -1;
        double n;
        try {
            n = Double.parseDouble(m.group(1).replace(",", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
        String unit = m.group(2);
        if (unit == null) return n;
        return switch (unit) {
            case "k" -> n * 1_000;
            case "m" -> n * 1_000_000;
            case "b" -> n * 1_000_000_000;
            default -> n;
        };
    }

    /** "Song · Kesha · Cannibal · 287M plays", leaving out what isn't known. */
    private static String line(Search.Result r) {
        StringBuilder b = new StringBuilder(tr("cuemymusic_downloads.panel.song"));
        for (String part : new String[] {r.artist(), r.album(), Double.isNaN(r.seconds()) ? "" : time(r.seconds()), r.plays()}) {
            if (!part.isBlank()) b.append(" · ").append(part);
        }
        return b.toString();
    }

    /** The big Download on a song's page, ending at {@code right}: what it does says where the song is. */
    private static void downloadButton(PanelCanvas c, Search.Result r, Set<String> have, int right, boolean big) {
        Downloader.State s = state(r, have);
        int w = buttonWidth(c, r, have, big);
        c.button(right - w, downloadLabel(r, have, big), s == null ? ButtonStyle.PRIMARY : ButtonStyle.SECONDARY, true, click(r, s));
    }

    /** The big Download button at {@code x} on the current line. */
    private static int downloadButtonAt(PanelCanvas c, Search.Result r, Set<String> have, int x) {
        int w = buttonWidth(c, r, have, true);
        downloadButton(c, r, have, x + w, true);
        return w;
    }

    /** Download; Play once it's yours; its progress while it downloads. */
    private static String downloadLabel(Search.Result r, Set<String> have, boolean big) {
        Downloader.State s = state(r, have);
        if (s == null) return "↓ " + tr("cuemymusic_downloads.panel.download");
        return switch (s) {
            case DONE -> "▶ " + tr("cuemymusic_downloads.panel.play");
            case RUNNING -> percent(fraction(r));
            case QUEUED -> tr("cuemymusic_downloads.list.waiting");
            case FAILED -> tr("cuemymusic_downloads.list.try_again");
            default -> tr("cuemymusic_downloads.panel.check");
        };
    }

    /** Where a song's download is: DONE once it's yours, its download's state while there's one, else null. */
    private static Downloader.State state(Search.Result r, Set<String> have) {
        if (have.contains(r.sourceId())) return Downloader.State.DONE;
        Downloader.Item i = Downloader.item(r.sourceId());
        return i == null ? null : i.state;
    }

    private static double fraction(Search.Result r) {
        Downloader.Item i = Downloader.item(r.sourceId());
        return i == null ? 0 : i.progress;
    }

    /** "42%" for how far a download is, its conversion counted in. */
    private static String percent(double fraction) {
        return Math.round(Math.min(1, fraction) * 100) + "%";
    }

    /** What clicking a song's download does: downloads it, plays it once it's yours, tries again, or opens the list. */
    private static Runnable click(Search.Result r, Downloader.State s) {
        if (s == null) return () -> download(r);
        return switch (s) {
            case DONE -> () -> play(soundOf(r.sourceId()));
            case FAILED -> () -> {
                Downloader.Item i = Downloader.item(r.sourceId());
                if (i != null) i.retry();
            };
            default -> () -> DownloadsList.open = true;
        };
    }

    /** Downloads one song, after whatever's going. */
    private static void download(Search.Result r) {
        report(Downloader.addSongs("song:" + r.id(), List.of(r), r.title(), Downloader.Kind.SONG, r.artist(), r.art()));
    }

    /** The one download button for a song. */
    private static void songIcon(PanelCanvas c, Search.Result r, Set<String> have, int x, int y, boolean rowHover) {
        Downloader.State s = state(r, have);
        DownloadsList.icon(c, x, y, s, fraction(r), rowHover, click(r, s));
    }

    /** The one download button for a song, album, playlist or artist. */
    private void icon(PanelCanvas c, Object item, Set<String> have, int x, int y, boolean rowHover) {
        if (item instanceof Search.Result r) songIcon(c, r, have, x, y, rowHover);
        else linkIcon(c, (Browse.Link) item, have, x, y, rowHover);
    }

    /** The download button for an album, playlist or artist: all its songs, a ring as they come, green once they're all yours. */
    private void linkIcon(PanelCanvas c, Browse.Link l, Set<String> have, int x, int y, boolean rowHover) {
        int[] owned = owned(l, have);
        Downloader.Job j = Downloader.job(jobKey(l));
        Downloader.State s = null;
        if (j != null && j.active()) s = j.state() == Downloader.State.DONE ? Downloader.State.RUNNING : j.state();
        else if (owned != null && owned[0] >= owned[1]) s = Downloader.State.DONE;
        Runnable click = s == null ? () -> download(l) : s == Downloader.State.DONE ? () -> go(l) : () -> DownloadsList.open = true;
        DownloadsList.icon(c, x, y, s, j == null ? 0 : j.fraction(), rowHover, click);
    }

    /** The link an album, playlist or artist downloads from: a playlist's or an artist's; null for an album, whose songs are listed. */
    private static String linkUrl(Browse.Link l) {
        if (l.kind() == Browse.Kind.ARTIST) return "https://music.youtube.com/channel/" + l.id();
        return playlistUrl(l);
    }

    /** What a page's download is known by: its link, or the page itself. */
    private static String jobKey(Browse.Link l) {
        String url = linkUrl(l);
        return url != null ? url : "page:" + l.key();
    }

    /** Downloads an album's, playlist's or artist's songs, after whatever's going. */
    private void download(Browse.Link l) {
        String url = linkUrl(l);
        if (url != null) {
            report(Downloader.add(url, l.name(), l.kind() == Browse.Kind.ARTIST ? l.name() : byline(l), l.art()));
            return;
        }
        Browse.Page seen = Browse.peek(l);
        if (seen != null) {
            addPage(l, seen);
            return;
        }
        Thread t = new Thread(() -> {
            try {
                Browse.Page page = Browse.load(l);
                net.minecraft.client.Minecraft.getInstance().execute(() -> addPage(l, page));
            } catch (Exception e) {
                Downloader.report(Component.translatable("cuemymusic_downloads.panel.open_failed", l.name(), String.valueOf(e.getMessage())), true);
            }
        }, "Cue My Music album");
        t.setDaemon(true);
        t.start();
    }

    private static void addPage(Browse.Link l, Browse.Page p) {
        report(Downloader.addSongs(jobKey(l), p.songs(), p.title(),
                l.kind() == Browse.Kind.PLAYLIST ? Downloader.Kind.PLAYLIST : Downloader.Kind.ALBUM, byline(l), p.art()));
    }

    /** How many of a page's songs are yours, and how many it has, once its page has been seen; null before, and for artists. */
    private static int[] owned(Browse.Link l, Set<String> have) {
        if (l.kind() == Browse.Kind.ARTIST) return null;
        Browse.Page p = Browse.peek(l);
        return p == null || p.songs().isEmpty() ? null : owned(p, have);
    }

    private static int[] owned(Browse.Page p, Set<String> have) {
        Set<String> keys = keys();
        int n = 0;
        for (Search.Result r : p.songs()) {
            if (have.contains(r.sourceId()) || keys.contains(Matching.songKey(r.title(), r.artist()))) n++;
        }
        return new int[] {n, p.songs().size()};
    }

    private static Set<String> keys;
    private static long keysAt;

    /** {@link Matching#songKey} of every download, worked out once a second at most. */
    private static Set<String> keys() {
        long now = System.currentTimeMillis();
        if (keys == null || now - keysAt > 1000) {
            Set<String> out = new HashSet<>();
            for (DownloadPack.Song s : DownloadPack.songs()) out.add(Matching.songKey(s.title(), s.artist()));
            keys = out;
            keysAt = now;
        }
        return keys;
    }

    /** One button for a page's songs: Download (the rest of them, if some are yours), its progress, or that all are yours. */
    private void pageButton(PanelCanvas c, Browse.Link link, Browse.Page page, Set<String> have, int x) {
        int[] owned = owned(page, have);
        Downloader.Job j = Downloader.job(jobKey(link));
        if (j != null && j.active()) {
            c.button(x, jobLine(j), ButtonStyle.SECONDARY, true, () -> DownloadsList.open = true);
        } else if (owned[0] >= owned[1]) {
            c.button(x, "✔ " + tr("cuemymusic_downloads.panel.all_yours", owned[1]), ButtonStyle.SECONDARY, false, () -> {
            });
        } else {
            String label = "↓ " + (owned[0] > 0 ? tr("cuemymusic_downloads.panel.download_rest", owned[1] - owned[0])
                    : tr("cuemymusic_downloads.panel.download"));
            int w = c.button(x, label, ButtonStyle.PRIMARY, true, () -> {
                String url = playlistUrl(link);
                if (url != null) report(Downloader.add(url, page.title(), byline(link), page.art()));
                else addPage(link, page);
            });
            if (owned[0] > 0) {
                c.graphics().text(c.font(), tr("cuemymusic_downloads.panel.some_yours", owned[0], owned[1]), x + w + 10,
                        c.y() + (c.buttonHeight() - 8) / 2, DIM, false);
            }
        }
    }

    /** "Album · 3 of 12", or what it's waiting on, for a download under way. */
    private static String jobLine(Downloader.Job j) {
        long asking = j.count(Downloader.State.CHECK) + j.count(Downloader.State.SAME);
        if (asking > 0) return tr("cuemymusic_downloads.list.n_to_check", asking);
        if (!j.resolved && j.items.isEmpty()) return j.note.isEmpty() ? tr("cuemymusic_downloads.list.getting_ready") : j.note;
        long total = j.items.size() - j.count(Downloader.State.CANCELLED);
        return DownloadsList.kind(j) + " · " + tr("cuemymusic_downloads.list.of", j.count(Downloader.State.DONE), total);
    }

    /** The sound of the download with this pack id, or null. */
    private static String soundOf(String sourceId) {
        for (DownloadPack.Song s : DownloadPack.songs()) if (s.sourceId().equals(sourceId)) return s.sound();
        return null;
    }

    /** Plays a downloaded song. Downloads play in Add-ons, so the player switches to it first if it's not there. */
    static void play(String sound) {
        if (sound == null) return;
        List<Track> songs = MusicLibrary.byPack(DownloadPack.ID);
        int at = -1;
        for (int i = 0; i < songs.size(); i++) if (songs.get(i).location().toString().equals(sound)) at = i;
        if (at < 0) return;
        if (!"addons".equals(mix.cuemymusic.Modes.current())) mix.cuemymusic.Modes.set("addons");
        mix.cuemymusic.CuePlayer.INSTANCE.play("pack:" + DownloadPack.ID, songs, at);
    }

    /** A row's button keeps one width whatever it says, so it doesn't jump as the progress counts up. */
    private static int buttonWidth(PanelCanvas c, Search.Result r, Set<String> have, boolean big) {
        return big ? c.buttonWidth(downloadLabel(r, have, true)) : c.buttonWidth("100%");
    }

    private static void cover(GuiGraphicsExtractor g, Search.Result r, int x, int y, int size) {
        cover(g, r.art(), x, y, size);
    }

    /** A cover, or a dark square with a note while it loads (or when there's none). */
    private static void cover(GuiGraphicsExtractor g, String art, int x, int y, int size) {
        Covers.Cover cover = art == null || art.isEmpty() ? null : Covers.get(art);
        if (cover == null) {
            g.fill(x, y, x + size, y + size, 0xFF2E2E2E);
            int n = Math.max(3, size / 6), nx = x + size / 2 - n / 2, ny = y + size / 2 - n;
            g.fill(nx + n - 1, ny - n, nx + n, ny + n, 0xFF6A6A6A);
            g.fill(nx, ny + n - 1, nx + n, ny + n + 1, 0xFF6A6A6A);
            return;
        }
        g.blit(RenderPipelines.GUI_TEXTURED, cover.id(), x, y, 0, 0, size, size, cover.size(), cover.size(), cover.size(), cover.size());
    }

    private static String clip(Font font, String s, int width) {
        if (font.width(s) <= width) return s;
        String dots = "...";
        return font.plainSubstrByWidth(s, Math.max(0, width - font.width(dots))) + dots;
    }

    private static String time(double seconds) {
        int s = (int) Math.round(seconds);
        return s / 60 + ":" + String.format("%02d", s % 60);
    }

    /** Shortens a search to fit a button without spilling past the page. */
    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1).stripTrailing() + "…";
    }

    /** Removes the songs' files, then reloads the pack once. */
    private static void delete(List<Track> tracks) {
        Set<String> sounds = new HashSet<>();
        for (Track t : tracks) sounds.add(t.location().toString());
        int removed = 0;
        String last = null;
        List<Track> gone = new ArrayList<>();
        for (DownloadPack.Song s : DownloadPack.songs()) {
            if (!sounds.contains(s.sound())) continue;
            try {
                DownloadPack.remove(s);
                removed++;
                last = s.title();
                for (Track t : tracks) if (t.location().toString().equals(s.sound())) gone.add(t);
            } catch (Exception e) {
                DownloadsClient.LOG.warn("Couldn't remove {}", s.file(), e);
                Downloader.report(Component.translatable("cuemymusic_downloads.failed", String.valueOf(e.getMessage())), true);
                if (removed > 0) {
                    mix.cuemymusic.CuePlayer.INSTANCE.removed(gone);
                    DownloadPack.apply();
                }
                return;
            }
        }
        if (removed == 0) return;
        // The reload plays the song on through, so the player lets go of it first.
        mix.cuemymusic.CuePlayer.INSTANCE.removed(gone);
        Downloader.report(removed == 1 ? Component.translatable("cuemymusic_downloads.removed", last)
                : Component.translatable("cuemymusic_downloads.removed_many", removed), false);
        DownloadPack.apply();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }
}
