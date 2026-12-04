package mix.cuemymusic.downloads;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import mix.cuemymusic.api.PanelCanvas;
import mix.cuemymusic.downloads.Downloader.Item;
import mix.cuemymusic.downloads.Downloader.Job;
import mix.cuemymusic.downloads.Downloader.State;

/**
 * The one place downloads show: a button with what's going on ("2 downloading", "1 to check"), and
 * under it the list of every download, each with its progress and what can be done with it: cancel
 * a song or all of it, try again, and answer a match to check or a song you have from elsewhere.
 * Also the one download button every result ends in.
 */
final class DownloadsList {
    private static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000, DIM = 0xFFB3B3B3, FAINT = 0xFF6A6A6A;
    private static final int GREEN = 0xFF1ED760, GREEN_HOVER = 0xFF3BE477, RED = 0xFFFF6B6B, GOLD = 0xFFFFC94A;
    private static final int TRACK_BG = 0xFF4D4D4D, MENU_BG = 0xFF282828, HOVER = 0xFF2A2A2A;
    private static final int ROW = 28, ASKING = 44, CANDIDATE = 22;

    /** Whether the list is open. */
    static boolean open;
    /** How far the list is scrolled down. */
    private static double scroll;
    /** Where the button was drawn this frame, for the list to hang under. */
    private static int buttonX1, buttonY1;

    private DownloadsList() {
    }

    // ------------------------------------------------------------------ the button

    /**
     * The button at the top right, from {@code y}: an arrow with a ring while anything downloads, and
     * what most needs the player, in words. Nothing at all before the first download.
     */
    static void button(PanelCanvas c, int y) {
        List<Job> jobs = Downloader.jobs();
        if (jobs.isEmpty()) {
            open = false;
            return;
        }
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        long active = jobs.stream().filter(Job::active).count();
        long asking = jobs.stream().mapToLong(j -> j.count(State.CHECK) + j.count(State.SAME)).sum();
        long failed = jobs.stream().mapToLong(j -> j.count(State.FAILED) + (j.reason != null ? 1 : 0)).sum();
        String label = asking > 0 ? tr("cuemymusic_downloads.list.to_check", asking)
                : active > 0 ? tr("cuemymusic_downloads.list.downloading", active)
                : failed > 0 ? tr("cuemymusic_downloads.list.failed", failed) : tr("cuemymusic_downloads.list.title");
        int d = 14, w = d + font.width(label) + 14, h = 20;
        int x1 = c.right(), x0 = x1 - w;
        boolean hover = in(c, x0, y, x1, y + h) || open;
        pill(g, x0, y, x1, y + h, hover ? 0xFF3E3E3E : 0xE0000000);
        int cx = x0 + 4;
        double fraction = jobs.stream().filter(Job::active).mapToDouble(Job::fraction).average().orElse(0);
        if (active > 0) ring(g, cx, y + 3, d, fraction, GREEN, TRACK_BG);
        arrow(g, cx + d / 2, y + 3 + d / 2, WHITE);
        g.text(font, label, cx + d + 6, y + 6, asking > 0 ? GOLD : active == 0 && failed > 0 ? RED : WHITE, false);
        c.click(x0, y, x1, y + h, () -> {
            open = !open;
            if (!open) return;
            // Opened to answer something: the downloads asking are open, their songs to check on top.
            scroll = 0;
            for (Job j : Downloader.jobs()) if (j.count(State.CHECK) + j.count(State.SAME) > 0) j.open = true;
        });
        buttonX1 = x1;
        buttonY1 = y + h;
    }

    // ------------------------------------------------------------------ the list

    /** The list under the button, on top of the page, while it's open. Draw it last. */
    static void popup(PanelCanvas c) {
        if (!open) return;
        List<Job> jobs = Downloader.jobs();
        if (jobs.isEmpty()) {
            open = false;
            return;
        }
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        g.nextStratum();
        int w = Math.min(260, c.right() - c.left() + 20), x1 = buttonX1, x0 = x1 - w, y0 = buttonY1 + 4;
        List<Object> rows = new ArrayList<>();
        for (Job j : jobs.reversed()) {
            rows.add(j);
            if (!j.open || j.single()) continue;
            // What needs the player first, then what's going on, then what's done.
            j.items.stream().sorted(java.util.Comparator.comparingInt(DownloadsList::rank)).forEach(rows::add);
        }
        int full = 26 + 6;
        for (Object r : rows) full += height(r);
        int bottom = Math.max(y0 + 60, c.bottom() - 6);
        int h = Math.min(full, bottom - y0), max = full - h;
        scroll = Math.clamp(scroll, 0, max);
        g.fill(x0 + 2, y0 + 3, x1 + 2, y0 + h + 3, 0x66000000);
        g.fill(x0 - 1, y0 - 1, x1 + 1, y0 + h + 1, 0xFF3A3A3A);
        g.fill(x0, y0, x1, y0 + h, MENU_BG);
        // Clicks in the list stay in it; its rows' own clicks go on top.
        c.click(x0, y0, x1, y0 + h, () -> {
        });
        c.scroll(x0, y0, x1, y0 + h, v -> scroll = Math.clamp(scroll - v * 24, 0, max));
        g.enableScissor(x0, y0 + 24, x1, y0 + h);
        int y = y0 + 26 - (int) scroll;
        for (Object r : rows) {
            int rh = height(r);
            if (y > y0 + h) break;
            if (y + rh > y0 + 24) {
                if (r instanceof Job j) jobRow(c, j, x0, y, x1, rh);
                else itemRow(c, (Item) r, x0, y, x1, rh, true);
            }
            y += rh;
        }
        g.disableScissor();
        if (max > 0) {
            int barH = h - 26, thumbH = Math.max(12, barH * barH / (barH + max));
            int thumbY = y0 + 25 + (int) Math.round((barH - thumbH) * scroll / max);
            g.fill(x1 - 4, thumbY, x1 - 2, thumbY + thumbH, 0xFF8A8A8A);
        }
        // The heading last, over any row scrolled up under it, so its clicks are its own.
        g.fill(x0, y0, x1, y0 + 24, MENU_BG);
        c.click(x0, y0, x1, y0 + 24, () -> {
        });
        g.text(font, tr("cuemymusic_downloads.list.title"), x0 + 10, y0 + 9, WHITE, false);
        boolean any = jobs.stream().anyMatch(Job::active);
        String action = any ? tr("cuemymusic_downloads.list.cancel_all") : tr("cuemymusic_downloads.list.clear");
        int ax = x1 - 10 - font.width(action);
        g.text(font, action, ax, y0 + 9, in(c, ax - 2, y0 + 4, x1 - 6, y0 + 20) ? WHITE : DIM, false);
        c.click(ax - 2, y0 + 4, x1 - 6, y0 + 20, any ? Downloader::cancelAll : () -> {
            Downloader.clearFinished();
            open = false;
        });
    }

    /** Where a song comes in an open download's list. */
    private static int rank(Item i) {
        return switch (i.state) {
            case CHECK, SAME -> 0;
            case FAILED -> 1;
            case RUNNING -> 2;
            case QUEUED -> 3;
            default -> 4;
        };
    }

    private static int height(Object row) {
        if (row instanceof Job j) {
            if (!j.single()) return ROW;
            row = j.items.getFirst();
        }
        Item i = (Item) row;
        if (i.state == State.CHECK && i.searching) return ASKING + 22 + Math.max(1, i.candidates.size()) * CANDIDATE + 4;
        return asking(i) ? ASKING : ROW;
    }

    private static boolean asking(Item i) {
        return i.state == State.CHECK || i.state == State.SAME;
    }

    /** A download: its cover, name, how far it's got, and open, cancel or try again. A single song is its song's row. */
    private static void jobRow(PanelCanvas c, Job j, int x0, int y, int x1, int h) {
        if (j.single()) {
            itemRow(c, j.items.getFirst(), x0, y, x1, h, false);
            return;
        }
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        State s = j.state();
        boolean hover = in(c, x0, y, x1, y + h);
        if (hover) g.fill(x0 + 4, y, x1 - 4, y + h, 0xFF333333);
        cover(g, j.art, x0 + 10, y + 4, 20);
        int tx = x0 + 38;
        List<String> actions = new ArrayList<>();
        if (!j.items.isEmpty()) actions.add(j.open ? "▴" : "▾");
        if (j.active() && s != State.CHECK && s != State.SAME) actions.add("×");
        if (j.reason != null) actions.add(tr("cuemymusic_downloads.list.try_again"));
        int right = x1 - 10 - actionsWidth(font, actions);
        g.text(font, clip(font, j.title, right - tx - 4), tx, y + 5, s == State.CANCELLED ? FAINT : WHITE, false);
        String kind = kind(j);
        long total = j.items.size() - j.count(State.CANCELLED), done = j.count(State.DONE), failed = j.count(State.FAILED);
        long asking = j.count(State.CHECK) + j.count(State.SAME);
        String line;
        int color = DIM;
        if (j.reason != null) {
            line = j.reason;
            color = RED;
        } else if (!j.resolved && j.items.isEmpty()) {
            line = j.note.isEmpty() ? tr("cuemymusic_downloads.list.getting_ready") : j.note;
        } else if (s == State.CANCELLED) {
            line = tr("cuemymusic_downloads.list.cancelled");
            color = FAINT;
        } else if (asking > 0) {
            line = tr("cuemymusic_downloads.list.n_to_check", asking);
            color = GOLD;
        } else if (j.active()) {
            line = kind + " · " + tr("cuemymusic_downloads.list.of", done, total) + (failed > 0 ? " · " + tr("cuemymusic_downloads.list.failed", failed) : "");
            if (j.state() == State.QUEUED) line = kind + " · " + tr("cuemymusic_downloads.list.waiting_songs", total);
        } else if (total == 0 && j.had > 0) {
            line = tr("cuemymusic_downloads.list.all_yours", j.had);
            color = GREEN;
        } else if (total == 0) {
            line = tr("cuemymusic_downloads.list.nothing_new");
        } else {
            line = kind + " · " + tr("cuemymusic_downloads.list.downloaded", j.fresh()) + (failed > 0 ? " · " + tr("cuemymusic_downloads.list.failed", failed) : "");
            color = failed > 0 ? RED : GREEN;
        }
        g.text(font, clip(font, line, right - tx - 4), tx, y + 16, color, false);
        if (j.active() && j.resolved && total > 0) bar(g, tx, y + h - 3, right, j.fraction());
        if (!j.items.isEmpty()) c.click(x0, y, x1, y + h, () -> j.open = !j.open);
        actions(c, actions, x1 - 10, y, h, a -> {
            if (a.equals("×")) j.cancel();
            else if (a.equals(tr("cuemymusic_downloads.list.try_again"))) j.retry();
            else j.open = !j.open;
        });
    }

    /** A song: its name, its state in words, and its actions, which take their own line when they're a question. */
    private static void itemRow(PanelCanvas c, Item i, int x0, int y, int x1, int h, boolean child) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        boolean hover = in(c, x0, y, x1, y + h);
        if (hover && !asking(i)) g.fill(x0 + 4, y, x1 - 4, y + h, 0xFF333333);
        int ax = x0 + (child ? 26 : 10), size = child ? 14 : 20;
        cover(g, i.art, ax, y + (asking(i) ? 4 : (ROW - size) / 2), size);
        int tx = ax + size + 8;
        List<String> actions = actions(i);
        int right = x1 - 10 - (asking(i) ? 0 : actionsWidth(font, actions));
        String title = child ? i.title : i.title + (i.artist.isEmpty() ? "" : " · " + i.artist);
        g.text(font, clip(font, title, right - tx - 4), tx, y + 5, i.state == State.CANCELLED ? FAINT : WHITE, false);
        String line;
        int color = DIM;
        switch (i.state) {
            case QUEUED -> line = tr("cuemymusic_downloads.list.waiting");
            case RUNNING -> line = !i.note.isEmpty() ? i.note : i.progress >= 0.9 ? tr("cuemymusic_downloads.list.converting")
                    : tr("cuemymusic_downloads.list.downloading_pct", Math.round(i.progress / 0.9 * 100));
            case CHECK -> {
                Search.Result m = i.match;
                line = m == null ? "" : tr("cuemymusic_downloads.list.is_it", m.title(), Double.isNaN(m.seconds()) ? "?" : time(m.seconds()));
                color = GOLD;
            }
            case SAME -> {
                DownloadPack.Song y2 = i.yours;
                String site = y2 == null ? "" : Matching.site(y2.sourceId());
                line = site.isEmpty() ? tr("cuemymusic_downloads.list.same") : tr("cuemymusic_downloads.list.same_from", site);
                color = GOLD;
            }
            case DONE -> {
                line = tr(i.had ? "cuemymusic_downloads.list.yours" : "cuemymusic_downloads.list.done");
                color = GREEN;
            }
            case FAILED -> {
                line = i.reason == null ? "" : i.reason;
                color = RED;
            }
            default -> {
                line = tr("cuemymusic_downloads.list.cancelled");
                color = FAINT;
            }
        }
        g.text(font, clip(font, line, (asking(i) ? x1 - 10 : right) - tx - 4), tx, y + 16, color, false);
        if (i.state == State.RUNNING) bar(g, tx, y + ROW - 3, right, i.progress);
        if (asking(i)) {
            int bx = tx;
            for (String a : actions) {
                int w = font.width(a) + 12;
                boolean primary = a.equals(actions.getFirst());
                boolean bh = in(c, bx, y + 27, bx + w, y + 39);
                if (primary) {
                    g.fill(bx, y + 27, bx + w, y + 39, bh ? GREEN_HOVER : GREEN);
                    g.text(font, a, bx + 6, y + 29, BLACK, false);
                } else {
                    g.fill(bx, y + 27, bx + w, y + 39, bh ? WHITE : 0xFF8A8A8A);
                    g.fill(bx + 1, y + 28, bx + w - 1, y + 38, bh ? HOVER : MENU_BG);
                    g.text(font, a, bx + 6, y + 29, WHITE, false);
                }
                String action = a;
                c.click(bx, y + 26, bx + w, y + 40, () -> act(i, action));
                bx += w + 6;
            }
            if (i.state == State.CHECK && i.searching) searchBox(c, i, tx, y + ASKING, x1 - 10);
            return;
        }
        // A song that's landed plays from here, in any mode.
        if (i.state == State.DONE && i.sound != null) c.click(x0, y, x1, y + h, () -> DownloadsPanel.play(i.sound));
        actions(c, actions, x1 - 10, y, ROW, a -> act(i, a));
    }

    private static List<String> actions(Item i) {
        return switch (i.state) {
            case QUEUED, RUNNING -> List.of("×");
            case FAILED -> List.of(tr("cuemymusic_downloads.list.try_again"));
            case CHECK -> List.of(tr("cuemymusic_downloads.list.keep"), tr("cuemymusic_downloads.list.skip"), tr("cuemymusic_downloads.list.search"));
            case SAME -> List.of(tr("cuemymusic_downloads.list.keep_yours"), tr("cuemymusic_downloads.list.replace"));
            default -> List.of();
        };
    }

    private static void act(Item i, String a) {
        if (a.equals("×")) i.cancel();
        else if (a.equals(tr("cuemymusic_downloads.list.try_again"))) i.retry();
        else if (a.equals(tr("cuemymusic_downloads.list.keep"))) i.keep();
        else if (a.equals(tr("cuemymusic_downloads.list.skip"))) i.skip();
        else if (a.equals(tr("cuemymusic_downloads.list.search"))) {
            if (i.searching) i.searching = false;
            else i.search(i.search.isBlank() ? i.artist + " " + i.title : i.search);
        } else if (a.equals(tr("cuemymusic_downloads.list.keep_yours"))) i.keepYours();
        else if (a.equals(tr("cuemymusic_downloads.list.replace"))) i.replace();
    }

    /**
     * The player's own search, under a match to check: their words, and what YouTube Music finds
     * for them, each a click from being the one that downloads.
     */
    private static void searchBox(PanelCanvas c, Item i, int x0, int y, int x1) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        String key = "downloads_match_" + System.identityHashCode(i);
        String typed = c.textField(key, Component.translatable("cuemymusic_downloads.list.search_hint"), x0, y, x1 - x0, q -> i.search(q.strip()));
        if (typed.isEmpty() && !i.search.isEmpty() && i.candidates.isEmpty() && !i.finding) c.setText(key, i.search);
        int ry = y + 22;
        if (i.finding) {
            g.text(font, tr("cuemymusic_downloads.panel.searching"), x0, ry + 6, DIM, false);
            return;
        }
        if (i.candidates.isEmpty()) {
            g.text(font, tr("cuemymusic_downloads.panel.no_results"), x0, ry + 6, DIM, false);
            return;
        }
        for (Search.Result r : i.candidates) {
            boolean hover = in(c, x0 - 2, ry, x1 + 2, ry + 20);
            if (hover) g.fill(x0 - 2, ry, x1 + 2, ry + 20, 0xFF333333);
            cover(g, r.art(), x0, ry + 2, 16);
            String use = tr("cuemymusic_downloads.list.use");
            int uw = font.width(use) + 12, ux = x1 - uw;
            g.text(font, clip(font, r.title(), ux - x0 - 26), x0 + 22, ry + 2, WHITE, false);
            String under = r.artist() + (Double.isNaN(r.seconds()) ? "" : " · " + time(r.seconds()));
            g.text(font, clip(font, under, ux - x0 - 26), x0 + 22, ry + 11, DIM, false);
            boolean uh = in(c, ux, ry + 4, x1, ry + 16);
            g.fill(ux, ry + 4, x1, ry + 16, uh ? GREEN_HOVER : GREEN);
            g.text(font, use, ux + 6, ry + 6, BLACK, false);
            c.click(ux, ry + 4, x1, ry + 16, () -> i.use(r));
            ry += CANDIDATE;
        }
    }

    /** Small actions along the right of a row, right to left: × and ▾ as marks, the rest as buttons. */
    private static void actions(PanelCanvas c, List<String> actions, int x1, int y, int h, java.util.function.Consumer<String> run) {
        GuiGraphicsExtractor g = c.graphics();
        Font font = c.font();
        int bx = x1;
        for (String a : actions.reversed()) {
            boolean mark = a.length() == 1;
            int w = mark ? 10 : font.width(a) + 12;
            bx -= w;
            if (a.equals("×")) {
                boolean xh = in(c, bx - 3, y + 6, bx + 13, y + h - 6);
                cross(g, bx + 5, y + h / 2, xh ? WHITE : DIM);
            } else if (mark) {
                g.text(font, a, bx + 1, y + (h - 8) / 2, in(c, bx - 3, y, bx + 13, y + h) ? WHITE : DIM, false);
            } else {
                boolean bh = in(c, bx, y + 7, bx + w, y + h - 7);
                g.fill(bx, y + 7, bx + w, y + h - 7, bh ? GREEN_HOVER : GREEN);
                g.text(font, a, bx + 6, y + (h - 8) / 2, BLACK, false);
            }
            String action = a;
            c.click(bx - 3, y + 4, bx + w + 3, y + h - 4, () -> run.accept(action));
            bx -= 6;
        }
    }

    private static int actionsWidth(Font font, List<String> actions) {
        int w = 0;
        for (String a : actions) w += (a.length() == 1 ? 10 : font.width(a) + 12) + 6;
        return w;
    }

    /** "Album", "Playlist", "Artist" or "Link", for the line under a download. */
    static String kind(Job j) {
        return tr("cuemymusic_downloads.list.kind." + j.kind.name().toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ the download button

    /**
     * The one download button: an arrow in a circle; a ring filling while it downloads, with a square
     * to cancel; greyed while it waits; gold while it asks; and green once it's yours.
     */
    static void icon(PanelCanvas c, int x, int y, State s, double fraction, boolean rowHover, Runnable click) {
        GuiGraphicsExtractor g = c.graphics();
        int d = 16;
        boolean hover = in(c, x - 2, y - 2, x + d + 2, y + d + 2);
        if (s == State.DONE) {
            circle(g, x, y, d, GREEN);
            arrow(g, x + d / 2, y + d / 2, BLACK);
        } else if (s == State.RUNNING) {
            ring(g, x, y, d, fraction, GREEN, TRACK_BG);
            g.fill(x + 5, y + 5, x + 11, y + 11, hover ? WHITE : DIM);
        } else if (s == State.QUEUED) {
            ring(g, x, y, d, fraction, GREEN, 0xFF5A5A5A);
            arrow(g, x + d / 2, y + d / 2, FAINT);
        } else if (s == State.CHECK || s == State.SAME) {
            ring(g, x, y, d, 0, GOLD, GOLD);
            g.fill(x + 7, y + 4, x + 9, y + 9, GOLD);
            g.fill(x + 7, y + 10, x + 9, y + 12, GOLD);
        } else {
            int color = s == State.FAILED ? RED : hover ? WHITE : rowHover ? DIM : 0xFF8A8A8A;
            ring(g, x, y, d, 0, color, color);
            arrow(g, x + d / 2, y + d / 2, color);
        }
        if (click != null) c.click(x - 3, y - 3, x + d + 3, y + d + 3, click);
    }

    // ------------------------------------------------------------------ drawing

    /** A thin bar from {@code x0} to {@code x1}, filled by {@code fraction}. */
    static void bar(GuiGraphicsExtractor g, int x0, int y, int x1, double fraction) {
        g.fill(x0, y, x1, y + 1, TRACK_BG);
        g.fill(x0, y, x0 + (int) Math.round((x1 - x0) * Math.clamp(fraction, 0, 1)), y + 1, GREEN);
    }

    /** A ring {@code d} across, two pixels thick, filled clockwise from the top by {@code fraction}. */
    static void ring(GuiGraphicsExtractor g, int x, int y, int d, double fraction, int done, int rest) {
        double r = d / 2.0;
        for (int i = 0; i < d; i++) {
            for (int j = 0; j < d; j++) {
                double dx = j + 0.5 - r, dy = i + 0.5 - r, dist = Math.sqrt(dx * dx + dy * dy);
                if (dist > r || dist < r - 1.6) continue;
                double angle = (Math.atan2(dx, -dy) / (2 * Math.PI) + 1) % 1;
                g.fill(x + j, y + i, x + j + 1, y + i + 1, angle < fraction ? done : rest);
            }
        }
    }

    /** A small down arrow over a line, centred on {@code (cx, cy)}. */
    static void arrow(GuiGraphicsExtractor g, int cx, int cy, int color) {
        int s = 3;
        g.fill(cx - 1, cy - s - 1, cx + 1, cy, color);
        for (int i = 0; i < s; i++) g.fill(cx - s + i, cy - 2 + i, cx + s - i, cy - 1 + i, color);
        g.fill(cx - s, cy + s - 1, cx + s, cy + s, color);
    }

    private static void cross(GuiGraphicsExtractor g, int cx, int cy, int color) {
        for (int i = -3; i <= 3; i++) {
            g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, color);
            g.fill(cx + i, cy - i, cx + i + 1, cy - i + 1, color);
        }
    }

    static void circle(GuiGraphicsExtractor g, int x, int y, int size, int color) {
        double r = size / 2.0;
        for (int i = 0; i < size; i++) {
            double dy = i + 0.5 - r;
            int half = (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
            g.fill(x + (int) r - half, y + i, x + (int) r + half, y + i + 1, color);
        }
    }

    private static void pill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0 + 2, y0, x1 - 2, y1, color);
        g.fill(x0 + 1, y0 + 1, x0 + 2, y1 - 1, color);
        g.fill(x0, y0 + 2, x0 + 1, y1 - 2, color);
        g.fill(x1 - 2, y0 + 1, x1 - 1, y1 - 1, color);
        g.fill(x1 - 1, y0 + 2, x1, y1 - 2, color);
    }

    /** A cover from a link, or a dark square while it loads. */
    static void cover(GuiGraphicsExtractor g, String art, int x, int y, int size) {
        Covers.Cover cover = art == null || art.isEmpty() ? null : Covers.get(art);
        if (cover == null) {
            g.fill(x, y, x + size, y + size, 0xFF2E2E2E);
            return;
        }
        g.blit(RenderPipelines.GUI_TEXTURED, cover.id(), x, y, 0, 0, size, size, cover.size(), cover.size(), cover.size(), cover.size());
    }

    private static boolean in(PanelCanvas c, int x0, int y0, int x1, int y1) {
        return c.mouseX() >= x0 && c.mouseX() < x1 && c.mouseY() >= y0 && c.mouseY() < y1;
    }

    static String clip(Font font, String s, int width) {
        if (font.width(s) <= width) return s;
        return font.plainSubstrByWidth(s, Math.max(0, width - font.width("..."))) + "...";
    }

    static String time(double seconds) {
        int s = (int) Math.round(seconds);
        return s / 60 + ":" + String.format(Locale.ROOT, "%02d", s % 60);
    }

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }
}
