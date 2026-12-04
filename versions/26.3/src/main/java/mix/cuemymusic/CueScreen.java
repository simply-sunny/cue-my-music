package mix.cuemymusic;

import mix.cuemymusic.flow.Flows;
import mix.cuemymusic.flow.Flows.HoldEvent;
import mix.cuemymusic.flow.Flows.HoldState;
import mix.cuemymusic.flow.Flows.OverlayEvent;
import mix.cuemymusic.flow.Flows.OverlayState;
import mix.cuemymusic.flow.Flows.PointerEvent;
import mix.cuemymusic.flow.Flows.PointerState;
import mix.cuemymusic.flow.Machine;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

import mix.cuemymusic.api.CuePanel;
import mix.cuemymusic.api.CuePanels;
import mix.cuemymusic.api.PanelCanvas;
import mix.cuemymusic.downloads.DownloadsPanel;
import mix.cuemymusic.dsp.Equalizer;
import mix.cuemymusic.library.Art;
import mix.cuemymusic.library.Catalog;
import mix.cuemymusic.library.MusicLibrary;
import mix.cuemymusic.library.PackInfo;
import mix.cuemymusic.library.PackNames;
import mix.cuemymusic.library.Track;

/**
 * The player: library sidebar on the left, the open playlist, artist, pack or
 * settings page in the middle, now playing and the queue on the right, and
 * play controls along the bottom. Everything is drawn by hand; clicks and
 * drags hit the regions recorded while drawing the previous frame.
 */
public final class CueScreen extends Screen {
    private static final int BLACK = 0xFF000000;
    private static final int PANEL = 0xFF121212;
    private static final int ROW_HOVER = 0xFF2A2A2A;
    private static final int SELECTED = 0xFF232323;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int DIM = 0xFFB3B3B3;
    private static final int FAINT = 0xFF6A6A6A;
    private static final int GREEN = 0xFF1ED760;
    private static final int RED = 0xFFFF6B6B;
    private static final int TRACK_BG = 0xFF4D4D4D;
    private static final int GAP = 4;
    private static final int BOTTOM = 42;
    private static final int ROW = 20;
    /** Queue rows are a single line, so more of the queue fits. */
    private static final int QROW = 13;
    private static final Art PLAYLIST_ART = Art.block("block/jukebox_top");
    private static final Art SETTINGS_ART = Art.block("block/crafting_table_top");
    private static final Art STATS_ART = Art.block("block/cartography_table_top");
    private static final Art LIKED_ART = new Art.Sprite(Identifier.withDefaultNamespace("hud/heart/full"), 0xFF5A3BD6, 0xFF8FB6E0);
    private static final Art DISLIKED_ART = new Art.Initials("\u2298", 0xFF5A2A2A, 0xFF3A1E1E);
    private static final Art RADIO_ART = Art.block("block/jukebox_side");
    /** Blocks an artist with no art of their own gets one of, behind their initials. */
    private static final List<String> ARTIST_BLOCKS = List.of("oak_planks", "spruce_planks", "cherry_planks", "bamboo_planks",
            "crimson_planks", "warped_planks", "bricks", "mud_bricks", "stone_bricks", "deepslate_tiles", "moss_block",
            "amethyst_block", "prismarine", "terracotta", "blue_ice", "copper_block", "lapis_block", "purpur_block",
            "quartz_bricks", "red_sandstone", "end_stone_bricks", "honeycomb_block", "glowstone", "packed_mud", "calcite");
    /** Whether each block texture exists in this version of the game, as looked up once. */
    private static final Map<Identifier, Boolean> TEXTURE_EXISTS = new HashMap<>();
    private static final Map<Identifier, Integer> SHEET_HEIGHTS = new java.util.HashMap<>();
    private static final int LIB_ROW = 12;
    /** A library row as Spotify's: a 22-pixel picture beside the name and what it is. */
    private static final int LIB_ITEM = 28;
    private static final int LIB_ART = 22;
    /** A block for each of the game's places, so each track pool looks like where it plays. */
    private static final Map<String, String> POOL_BLOCKS = Map.ofEntries(
            Map.entry("music.menu", "bookshelf"), Map.entry("music.game", "grass_block_side"),
            Map.entry("music.creative", "diamond_block"), Map.entry("music.under_water", "prismarine"),
            Map.entry("music.end", "end_stone"), Map.entry("music.dragon", "dragon_egg"), Map.entry("music.credits", "obsidian"),
            Map.entry("deep_dark", "sculk"), Map.entry("sulfur_caves", "sulfur"), Map.entry("dripstone_caves", "dripstone_block"), Map.entry("grove", "powder_snow"),
            Map.entry("jagged_peaks", "packed_ice"), Map.entry("lush_caves", "moss_block"), Map.entry("swamp", "mud"),
            Map.entry("forest", "oak_log"), Map.entry("old_growth_taiga", "podzol_top"), Map.entry("meadow", "hay_block_side"),
            Map.entry("cherry_grove", "cherry_leaves"), Map.entry("frozen_peaks", "ice"), Map.entry("snowy_slopes", "snow"),
            Map.entry("stony_peaks", "calcite"), Map.entry("flower_forest", "flowering_azalea_leaves"), Map.entry("desert", "sand"),
            Map.entry("badlands", "red_sand"), Map.entry("jungle", "jungle_log"), Map.entry("sparse_jungle", "jungle_planks"),
            Map.entry("bamboo_jungle", "bamboo_block"), Map.entry("nether_wastes", "netherrack"),
            Map.entry("warped_forest", "warped_nylium"), Map.entry("soul_sand_valley", "soul_sand"),
            Map.entry("crimson_forest", "crimson_nylium"), Map.entry("basalt_deltas", "basalt_side"));
    private static final long TOAST_MILLIS = 1500;

    /** EQ presets, in dB for each band of {@link Equalizer#FREQUENCIES}. */
    private static final Map<String, double[]> PRESETS = new LinkedHashMap<>();

    static {
        PRESETS.put("flat", new double[] {0, 0, 0, 0, 0, 0});
        PRESETS.put("bass_booster", new double[] {6, 4, 1.5, 0, 0, 0});
        PRESETS.put("bass_reducer", new double[] {-6, -4, -1.5, 0, 0, 0});
        PRESETS.put("treble_booster", new double[] {0, 0, 0, 1.5, 4, 6});
        PRESETS.put("treble_reducer", new double[] {0, 0, 0, -1.5, -4, -6});
        PRESETS.put("vocal_booster", new double[] {-2, -1, 1, 4, 3, 0});
        PRESETS.put("small_speakers", new double[] {-6, -2, 1, 2, 2, -1});
    }

    /** PLAYLIST is all game music; LIST is one of the player's own playlists; PANEL is an add-on's page. */
    private enum View { PLAYLIST, LIKED, DISLIKED, RADIO, LIST, ARTIST, PACK, STATS, SEARCH, SETTINGS, PANEL, POOL, LYRICS }

    /** A library row's right-click menu, cut to where it's on screen. */
    private record LibraryMenu(int x0, int y0, int x1, int y1, java.util.function.Supplier<List<MenuItem>> items) {
        boolean contains(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    /** A track row that opens the song menu when right-clicked. */
    private record RowHit(int x0, int y0, int x1, int y1, Track track, int index) {
        boolean contains(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    private enum MenuIcon { NONE, PLUS, LIKE, LIKED, DISLIKE, DISLIKED, QUEUE, PLAY, RADIO, POOL, RESET, ARTIST, REMOVE, DELETE }

    /** Adding to a playlist from the menu: the playlist to leave out (the one open), what adding does, and New playlist. */
    private record PlaylistPick(String exclude, Consumer<CueConfig.Playlist> add, Runnable addNew) {
    }

    /** A menu row: its icon, label and what clicking does. A divider has no label; {@code pick} opens the playlist submenu. */
    private record MenuItem(MenuIcon icon, String label, Runnable action, PlaylistPick pick) {
        static final MenuItem DIVIDER = new MenuItem(MenuIcon.NONE, null, null, null);
        /** The submenu's search box. */
        static final MenuItem FIELD = new MenuItem(MenuIcon.NONE, "", null, null);

        MenuItem(String label, Runnable action) {
            this(MenuIcon.NONE, label, action, null);
        }

        MenuItem(MenuIcon icon, String label, Runnable action) {
            this(icon, label, action, null);
        }

        static MenuItem playlists(String label, PlaylistPick pick) {
            return new MenuItem(MenuIcon.PLUS, label, null, pick);
        }
    }

    /** Where an add-on page's text field was drawn, for clicks. */
    /** A text box's click area; {@code order} is how many clicks were drawn before it, so one drawn over it wins. */
    private record FieldHit(int x0, int y0, int x1, int y1, String key, int order) {
        boolean contains(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    /** The right-click menu for a song, drawn over everything else. */
    private record Menu(int x, int y, List<MenuItem> items) {
    }

    /** Track list order. Clicking a column heading cycles it through ascending, descending and off. */
    private enum Sort { NONE, TITLE, ALBUM, TIME }

    private record Hit(int x0, int y0, int x1, int y1, Runnable click) {
        boolean contains(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    /** A draggable area; it only takes presses inside its clip, the part of it on screen. */
    private record Drag(int x0, int y0, int x1, int y1, boolean vertical, DoubleConsumer onFraction, Runnable onRelease,
            int clipX0, int clipY0, int clipX1, int clipY1) {
        Drag(int x0, int y0, int x1, int y1, boolean vertical, DoubleConsumer onFraction, Runnable onRelease) {
            this(x0, y0, x1, y1, vertical, onFraction, onRelease, x0, y0, x1, y1);
        }

        boolean contains(double x, double y) {
            return x >= Math.max(x0, clipX0) && x < Math.min(x1, clipX1) && y >= Math.max(y0, clipY0) && y < Math.min(y1, clipY1);
        }

        double fraction(double x, double y) {
            double f = vertical ? 1 - (y - y0) / (double) (y1 - y0) : (x - x0) / (double) (x1 - x0);
            return Math.clamp(f, 0, 1);
        }
    }

    private final Screen parent;
    private final CueConfig cfg = CueConfig.INSTANCE;
    private final CuePlayer player = CuePlayer.INSTANCE;
    // The screen's flows: see Flows and design/STATE_MACHINES.md. Every change of mode goes through fire; the
    // fields beside them (which divider, which row, which slider) say what the mode is about.
    private final Machine.Run<PointerState, PointerEvent> pointer = Flows.POINTER.start();
    private final Machine.Run<OverlayState, OverlayEvent> overlay = Flows.OVERLAY.start();
    private final Machine.Run<HoldState, HoldEvent> hold = Flows.HOLD.start();
    private List<Hit> hits = new ArrayList<>();
    private List<Drag> drags = new ArrayList<>();
    private List<Hit> nextHits = new ArrayList<>();
    /** The page's list as last drawn, so Space with nothing playing plays the page, as on Spotify. */
    private String shownListKey, nextShownListKey;
    /** How many clicks were drawn up to the last song row: any drawn later, over a row, is on top of it, as a popup. */
    private int rowsEnd = Integer.MAX_VALUE, nextRowsEnd = Integer.MAX_VALUE;
    private List<Track> shownList = List.of(), nextShownList = List.of();
    private List<Drag> nextDrags = new ArrayList<>();
    private Drag dragging;
    private View view = View.PLAYLIST;
    /** The artist name, pack id, or playlist id of the open page. */
    private String key;
    private Sort sort = Sort.NONE;
    private boolean ascending = true;
    private double scroll;
    private int scrollMax;
    // The Lyrics page: the page it was opened from, which its button goes back to, and when you last scrolled it.
    private View lyricsFrom = View.PLAYLIST;
    private String lyricsFromKey;
    private long lyricsScrolledAt;
    /** The right panel shows the queue in place of the song playing. */
    private boolean queueOpen;
    /** The lyrics card in the right panel shows more than a preview. */
    private boolean lyricsCardOpen;
    /** The Now playing view's scroll, how far it goes, and where it is. */
    private double npScroll;
    private int npScrollMax, npX0, npX1, npTop, npBottom;
    private int centerX0, centerY0, centerX1, centerY1;
    private double seekPreview = -1;
    // A pitch, speed or EQ change on its way to the speakers.
    private CueStream.Params applyTarget;
    private long applyStart;
    private String toast;
    private long toastUntil;
    /** A message for the player from outside it, shown as its toast the next frame it draws. */
    private static volatile String pendingNotice;
    /** The tour's card showing, from 0, or -1 when it isn't on. */
    private int tourStep = -1;
    /** Where each part the tour points at was drawn this frame, as x0, y0, x1, y1. */
    private final Map<String, int[]> tourTargets = new HashMap<>();
    /** Pages opened before and after this one, newest first, for Cmd/Ctrl+←/→ as in a browser. */
    private record Visit(View view, String key) {}
    private final java.util.ArrayDeque<Visit> backPages = new java.util.ArrayDeque<>(), forwardPages = new java.util.ArrayDeque<>();
    private boolean revisiting;
    /** Previous (-1) or next (1) held, on the bar or by its key (-1 for the mouse), or 0. */
    private int holdDir, holdKey;
    private long holdSince, lastHoldSeek;
    private static final long HOLD_MILLIS = 400, HOLD_STEP_MILLIS = 250;
    private static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");
    private List<RowHit> rowHits = new ArrayList<>();
    private List<RowHit> nextRowHits = new ArrayList<>();
    private List<LibraryMenu> libraryMenus = new ArrayList<>();
    private List<LibraryMenu> nextLibraryMenus = new ArrayList<>();
    private Menu menu;
    /** What's typed in the menu's playlist search, whether that submenu is open, and how far it's scrolled. */
    private String menuFilter = "";
    private boolean subOpen;
    private int subScroll;
    /** The name box while a playlist is being renamed, else null. */
    private EditBox renameBox;
    private String renamingId;
    /** Until when a second click on Delete removes the playlist. */
    /** Until when a track pool's Reset, clicked once, takes a second click to do it. */
    private long resetArmedUntil;
    /** When Reset stats was first clicked; a second click soon after resets. */
    private long resetArmedAt;
    /** What's typed in the search box, kept while other pages are open. */
    private String searchQuery = "";
    /** Puts the cursor in the search box the next time it's drawn. */
    private boolean focusSearch;
    // The mix page: its songs, its title, and the transition being edited (the index of its first song), or -1 for the list.
    private List<Track> mixTracks = List.of();
    /** The transition open in the editor, as its two songs' ids; null for the mix's songs. */
    private String mixFrom, mixTo;
    private int mixEdit = -1;
    /** The open transition's two songs on screen, which scroll sideways to move it; null with none shown. */
    private int mixLaneX0, mixLaneY0, mixLaneX1, mixLaneY1;
    private DoubleConsumer mixLaneScroll, nextMixLaneScroll, mixLaneScrollNext, nextMixLaneScrollNext;
    /** Above this y scrolling moves the first song, below it the next one. */
    private int mixLaneSplit;
    /** The music volume before the speaker muted it. */
    private static double unmutedVolume = 1;
    /** Sideways scrolling not yet a whole beat, as trackpads send it in small amounts. */
    private double mixScrollRest;
    /** The transition being edited, played but not saved until Save; null with the editor closed. */
    private Automix.Transition mixDraft;
    // Dragging a song in the editor: seconds per pixel, each song's value now and how to set it, and the drag under way
    // (1 the first song, 2 the next), where it was pressed and the value then.
    private double mixLaneSpp, mixLaneValueA, mixLaneValueB;
    private DoubleConsumer mixLaneSetA, mixLaneSetB;
    private int laneDrag;
    private double laneDragX, laneDragBase;
    /** The presets row: how far it's scrolled sideways, how far it can be, and where it was drawn. */
    private double presetScroll;
    private int presetScrollMax, presetX0, presetY0, presetX1, presetY1;
    /** The title of the page header drawn last, for the mix editor. */
    // An add-on page's text fields, by key, and the one being typed in.
    private final Map<String, EditBox> fields = new LinkedHashMap<>();
    private final Map<String, Consumer<String>> fieldSubmits = new HashMap<>();
    private EditBox focusedField;
    private List<FieldHit> fieldHits = new ArrayList<>();
    private List<FieldHit> nextFieldHits = new ArrayList<>();
    private float partialTick;
    // Selected songs in the page's track list, by sound file id, and the rows a shift-selection runs between.
    private final java.util.LinkedHashSet<String> selected = new java.util.LinkedHashSet<>();
    private int anchor = -1, focusRow = -1;
    private boolean selectDragging;
    // A plain press on a playlist row: where, and whether it has become a drag to reorder.
    private RowHit pressed;
    private double pressX, pressY;
    private boolean reordering;
    // The search box in a page's toolbar: whether it's open, and whether to put the cursor in it.
    private boolean pageFilterOpen;
    /** The add-on page's own text box this frame, such as Downloads' filter: it takes the page's search. Null if it has none. */
    private String panelField;
    private boolean focusPageFilter;
    private static final String PAGE_FILTER = "page-filter";
    /** The page's track list as shown last frame, and the y of its first row. */
    private List<Track> shownTracks = List.of();
    private int shownTop;
    // The library's scroll, and where its scrolling part was drawn last frame.
    private double libraryScroll;
    private int libraryScrollMax;
    private int libraryX0, libraryX1, libraryTop, libraryBottom, libraryScrollTop, libraryScrollBottom;

    // Queue panel layout from the last frame, and the row being dragged.
    private int queueX0, queueX1, queueTop, queueRows;
    /** Rows of the queue that fit in the panel, and how far it's scrolled, in rows. */
    private int queueFit;
    private double queueScroll;
    private int queueDrag = -1;
    /** Next from's rows, as last drawn, and the one being dragged (-1 for none), where, and where it was pressed. */
    private int nextFromTop, nextFromRows, nextFromX0, nextFromX1;
    private int nextFromDrag = -1;
    private double nextFromDragY, nextFromPressY;
    private double queueDragY;

    public CueScreen(Screen parent) {
        super(Component.translatable("cuemymusic.title"));
        this.parent = parent;
    }

    // ------------------------------------------------------------------ audit

    /** Set by {@code /cmm audit}: the next player opened walks every page and mode, noting what doesn't make sense. */
    static volatile boolean auditRequested;
    /** The page being noted while an audit runs, else null. Everything drawn tells it what it shows. */
    private UiAudit.Page audit;
    /** The library section rows are being drawn in, for the audit. */
    private String auditSection = "top";
    private String auditOrigin = "";
    private List<Runnable> auditSteps;
    private List<String> auditNames;
    private int auditStep;
    private final List<UiAudit.Page> auditPages = new ArrayList<>();
    private String auditMode, auditRadio, auditLastPage;

    /** Lines up every page in both modes to be drawn once each, one a frame. */
    private void startAudit() {
        auditMode = cfg.mode;
        auditRadio = cfg.radioSource;
        auditLastPage = cfg.lastPage;
        auditSteps = new ArrayList<>();
        auditNames = new ArrayList<>();
        auditPages.clear();
        auditStep = 0;
        for (String mode : Modes.available().stream().filter(x -> !x.equals("vanilla")).toList()) {
            String m = mode.equals("fx") ? "Vanilla + FX" : "Add-ons";
            auditStep(m + " / Start", () -> {
                Modes.set(mode);
                openStart();
            });
            for (View v : List.of(View.PLAYLIST, View.LIKED, View.DISLIKED, View.RADIO, View.SEARCH, View.STATS, View.SETTINGS)) {
                auditStep(m + " / " + words(v.name().toLowerCase(java.util.Locale.ROOT)), () -> open(v, null));
            }
            List<String> artists = new ArrayList<>(mode.equals("addons") ? MusicLibrary.addOnArtists() : Catalog.ARTISTS);
            for (String a : artists) auditStep(m + " / Artist: " + a, () -> open(View.ARTIST, a));
            if (mode.equals("addons")) {
                for (CuePanel panel : CuePanels.all()) auditStep(m + " / " + panel.title(), () -> open(View.PANEL, panel.id()));
            } else {
                for (PackInfo p : MusicLibrary.packs().stream().filter(x -> panelFor(x.id()) == null).toList()) auditStep(m + " / Pack: " + p.name(), () -> open(View.PACK, p.id()));
                for (Identifier pool : sortedPools()) auditStep(m + " / Pool: " + poolName(pool), () -> open(View.POOL, pool.toString()));
            }
            for (CueConfig.Playlist p : cfg.playlists) auditStep(m + " / Playlist: " + p.name(), () -> open(View.LIST, p.id()));
        }
    }

    private void auditStep(String name, Runnable go) {
        auditNames.add(name);
        auditSteps.add(go);
    }

    /** Before each frame of an audit: keeps the page just drawn and goes to the next, or at the end writes the report. */
    private void auditFrame() {
        if (audit != null) auditPages.add(audit);
        audit = null;
        if (auditStep >= auditSteps.size()) {
            finishAudit();
            return;
        }
        auditSteps.get(auditStep).run();
        audit = new UiAudit.Page(auditNames.get(auditStep++));
        audit.fact("mode", mode());
        Track t = player.current();
        if (t != null) audit.fact("playing", t.title());
        audit.fact("repeat", player.repeat().name().toLowerCase(java.util.Locale.ROOT));
        audit.fact("endless", player.isPlayingList(CuePlayer.RADIO));
        audit.fact("list", player.isPlayingList(CuePlayer.RADIO) ? "Radio" : "a list");
    }

    /** Puts the mode and page back as they were, and writes what was found to config/cuemymusic-audit.md. */
    private void finishAudit() {
        auditSteps = null;
        Modes.set(auditMode);
        cfg.radioSource = auditRadio;
        player.refreshRadio();
        String page = auditLastPage;
        int colon = page.indexOf(':');
        try {
            open(View.valueOf(colon < 0 ? page : page.substring(0, colon)), colon < 0 ? null : page.substring(colon + 1));
        } catch (IllegalArgumentException e) {
            openStart();
        }
        cfg.save();
        List<UiAudit.Finding> found = UiAudit.check(auditPages);
        java.nio.file.Path file = CueFiles.dir().resolve("audit.md");
        try {
            java.nio.file.Files.createDirectories(file.getParent());
        } catch (java.io.IOException e) {
            org.slf4j.LoggerFactory.getLogger("cuemymusic").warn("Couldn't make {}", file.getParent(), e);
        }
        try {
            java.nio.file.Files.writeString(file, UiAudit.report(found, auditPages.size()));
            showToast(tr("cuemymusic.audit.done", found.size(), auditPages.size()));
        } catch (java.io.IOException e) {
            org.slf4j.LoggerFactory.getLogger("cuemymusic").warn("Couldn't write {}", file, e);
            showToast(tr("cuemymusic.audit.failed"));
        }
    }

    /** True once the page last open has been opened again; init runs again on every resize. */
    private boolean restored;

    @Override
    protected void init() {
        // Laid out again, or back from the game's key binds: a drag or a held button may have been let go elsewhere.
        cancelPointer();
        if (hold.fire(HoldEvent.CANCEL)) holdDir = 0;
        // Once per opening, not on every resize: reloads keep the library up to date in between.
        if (!restored) {
            restored = true;
            if (auditRequested) {
                auditRequested = false;
                startAudit();
            }
            MusicLibrary.refresh();
            if (!cfg.tourDone && !cfg.vanilla) startTour();
            String page = cfg.lastPage;
            int colon = page.indexOf(':');
            try {
                View v = View.valueOf(colon < 0 ? page : page.substring(0, colon));
                // Search opens empty, so it starts on the box.
                if (v == View.SEARCH) openSearch();
                else open(v, colon < 0 ? null : page.substring(colon + 1));
            } catch (IllegalArgumentException e) {
                // Nothing saved yet, or a page that's gone: the mode's own music.
                openStart();
            }
        }
    }

    @Override
    public void onClose() {
        cancelPointer();
        hold.fire(HoldEvent.CANCEL);
        closeTransition();
        cfg.save();
        StatsFile.save();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), BLACK);
    }

    /**
     * How much bigger the player is drawn than the rest of the game: its own GUI scale over the game's.
     * A scale too big for the window is the biggest that fits, as in the game's own setting.
     */
    private float scale() {
        int game = minecraft.getWindow().getGuiScale();
        if (cfg.playerScale == 0 || game == 0) return 1;
        int most = minecraft.getWindow().calculateScale(0, minecraft.options.forceUnicodeFont().get());
        return Math.min(cfg.playerScale, most) / (float) game;
    }

    /** The player in its own GUI scale: the page is laid out in the room that leaves, and drawn scaled to fill the window. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        float f = scale();
        width = Math.round(g.guiWidth() / f);
        height = Math.round(g.guiHeight() / f);
        g.pose().pushMatrix();
        g.pose().scale(f, f);
        extractScaled(g, (int) (mouseX / f), (int) (mouseY / f), partialTick);
        g.pose().popMatrix();
    }

    private MouseButtonEvent scaled(MouseButtonEvent e) {
        float f = scale();
        return f == 1 ? e : new MouseButtonEvent(e.x() / f, e.y() / f, e.buttonInfo());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return clicked(scaled(event), doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float f = scale();
        return dragged(scaled(event), dx / f, dy / f);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return released(scaled(event));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        float f = scale();
        return scrolled(x / f, y / f, horizontal, vertical);
    }

    private void extractScaled(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        holdTick();
        nextHits = new ArrayList<>();
        nextDrags = new ArrayList<>();
        nextShownListKey = null;
        nextShownList = List.of();
        nextRowsEnd = Integer.MAX_VALUE;
        nextRowHits = new ArrayList<>();
        nextLibraryMenus = new ArrayList<>();
        nextFieldHits = new ArrayList<>();
        nextMixLaneScroll = null;
        nextMixLaneScrollNext = null;
        this.partialTick = partialTick;
        if (auditSteps != null) auditFrame();
        auditSection = "top";
        if (cfg.vanilla) {
            drawVanilla(g, mouseX, mouseY);
            hits = nextHits;
            shownListKey = nextShownListKey;
            shownList = nextShownList;
            rowsEnd = nextRowsEnd;
            drags = nextDrags;
            rowHits = nextRowHits;
            fieldHits = nextFieldHits;
        mixLaneScroll = nextMixLaneScroll;
        mixLaneScrollNext = nextMixLaneScrollNext;
            return;
        }

        PanelLayout.Widths widths = PanelLayout.resolve(width, cfg.libraryWidth, cfg.nowPlayingWidth);
        int sideW = widths.library();
        int rightW = widths.nowPlaying();
        tooltip = null;
        tooltipAnchorX = -1;
        int top = GAP;
        int bottom = height - BOTTOM;
        tourTargets.clear();
        tourTargets.put("library", new int[] {GAP, top, GAP + sideW, bottom - GAP});
        tourTargets.put("bar", new int[] {0, bottom, width, height});
        if (rightW > 0 && rightW != PanelLayout.NOW_STRIP) tourTargets.put("now", new int[] {width - GAP - rightW, top, width - GAP, bottom - GAP});

        drawLibrary(g, GAP, top, GAP + sideW, bottom - GAP, mouseX, mouseY);
        centerX0 = GAP * 2 + sideW;
        centerX1 = width - GAP - (rightW > 0 ? rightW + GAP : 0);
        centerY0 = top;
        centerY1 = bottom - GAP;
        // Dragging a selection or a song to the list's top or bottom edge, or past it, scrolls the list.
        if (selectDragging || reordering) {
            if (mouseY < centerY0 + 10) scroll = Math.max(0, scroll - 6);
            else if (mouseY > centerY1 - 10) scroll = Math.min(scrollMax, scroll + 6);
        }
        tourTargets.put("songs", new int[] {centerX0, centerY0, centerX1, centerY1});
        drawCenter(g, mouseX, mouseY);
        if (selectDragging) {
            int row = rowAt(mouseY);
            if (row >= 0 && row != focusRow) {
                focusRow = row;
                selectRange(anchor, row);
            }
        }
        if (rightW == PanelLayout.NOW_STRIP) {
            drawCollapsedNowPlaying(g, width - GAP - rightW, top, width - GAP, bottom - GAP, mouseX, mouseY);
            queueRows = 0;
            queueFit = 0;
        } else if (rightW > 0) {
            drawNowPlaying(g, width - GAP - rightW, top, width - GAP, bottom - GAP, mouseX, mouseY);
        } else {
            queueRows = 0;
            queueFit = 0;
        }
        drawBottomBar(g, 0, bottom, width, height, mouseX, mouseY);
        drawDividers(g, mouseX, mouseY, sideW, rightW, top, bottom - GAP);
        drawDevices(g, mouseX, mouseY);
        String notice = pendingNotice;
        if (notice != null) {
            pendingNotice = null;
            showToast(notice);
        }
        if (renameBox != null) renameBox.extractRenderState(g, mouseX, mouseY, partialTick);
        drawSelectionBar(g);
        drawReorder(g, mouseX, mouseY);
        drawMenu(g, mouseX, mouseY);
        drawShortcuts(g, mouseX, mouseY);
        drawTour(g, mouseX, mouseY);
        drawToast(g);
        if (tooltip != null && menu == null && pointer.is(PointerState.IDLE) && !touring()) drawTooltip(g, mouseX, mouseY);

        hits = nextHits;
        shownListKey = nextShownListKey;
        shownList = nextShownList;
        rowsEnd = nextRowsEnd;
        drags = nextDrags;
        rowHits = nextRowHits;
        libraryMenus = nextLibraryMenus;
        fieldHits = nextFieldHits;
        mixLaneScroll = nextMixLaneScroll;
        mixLaneScrollNext = nextMixLaneScrollNext;
    }

    /** With vanilla music on, the whole window is one card saying so, with a button to turn the mods back on. */
    private void drawVanilla(GuiGraphicsExtractor g, int mx, int my) {
        // Buttons only take clicks inside the centre panel, so here that's the whole window.
        centerX0 = 0;
        centerY0 = 0;
        centerX1 = width;
        centerY1 = height;
        g.fill(0, 0, width, height, 0xFF000000);
        int w = Math.min(300, width - 40), x0 = (width - w) / 2;
        Component body = Component.translatable("cuemymusic.vanilla.body");
        int bodyH = font.wordWrapHeight(body, w - 28);
        int h = 64 + bodyH + 30, y0 = (height - h) / 2;
        g.fill(x0, y0, x0 + w, y0 + h, PANEL);
        drawModeSwitch(g, x0, y0 - 40, x0 + w, mx, my);
        bigText(g, tr("cuemymusic.vanilla.title"), x0 + 14, y0 + 14, 2, WHITE);
        g.textWithWordWrap(font, body, x0 + 14, y0 + 40, w - 28, DIM, false);
        Canvas c = new Canvas(g, x0 + 4, y0 + 48 + bodyH, x0 + w - 4, mx, my);
        int bw = c.button(c.left(), tr("cuemymusic.vanilla.off"), PanelCanvas.ButtonStyle.PRIMARY, true, () -> setVanilla(false));
        c.button(c.left() + bw + 6, tr("cuemymusic.vanilla.close"), PanelCanvas.ButtonStyle.SECONDARY, true, this::onClose);
    }

    private void setVanilla(boolean on) {
        Modes.setVanilla(on);
        // Back on, the mode it's back in replaces "Cue My Music is off".
        if (!on) showToast(tr("cuemymusic.mode." + mode() + ".toast"));
        if (!on && !cfg.tourDone) startTour();
    }

    // ---------------------------------------------------------------- panel dividers

    /** Which divider is being dragged: 1 library, 2 now playing, 0 none. */
    private int dividerDrag;
    /** Left edges of the two dividers' grab areas, set each frame; -1 when there is none. */
    private int libDivX = -1, nowDivX = -1, dividerTop, dividerBottom;
    /** Full text of a clipped or icon-only library row under the mouse, drawn on top at the end of the frame. */
    private List<String> tooltip;
    /** Where the tooltip goes beside what it's for, or -1 to follow the pointer. */
    private int tooltipAnchorX = -1, tooltipAnchorY;

    private void drawDividers(GuiGraphicsExtractor g, int mx, int my, int sideW, int rightW, int top, int bottom) {
        dividerTop = top;
        dividerBottom = bottom;
        libDivX = cfg.vanilla ? -1 : GAP + sideW;
        nowDivX = cfg.vanilla || rightW == 0 ? -1 : width - GAP - rightW - GAP;
        for (int i = 1; i <= 2; i++) {
            int x = i == 1 ? libDivX : nowDivX;
            if (x < 0) continue;
            boolean over = dividerAt(mx, my) == i;
            if (over || dividerDrag == i) {
                g.fill(x + GAP / 2 - 1, top, x + GAP / 2 + 1, bottom, dividerDrag == i ? GREEN : 0xFF8A8A8A);
                g.requestCursor(com.mojang.blaze3d.platform.cursor.CursorTypes.RESIZE_EW);
            }
        }
    }

    /** The divider whose grab area holds the point (a little wider than the gap), or 0. */
    private int dividerAt(double x, double y) {
        if (y < dividerTop || y >= dividerBottom) return 0;
        if (libDivX >= 0 && x >= libDivX - 2 && x < libDivX + GAP + 2) return 1;
        if (nowDivX >= 0 && x >= nowDivX - 2 && x < nowDivX + GAP + 2) return 2;
        return 0;
    }

    private void dragDivider(double x) {
        if (dividerDrag == 1) {
            cfg.libraryWidth = PanelLayout.snapLibrary((int) Math.round(x - GAP - GAP / 2.0), width);
        } else if (dividerDrag == 2) {
            cfg.nowPlayingWidth = PanelLayout.clampNowPlaying((int) Math.round(width - GAP - x - GAP / 2.0), width);
        }
    }

    /**
     * The tooltip, as Spotify's: a dark box with softened corners and a faint shadow, the
     * name in white and anything below it dimmed. Beside what it's for when that's set
     * (a picture in the narrow library), otherwise below and right of the pointer.
     */
    private void drawTooltip(GuiGraphicsExtractor g, int mx, int my) {
        int w = 0;
        for (String l : tooltip) w = Math.max(w, font.width(l));
        w += 12;
        int h = tooltip.size() * 11 + 8;
        int x, y;
        if (tooltipAnchorX >= 0) {
            x = Math.min(tooltipAnchorX, width - w - 2);
            y = Math.clamp(tooltipAnchorY - h / 2, 2, height - h - 2);
        } else {
            x = Math.min(mx + 10, width - w - 2);
            y = Math.min(my + 12, height - h - 2);
        }
        g.nextStratum();
        g.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x55000000);
        g.fill(x + 1, y, x + w - 1, y + h, TOOLTIP_BG);
        g.fill(x, y + 1, x + w, y + h - 1, TOOLTIP_BG);
        for (int i = 0; i < tooltip.size(); i++) g.text(font, tooltip.get(i), x + 6, y + 5 + i * 11, i == 0 ? WHITE : DIM, false);
    }

    private static final int TOOLTIP_BG = 0xFF282828;

    // ---------------------------------------------------------------- library

    private void drawLibrary(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int mx, int my) {
        g.fill(x0, y0, x1, y1, PANEL);
        boolean icons = PanelLayout.iconOnly(x1 - x0);
        libraryIcons = icons;
        if (!icons) g.text(font, clip(tr("cuemymusic.library"), x1 - x0 - 46), x0 + 7, y0 + 8, WHITE, false);
        // As Spotify's: + for a new playlist at the right of the heading. With pictures only: home, search, then +.
        int px = icons ? (x0 + x1) / 2 - 7 : x1 - 19, py = icons ? y0 + 19 : y0 + 4;
        boolean plusHover = mx >= px && mx < px + 15 && my >= py && my < py + 15;
        roundButton(g, px, py, 15, plusHover ? 0xFF3A3A3A : 0xFF242424);
        g.fill(px + 4, py + 7, px + 11, py + 8, plusHover ? WHITE : DIM);
        g.fill(px + 7, py + 4, px + 8, py + 11, plusHover ? WHITE : DIM);
        nextHits.add(new Hit(px, py, px + 15, py + 15, this::newPlaylist));
        if (plusHover) {
            tooltip = List.of(tr("cuemymusic.playlists.new"));
            tooltipAnchorX = icons ? x1 + 4 : -1;
            tooltipAnchorY = py + 7;
        }
        // Search: with pictures only, on top; otherwise on the row under the chips, drawn there.
        int sx = icons ? (x0 + x1) / 2 - 4 : -100, sy = icons ? y0 + 5 : -100;
        if (icons) {
            boolean searchHover = mx >= sx - 3 && mx < sx + 12 && my >= sy - 3 && my < sy + 12;
            searchIcon(g, sx, sy, view == View.SEARCH ? GREEN : searchHover ? WHITE : DIM);
            nextHits.add(new Hit(sx - 3, sy - 3, sx + 12, sy + 12, this::openSearch));
            tourTargets.put("search", new int[] {sx - 3, sy - 3, sx + 12, sy + 12});
        }

        List<Track> all = MusicLibrary.gameMusic();
        // Each mode shows its own music: the game's artists, or the add-ons' artists and packs.
        boolean addons = mode().equals("addons");
        List<String> artists = new ArrayList<>();
        if (addons) {
            artists.addAll(MusicLibrary.addOnArtists());
        } else {
            // The game's artists, then those of the resource packs that add to its music.
            artists.addAll(Catalog.ARTISTS.stream().filter(a -> !MusicLibrary.byArtist(a).isEmpty()).toList());
            if (MusicLibrary.hasUnknown()) artists.add(Catalog.UNKNOWN_ARTIST);
            artists.addAll(MusicLibrary.packArtists());
        }
        List<CuePanel> panels = CuePanels.all();
        List<PackInfo> packs = MusicLibrary.packs().stream()
                .filter(p -> panels.stream().noneMatch(panel -> p.id().equals(panel.packId()))).toList();
        List<CueConfig.Playlist> playlists = cfg.playlists;
        List<Track> disliked = disliked();
        artists = librarySorted(artists, a -> a, a -> "artist:" + a);
        packs = librarySorted(packs, PackInfo::name, p -> "pack:" + p.id());
        playlists = librarySorted(playlists, CueConfig.Playlist::name, p -> "list:" + p.id());

        // Stats and Settings stay at the bottom; everything above them scrolls.
        int big = icons || y1 - y0 > 200 ? 22 : 14;
        int rowH = icons ? 22 : LIB_ITEM;
        int settingsY = y1 - big - 2;
        int statsY = settingsY - big;
        libraryX0 = x0;
        libraryX1 = x1;
        libraryTop = icons ? y0 + 37 : drawLibraryTools(g, x0, y0 + 22, x1, mx, my);
        libraryBottom = statsY - 2;
        g.enableScissor(x0, libraryTop, x1, libraryBottom);
        int y = libraryTop + 2 - (int) libraryScroll;
        int start = y;

        // One list, as Spotify's: the lists everyone has pinned on top, then artists, packs, playlists and
        // track pools together in the library's order, each saying what it is. The chips narrow it.
        String filter = icons ? "all" : cfg.libraryFilter;
        List<LibEntry> pinned = new ArrayList<>(), rest = new ArrayList<>();
        if (!filter.equals("artists")) {
            if (!addons) {
                pinned.add(new LibEntry(CuePlayer.ALL, tr("cuemymusic.playlist.title"), PLAYLIST_ART, kindCount("playlist", all.size()), false,
                        view == View.PLAYLIST, () -> open(View.PLAYLIST, null), () -> listMenu(CuePlayer.ALL, all, null), ""));
            }
            // Liked Songs is there once something is liked, like any playlist.
            List<Track> liked = liked();
            if (!liked.isEmpty() || view == View.LIKED) {
                pinned.add(new LibEntry("liked", tr("cuemymusic.liked.title"), LIKED_ART, kindCount("playlist", liked.size()), false,
                        view == View.LIKED, () -> open(View.LIKED, null), () -> listMenu("liked", liked, null), ""));
            }
            // Radio is for add-on songs; the game's music already comes on its own in Vanilla + FX.
            if (addons) pinned.add(new LibEntry(CuePlayer.RADIO, tr("cuemymusic.radio.title"), RADIO_ART, tr("cuemymusic.radio.subtitle"), false,
                    view == View.RADIO, () -> open(View.RADIO, null), () -> List.of(
                            new MenuItem(MenuIcon.RADIO, tr("cuemymusic.radio.start_all"), () -> {
                                player.startRadio(null);
                                open(View.RADIO, null);
                            })), ""));
            if (!disliked.isEmpty() || view == View.DISLIKED) {
                pinned.add(new LibEntry("disliked", tr("cuemymusic.disliked.title"), DISLIKED_ART, kindCount("playlist", disliked.size()), false,
                        view == View.DISLIKED, () -> open(View.DISLIKED, null), null, ""));
            }
            for (CuePanel panel : addons ? panels : List.<CuePanel>of()) {
                pinned.add(new LibEntry("panel:" + panel.id(), panel.title(), panel.icon(), panel.subtitle(), false,
                        view == View.PANEL && panel.id().equals(key), () -> open(View.PANEL, panel.id()), null, ""));
            }
        }
        // Artists sit in one folder, closed unless opened, so a long list of them doesn't bury the playlists.
        // The Artists chip shows them all.
        List<LibEntry> artistRows = new ArrayList<>();
        if (!filter.equals("playlists")) {
            for (String a : artists) {
                artistRows.add(new LibEntry("artist:" + a, a, artistArt(a), tr("cuemymusic.library.kind.artist"), true,
                        view == View.ARTIST && a.equals(key), () -> open(View.ARTIST, a),
                        () -> listMenu("artist:" + a, Modes.only(MusicLibrary.songsBy(a)), null), ""));
            }
        }
        if (!filter.equals("artists")) {
            // Resource packs' pages sit in the mode their songs play in.
            for (PackInfo p : addons == cfg.packMusicInAddOns ? packs : List.<PackInfo>of()) {
                List<Track> songs = Modes.only(MusicLibrary.byPack(p.id()));
                rest.add(new LibEntry("pack:" + p.id(), p.name(), p.art(), kindCount("pack", songs.size()), false,
                        view == View.PACK && p.id().equals(key), () -> open(View.PACK, p.id()), () -> listMenu("pack:" + p.id(), songs, null), ""));
            }
            for (CueConfig.Playlist p : playlists) {
                rest.add(new LibEntry("list:" + p.id(), p.name(), Art.initials(p.name()), kindCount("playlist", p.songs().size()), false,
                        view == View.LIST && p.id().equals(key), () -> open(View.LIST, p.id()),
                        () -> listMenu("list:" + p.id(), Modes.only(MusicLibrary.tracks(p.songs())), p), ""));
            }
            // In Vanilla + FX, the game's track pools: playlists too, that you can change.
            for (Identifier p : addons ? List.<Identifier>of() : sortedPools()) {
                String id = p.toString();
                String name = cfg.poolEdit(id).isEmpty() ? poolName(p) : tr("cuemymusic.pool.edited_name", poolName(p));
                rest.add(new LibEntry("pool:" + id, name, poolArt(p), tr("cuemymusic.library.kind.pool"), false,
                        view == View.POOL && id.equals(key), () -> open(View.POOL, id), () -> poolListMenu(p),
                        p.getNamespace().equals("minecraft") ? "game" : "addon"));
            }
        }
        auditSection = "library";
        for (LibEntry e : pinned) y = libraryEntry(g, x0, y, x1, rowH, e, mx, my);
        artistRows = librarySorted(artistRows, LibEntry::name, LibEntry::key);
        if (filter.equals("artists")) {
            for (LibEntry e : artistRows) y = libraryEntry(g, x0, y, x1, rowH, e, mx, my);
        } else if (!artistRows.isEmpty()) {
            boolean open = cfg.isCollapsed(ARTISTS_OPEN);
            y = libraryEntry(g, x0, y, x1, rowH, new LibEntry("folder:artists", tr("cuemymusic.library.artists"), ARTISTS_ART,
                    tr("cuemymusic.library.folder", artistRows.size()), false, false, () -> cfg.toggleCollapsed(ARTISTS_OPEN), null, ""), mx, my);
            if (!libraryIcons) folderChevron(g, x1 - 14, y - rowH / 2 - 2, open);
            if (open) {
                for (LibEntry e : artistRows) y = libraryEntry(g, x0, y, x1, rowH, e, mx, my);
                if (libraryIcons) {
                    // With pictures only, a line closes the folder's artists off.
                    g.fill(x0 + 8, y + 1, x1 - 8, y + 2, 0xFF3A3A3A);
                    y += 3;
                }
            }
        }
        for (LibEntry e : librarySorted(rest, LibEntry::name, LibEntry::key)) y = libraryEntry(g, x0, y, x1, rowH, e, mx, my);
        auditOrigin = "";
        auditSection = "bottom";
        g.disableScissor();
        libraryScrollTop = libraryTop;
        libraryScrollBottom = libraryBottom;
        libraryScrollMax = Math.max(0, y - start + 4 - (libraryBottom - libraryTop));
        libraryScroll = Math.clamp(libraryScroll, 0, libraryScrollMax);
        if (libraryScrollMax > 0) {
            // A thin bar showing how far the library is scrolled.
            int track = libraryBottom - libraryTop, bar = Math.max(12, track * track / (track + libraryScrollMax));
            int by = libraryTop + (int) ((track - bar) * libraryScroll / libraryScrollMax);
            g.fill(x1 - 3, by, x1 - 1, by + bar, 0xFF4D4D4D);
        }

        libraryTop = y0;
        libraryBottom = y1;
        libraryItem(g, x0, statsY, x1, big, STATS_ART, tr("cuemymusic.stats.title"), tr("cuemymusic.stats.subtitle"),
                view == View.STATS, mx, my, () -> open(View.STATS, null));
        tourTargets.put("settings", new int[] {x0, settingsY, x1, settingsY + big});
        libraryItem(g, x0, settingsY, x1, big, SETTINGS_ART, tr("cuemymusic.settings"), tr("cuemymusic.settings.subtitle"),
                view == View.SETTINGS, mx, my, () -> open(View.SETTINGS, null));
        // A newer version: a green dot on Settings, where it's offered.
        if (Updates.available() != null) {
            int dx = libraryIcons ? x1 - 9 : x1 - 12, dy = libraryIcons ? settingsY + 4 : settingsY + big / 2 - 2;
            g.fill(dx, dy, dx + 4, dy + 4, GREEN);
        }
    }

    /** The add-on page that stands in for pack {@code packId}, or null. */
    private static CuePanel panelFor(String packId) {
        for (CuePanel p : CuePanels.all()) {
            if (packId.equals(p.packId())) return p;
        }
        return null;
    }

    private static final List<String> LIBRARY_SORTS = List.of("recents", "alphabetical", "default");

    /** A row in the library: what it is under its name, and whether its picture is round, as an artist's. */
    private record LibEntry(String key, String name, Art art, String subtitle, boolean round, boolean selected, Runnable open,
            java.util.function.Supplier<List<MenuItem>> menu, String origin) {
    }

    /** In the config's list of folded sections while the Artists folder is open: it starts closed. */
    private static final String ARTISTS_OPEN = "artists_open";
    private static final Art ARTISTS_ART = new Art.Initials("A", 0xFF3A3A3A, 0xFF242424);

    /** A chevron at the right of the Artists folder: down when open, right when closed. */
    private static void folderChevron(GuiGraphicsExtractor g, int x, int y, boolean open) {
        for (int i = 0; i < 3; i++) {
            if (open) g.fill(x + i, y + i, x + 5 - i, y + i + 1, DIM);
            else g.fill(x + i, y - 1 + i, x + i + 1, y + 4 - i, DIM);
        }
    }

    /** "Playlist · 9 songs", "Pack · 12 songs". */
    private String kindCount(String kind, int songs) {
        return tr("cuemymusic.library.kind." + kind) + " · " + tr(songs == 1 ? "cuemymusic.playlist.subtitle_one" : "cuemymusic.playlist.subtitle", songs);
    }

    private int libraryEntry(GuiGraphicsExtractor g, int x0, int y, int x1, int h, LibEntry e, int mx, int my) {
        auditOrigin = e.origin();
        int at = y;
        y = libraryItem(g, x0, y, x1, h, e.art(), e.name(), e.subtitle(), e.selected(), mx, my, e.open(), e.menu());
        if (e.key().equals("panel:" + DownloadsPanel.INSTANCE.id())) tourTargets.put("downloads", new int[] {x0, at, x1, at + h});
        auditOrigin = "";
        if (e.round() && at + h >= libraryTop && at <= libraryBottom) {
            // An artist's picture is round: its corners painted over in what's behind the row.
            boolean hover = libraryHover(x0, at, x1, at + h, mx, my);
            int bg = e.selected() ? SELECTED : hover ? ROW_HOVER : PANEL;
            int size = libraryIcons ? Math.min(16, h - 2) : LIB_ART;
            int ax = libraryIcons ? (x0 + x1 - size) / 2 : x0 + 6, ay = at + (h - size) / 2;
            if (libraryIcons && (e.selected() || hover)) bg = e.selected() ? SELECTED : ROW_HOVER;
            g.enableScissor(x0, libraryTop, x1, libraryBottom);
            roundCorners(g, ax, ay, size, bg);
            g.disableScissor();
        }
        return y;
    }

    /** Paints the corners of a {@code size} square outside its circle in {@code bg}. */
    private static void roundCorners(GuiGraphicsExtractor g, int x, int y, int size, int bg) {
        double r = size / 2.0;
        for (int row = 0; row < size; row++) {
            double dy = row + 0.5 - r;
            int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
            if (inset <= 0) continue;
            g.fill(x, y + row, x + inset, y + row + 1, bg);
            g.fill(x + size - inset, y + row, x + size, y + row + 1, bg);
        }
    }

    /** The mode: "vanilla" (pure vanilla, the mod off), "fx" (the game's music with effects) or "addons". */
    private String mode() {
        return Modes.current();
    }

    /** Switches mode, staying on Settings if that's where it was switched. */
    private void setMode(String m) {
        if (!Modes.set(m)) return;
        libraryScroll = 0;
        if (!m.equals("vanilla") && view != View.SETTINGS) openStart();
        showToast(tr("cuemymusic.mode." + m + ".toast"));
    }

    /**
     * The three modes as one switch, the one on in white, with a line saying
     * what it means under it. Returns the y below.
     */
    private int drawModeSwitch(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
        int h = 14, w = x1 - x0;
        String current = mode();
        // Full names where they fit, short ones in a narrow library.
        List<String> modes = Modes.available();
        boolean full = modes.stream().allMatch(m -> font.width(tr("cuemymusic.mode." + m)) + 6 <= w / 3);
        List<String> labels = modes.stream().map(m -> tr("cuemymusic.mode." + m + (full ? "" : ".short"))).toList();
        y = segmented(g, x0, y, x1, mx, my, labels, modes.indexOf(current), i -> setMode(modes.get(i)));
        // Sound packs' songs play in the mode Resource pack music picks, so the two descriptions say where.
        boolean packs = cfg.packMusicInAddOns && !current.equals("vanilla");
        Component what = Component.translatable("cuemymusic.mode." + current + (packs ? ".packs" : "") + ".desc");
        g.textWithWordWrap(font, what, x0, y, w, FAINT, false);
        return y + font.wordWrapHeight(what, w) + 4;
    }

    /**
     * Choices side by side in one bar, the one picked in white, as the Mode
     * switch and an add-on's tabs. Returns the y below.
     */
    private int segmented(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, List<String> labels, int picked,
            java.util.function.IntConsumer pick) {
        int h = 14, n = labels.size(), w = x1 - x0;
        g.fill(x0, y, x1, y + h, 0xFF2A2A2A);
        for (int i = 0; i < n; i++) {
            int sx0 = x0 + w * i / n, sx1 = x0 + w * (i + 1) / n, at = i;
            boolean on = i == picked, hover = mx >= sx0 && mx < sx1 && my >= y && my < y + h;
            if (on) g.fill(sx0, y, sx1, y + h, WHITE);
            else if (hover) g.fill(sx0, y, sx1, y + h, 0xFF3A3A3A);
            if (i > 0 && !on && i - 1 != picked) g.fill(sx0, y + 3, sx0 + 1, y + h - 3, 0xFF4D4D4D);
            String label = clip("button", labels.get(i), sx1 - sx0 - 4);
            g.text(font, label, (sx0 + sx1 - font.width(label)) / 2, y + 3, on ? BLACK : WHITE, false);
            nextHits.add(new Hit(sx0, y, sx1, y + h, () -> pick.accept(at)));
        }
        return y + h + 4;
    }

    /** Under the library's heading: the library's order. Returns the y below. */
    private int drawLibraryTools(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
        y += 2;
        // Filter chips, as on Spotify: the ones that fit, in a row. The picked one is lit; click it again to clear.
        int cx = x0 + 6;
        for (String f : List.of("playlists", "artists")) {
            String label = tr("cuemymusic.library.filter." + f);
            int cw = font.width(label) + 10;
            if (cx + cw > x1 - 4) break;
            boolean on = cfg.libraryFilter.equals(f), over = mx >= cx && mx < cx + cw && my >= y && my < y + 13;
            chip(g, cx, y, cw, on ? WHITE : over ? 0xFF3A3A3A : 0xFF2A2A2A);
            g.text(font, label, cx + 5, y + 3, on ? BLACK : WHITE, false);
            nextHits.add(new Hit(cx, y, cx + cw, y + 13, () -> {
                cfg.libraryFilter = on ? "all" : f;
                libraryScroll = 0;
                cfg.save();
            }));
            cx += cw + 4;
        }
        y += 19;
        // Search at the left, the order at the right with a list icon, as Spotify's.
        int sx = x0 + 8;
        boolean searchHover = mx >= sx - 3 && mx < sx + 12 && my >= y - 3 && my < y + 12;
        searchIcon(g, sx, y, view == View.SEARCH ? GREEN : searchHover ? WHITE : DIM);
        nextHits.add(new Hit(sx - 3, y - 3, sx + 12, y + 12, this::openSearch));
        tourTargets.put("search", new int[] {sx - 3, y - 3, sx + 12, y + 12});
        String sort = tr("cuemymusic.library.sort." + cfg.librarySort);
        int sw = font.width(sort), lx = x1 - 14, tx = lx - 5 - sw;
        boolean hover = mx >= tx - 2 && mx < x1 - 4 && my >= y - 2 && my < y + 11;
        int color = hover ? WHITE : DIM;
        if (tx > sx + 16) g.text(font, sort, tx, y + 1, color, false);
        for (int k = 0; k < 3; k++) {
            g.fill(lx, y + 1 + k * 3, lx + 1, y + 2 + k * 3, color);
            g.fill(lx + 2, y + 1 + k * 3, lx + 8 - k * 2, y + 2 + k * 3, color);
        }
        int menuY = y + 12;
        nextHits.add(new Hit(tx - 2, y - 2, x1 - 4, y + 11, () -> {
            List<MenuItem> items = new ArrayList<>();
            for (String option : LIBRARY_SORTS) {
                String label = (option.equals(cfg.librarySort) ? "\u2713 " : "    ") + tr("cuemymusic.library.sort." + option);
                items.add(new MenuItem(label, () -> {
                    cfg.librarySort = option;
                    cfg.save();
                }));
            }
            showMenu(new Menu(tx - 2, menuY, items));
        }));
        return y + 15;
    }

    /** A pill: a box with its corners taken off, as Spotify's chips. */
    private static void chip(GuiGraphicsExtractor g, int x, int y, int w, int color) {
        g.fill(x + 1, y, x + w - 1, y + 13, color);
        g.fill(x, y + 1, x + w, y + 12, color);
    }

    /** {@code items} in the library's order: as they come, by name, or most recently played first. */
    private <T> List<T> librarySorted(List<T> items, java.util.function.Function<T, String> name,
            java.util.function.Function<T, String> listKey) {
        return switch (cfg.librarySort) {
            case "alphabetical" -> items.stream().sorted(java.util.Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER)).toList();
            // Never played keeps its place, after the ones that were.
            case "recents" -> items.stream().sorted(java.util.Comparator.comparingLong(
                    (T t) -> -cfg.listsPlayed.getOrDefault(listKey.apply(t), 0L))).toList();
            default -> items;
        };
    }

    /** True while the library shows pictures only; set each frame. */
    private boolean libraryIcons;

    private boolean libraryHover(int x0, int y0, int x1, int y1, int mx, int my) {
        return mx >= x0 && mx < x1 && my >= Math.max(y0, libraryTop) && my < Math.min(y1, libraryBottom);
    }

    /** A click area in the library, cut to the part that's scrolled into view. */
    private void libraryHit(int x0, int y0, int x1, int y1, Runnable click) {
        int top = Math.max(y0, libraryTop), bottom = Math.min(y1, libraryBottom);
        if (bottom > top) nextHits.add(new Hit(x0, top, x1, bottom, click));
    }

    private int libraryItem(GuiGraphicsExtractor g, int x0, int y, int x1, int h, Art art, String title,
            String subtitle, boolean selected, int mx, int my, Runnable click) {
        return libraryItem(g, x0, y, x1, h, art, title, subtitle, selected, mx, my, click, null);
    }

    /**
     * The right-click menu for a list in the library: play it, queue it, start
     * a radio from it, and for one of your playlists rename or delete it.
     */
    private List<MenuItem> listMenu(String listKey, List<Track> tracks, CueConfig.Playlist playlist) {
        List<MenuItem> items = new ArrayList<>();
        if (!tracks.isEmpty()) {
            items.add(new MenuItem(MenuIcon.PLAY, tr("cuemymusic.menu.play"), () -> player.playAll(listKey, tracks)));
            items.add(new MenuItem(MenuIcon.PLUS, tr("cuemymusic.queue.add_all"), () -> {
                player.enqueueAll(tracks);
                showToast(tr(tracks.size() == 1 ? "cuemymusic.queue.added_all_one" : "cuemymusic.queue.added_all", tracks.size()));
            }));
            if (radioHere()) {
                items.add(new MenuItem(MenuIcon.RADIO, tr("cuemymusic.menu.radio"), () -> {
                    player.startRadio(tracks.get(new java.util.Random().nextInt(tracks.size())));
                    open(View.RADIO, null);
                }));
            }
        }
        if (playlist != null) {
            String id = playlist.id();
            items.add(MenuItem.DIVIDER);
            items.add(new MenuItem(tr("cuemymusic.playlists.rename"), () -> {
                open(View.LIST, id);
                startRename(id);
            }));
            items.add(new MenuItem(MenuIcon.DELETE, tr("cuemymusic.playlists.delete"), () -> showMenu(new Menu(menuX, menuY, List.of(
                    new MenuItem(MenuIcon.DELETE, tr("cuemymusic.playlists.delete_named", playlist.name()), () -> {
                        cfg.deletePlaylist(id);
                        if (view == View.LIST && id.equals(key)) open(View.PLAYLIST, null);
                        showToast(tr("cuemymusic.playlists.deleted"));
                    }))))));
        }
        return items;
    }

    /**
     * A delete that asks once more, as deleting a playlist does: the menu turns into the one item
     * that does it, so a stray click deletes nothing.
     */
    private MenuItem confirmDelete(String label, String confirm, Runnable run) {
        return new MenuItem(MenuIcon.DELETE, label, () -> showMenu(new Menu(menuX, menuY, List.of(new MenuItem(MenuIcon.DELETE, confirm, run)))));
    }

    /** Where the last menu opened, so a confirmation can open in its place. */
    private int menuX, menuY;

    /** A library row. With a {@code subtitle} and room for it, two lines; otherwise one compact line. */
    private int libraryItem(GuiGraphicsExtractor g, int x0, int y, int x1, int h, Art art, String title,
            String subtitle, boolean selected, int mx, int my, Runnable click, java.util.function.Supplier<List<MenuItem>> menuItems) {
        if (audit != null) audit.row(auditSection, title, String.valueOf(art), auditOrigin);
        if (y + h < libraryTop || y > libraryBottom) return y + h;
        boolean hover = libraryHover(x0, y, x1, y + h, mx, my);
        if ((selected || hover) && libraryIcons) {
            // Pictures only: a square round the picture, not a bar across the panel.
            int s = Math.min(16, h - 2) + 6, sx = (x0 + x1 - s) / 2, sy = y + (h - s) / 2;
            g.fill(sx, sy, sx + s, sy + s, selected ? SELECTED : ROW_HOVER);
        } else if (selected || hover) {
            g.fill(x0 + 2, y, x1 - 2, y + h, selected ? SELECTED : ROW_HOVER);
        }
        int artSize = libraryIcons || subtitle == null || h < LIB_ITEM ? Math.min(16, h - 2) : LIB_ART;
        if (libraryIcons) {
            // Pictures only: the name is in a tooltip.
            art(g, art, (x0 + x1 - artSize) / 2, y + (h - artSize) / 2, artSize);
            if (hover) {
                tooltip = subtitle == null ? List.of(title) : List.of(title, subtitle);
                tooltipAnchorX = x1 + 4;
                tooltipAnchorY = y + h / 2;
            }
        } else {
            int ax = subtitle == null ? x0 + 15 : h >= LIB_ITEM ? x0 + 6 : x0 + 5;
            art(g, art, ax, y + (h - artSize) / 2, artSize);
            int tx = ax + artSize + (h >= LIB_ITEM ? 6 : 4);
            int w = x1 - tx - 5;
            boolean two = subtitle != null && h >= 21;
            String shownTitle = clip(two ? "label" : "row", title, w), shownSub = two ? clip(subtitle, w) : null;
            if (two) {
                int ty = y + (h - 19) / 2;
                g.text(font, shownTitle, tx, ty, selected ? GREEN : WHITE, false);
                g.text(font, shownSub, tx, ty + 11, DIM, false);
            } else {
                g.text(font, shownTitle, tx, y + (h - 8) / 2, selected ? GREEN : subtitle == null && !hover ? DIM : WHITE, false);
            }
            // Where a name had to be cut, hovering it shows the whole thing.
            if (hover && (!shownTitle.equals(title) || shownSub != null && !shownSub.equals(subtitle))) {
                tooltip = subtitle == null ? List.of(title) : List.of(title, subtitle);
            }
        }
        libraryHit(x0, y, x1, y + h, click);
        int top = Math.max(y, libraryTop), bottom = Math.min(y + h, libraryBottom);
        if (menuItems != null && bottom > top) nextLibraryMenus.add(new LibraryMenu(x0, top, x1, bottom, menuItems));
        return y + h;
    }

    /** Radio is only in Add-ons: in Vanilla + FX the game's music comes on its own. */
    private boolean radioHere() {
        return mode().equals("addons");
    }

    /** The mode's own music: all the game's songs, or in Add-ons your downloads. */
    private void openStart() {
        if (mode().equals("addons")) open(View.PANEL, DownloadsPanel.INSTANCE.id());
        else open(View.PLAYLIST, null);
    }

    private void open(View v, String k) {
        if (v == View.RADIO && !radioHere()) {
            openStart();
            return;
        }
        // A pack an add-on's page stands in for opens as that page: one place for its songs.
        CuePanel standIn = v == View.PACK && k != null ? panelFor(k) : null;
        if (standIn != null) {
            v = View.PANEL;
            k = standIn.id();
        }
        // Each mode's own pages: the game's lists in Vanilla + FX, the packs in Add-ons.
        boolean addons = mode().equals("addons");
        if (addons && (v == View.PLAYLIST || v == View.POOL) || !addons && (v == View.PACK || v == View.PANEL)) {
            v = addons ? View.PANEL : View.PLAYLIST;
            k = addons ? DownloadsPanel.INSTANCE.id() : null;
        }
        cfg.lastPage = k == null ? v.name() : v.name() + ":" + k;
        finishRename(true);
        clearSelection();
        if (v != view || !java.util.Objects.equals(k, key)) {
            if (!revisiting && view != null) {
                backPages.push(new Visit(view, key));
                if (backPages.size() > 50) backPages.removeLast();
                forwardPages.clear();
            }
            // A drag on the old page ends with it, rather than dropping or clicking on the new one.
            cancelPointer();
            fields.clear();
            fieldSubmits.clear();
            unfocusField();
            pageFilterOpen = false;
            closeTransition();
        }
        view = v;
        key = k;
        scroll = 0;
    }

    /** Back (-1) or forward (1) through the pages opened, as a browser's arrows. */
    private void revisit(int dir) {
        Visit to = (dir < 0 ? backPages : forwardPages).poll();
        if (to == null) return;
        (dir < 0 ? forwardPages : backPages).push(new Visit(view, key));
        revisiting = true;
        open(to.view(), to.key());
        revisiting = false;
    }

    // -------------------------------------------------------------- playlists

    private void newPlaylist() {
        String id = cfg.createPlaylist(tr("cuemymusic.playlists.default_name", cfg.playlists.size() + 1));
        open(View.LIST, id);
        startRename(id);
    }

    private void startRename(String id) {
        CueConfig.Playlist p = cfg.playlist(id);
        if (p == null) return;
        renamingId = id;
        renameBox = new EditBox(font, 0, 0, 120, 14, Component.translatable("cuemymusic.playlists.rename"));
        renameBox.setMaxLength(48);
        renameBox.setValue(p.name());
        renameBox.moveCursorToEnd(false);
        renameBox.setHighlightPos(0);
        renameBox.setFocused(true);
        setFocused(renameBox);
    }

    /** Ends renaming, keeping the typed name if {@code keep} and it isn't blank. */
    private void finishRename(boolean keep) {
        if (renameBox == null) return;
        String name = renameBox.getValue().strip();
        if (keep && !name.isEmpty()) cfg.renamePlaylist(renamingId, name);
        renameBox = null;
        renamingId = null;
        setFocused(null);
    }

    /** Right-click menu for a song, laid out like Spotify's: playlists, liked, queue, then where to go, then removing. */
    private void openMenu(Track t, int x, int y) {
        String song = t.location().toString();
        List<MenuItem> items = new ArrayList<>();
        String exclude = view == View.LIST ? key : null;
        items.add(MenuItem.playlists(tr("cuemymusic.menu.add_to_playlist"), new PlaylistPick(exclude,
                p -> showToast(cfg.addToPlaylist(p.id(), song) ? tr("cuemymusic.playlists.added", p.name()) : tr("cuemymusic.playlists.already", p.name())),
                () -> {
                    String id = cfg.createPlaylist(tr("cuemymusic.playlists.default_name", cfg.playlists.size() + 1));
                    cfg.addToPlaylist(id, song);
                    open(View.LIST, id);
                    startRename(id);
                })));
        // Track pools are the game's music: Vanilla + FX only.
        if (mode().equals("fx") && !MusicLibrary.pools().isEmpty()) {
            items.add(new MenuItem(MenuIcon.POOL, tr("cuemymusic.menu.add_to_pool"),
                    () -> showMenu(new Menu(x, y, poolItems(x, y, pools -> addToPools(List.of(t), pools))))));
        }
        boolean liked = isLiked(t);
        items.add(new MenuItem(liked ? MenuIcon.LIKED : MenuIcon.LIKE, tr(liked ? "cuemymusic.menu.unlike" : "cuemymusic.menu.like"), () -> toggleLiked(t)));
        items.add(new MenuItem(MenuIcon.QUEUE, tr("cuemymusic.menu.queue"), () -> {
            player.enqueue(t);
            showToast(tr("cuemymusic.queue.added"));
        }));
        if (dislikable(t)) {
            boolean disliked = isDisliked(t);
            items.add(new MenuItem(disliked ? MenuIcon.DISLIKED : MenuIcon.DISLIKE,
                    tr(disliked ? "cuemymusic.menu.undislike" : "cuemymusic.menu.dislike"), () -> toggleDisliked(t)));
        }
        items.add(MenuItem.DIVIDER);
        if (radioHere()) {
            items.add(new MenuItem(MenuIcon.RADIO, tr("cuemymusic.menu.song_radio"), () -> {
                player.startRadio(t);
                open(View.RADIO, null);
            }));
        }
        if (!t.artist().isBlank() && !(view == View.ARTIST && t.artist().equals(key))) {
            items.add(new MenuItem(MenuIcon.ARTIST, tr("cuemymusic.menu.go_artist"), () -> open(View.ARTIST, t.artist())));
        }
        List<MenuItem> removing = new ArrayList<>();
        if (view == View.LIST) {
            String listId = key;
            removing.add(new MenuItem(MenuIcon.REMOVE, tr("cuemymusic.menu.remove"), () -> {
                cfg.removeFromPlaylist(listId, song);
                showToast(tr("cuemymusic.playlists.removed"));
            }));
        }
        if (view == View.POOL) {
            String pool = key;
            removing.add(new MenuItem(MenuIcon.REMOVE, tr("cuemymusic.menu.remove_from_pool"), () -> removeFromPool(List.of(t), pool)));
        }
        CuePanel panel = view == View.PANEL ? CuePanels.get(key) : panelFor(t);
        if (panel != null) {
            for (CuePanel.Action a : panel.songActions(t)) removing.add(new MenuItem(a.label(), a.run()));
            CuePanel.Action delete = panel.deleteAction(List.of(t));
            if (delete != null) removing.add(confirmDelete(delete.label(), tr("cuemymusic.playlists.delete_named", t.title()), delete.run()));
        }
        if (!removing.isEmpty()) {
            items.add(MenuItem.DIVIDER);
            items.addAll(removing);
        }
        showMenu(new Menu(x, y, items));
    }

    private void showMenu(Menu m) {
        // Not over the devices list, the shortcuts or the tour: a click there only closes them.
        if (!overlay.fire(OverlayEvent.OPEN_MENU)) return;
        menu = m;
        menuX = m.x();
        menuY = m.y();
        menuFilter = "";
        subOpen = false;
        subScroll = 0;
    }

    private static final int MENU_ROW = 18;
    private static final int MENU_DIVIDER = 7;
    private static final int MENU_PAD = 4;
    private static final int SUB_WIDTH = 160;
    private static final int SUB_ROWS = 8;
    private static final int MENU_BG = 0xFF282828;
    private static final int MENU_HOVER = 0xFF3E3E3E;
    private static final int MENU_LINE = 0xFF3A3A3A;

    /** One row of the menu or its playlist list, where it was laid out. */
    private record MenuRow(int y0, int y1, MenuItem item) {
    }

    private record MenuLayout(int x, int y, int w, int h, List<MenuRow> rows) {
        MenuRow at(double mx, double my) {
            if (mx < x || mx >= x + w) return null;
            for (MenuRow r : rows) {
                if (my >= r.y0() && my < r.y1()) return r;
            }
            return null;
        }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** The menu, at the click, moved in so it stays on screen. */
    private MenuLayout menuLayout() {
        int w = 0, h = MENU_PAD * 2;
        for (MenuItem i : menu.items()) {
            if (i.label() != null) w = Math.max(w, font.width(i.label()) + (i.pick() != null ? 18 : 0));
            h += i.label() == null ? MENU_DIVIDER : MENU_ROW;
        }
        w += 36;
        int x = Math.max(2, Math.min(menu.x(), width - w - 2)), y = Math.max(2, Math.min(menu.y(), height - h - 2));
        List<MenuRow> rows = new ArrayList<>();
        int ry = y + MENU_PAD;
        for (MenuItem i : menu.items()) {
            int rh = i.label() == null ? MENU_DIVIDER : MENU_ROW;
            rows.add(new MenuRow(ry, ry + rh, i));
            ry += rh;
        }
        return new MenuLayout(x, y, w, h, rows);
    }

    /** The playlists the menu's submenu offers, matching what's typed in its search box. */
    private List<CueConfig.Playlist> pickable(PlaylistPick pick) {
        String q = normalize(menuFilter.strip());
        return cfg.playlists.stream()
                .filter(p -> !p.id().equals(pick.exclude()))
                .filter(p -> q.isEmpty() || normalize(p.name()).contains(q))
                .toList();
    }

    /**
     * The playlist submenu beside the menu row that opened it: a search box,
     * New playlist, then the playlists, {@link #SUB_ROWS} at a time.
     */
    private MenuLayout subLayout(MenuLayout main) {
        MenuRow from = null;
        for (MenuRow r : main.rows()) {
            if (r.item().pick() != null) from = r;
        }
        if (from == null) return null;
        PlaylistPick pick = from.item().pick();
        List<CueConfig.Playlist> lists = pickable(pick);
        subScroll = Math.clamp(subScroll, 0, Math.max(0, lists.size() - SUB_ROWS));
        int shown = Math.min(SUB_ROWS, lists.size() - subScroll);
        int h = MENU_PAD * 2 + 20 + MENU_ROW + MENU_DIVIDER + Math.max(1, shown) * MENU_ROW;
        int x = main.x() + main.w() + 2;
        if (x + SUB_WIDTH > width - 2) x = main.x() - SUB_WIDTH - 2;
        int y = Math.max(2, Math.min(from.y0() - MENU_PAD, height - h - 2));
        List<MenuRow> rows = new ArrayList<>();
        int ry = y + MENU_PAD;
        rows.add(new MenuRow(ry, ry + 20, MenuItem.FIELD));
        ry += 20;
        rows.add(new MenuRow(ry, ry + MENU_ROW, new MenuItem(MenuIcon.PLUS, tr("cuemymusic.menu.new_playlist"), pick.addNew())));
        ry += MENU_ROW;
        rows.add(new MenuRow(ry, ry + MENU_DIVIDER, MenuItem.DIVIDER));
        ry += MENU_DIVIDER;
        if (lists.isEmpty()) {
            rows.add(new MenuRow(ry, ry + MENU_ROW, new MenuItem(MenuIcon.NONE, tr("cuemymusic.menu.no_playlists"), null)));
        }
        for (int i = subScroll; i < subScroll + shown; i++) {
            CueConfig.Playlist p = lists.get(i);
            rows.add(new MenuRow(ry, ry + MENU_ROW, new MenuItem(MenuIcon.NONE, p.name(), () -> pick.add().accept(p))));
            ry += MENU_ROW;
        }
        return new MenuLayout(x, y, SUB_WIDTH, h, rows);
    }

    private void drawMenu(GuiGraphicsExtractor g, int mx, int my) {
        if (menu == null) return;
        MenuLayout main = menuLayout();
        MenuLayout sub = subOpen ? subLayout(main) : null;
        // Hovering a row opens or closes the submenu; moving into the submenu keeps it open.
        MenuRow over = main.at(mx, my);
        if (over != null && over.item().label() != null && (sub == null || !sub.contains(mx, my))) {
            boolean open = over.item().pick() != null;
            if (open != subOpen) {
                subOpen = open;
                sub = open ? subLayout(main) : null;
            }
        }
        drawMenuBox(g, main);
        for (MenuRow r : main.rows()) {
            MenuItem i = r.item();
            if (i.label() == null) {
                g.fill(main.x() + 6, r.y0() + 3, main.x() + main.w() - 6, r.y0() + 4, MENU_LINE);
                continue;
            }
            boolean hover = r == over || (i.pick() != null && subOpen);
            if (hover) g.fill(main.x() + 3, r.y0(), main.x() + main.w() - 3, r.y1(), MENU_HOVER);
            menuIcon(g, i.icon(), main.x() + 9, r.y0() + 4, i.icon() == MenuIcon.LIKED ? GREEN : WHITE);
            g.text(font, i.label(), main.x() + 26, r.y0() + 5, i.icon() == MenuIcon.DELETE ? RED : WHITE, false);
            if (i.pick() != null) {
                int ax = main.x() + main.w() - 11, ay = r.y0() + 5;
                for (int k = 0; k < 4; k++) g.fill(ax + k, ay + k, ax + k + 1, ay + 8 - k, WHITE);
            }
        }
        if (sub == null) return;
        drawMenuBox(g, sub);
        MenuRow subOver = sub.at(mx, my);
        for (MenuRow r : sub.rows()) {
            MenuItem i = r.item();
            if (i == MenuItem.FIELD) {
                g.fill(sub.x() + 4, r.y0() + 1, sub.x() + sub.w() - 4, r.y1() - 2, 0xFF3A3A3A);
                searchIcon(g, sub.x() + 8, r.y0() + 5, DIM);
                boolean empty = menuFilter.isEmpty();
                String text = empty ? tr("cuemymusic.menu.find_playlist") : clip(menuFilter, sub.w() - 34);
                g.text(font, text, sub.x() + 22, r.y0() + 6, empty ? FAINT : WHITE, false);
                if (System.currentTimeMillis() / 500 % 2 == 0) {
                    int cx = sub.x() + 22 + (empty ? 0 : font.width(text));
                    g.fill(cx, r.y0() + 5, cx + 1, r.y0() + 14, WHITE);
                }
            } else if (i.label() == null) {
                g.fill(sub.x() + 6, r.y0() + 3, sub.x() + sub.w() - 6, r.y0() + 4, MENU_LINE);
            } else {
                if (r == subOver && i.action() != null) g.fill(sub.x() + 3, r.y0(), sub.x() + sub.w() - 3, r.y1(), MENU_HOVER);
                int tx = sub.x() + (i.icon() == MenuIcon.NONE ? 9 : 26);
                if (i.icon() != MenuIcon.NONE) menuIcon(g, i.icon(), sub.x() + 9, r.y0() + 4, WHITE);
                g.text(font, clip(i.label(), sub.x() + sub.w() - 8 - tx), tx, r.y0() + 5, i.action() == null ? FAINT : WHITE, false);
            }
        }
        // Where the list is when there are more playlists than fit.
        List<CueConfig.Playlist> lists = pickable(main.rows().stream().filter(r -> r.item().pick() != null).findFirst().orElseThrow().item().pick());
        if (lists.size() > SUB_ROWS) {
            int top = sub.rows().get(3).y0(), bottom = sub.y() + sub.h() - MENU_PAD, barH = bottom - top;
            int thumbH = Math.max(6, barH * SUB_ROWS / lists.size());
            int thumbY = top + (barH - thumbH) * subScroll / (lists.size() - SUB_ROWS);
            g.fill(sub.x() + sub.w() - 4, thumbY, sub.x() + sub.w() - 2, thumbY + thumbH, 0xFF6A6A6A);
        }
    }

    private static void drawMenuBox(GuiGraphicsExtractor g, MenuLayout l) {
        int x = l.x(), y = l.y(), w = l.w(), h = l.h();
        // Rounded by knocking the corners off, with a soft shadow.
        g.fill(x + 2, y + 3, x + w + 3, y + h + 3, 0x66000000);
        g.fill(x + 1, y, x + w - 1, y + h, MENU_BG);
        g.fill(x, y + 1, x + w, y + h - 1, MENU_BG);
    }

    /** A 9×9 icon for a menu row. */
    private static void menuIcon(GuiGraphicsExtractor g, MenuIcon icon, int x, int y, int color) {
        switch (icon) {
            case NONE -> {
            }
            case PLUS -> plusIcon(g, x, y, color);
            case LIKE -> heartIcon(g, x + 1, y + 2, false, color);
            case LIKED -> heartIcon(g, x + 1, y + 2, true, color);
            case DISLIKE -> dislikeIcon(g, x, y, false, color);
            case DISLIKED -> dislikeIcon(g, x, y, true, color);
            case QUEUE -> pixels(g, x, y, color, ".X.......", "XXX.XXXXX", ".X.......", ".........", "XXXXXXXXX", ".........", ".........",
                    "XXXXXXXXX", ".........");
            case PLAY -> pixels(g, x, y + 1, color, "XX.......", "XXXX.....", "XXXXXX...", "XXXXXXXX.", "XXXXXX...", "XXXX.....",
                    "XX.......");
            // A dot sending out waves.
            case RADIO -> pixels(g, x, y, color, ".X.....X.", "X..X.X..X", "X.X...X.X", "X.X.X.X.X", "X.X...X.X", "X..X.X..X",
                    ".X.....X.", "....X....", "...XXX...");
            // Two notes: a place's music.
            case POOL -> pixels(g, x, y, color, "...XXXXXX", "...X....X", "...X....X", "...X....X", ".XXX..XXX", "XXXX.XXXX",
                    ".XX...XX.");
            case RESET -> pixels(g, x, y, color, "..XXXX.X.", ".X....XX.", "X....XXX.", "X........", "X.......X", "X.......X",
                    ".X.....X.", "..XXXXX..");
            case ARTIST -> pixels(g, x, y, color, "...XXX...", "..X...X..", "..X...X..", "..X...X..", "...XXX...", ".........",
                    ".XXXXXXX.", "X.......X", "X.......X");
            case REMOVE -> pixels(g, x, y, color, "..XXXXX..", ".X.....X.", "X.......X", "X.......X", "X.XXXXX.X", "X.......X",
                    "X.......X", ".X.....X.", "..XXXXX..");
            case DELETE -> pixels(g, x, y, RED, "...XXX...", "XXXXXXXXX", ".X.....X.", ".X.X.X.X.", ".X.X.X.X.", ".X.X.X.X.",
                    ".X.X.X.X.", ".X.....X.", "..XXXXX..");
        }
    }

    private static void pixels(GuiGraphicsExtractor g, int x, int y, int color, String... rows) {
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
                if (rows[r].charAt(c) == 'X') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
            }
        }
    }

    /** A click while the menu is open: runs the row under it, or opens the playlist submenu. Anywhere else closes it. */
    private void menuClicked(double mx, double my) {
        MenuLayout main = menuLayout();
        MenuLayout sub = subOpen ? subLayout(main) : null;
        if (sub != null && sub.contains(mx, my)) {
            MenuRow r = sub.at(mx, my);
            if (r != null && r.item().action() != null && r.item() != MenuItem.FIELD) {
                closeMenu();
                r.item().action().run();
            }
            return;
        }
        MenuRow r = main.at(mx, my);
        if (r == null) {
            closeMenu();
            return;
        }
        if (r.item().pick() != null) {
            subOpen = true;
        } else if (r.item().action() != null) {
            closeMenu();
            r.item().action().run();
        }
    }

    /** Typing while the menu is open searches its playlists. */
    private boolean menuTyped(CharacterEvent event) {
        if (menuLayout().rows().stream().noneMatch(r -> r.item().pick() != null) || !event.isAllowedChatCharacter()) return false;
        subOpen = true;
        menuFilter += event.codepointAsString();
        subScroll = 0;
        return true;
    }

    /** Scrolls the playlist submenu when the wheel is over it. */
    private boolean menuScrolled(double mx, double my, double amount) {
        MenuLayout sub = subOpen ? subLayout(menuLayout()) : null;
        if (sub == null || !sub.contains(mx, my)) return false;
        subScroll -= (int) Math.signum(amount);
        return true;
    }

    // ----------------------------------------------------------------- center

    private void drawCenter(GuiGraphicsExtractor g, int mx, int my) {
        int x0 = centerX0, y0 = centerY0, x1 = centerX1, y1 = centerY1;
        shownTracks = List.of();
        int hitsFrom = nextHits.size(), dragsFrom = nextDrags.size(), fieldsFrom = nextFieldHits.size();
        g.fill(x0, y0, x1, y1, PANEL);
        g.enableScissor(x0, y0, x1, y1);
        int contentTop = y0 - (int) scroll;
        PackInfo pack = view == View.PACK ? MusicLibrary.pack(key) : null;
        if (view == View.PACK && pack == null) view = View.PLAYLIST;
        CuePanel panel = view == View.PANEL ? CuePanels.get(key) : null;
        if (view == View.PANEL && panel == null) view = View.PLAYLIST;
        int contentBottom = switch (view) {
            case SETTINGS -> drawSettings(g, x0, contentTop, x1, mx, my);
            case STATS -> drawStats(g, x0, contentTop, x1, mx, my);
            case SEARCH -> drawSearch(g, x0, contentTop, x1, mx, my);
            case RADIO -> drawRadio(g, x0, contentTop, x1, mx, my);
            case LYRICS -> drawLyrics(g, x0, contentTop, x1, mx, my);
            case PANEL -> {
                Canvas canvas = new Canvas(g, x0, contentTop, x1, mx, my);
                panelField = null;
                try {
                    panel.draw(canvas);
                } catch (RuntimeException e) {
                    org.slf4j.LoggerFactory.getLogger("cuemymusic").error("The {} panel failed to draw", panel.id(), e);
                    view = View.PLAYLIST;
                }
                yield canvas.y + 8;
            }
            case ARTIST -> drawTrackPage(g, x0, contentTop, x1, mx, my, "artist:" + key, Modes.only(MusicLibrary.songsBy(key)),
                    artistArt(key), tr("cuemymusic.artist"),
                    key, null, artistColor(key));
            case PACK -> drawTrackPage(g, x0, contentTop, x1, mx, my, "pack:" + key, Modes.only(MusicLibrary.byPack(key)), pack.art(),
                    tr("cuemymusic.pack"), pack.name(), pack.author(), PackNames.gradient(pack.name())[1]);
            case PLAYLIST -> drawTrackPage(g, x0, contentTop, x1, mx, my, CuePlayer.ALL, gameMusicShown(), PLAYLIST_ART,
                    tr("cuemymusic.playlist"), tr("cuemymusic.playlist.title"), null, 0xFF1E3A2A);
            case LIKED -> drawTrackPage(g, x0, contentTop, x1, mx, my, "liked", liked(), LIKED_ART,
                    tr("cuemymusic.playlist"), tr("cuemymusic.liked.title"), null, 0xFF3A2E6E);
            case DISLIKED -> drawTrackPage(g, x0, contentTop, x1, mx, my, "disliked", disliked(), DISLIKED_ART,
                    tr("cuemymusic.playlist"), tr("cuemymusic.disliked.title"), tr("cuemymusic.disliked.byline"), 0xFF4A2424);
            case POOL -> {
                Identifier p = key == null ? null : Identifier.tryParse(key);
                if (p == null || !MusicLibrary.pools().contains(p)) {
                    view = View.PLAYLIST;
                    yield contentTop;
                }
                yield drawTrackPage(g, x0, contentTop, x1, mx, my, "pool:" + key, poolTracks(p), poolArt(p), tr("cuemymusic.library.kind.pool"),
                        poolName(p), tr(cfg.poolEdit(key).isEmpty() ? "cuemymusic.pool.byline" : "cuemymusic.pool.byline_edited"),
                        0xFF24384A);
            }
            case LIST -> {
                CueConfig.Playlist p = cfg.playlist(key);
                if (p == null) {
                    view = View.PLAYLIST;
                    yield contentTop;
                }
                yield drawTrackPage(g, x0, contentTop, x1, mx, my, "list:" + p.id(), Modes.only(MusicLibrary.tracks(p.songs())),
                        Art.initials(p.name()), tr("cuemymusic.playlist"), p.name(), null, PackNames.gradient(p.name())[1]);
            }
        };
        g.disableScissor();
        if (view == View.LYRICS) lyricsClose(g, x1, mx, my);
        clipToCenter(hitsFrom, dragsFrom, fieldsFrom);
        scrollMax = Math.max(0, contentBottom + (int) scroll - y1 + 8);
        scroll = Math.clamp(scroll, 0, scrollMax);
    }

    /**
     * Cuts what the centre panel just made clickable down to the part on
     * screen, so something scrolled under the bottom bar, say, can't be clicked
     * through it. Takes the hits, drags and text fields from these indexes on.
     */
    private void clipToCenter(int hitsFrom, int dragsFrom, int fieldsFrom) {
        int cx0 = centerX0, cy0 = centerY0, cx1 = centerX1, cy1 = centerY1;
        for (int i = nextHits.size() - 1; i >= hitsFrom; i--) {
            Hit h = nextHits.get(i);
            int x0 = Math.max(h.x0(), cx0), y0 = Math.max(h.y0(), cy0), x1 = Math.min(h.x1(), cx1), y1 = Math.min(h.y1(), cy1);
            if (x0 >= x1 || y0 >= y1) nextHits.remove(i);
            else nextHits.set(i, new Hit(x0, y0, x1, y1, h.click()));
        }
        for (int i = nextDrags.size() - 1; i >= dragsFrom; i--) {
            Drag d = nextDrags.get(i);
            nextDrags.set(i, new Drag(d.x0(), d.y0(), d.x1(), d.y1(), d.vertical(), d.onFraction(), d.onRelease(),
                    Math.max(d.clipX0(), cx0), Math.max(d.clipY0(), cy0), Math.min(d.clipX1(), cx1), Math.min(d.clipY1(), cy1)));
        }
        for (int i = nextFieldHits.size() - 1; i >= fieldsFrom; i--) {
            FieldHit f = nextFieldHits.get(i);
            int x0 = Math.max(f.x0(), cx0), y0 = Math.max(f.y0(), cy0), x1 = Math.min(f.x1(), cx1), y1 = Math.min(f.y1(), cy1);
            if (x0 >= x1 || y0 >= y1) nextFieldHits.remove(i);
            else nextFieldHits.set(i, new FieldHit(x0, y0, x1, y1, f.key(), f.order()));
        }
    }

    /** A list of songs. {@code listKey} names it to the player, so its big button knows when it's the one playing. */
    private int drawTrackPage(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, String listKey, List<Track> unsorted,
            Art art, String kind, String title, String byline, int color) {
        double total = unsorted.stream().mapToDouble(t -> Double.isNaN(t.seconds()) ? 0 : t.seconds()).sum();
        String summary = unsorted.size() == 1 ? tr("cuemymusic.page.summary_one", longDuration(total)) : tr("cuemymusic.page.summary", unsorted.size(), longDuration(total));
        if (byline != null) summary = tr("cuemymusic.page.byline", byline, summary);
        y = drawHeader(g, x0, y, x1, art, kind, title, summary, color);
        return drawTrackList(g, x0, y, x1, mx, my, listKey, unsorted);
    }

    /** What's typed in the page's search box, or "" when it's closed. */
    private String pageFilter() {
        EditBox box = fields.get(PAGE_FILTER);
        return pageFilterOpen && box != null ? box.getValue() : "";
    }

    /**
     * The page's search, between {@code left} and {@code right}: a magnifier, or once clicked,
     * a box that filters the songs shown as you type. It closes when it's empty
     * and you click elsewhere or press Esc.
     */
    private void drawPageFilter(GuiGraphicsExtractor g, int left, int right, int y, int mx, int my) {
        if (!pageFilterOpen) {
            int ix = right - 10;
            if (audit != null) audit.box("Search this page", ix - 1, y + 4, right + 1, y + 16);
            boolean hover = mx >= ix - 3 && mx < right + 3 && my >= y && my < y + 18;
            searchIcon(g, ix, y + 5, hover ? WHITE : DIM);
            nextHits.add(new Hit(ix - 3, y, right + 3, y + 18, () -> {
                pageFilterOpen = true;
                focusPageFilter = true;
            }));
            return;
        }
        // As wide as fits between the toolbar's other buttons, up to 140.
        int w = Math.min(140, right - left);
        if (w < 40) {
            pageFilterOpen = false;
            return;
        }
        Canvas c = new Canvas(g, right - w - Canvas.PAD, y, right + Canvas.PAD, mx, my);
        c.textField(PAGE_FILTER, Component.translatable("cuemymusic.page.filter"), w, text -> unfocusField());
        EditBox box = fields.get(PAGE_FILTER);
        if (focusPageFilter) {
            focusPageFilter = false;
            unfocusField();
            focusedField = box;
            box.setFocused(true);
            setFocused(box);
        } else if (box != focusedField && box.getValue().isEmpty()) {
            pageFilterOpen = false;
        }
    }

    /** A page's header: art, kind, big title, and a summary line. Returns the y below it. */
    private int drawHeader(GuiGraphicsExtractor g, int x0, int y, int x1, Art art, String kind, String title, String summary,
            int color) {
        int headerH = 70;
        g.fillGradient(x0, y, x1, y + headerH, color, PANEL);
        art(g, art, x0 + 10, y + 12, 48);
        int tx = x0 + 66;
        if (audit != null) {
            audit.kind = kind;
            audit.title = title;
            audit.summary = summary;
        }
        g.text(font, kind, tx, y + 14, WHITE, false);
        if (view == View.LIST && renameBox != null) {
            // Renaming: the name box sits where the title was.
            renameBox.setX(tx);
            renameBox.setY(y + 27);
            renameBox.setWidth(Math.max(60, x1 - tx - 12));
        } else {
            bigText(g, clip("heading", title, (x1 - tx - 8) / 2), tx, y + 26, 2, WHITE);
            if (view == View.LIST) {
                String id = key;
                nextHits.add(new Hit(tx, Math.max(y + 24, centerY0), x1 - 8, y + 44, () -> startRename(id)));
            }
        }
        g.text(font, clip(summary, x1 - tx - 8), tx, y + 48, DIM, false);
        return y + headerH;
    }

    /** The big play button, add all to queue, the column headings, and the songs. Returns the y below them. */
    private int drawTrackList(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, String listKey, List<Track> unsorted) {
        String filter = pageFilter();
        List<String> filterTerms = terms(filter);
        List<Track> tracks = sorted(unsorted).stream()
                .filter(t -> filterTerms.isEmpty() || matches(normalize(t.title() + " " + t.artist() + " " + t.album()), filterTerms))
                .toList();
        int toolRight = x1 - 10;
        nextShownListKey = listKey;
        nextShownList = tracks;

        // Big play button for the whole list: pauses and resumes it once it's the one playing.
        int pb = 18;
        boolean thisList = player.current() != null && player.isPlayingList(listKey);
        roundButton(g, x0 + 10, y + 6, pb, GREEN);
        if (thisList && player.isPlaying()) pauseIcon(g, x0 + 10 + 6, y + 6 + 5, 8, BLACK);
        else playIcon(g, x0 + 10 + 7, y + 6 + 5, 8, BLACK);
        nextHits.add(new Hit(x0 + 10, y + 6, x0 + 10 + pb, y + 6 + pb, () -> {
            if (thisList) player.togglePause();
            else player.playAll(listKey, tracks);
        }));
        // Shuffle, beside it as on Spotify: green while on.
        int sx = x0 + 10 + pb + 9, sy = y + 6 + 5;
        shuffleIcon(g, sx, sy, player.shuffle() ? GREEN : hoverColor(sx - 3, y + 6, 15, pb, mx, my));
        if (player.shuffle()) g.fill(sx + 4, sy + 10, sx + 6, sy + 11, GREEN);
        nextHits.add(new Hit(sx - 3, y + 6, sx + 12, y + 6 + pb, this::toggleShuffle));
        // A playlist's Rename and Delete are in its "..." menu, as on Spotify, which leaves the toolbar room.
        if (view == View.LIST && cfg.playlist(key) != null) {
            CueConfig.Playlist p = cfg.playlist(key);
            int dx = x1 - 22, ay = y + 6;
            boolean hover = mx >= dx && mx < dx + 14 && my >= ay && my < ay + 18;
            if (audit != null) audit.box("Playlist menu", dx, ay, dx + 14, ay + 18);
            for (int i = 0; i < 3; i++) g.fill(dx + 2 + i * 4, ay + 8, dx + 4 + i * 4, ay + 10, hover ? WHITE : DIM);
            nextHits.add(new Hit(dx, ay, dx + 14, ay + 18,
                    () -> showMenu(new Menu(dx, ay + 18, listMenu("list:" + p.id(), Modes.only(MusicLibrary.tracks(p.songs())), p)))));
            toolRight = dx - 8;
        }
        // A track pool you've changed can be put back as the game has it; that takes a second click.
        if (view == View.POOL && !cfg.poolEdit(key).isEmpty()) {
            String pool = key;
            boolean armed = System.currentTimeMillis() < resetArmedUntil;
            String reset = tr(armed ? "cuemymusic.pool.reset_confirm" : "cuemymusic.pool.reset");
            int rx = x1 - 10 - font.width(reset), ay = y + 11;
            toolRight = rx - 14;
            boolean hover = mx >= rx - 2 && mx < x1 - 8 && my >= ay - 3 && my < ay + 11;
            g.text(font, reset, rx, ay, armed ? RED : hover ? WHITE : DIM, false);
            if (audit != null) audit.box(reset, rx, ay, rx + font.width(reset), ay + 9);
            nextHits.add(new Hit(rx - 2, ay - 3, x1 - 8, ay + 11, () -> {
                if (System.currentTimeMillis() < resetArmedUntil) {
                    resetArmedUntil = 0;
                    resetPool(pool);
                } else {
                    resetArmedUntil = System.currentTimeMillis() + 3000;
                }
            }));
        }
        // Add the whole list to the queue, in the order shown.
        int toolLeft = x0 + 10 + pb + 21;
        boolean mixMode = false;
        if (!tracks.isEmpty()) {
            int qx = toolLeft + 10, qy = y + 6;
            String label = tr("cuemymusic.queue.add_all");
            int qw = 13 + font.width(label);
            // Mix: shows the transitions in place of the list, once two songs next to each other can blend.
            boolean canMix = false;
            for (int i = 0; i + 1 < tracks.size() && !canMix; i++) canMix = blends(tracks, i);
            // Shown as a mix while it can be, as last left; saved, so it stays a mix next time.
            mixMode = canMix && cfg.isMixPage(listKey);
            String mixLabel = tr("cuemymusic.mix.open");
            int mixW = canMix ? 14 + font.width(mixLabel) + 12 : 0;
            // Sync: a playlist downloaded from a link catches up with it.
            boolean linked = DownloadsPanel.isSynced(listKey);
            boolean busy = linked && DownloadsPanel.syncing();
            String syncLabel = tr(busy ? "cuemymusic.option.sync.running" : "cuemymusic.playlist.sync");
            int syncW = linked ? 14 + font.width(syncLabel) + 12 : 0;
            // Too narrow for the words: Add all to queue is just its +, so nothing runs into the search.
            if (qx + qw + mixW + syncW > toolRight - 20) {
                label = "";
                qw = 9;
            }
            int chipsRight = qx + qw + mixW + syncW;
            // Without room for an open search box, it takes these buttons' place until it closes.
            if (!pageFilterOpen || toolRight - chipsRight - 12 >= 100) {
                boolean qHover = mx >= qx - 2 && mx < qx + qw + 2 && my >= qy && my < qy + pb;
                if (audit != null) audit.box(tr("cuemymusic.queue.add_all"), qx, qy, qx + qw, qy + pb);
                plusIcon(g, qx, qy + 5, qHover ? WHITE : DIM);
                g.text(font, label, qx + 13, qy + 6, qHover ? WHITE : DIM, false);
                nextHits.add(new Hit(qx - 2, qy, qx + qw + 2, qy + pb, () -> {
                    player.enqueueAll(tracks);
                    showToast(tr(tracks.size() == 1 ? "cuemymusic.queue.added_all_one" : "cuemymusic.queue.added_all", tracks.size()));
                }));
                toolLeft = qx + qw;
                if (canMix) {
                    toolLeft += 14 + chip(g, qx + qw + 14, qy + 3, mixLabel, mixMode, mx, my, () -> {
                        cfg.setMixPage(listKey, !cfg.isMixPage(listKey));
                        closeTransition();
                        clearSelection();
                        scroll = 0;
                    });
                }
                if (linked) {
                    toolLeft += 14 + chip(g, toolLeft + 14, qy + 3, syncLabel, busy, mx, my, () -> {
                        if (DownloadsPanel.syncing()) return;
                        DownloadsPanel.syncNow(listKey);
                        showToast(tr("cuemymusic.playlist.sync.started", cfg.playlist(listKey).name()));
                    });
                }
            }
        }
        // All game music narrows to one of the game's music pools.
        if (CuePlayer.ALL.equals(listKey) && !MusicLibrary.pools().isEmpty()) {
            String poolLabel = (gamePool == null ? tr("cuemymusic.pool.all") : poolName(gamePool)) + " \u25BC";
            int px = toolLeft + 12, py = y + 9;
            toolLeft = px + chip(g, px, py, poolLabel, gamePool != null, mx, my, () -> openPoolMenu(px, py + 15));
        }
        // An add-on page with a box of its own, as Downloads' filter, has no second search for its songs.
        if (view != View.PANEL || panelField == null) drawPageFilter(g, toolLeft + 12, toolRight, y + 6, mx, my);
        y += pb + 12;
        if (mixMode) {
            mixTracks = tracks;
            mixEdit = -1;
            for (int i = 0; mixFrom != null && i + 1 < tracks.size(); i++) {
                if (id(tracks.get(i)).equals(mixFrom) && id(tracks.get(i + 1)).equals(mixTo) && blends(i)) {
                    mixEdit = i;
                    break;
                }
            }
            if (mixEdit < 0 && mixFrom != null) closeTransition();
            return mixEdit >= 0 ? drawTransitionEditor(g, x0, y, x1, mx, my, listKey) : drawMix(g, x0, y, x1, mx, my, listKey);
        }

        // Column headings; title, album and time sort.
        boolean showAlbum = x1 - x0 > 260;
        int colTitle = x0 + 26;
        int colAlbum = x0 + (x1 - x0) * 55 / 100;
        int colTime = x1 - 10;
        g.text(font, "#", x0 + 10, y, DIM, false);
        heading(g, tr("cuemymusic.column.title"), colTitle, y, Sort.TITLE, mx, my);
        if (showAlbum) heading(g, tr("cuemymusic.column.album"), colAlbum, y, Sort.ALBUM, mx, my);
        boolean timeHover = mx >= colTime - 18 && mx < colTime + 2 && my >= y - 2 && my < y + 10;
        clockIcon(g, colTime - 7, y, sort == Sort.TIME ? GREEN : timeHover ? WHITE : DIM);
        if (sort == Sort.TIME) arrow(g, colTime - 15, y + 1, ascending, GREEN);
        nextHits.add(new Hit(colTime - 18, y - 2, colTime + 2, y + 10, () -> cycleSort(Sort.TIME)));
        y += 11;
        g.fill(x0 + 8, y, x1 - 8, y + 1, 0xFF2A2A2A);
        y += 4;
        if (tracks.isEmpty() && !filterTerms.isEmpty()) {
            g.text(font, clip(tr("cuemymusic.page.filter_none", filter.strip()), x1 - x0 - 20), x0 + 10, y + 6, DIM, false);
            y += 20;
        }

        shownTracks = tracks;
        shownTop = y;
        Track current = player.current();
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            int index = i;
            boolean visible = y + ROW > centerY0 && y < centerY1;
            if (visible) {
                boolean hover = mx >= x0 && mx < x1 && my >= y && my < y + ROW && my >= centerY0 && my < centerY1;
                boolean isCurrent = t.equals(current);
                boolean isSelected = selected.contains(t.location().toString());
                if (isSelected) g.fill(x0 + 4, y, x1 - 4, y + ROW, hover ? 0xFF3A4A40 : 0xFF2C3A31);
                else if (hover) g.fill(x0 + 4, y, x1 - 4, y + ROW, ROW_HOVER);
                if (isCurrent && player.isPlaying()) equalizerIcon(g, x0 + 9, y + 6, GREEN);
                else g.text(font, Integer.toString(i + 1), x0 + 10, y + 6, isCurrent ? GREEN : DIM, false);
                art(g, t.art(), colTitle, y + 2, 16);
                int textX = colTitle + 20;
                int titleW = (showAlbum ? colAlbum - 6 : colTime - 60) - textX;
                boolean disliked = isDisliked(t);
                g.text(font, clip(t.title(), titleW), textX, y + 2, isCurrent ? GREEN : disliked ? FAINT : WHITE, false);
                g.text(font, clip(t.artist(), titleW), textX, y + 11, DIM, false);
                // Stops short of the dislike, heart and + when they show.
                int albumEnd = hover || disliked ? colTime - 76 : isLiked(t) ? colTime - 60 : colTime - 48;
                if (showAlbum) g.text(font, clip(t.album(), albumEnd - colAlbum), colAlbum, y + 6, DIM, false);
                String len = Double.isNaN(t.seconds()) ? "-:--" : time(t.seconds());
                g.text(font, len, colTime - font.width(len), y + 6, DIM, false);
                int top = Math.max(y, centerY0), bottom = Math.min(y + ROW, centerY1);
                nextHits.add(new Hit(x0, top, x1, bottom, () -> rowClick(listKey, tracks, index)));
                nextRowHits.add(new RowHit(x0, top, x1, bottom, t, index));
                // Like: always shown once liked, otherwise on hover, left of add to queue.
                boolean liked = isLiked(t);
                // Dislike: always shown once disliked, otherwise on hover, left of the heart. Only for songs the mode can pick.
                if ((hover || disliked) && dislikable(t)) {
                    int dx = colTime - 72, dy = y + 5;
                    boolean dislikeHover = hover && mx >= dx - 2 && mx < dx + 11 && my >= dy - 2 && my < dy + 11;
                    dislikeIcon(g, dx, dy, disliked, disliked ? RED : dislikeHover ? WHITE : DIM);
                    if (hover) nextHits.add(new Hit(dx - 2, Math.max(dy - 2, centerY0), dx + 11, Math.min(dy + 11, centerY1),
                            () -> toggleDisliked(t)));
                }
                if (hover || liked) {
                    int hx = colTime - 56, hy = y + 6;
                    boolean heartHover = hover && mx >= hx - 2 && mx < hx + 9 && my >= hy - 2 && my < hy + 8;
                    heartIcon(g, hx, hy, liked, liked ? GREEN : heartHover ? WHITE : DIM);
                    if (hover) nextHits.add(new Hit(hx - 2, Math.max(hy - 2, centerY0), hx + 9, Math.min(hy + 8, centerY1),
                            () -> toggleLiked(t)));
                }
                if (hover) {
                    // Add to queue, just left of the length.
                    int px = colTime - 40, py = y + 4;
                    boolean plusHover = mx >= px - 2 && mx < px + 11 && my >= py - 2 && my < py + 11;
                    plusIcon(g, px, py, plusHover ? WHITE : DIM);
                    nextHits.add(new Hit(px - 2, Math.max(py - 2, centerY0), px + 11, Math.min(py + 11, centerY1), () -> {
                        player.enqueue(t);
                        showToast(tr("cuemymusic.queue.added"));
                    }));
                }
            }
            y += ROW;
        }
        nextRowsEnd = nextHits.size();
        if (tracks.isEmpty() && (view == View.LIKED || view == View.LIST || view == View.DISLIKED)) {
            // Songs the mode leaves out aren't gone: say where they are.
            CueConfig.Playlist p = view == View.LIST ? cfg.playlist(key) : null;
            int hidden = (view == View.LIKED ? MusicLibrary.liked(cfg.liked)
                    : MusicLibrary.tracks(view == View.DISLIKED ? cfg.disliked : p != null ? p.songs() : List.of())).size();
            Component hint = hidden > 0
                    ? Component.translatable("cuemymusic.page.other_mode", hidden,
                            tr(mode().equals("addons") ? "cuemymusic.mode.fx" : "cuemymusic.mode.addons"))
                    : view == View.LIKED ? Component.translatable("cuemymusic.liked.empty")
                    : view == View.DISLIKED ? Component.translatable("cuemymusic.disliked.empty")
                    : Component.translatable("cuemymusic.playlists.empty");
            g.textWithWordWrap(font, hint, x0 + 10, y + 4, x1 - x0 - 20, DIM, false);
            y += font.wordWrapHeight(hint, x1 - x0 - 20) + 4;
        }
        if (view == View.LIST && filter.isEmpty()) y = drawPlaylistFinder(g, x0, y + 10, x1, mx, my, key);
        return y + 8;
    }

    private static final String PLAYLIST_FIND = "playlist_find";

    /** As on Spotify, under a playlist's songs: search the library for more, with Add on each song found. */
    private int drawPlaylistFinder(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, String playlistId) {
        Canvas c = new Canvas(g, x0, y, x1, mx, my);
        c.heading(tr("cuemymusic.playlists.find"));
        String typed = c.textField(PLAYLIST_FIND, Component.translatable("cuemymusic.search.hint"), Math.min(220, c.right() - c.left()),
                text -> unfocusField());
        c.space(c.buttonHeight() + 8);
        if (typed.isBlank()) return c.y;
        CueConfig.Playlist list = cfg.playlist(playlistId);
        List<Track> found = searchSongs(typed).stream().filter(t -> list == null || !list.songs().contains(id(t))).toList();
        if (found.isEmpty()) {
            c.text(Component.translatable("cuemymusic.search.none", typed.strip()), DIM);
            return c.y;
        }
        int left = c.left(), right = c.right(), ry = c.y;
        for (Track t : found.subList(0, Math.min(20, found.size()))) {
            boolean hover = mx >= x0 && mx < x1 && my >= ry && my < ry + ROW && my >= centerY0 && my < centerY1;
            if (hover) g.fill(x0 + 4, ry, x1 - 4, ry + ROW, ROW_HOVER);
            String add = tr("cuemymusic.playlists.add");
            int aw = font.width(add) + 12;
            queueRow(g, t, left, ry, right - left - aw - 8, WHITE, t.artist());
            chip(g, right - aw, ry + 3, add, false, mx, my, () -> {
                if (cfg.addToPlaylist(playlistId, id(t))) showToast(tr("cuemymusic.playlists.added", cfg.playlist(playlistId).name()));
            });
            ry += ROW;
        }
        return ry;
    }

    private List<Track> liked() {
        return Modes.only(MusicLibrary.liked(cfg.liked));
    }

    private List<Track> disliked() {
        return Modes.only(MusicLibrary.tracks(cfg.disliked));
    }

    /**
     * Dislike is for the game's own music, which the game picks for you: one disliked isn't picked
     * again. Your own songs only play when you pick them. One disliked before can still be undone.
     */
    private boolean dislikable(Track t) {
        return Modes.allows(t) && (MusicLibrary.isGameMusic(t) || isDisliked(t));
    }

    private boolean isDisliked(Track t) {
        return cfg.isDisliked(t.location().toString());
    }

    private void toggleDisliked(Track t) {
        showToast(tr(player.toggleDisliked(t) ? "cuemymusic.disliked.added" : "cuemymusic.disliked.removed"));
    }

    private boolean isLiked(Track t) {
        return cfg.isLiked(t.location().toString());
    }

    private void toggleLiked(Track t) {
        boolean was = isLiked(t);
        cfg.toggleLiked(t.location().toString());
        showToast(tr(was ? "cuemymusic.liked.removed" : "cuemymusic.liked.added"));
    }

    private void heading(GuiGraphicsExtractor g, String label, int x, int y, Sort column, int mx, int my) {
        int w = font.width(label);
        boolean hover = mx >= x - 2 && mx < x + w + 10 && my >= y - 2 && my < y + 10;
        boolean active = sort == column;
        g.text(font, label, x, y, active ? GREEN : hover ? WHITE : DIM, false);
        if (active) arrow(g, x + w + 3, y + 1, ascending, GREEN);
        nextHits.add(new Hit(x - 2, y - 2, x + w + 10, y + 10, () -> cycleSort(column)));
    }

    private void cycleSort(Sort column) {
        if (sort != column) {
            sort = column;
            ascending = true;
        } else if (ascending) {
            ascending = false;
        } else {
            sort = Sort.NONE;
        }
    }

    private List<Track> sorted(List<Track> tracks) {
        Comparator<Track> by = switch (sort) {
            case NONE -> null;
            case TITLE -> Comparator.comparing(t -> t.title().toLowerCase());
            case ALBUM -> Comparator.comparing(t -> t.album().toLowerCase());
            case TIME -> Comparator.comparingDouble(t -> Double.isNaN(t.seconds()) ? Double.MAX_VALUE : t.seconds());
        };
        if (by == null) return tracks;
        // Stable sort, so tracks with the same album keep their listed order.
        return tracks.stream().sorted(ascending ? by : by.reversed()).toList();
    }

    // ------------------------------------------------------------------ pools

    /** The music pool All game music is narrowed to, or null for all of it. Kept while the game runs. */
    private static Identifier gamePool;
    /** The usual order of the game's own pools in the menu; biomes come after, under their dimension. */
    private static final List<String> POOL_ORDER = List.of("music.menu", "music.game", "music.creative", "music.under_water",
            "music.end", "music.dragon", "music.credits");

    private List<Track> gameMusicShown() {
        List<Track> all = MusicLibrary.gameMusic();
        if (gamePool == null) return all;
        if (!MusicLibrary.pools().contains(gamePool)) {
            gamePool = null;
            return all;
        }
        return all.stream().filter(t -> MusicLibrary.inPool(t, gamePool)).toList();
    }

    /** A pool's name: the biome's own for biome music, otherwise the player's ("Survival" for music.game). */
    private static String poolName(Identifier pool) {
        String path = pool.getPath();
        for (String place : List.of("music.overworld.", "music.nether.")) {
            if (path.startsWith(place)) {
                String biome = path.substring(place.length());
                String key = "biome." + pool.getNamespace() + "." + biome;
                return Language.getInstance().has(key) ? tr(key) : words(biome);
            }
        }
        String rest = path.startsWith("music.") ? path.substring("music.".length()) : path;
        String key = "cuemymusic.pool." + rest;
        return Language.getInstance().has(key) ? tr(key) : words(rest);
    }

    /** "cherry_grove" as "Cherry Grove". */
    private static String words(String id) {
        StringBuilder out = new StringBuilder();
        for (String w : id.split("[._/]+")) {
            if (w.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return out.toString();
    }

    private void setGamePool(Identifier pool) {
        gamePool = pool;
        scroll = 0;
        clearSelection();
    }

    /** The pool drop-down: all, the game's own pools, then the overworld's and the nether's biomes, each a list of its own. */
    private void openPoolMenu(int x, int y) {
        List<MenuItem> items = new ArrayList<>();
        items.add(new MenuItem(tr("cuemymusic.pool.all"), () -> setGamePool(null)));
        items.add(MenuItem.DIVIDER);
        items.addAll(poolItems(x, y, pools -> setGamePool(pools.getFirst())));
        showMenu(new Menu(x, y, items));
    }

    /** The game's pools in order: its own (the menu, Survival, Creative...), then the overworld's biomes, then the nether's. */
    private static List<Identifier> sortedPools() {
        // Only places the game plays music in: a pool only an add-on's page plays, such as Downloads, isn't one.
        List<Track> game = MusicLibrary.gameMusic();
        List<Identifier> pools = new ArrayList<>(MusicLibrary.pools().stream()
                .filter(p -> game.stream().anyMatch(t -> MusicLibrary.inPool(t, p))).toList());
        pools.sort(java.util.Comparator.comparingInt((Identifier p) -> {
            if (p.getPath().startsWith("music.overworld.")) return POOL_ORDER.size() + 1;
            if (p.getPath().startsWith("music.nether.")) return POOL_ORDER.size() + 2;
            int i = POOL_ORDER.indexOf(p.getPath());
            return i < 0 ? POOL_ORDER.size() : i;
        }).thenComparing(CueScreen::poolName));
        return pools;
    }

    /**
     * A menu's rows for the pools: the game's own, then the overworld's and the
     * nether's biomes, each a menu of its own. {@code pick} gets the pools a row stands for.
     */
    private List<MenuItem> poolItems(int x, int y, java.util.function.Consumer<List<Identifier>> pick) {
        List<MenuItem> items = new ArrayList<>();
        List<Identifier> overworld = new ArrayList<>(), nether = new ArrayList<>();
        for (Identifier p : sortedPools()) {
            if (p.getPath().startsWith("music.overworld.")) overworld.add(p);
            else if (p.getPath().startsWith("music.nether.")) nether.add(p);
            else items.add(new MenuItem(poolName(p), () -> pick.accept(List.of(p))));
        }
        if (!overworld.isEmpty() || !nether.isEmpty()) items.add(MenuItem.DIVIDER);
        if (!overworld.isEmpty()) {
            items.add(new MenuItem(tr("cuemymusic.pool.overworld"), () -> showMenu(new Menu(x, y, biomeItems(overworld, pick)))));
        }
        if (!nether.isEmpty()) {
            items.add(new MenuItem(tr("cuemymusic.pool.nether"), () -> showMenu(new Menu(x, y, biomeItems(nether, pick)))));
        }
        return items;
    }

    /** A track pool's picture: the block of the place it plays in, or its initials for a place without one. */
    private Art poolArt(Identifier pool) {
        String path = pool.getPath();
        String biome = path.substring(path.lastIndexOf('.') + 1);
        String block = POOL_BLOCKS.getOrDefault(path, POOL_BLOCKS.get(biome));
        if (block == null) return Art.initials(poolName(pool));
        Identifier id = Identifier.withDefaultNamespace("textures/block/" + block + ".png");
        boolean exists = TEXTURE_EXISTS.computeIfAbsent(id, i -> minecraft.getResourceManager().getResource(i).isPresent());
        if (!exists) return Art.initials(poolName(pool));
        int height = SHEET_HEIGHTS.computeIfAbsent(id, this::pngHeight);
        return height > 16 ? new Art.Sheet(id, height) : Art.block("block/" + block);
    }

    /** The height of the PNG {@code id}, from its header; a block animated with frames is taller than it is wide. */
    private int pngHeight(Identifier id) {
        try (java.io.DataInputStream in = new java.io.DataInputStream(minecraft.getResourceManager().getResourceOrThrow(id).open())) {
            in.skipNBytes(20);
            return in.readInt();
        } catch (java.io.IOException e) {
            return 16;
        }
    }

    /** A track pool's songs: the game's own, with your changes laid over. */
    private List<Track> poolTracks(Identifier pool) {
        List<String> game = MusicLibrary.gameMusic().stream().filter(t -> MusicLibrary.inPool(t, pool)).map(CueScreen::id).toList();
        return Modes.only(MusicLibrary.tracks(TrackPools.apply(game, cfg.poolEdit(pool.toString()))));
    }

    /** Puts {@code tracks} in each of {@code pools}, so the game can play them there. */
    private void addToPools(List<Track> tracks, List<Identifier> pools) {
        for (Identifier p : pools) {
            TrackPools.Edit e = cfg.poolEdit(p.toString());
            for (Track t : tracks) e = e.add(id(t), MusicLibrary.inPool(t, p));
            cfg.setPoolEdit(p.toString(), e);
        }
        player.replan();
        String where = pools.size() == 1 ? poolName(pools.getFirst()) : tr("cuemymusic.pool.and_more", poolName(pools.getFirst()), pools.size() - 1);
        showToast(tracks.size() == 1 ? tr("cuemymusic.pool.added", where) : tr("cuemymusic.pool.added_many", tracks.size(), where));
    }

    /** Takes {@code tracks} out of the pool, so the game no longer plays them there. */
    private void removeFromPool(List<Track> tracks, String pool) {
        Identifier p = Identifier.tryParse(pool);
        if (p == null) return;
        TrackPools.Edit e = cfg.poolEdit(pool);
        for (Track t : tracks) e = e.remove(id(t), MusicLibrary.inPool(t, p));
        cfg.setPoolEdit(pool, e);
        player.replan();
        showToast(tracks.size() == 1 ? tr("cuemymusic.pool.removed", poolName(p)) : tr("cuemymusic.pool.removed_many", tracks.size(), poolName(p)));
    }

    /** Puts the pool back as the game has it. */
    private void resetPool(String pool) {
        cfg.setPoolEdit(pool, null);
        player.replan();
        Identifier p = Identifier.tryParse(pool);
        showToast(tr("cuemymusic.pool.was_reset", p == null ? pool : poolName(p)));
    }

    /** A track pool's right-click menu in the library: as any list's, then Reset once it's changed. */
    private List<MenuItem> poolListMenu(Identifier pool) {
        String id = pool.toString();
        List<MenuItem> items = new ArrayList<>(listMenu("pool:" + id, poolTracks(pool), null));
        if (!cfg.poolEdit(id).isEmpty()) {
            items.add(MenuItem.DIVIDER);
            items.add(new MenuItem(MenuIcon.RESET, tr("cuemymusic.pool.reset"), () -> resetPool(id)));
        }
        return items;
    }

    /** One row per biome; biomes that play exactly the same songs share a row, which keeps the list on screen. */
    private List<MenuItem> biomeItems(List<Identifier> biomes, java.util.function.Consumer<List<Identifier>> pick) {
        Map<List<Track>, List<Identifier>> bySongs = new java.util.LinkedHashMap<>();
        List<Track> all = MusicLibrary.gameMusic();
        for (Identifier b : biomes) {
            bySongs.computeIfAbsent(all.stream().filter(t -> MusicLibrary.inPool(t, b)).toList(), k -> new ArrayList<>()).add(b);
        }
        List<MenuItem> items = new ArrayList<>();
        for (List<Identifier> same : bySongs.values()) {
            Identifier first = same.getFirst();
            String label = same.size() == 1 ? poolName(first) : tr("cuemymusic.pool.and_more", poolName(first), same.size() - 1);
            items.add(new MenuItem(label, () -> pick.accept(List.copyOf(same))));
        }
        return items;
    }

    // -------------------------------------------------------------------- mix

    private static final int MIX_PURPLE = 0xFFB18CFF;

    // Waveform and curve colours, as in Spotify's mix editor: bass blue, mids orange, highs white;
    // the volume curve light blue and the bass swap yellow.
    private static final int WAVE_LOW = 0xFF2F6BFF;
    private static final int WAVE_MID = 0xFFFF8A2A;
    private static final int WAVE_HIGH = 0xFFF2F2F2;
    private static final int CURVE_VOLUME = 0xFF8CCBFF;
    private static final int CURVE_EQ = 0xFFFFD84A;

    /** True if songs {@code i} and {@code i + 1} of the mix blend, or would once both are analysed. */
    private boolean blends(int i) {
        return blends(mixTracks, i);
    }

    /** True if songs {@code i} and {@code i + 1} of {@code tracks} blend, or would once both are analysed. */
    private static boolean blends(List<Track> tracks, int i) {
        Track a = tracks.get(i), b = tracks.get(i + 1);
        if (!AutomixProfiles.applies(a) || !AutomixProfiles.applies(b) || a.equals(b)) return false;
        Automix.Profile pa = AutomixProfiles.get(a), pb = AutomixProfiles.get(b);
        return pa == null || pb == null || pa.blendsWith(pb);
    }

    /**
     * A page's mix, in place of its song list: the songs in order, each with
     * its tempo and key, and the transition between each pair that blends.
     * Songs that don't (the game's own) are dimmed and play as they are.
     */
    private int drawMix(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, String listKey) {
        int transitions = 0;
        for (int i = 0; i + 1 < mixTracks.size(); i++) {
            if (blends(i)) transitions++;
        }
        int left = x0 + 10, right = x1 - 10;
        // Every pair is either a transition or a cut, so the numbers add up.
        int cuts = Math.max(0, mixTracks.size() - 1 - transitions);
        String summary = cuts == 0 ? tr("cuemymusic.mix.summary", mixTracks.size(), transitions)
                : tr("cuemymusic.mix.summary_cuts", mixTracks.size(), transitions, cuts);
        g.text(font, clip(summary, right - left), left, y, DIM, false);
        y += 16;

        // Songs, and between two that blend a line down with the transition's pill.
        int rowH = 30, art = 24, lineX = left + art / 2;
        for (int i = 0; i < mixTracks.size(); i++) {
            Track t = mixTracks.get(i);
            boolean hover = mx >= left - 4 && mx < right + 4 && my >= y && my < y + rowH && my >= centerY0 && my < centerY1;
            if (hover) box(g, left - 4, y, right + 4, y + rowH, ROW_HOVER);
            art(g, t.art(), left, y + 3, art);
            boolean current = t.equals(player.current());
            int textRight = right - mixRowInfo(g, t, right, y + 11);
            boolean mixes = AutomixProfiles.applies(t);
            g.text(font, clip(t.title(), textRight - left - art - 16), left + art + 8, y + 5, current ? GREEN : mixes ? WHITE : FAINT, false);
            g.text(font, clip(t.artist(), textRight - left - art - 16), left + art + 8, y + 17, mixes ? DIM : FAINT, false);
            int index = i, top = Math.max(y, centerY0), bottom = Math.min(y + rowH, centerY1);
            if (bottom > top) {
                nextHits.add(new Hit(left - 4, top, right + 4, bottom, () -> player.play(listKey, mixTracks, index)));
                nextRowHits.add(new RowHit(left - 4, top, right + 4, bottom, t, index));
            }
            y += rowH;
            if (i + 1 >= mixTracks.size()) break;
            if (!blends(i)) {
                y += 4;
                continue;
            }
            int gap = 22;
            g.fill(lineX, y, lineX + 1, y + gap, 0xFF3A3A3A);
            String from = id(t), to = id(mixTracks.get(i + 1));
            Automix.Transition tn = cfg.savedTransition(from, to);
            Automix.Profile pa = AutomixProfiles.get(t), pb = AutomixProfiles.get(mixTracks.get(i + 1));
            String label = presetName(tn.preset());
            if (tn.preset() == Automix.Preset.AUTO) {
                label = "✦ " + label + (pa != null && pb != null ? " · " + presetName(Automix.plan(pa, pb, tn).preset()) : "");
            }
            label += "  ›";
            int w = font.width(label) + 14, cx = lineX + 10, cy = y + 4;
            boolean chipHover = mx >= cx && mx < cx + w && my >= cy && my < cy + 14 && my >= centerY0 && my < centerY1;
            box(g, cx, cy, cx + w, cy + 14, chipHover ? 0xFF3A3A3A : 0xFF262626);
            g.text(font, label, cx + 7, cy + 3, chipHover ? WHITE : DIM, false);
            nextHits.add(new Hit(cx, cy, cx + w, cy + 14, () -> openTransition(from, to)));
            y += gap;
        }
        nextRowsEnd = nextHits.size();
        if (!cfg.automix) {
            y += 6;
            g.text(font, clip(tr("cuemymusic.mix.off.hint"), right - left), left, y, DIM, false);
            y += 14;
        }
        return y + 10;
    }

    /** A song's tempo, key and length at the right of its row, ending at {@code right}. Returns their width. */
    private int mixRowInfo(GuiGraphicsExtractor g, Track t, int right, int y) {
        String length = Double.isNaN(t.seconds()) ? "" : time(t.seconds());
        int x = right - font.width(length);
        g.text(font, length, x, y, DIM, false);
        Automix.Profile p = AutomixProfiles.applies(t) ? AutomixProfiles.get(t) : null;
        if (p == null) return right - x + 8;
        x -= 10;
        if (!p.key().isEmpty()) x -= keyBadge(g, p.key(), x, y - 3, true) + 6;
        if (p.bpm() > 0) {
            String bpm = tr("cuemymusic.mix.bpm", Math.round(p.bpm()));
            x -= font.width(bpm);
            g.text(font, bpm, x, y, FAINT, false);
        }
        return right - x + 8;
    }

    /**
     * A Camelot key ("5A") in a badge coloured by its place on the wheel, so
     * keys that mix well (the same number, or one either side) look alike.
     * With {@code alignRight} it ends at {@code x}. Returns its width.
     */
    private int keyBadge(GuiGraphicsExtractor g, String key, int x, int y, boolean alignRight) {
        int w = font.width(key) + 8;
        if (alignRight) x -= w;
        int n;
        try {
            n = Integer.parseInt(key.substring(0, key.length() - 1));
        } catch (NumberFormatException e) {
            n = 1;
        }
        boolean minor = key.endsWith("A");
        g.fill(x + 1, y, x + w - 1, y + 13, wheelColour(n, minor));
        g.fill(x, y + 1, x + w, y + 12, wheelColour(n, minor));
        g.text(font, key, x + 4, y + 3, BLACK, false);
        return w;
    }

    /** The colour of Camelot number {@code n}: hues around the wheel, minor keys a little deeper. */
    private static int wheelColour(int n, boolean minor) {
        float h = ((n - 1) % 12) / 12f, s = minor ? 0.55f : 0.4f, v = minor ? 0.9f : 1f;
        int i = (int) (h * 6);
        float f = h * 6 - i, p = v * (1 - s), q = v * (1 - f * s), u = v * (1 - (1 - f) * s);
        float[] rgb = switch (i % 6) {
            case 0 -> new float[] {v, u, p};
            case 1 -> new float[] {q, v, p};
            case 2 -> new float[] {p, v, u};
            case 3 -> new float[] {p, q, v};
            case 4 -> new float[] {u, p, v};
            default -> new float[] {v, p, q};
        };
        return 0xFF000000 | Math.round(rgb[0] * 255) << 16 | Math.round(rgb[1] * 255) << 8 | Math.round(rgb[2] * 255);
    }

    private static String presetName(Automix.Preset p) {
        return tr("cuemymusic.mix.preset." + p.name().toLowerCase(Locale.ROOT));
    }

    private static String partName(Enum<?> part) {
        return tr("cuemymusic.mix." + part.getDeclaringClass().getSimpleName().toLowerCase(Locale.ROOT) + "."
                + part.name().toLowerCase(Locale.ROOT));
    }

    private static final int CURVE_FILTER = 0xFFE98AF0;
    private static final int CURVE_LOOP = 0xFFF5A623;
    private static final int CURVE_EFFECT = 0xFFBDBDBD;

    /** Opens the editor on the transition from song {@code from} into {@code to}, as a draft of what's saved. */
    private void openTransition(String from, String to) {
        mixFrom = from;
        mixTo = to;
        mixDraft = cfg.savedTransition(from, to);
        cfg.previewTransition(from, to, mixDraft);
        presetScroll = 0;
    }

    /** Closes the editor; anything not saved is dropped. */
    private void closeTransition() {
        if (mixFrom != null) player.stopPreview();
        cfg.previewTransition(null, null, null);
        mixFrom = mixTo = null;
        mixDraft = null;
        laneDrag = 0;
        if (pointer.is(PointerState.MIX_LANE)) pointer.fire(PointerEvent.CANCEL);
    }

    /** Changes the draft, which is what plays while the editor is open. */
    private void editDraft(java.util.function.UnaryOperator<Automix.Transition> change) {
        if (mixDraft == null || mixFrom == null) return;
        mixDraft = change.apply(mixDraft);
        cfg.previewTransition(mixFrom, mixTo, mixDraft);
    }

    /**
     * The editor for transition {@link #mixEdit}, laid out like Spotify's:
     * close, Beta, more and Save along the top; both songs' waveforms, one
     * above the other, with the transition marked and its curves over them,
     * a preview button between them and its length under them; the presets;
     * and the parts, each a drop-down, with beatmatching. Changes are a draft
     * until Save: they play while it's open, and closing drops them.
     */
    private int drawTransitionEditor(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, String listKey) {
        Track a = mixTracks.get(mixEdit), b = mixTracks.get(mixEdit + 1);
        String from = id(a), to = id(b);
        if (mixDraft == null) openTransition(from, to);
        Automix.Transition t = mixDraft;
        int left = x0 + 12, right = x1 - 12;

        // Top bar.
        int bar = 18;
        boolean closeHover = hovered(left, y, left + bar, y + bar, mx, my);
        box(g, left, y, left + bar, y + bar, closeHover ? 0xFF3A3A3A : 0xFF2A2A2A);
        crossIcon(g, left + 6, y + 6, WHITE);
        nextHits.add(new Hit(left, y, left + bar, y + bar, this::closeTransition));
        boolean dirty = !t.equals(cfg.savedTransition(from, to));
        String save = tr("cuemymusic.mix.save");
        int sw = font.width(save) + 20, sx = right - sw;
        boolean saveHover = dirty && hovered(sx, y, right, y + bar, mx, my);
        box(g, sx, y, right, y + bar, saveHover ? 0xFF333333 : 0xFF262626);
        g.text(font, save, sx + 10, y + 5, dirty ? GREEN : 0xFF2C5E3E, false);
        nextHits.add(new Hit(sx, y, right, y + bar, () -> {
            if (!dirty) return;
            cfg.setTransition(from, to, mixDraft);
            cfg.save();
            closeTransition();
            showToast(tr("cuemymusic.mix.saved"));
        }));
        int ox = sx - 6 - bar;
        boolean moreHover = hovered(ox, y, ox + bar, y + bar, mx, my);
        box(g, ox, y, ox + bar, y + bar, moreHover ? 0xFF3A3A3A : 0xFF2A2A2A);
        for (int i = 0; i < 3; i++) g.fill(ox + 4 + i * 4, y + 8, ox + 6 + i * 4, y + 10, WHITE);
        int menuY = y + bar + 2;
        nextHits.add(new Hit(ox, y, ox + bar, y + bar, () -> showMenu(new Menu(ox, menuY, List.of(
                new MenuItem(tr("cuemymusic.mix.reset"), () -> editDraft(d -> Automix.Transition.AUTO)))))));
        String beta = tr("cuemymusic.mix.beta");
        int bw = font.width(beta) + 8, bx = ox - 6 - bw;
        box(g, bx, y + 4, bx + bw, y + 15, 0xFF5E5E5E);
        g.text(font, beta, bx + 4, y + 6, 0xFF1A1A1A, false);
        y += bar + 12;

        Automix.Profile pa = AutomixProfiles.get(a), pb = AutomixProfiles.get(b);
        if (pa == null || pb == null) {
            g.text(font, tr("cuemymusic.mix.analysing"), left, y, DIM, false);
            return y + 20;
        }
        Automix.Plan plan = Automix.plan(pa, pb, t);
        Automix.Shape shape = plan.shape();

        // The two songs, edge to edge, centred on the transition.
        double aEnd = pa.seconds(pa.end()), start = pa.seconds(plan.fadeStart()), len = pa.seconds(plan.fadeFrames());
        double enter = pb.seconds(plan.enterAt()), stretch = plan.stretch();
        double span = Math.max(10, len * 1.5), t0 = start + len / 2 - span / 2;
        int laneH = 40, gapH = 16, laneA = y, laneB = laneA + laneH + gapH, boxBottom = laneB + laneH + 8;
        int wx0 = x0, wx1 = x1;
        int ox0 = timeX(start, t0, span, wx0, wx1), ox1 = timeX(start + len, t0, span, wx0, wx1);
        box(g, ox0, laneA - 4, ox1, boxBottom, 0xFF262626);
        // Beat lines across the transition, brighter on each bar.
        if (pa.hasBars()) {
            // The song's own beats, so the lines sit on its hits where its tempo wanders.
            for (long k = (long) Math.ceil(pa.beatIndex(start) - 1e-6); pa.beatTime(k) <= start + len; k++) {
                int x = timeX(pa.beatTime(k), t0, span, wx0, wx1);
                g.fill(x, laneA - 4, x + 1, boxBottom - 4, Math.floorMod(k, 4) == 0 ? 0x30FFFFFF : 0x12FFFFFF);
            }
        } else if (pa.bpm() > 0) {
            double beat = pa.beat();
            for (long k = 0; start + k * beat <= start + len; k++) {
                int x = timeX(start + k * beat, t0, span, wx0, wx1);
                g.fill(x, laneA - 4, x + 1, boxBottom - 4, Math.floorMod(k, 4) == 0 ? 0x30FFFFFF : 0x12FFFFFF);
            }
        }
        drawLane(g, pa, shape, true, start, len, t0, span, start, 1, wx0, laneA, wx1, laneH, ox0, ox1);
        drawLane(g, pb, shape, false, start, len, t0, span, enter, stretch, wx0, laneB, wx1, laneH, ox0, ox1);
        if (shape.loop() == Automix.Loop.LOOP_OUT) {
            // The bar that repeats, marked over the first song.
            int lx = timeX(start + pa.seconds(Automix.loopFrames(pa, plan.fadeFrames())), t0, span, wx0, wx1);
            g.fill(ox0, laneA - 2, lx, laneA, CURVE_LOOP);
            g.fill(lx - 1, laneA - 2, lx, laneA + 4, CURVE_LOOP);
        }
        if (shape.effect() == Automix.Effect.SCRATCH_OUT) {
            // Where the first song is scratched.
            int sx0 = timeX(start + len * Automix.SCRATCH_FROM, t0, span, wx0, wx1), sx1 = timeX(start + len * Automix.SCRATCH_TO, t0, span, wx0, wx1);
            g.fill(sx0, laneA - 2, sx1, laneA, CURVE_EFFECT);
        }
        // Where the music is now, if it's in this stretch.
        Track now = player.current();
        double nowTau = now == null ? Double.NaN : now.equals(a) ? player.position()
                : now.equals(b) ? start + (player.position() - enter) / stretch : Double.NaN;
        if (nowTau >= t0 && nowTau <= t0 + span) {
            int px = timeX(nowTau, t0, span, wx0, wx1);
            g.fill(px, laneA - 4, px + 1, laneB + laneH + 4, WHITE);
        }
        // Preview, between the songs: just the transition, from a few seconds before it to a few after, then it pauses.
        int pw = 26, ph = 16, pbx = (ox0 + ox1) / 2 - pw / 2, pby = laneA + laneH + gapH / 2 - ph / 2;
        boolean previewing = player.isPreviewing();
        double until = enter + len * stretch + 4;
        box(g, pbx, pby, pbx + pw, pby + ph, hovered(pbx, pby, pbx + pw, pby + ph, mx, my) ? 0xFF4A4A4A : 0xFF383838);
        if (previewing) pauseIcon(g, pbx + 10, pby + 4, 8, WHITE);
        else playIcon(g, pbx + 11, pby + 4, 8, WHITE);
        int edit = mixEdit;
        nextHits.add(new Hit(pbx, pby, pbx + pw, pby + ph, () -> {
            if (previewing) {
                player.stopPreview();
            } else if (cfg.automix) {
                player.previewTransition(listKey, mixTracks, edit, Math.max(0, start - 5), until);
            } else {
                showToast(tr("cuemymusic.mix.off.hint"));
            }
        }));
        // Its length, on the transition's bottom edge.
        boolean cut = shape.volume() == Automix.Volume.CUT;
        double barSeconds = pa.bpm() > 0 ? 240 / pa.bpm() : 0;
        java.util.function.DoubleFunction<String> lengthText = sec -> barSeconds > 0
                ? tr(Math.abs(sec / barSeconds - 1) < 0.05 ? "cuemymusic.mix.bar" : "cuemymusic.mix.bars",
                        String.format(Locale.ROOT, "%.1f", sec / barSeconds).replace(".0", ""))
                : tr("cuemymusic.mix.seconds", String.format(Locale.ROOT, "%.1f", sec).replace(".0", ""));
        String lenLabel = lengthText.apply(len);
        int lw = font.width(lenLabel) + 22, lx = (ox0 + ox1) / 2 - lw / 2, ly = boxBottom - 8;
        boolean lenHover = hovered(lx, ly, lx + lw, ly + 16, mx, my);
        box(g, lx, ly, lx + lw, ly + 16, lenHover ? 0xFF3A3A3A : 0xFF2E2E2E);
        g.text(font, lenLabel, lx + 8, ly + 4, WHITE, false);
        chevron(g, lx + lw - 11, ly + 7, WHITE);
        double most = cut ? 4 : 40;
        double autoLen = cut ? 1 : Automix.autoSeconds(pa, shape, plan.preset());
        nextHits.add(new Hit(lx, ly, lx + lw, ly + 16, () -> {
            List<MenuItem> items = new ArrayList<>();
            items.add(new MenuItem((t.seconds() < 0 ? "✔ " : "    ") + tr("cuemymusic.mix.auto_value", lengthText.apply(autoLen)),
                    () -> editDraft(d -> d.withSeconds(-1))));
            for (double n : barSeconds > 0 ? new double[] {1, 2, 4, 8, 16} : new double[] {2, 4, 8, 15, 30}) {
                double sec = Math.round((barSeconds > 0 ? n * barSeconds : n) * 100) / 100.0;
                if (sec > most) continue;
                items.add(new MenuItem((t.seconds() >= 0 && Math.abs(t.seconds() - sec) < 0.05 ? "✔ " : "    ") + lengthText.apply(sec),
                        () -> editDraft(d -> d.withSeconds(sec))));
            }
            showMenu(new Menu(lx, ly + 18, items));
        }));
        // Dragging or scrolling sideways over a song moves it, a beat at a time: the first song moves where the
        // transition starts, the next one where it comes in.
        mixLaneX0 = wx0;
        mixLaneY0 = Math.max(laneA - 4, centerY0);
        mixLaneX1 = wx1;
        mixLaneY1 = Math.min(laneB + laneH, centerY1);
        mixLaneSplit = laneA + laneH + gapH / 2;
        mixLaneSpp = span / (wx1 - wx0);
        mixLaneValueA = aEnd - start;
        mixLaneValueB = enter;
        double bLength = pb.seconds(pb.frames());
        mixLaneSetA = sbe -> {
            double at = onBeat(pa, aEnd - sbe);
            editDraft(d -> d.withStart(Math.clamp(Math.round((aEnd - at) * 100) / 100.0, 0, 60)));
        };
        mixLaneSetB = e -> {
            double at = onBeat(pb, e);
            editDraft(d -> d.withEnter(Math.clamp(Math.round(at * 100) / 100.0, 0, Math.max(0, bLength - 1))));
        };
        nextMixLaneScroll = steps -> mixLaneSetA.accept(aEnd - start + steps * beatOr(pa));
        nextMixLaneScrollNext = steps -> mixLaneSetB.accept(enter + steps * beatOr(pb));
        y = boxBottom + 18;

        // Presets, in a row that scrolls sideways.
        String presets = tr("cuemymusic.mix.presets");
        int pwText = font.width(presets), mid = (left + right) / 2;
        g.fill(left, y + 4, mid - pwText / 2 - 8, y + 5, 0xFF2A2A2A);
        g.fill(mid + pwText / 2 + 8, y + 4, right, y + 5, 0xFF2A2A2A);
        g.text(font, presets, mid - pwText / 2, y, DIM, false);
        y += 16;
        int rowH = 22, gap = 6;
        List<Automix.Preset> shown = java.util.Arrays.stream(Automix.Preset.values()).filter(p -> p != Automix.Preset.CUSTOM).toList();
        int each = Math.max(52, (int) ((right - left - 3 * gap) / 3.6));
        int total = shown.size() * (each + gap) - gap;
        presetScrollMax = Math.max(0, total - (right - left));
        presetScroll = Math.clamp(presetScroll, 0, presetScrollMax);
        presetX0 = left;
        presetX1 = right;
        presetY0 = y;
        presetY1 = y + rowH;
        g.enableScissor(left, Math.max(y, centerY0), right, Math.min(y + rowH, centerY1));
        for (int i = 0; i < shown.size(); i++) {
            Automix.Preset p = shown.get(i);
            int bx0 = left + i * (each + gap) - (int) presetScroll, bx1 = bx0 + each;
            if (bx1 < left || bx0 > right) continue;
            boolean on = t.preset() == p;
            boolean hover = hovered(Math.max(bx0, left), y, Math.min(bx1, right), y + rowH, mx, my);
            box(g, bx0, y, bx1, y + rowH, on ? WHITE : hover ? 0xFF333333 : 0xFF242424);
            String label = (p == Automix.Preset.AUTO ? "✦ " : "") + presetName(p);
            g.text(font, clip(label, each - 8), bx0 + (each - Math.min(font.width(label), each - 8)) / 2, y + 7, on ? BLACK : WHITE, false);
            nextHits.add(new Hit(Math.max(bx0, left), y, Math.min(bx1, right), y + rowH, () -> editDraft(d -> d.withPreset(p))));
        }
        // Back to the centre panel's own clip, which is still underneath.
        g.disableScissor();
        y += rowH + 12;

        // The parts, each a drop-down; changing one makes the transition custom.
        y = partRow(g, left, y, right, mx, my, CURVE_VOLUME, tr("cuemymusic.mix.part.volume"), shape.volume(), Automix.Volume.values(),
                v -> shape.withVolume((Automix.Volume) v));
        y = partRow(g, left, y, right, mx, my, CURVE_EQ, tr("cuemymusic.mix.part.eq"), shape.eq(), Automix.Eq.values(),
                v -> shape.withEq((Automix.Eq) v));
        y = partRow(g, left, y, right, mx, my, CURVE_FILTER, tr("cuemymusic.mix.part.filter"), shape.filter(), Automix.Filter.values(),
                v -> shape.withFilter((Automix.Filter) v));
        y = partRow(g, left, y, right, mx, my, CURVE_EFFECT, tr("cuemymusic.mix.part.effects"), shape.effect(), Automix.Effect.values(),
                v -> shape.withEffect((Automix.Effect) v));
        y = partRow(g, left, y, right, mx, my, CURVE_LOOP, tr("cuemymusic.mix.part.looping"), shape.loop(), Automix.Loop.values(),
                v -> shape.withLoop((Automix.Loop) v));

        // Beatmatching: on unless turned off, when the tempos are known and close enough to meet.
        y += 6;
        g.text(font, tr("cuemymusic.mix.part.beatmatch"), left, y + 4, WHITE, false);
        double canStretch = Automix.stretch(pa, pb);
        boolean known = pa.bpm() > 0 && pb.bpm() > 0;
        boolean inTime = known && Automix.tempoGap(pa.bpm(), pb.bpm()) < 0.002;
        boolean available = known && (canStretch != 1 || inTime) && !cut;
        boolean on = available && t.beatmatch();
        int tw = 24, th = 12, tx = right - tw, ty = y + 2;
        box(g, tx, ty, tx + tw, ty + th, on ? GREEN : available ? 0xFF4D4D4D : 0xFF2E2E2E);
        int knob = on ? tx + tw - th + 1 : tx + 1;
        box(g, knob, ty + 1, knob + th - 2, ty + th - 1, available ? WHITE : 0xFF6A6A6A);
        String note = !known ? tr("cuemymusic.mix.beatmatch.unknown") : cut ? tr("cuemymusic.mix.beatmatch.cut")
                : !available ? tr("cuemymusic.mix.beatmatch.too_far")
                : inTime ? tr("cuemymusic.mix.beatmatch.in_time")
                : on ? tr("cuemymusic.mix.beatmatch.speed", String.format(Locale.ROOT, "%+.1f", (canStretch - 1) * 100)) : "";
        if (!note.isEmpty()) {
            note = clip(note, tx - left - font.width(tr("cuemymusic.mix.part.beatmatch")) - 20);
            g.text(font, note, tx - 8 - font.width(note), y + 4, FAINT, false);
        }
        if (available) nextHits.add(new Hit(tx - 4, y, tx + tw + 4, y + 16, () -> editDraft(d -> d.withBeatmatch(!d.beatmatch()))));
        return y + 30;
    }

    /** True if the mouse is over the box, inside the centre panel. */
    private boolean hovered(int x0, int y0, int x1, int y1, int mx, int my) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1 && my >= centerY0 && my < centerY1;
    }

    /**
     * One song's lane: its waveform in three colours, dimmed outside the
     * transition, with its curves over the transition: volume in blue, the bass
     * in yellow for a bass swap, and the filter in pink. Song time at timeline
     * time {@code tau} is {@code origin + (tau - start) * rate}.
     */
    private void drawLane(GuiGraphicsExtractor g, Automix.Profile p, Automix.Shape shape, boolean outgoing, double start, double len,
            double t0, double span, double origin, double rate, int x0, int y, int x1, int h, int rx0, int rx1) {
        int mid = y + h / 2, half = h / 2 - 1;
        double step = span / (x1 - x0);
        boolean filtered = outgoing ? shape.filter().lowPassOut() || shape.filter().highPassOut() : shape.filter().highPassIn() || shape.filter().lowPassIn();
        int lastVol = -1, lastEq = -1, lastFilter = -1;
        for (int x = x0; x < x1; x++) {
            double tau = t0 + (x - x0 + 0.5) * step, songT = origin + (tau - start) * rate;
            double prog = (tau - start) / len;
            boolean inside = x >= rx0 && x < rx1;
            if (songT < 0 || songT > p.seconds(p.frames())) continue;
            double vol = outgoing ? (prog <= 0 ? 1 : Automix.volumeOut(shape, prog)) : (prog <= 0 ? 0 : Automix.volumeIn(shape, prog));
            float lo = band(p.low(), songT, step * rate), md = band(p.mid(), songT, step * rate), hi = band(p.high(), songT, step * rate);
            float shade = inside ? (float) (0.55 + 0.45 * Math.max(vol, 0)) : 0.38f;
            // Bass widest and behind, the mids over it, the highs on top as a thin core.
            int hl = (int) Math.min(half, lo * half * 1.3), hm = (int) Math.min(half, md * half * 1.2), hh = (int) Math.min(half, hi * half * 1.6);
            if (hl > 0) g.fill(x, mid - hl, x + 1, mid + hl + 1, shade(WAVE_LOW, shade));
            if (hm > 0) g.fill(x, mid - hm, x + 1, mid + hm + 1, shade(WAVE_MID, shade));
            if (hh > 0) g.fill(x, mid - hh / 2, x + 1, mid + hh / 2 + 1, shade(WAVE_HIGH, shade));
            if (!inside) continue;
            double p01 = Math.clamp(prog, 0, 1);
            int vy = y + h - 2 - (int) Math.round(vol * (h - 4));
            lastVol = curve(g, x, vy, lastVol, 2, CURVE_VOLUME);
            if (shape.eq() != Automix.Eq.NONE) {
                double bass = outgoing ? Automix.bassOut(shape, p01) : Automix.bassIn(shape, p01);
                lastEq = curve(g, x, y + h - 2 - (int) Math.round(bass * (h - 4)), lastEq, 1, CURVE_EQ);
            }
            if (filtered) {
                double open = outgoing ? Automix.filterOut(shape, p01) : Automix.filterIn(shape, p01);
                lastFilter = curve(g, x, y + h - 2 - (int) Math.round(open * (h - 4)), lastFilter, 1, CURVE_FILTER);
            }
        }
    }

    /** One column of a curve at {@code y}, joined to the last column's {@code last}. Returns {@code y}. */
    private static int curve(GuiGraphicsExtractor g, int x, int y, int last, int thick, int color) {
        int from = last < 0 ? y : last;
        g.fill(x, Math.min(y, from), x + 1, Math.max(y, from) + thick, color);
        return y;
    }

    /** A row with a coloured mark, a part's name, and its value as a drop-down of the choices. */
    private int partRow(GuiGraphicsExtractor g, int left, int y, int right, int mx, int my, int color, String label, Enum<?> value,
            Enum<?>[] choices, java.util.function.Function<Enum<?>, Automix.Shape> with) {
        int h = 24;
        boolean hover = hovered(left - 4, y, right + 4, y + h, mx, my);
        if (hover) box(g, left - 4, y, right + 4, y + h, 0xFF1C1C1C);
        g.fill(left, y + 6, left + 2, y + h - 6, color);
        g.text(font, label, left + 10, y + 8, WHITE, false);
        String shown = partName(value);
        int vx = right - 12 - font.width(shown);
        shown = clip(shown, right - 12 - (left + 20 + font.width(label)));
        vx = right - 12 - font.width(shown);
        g.text(font, shown, vx, y + 8, hover ? WHITE : DIM, false);
        chevron(g, right - 7, y + 10, hover ? WHITE : DIM);
        int top = Math.max(y, centerY0), bottom = Math.min(y + h, centerY1);
        int menuX = Math.max(left, right - 150);
        if (bottom > top) nextHits.add(new Hit(left - 4, top, right + 4, bottom, () -> {
            List<MenuItem> items = new ArrayList<>();
            for (Enum<?> c : choices) {
                items.add(new MenuItem((c == value ? "✔ " : "    ") + partName(c), () -> editDraft(d -> d.withShape(with.apply(c)))));
            }
            showMenu(new Menu(menuX, y + h, items));
        }));
        return y + h + 2;
    }

    /** A small downward chevron, 5 wide, its top left at {@code x}, {@code y}. */
    private static void chevron(GuiGraphicsExtractor g, int x, int y, int color) {
        for (int i = 0; i < 3; i++) {
            g.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            g.fill(x + 4 - i, y + i, x + 5 - i, y + i + 1, color);
        }
    }

    /** A filled box with each corner pixel snipped off, the player's one shape for buttons and pills. */
    private static void box(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0 + 1, y0, x1 - 1, y1, color);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, color);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, color);
    }

    private static int shade(int argb, float f) {
        int r = (int) (((argb >> 16) & 0xFF) * f), gg = (int) (((argb >> 8) & 0xFF) * f), b = (int) ((argb & 0xFF) * f);
        return 0xFF000000 | r << 16 | gg << 8 | b;
    }

    /** The loudest point of one waveform band over {@code step} seconds from {@code seconds}. */
    private static float band(float[] wave, double seconds, double step) {
        int i0 = (int) Math.floor(seconds * Automix.WAVE_RATE), i1 = (int) Math.ceil((seconds + step) * Automix.WAVE_RATE);
        float most = 0;
        for (int i = Math.max(0, i0); i < Math.min(wave.length, Math.max(i0 + 1, i1)); i++) most = Math.max(most, wave[i]);
        return most;
    }

    /** A beat's length in {@code p}, or half a second with no tempo. */
    private static double beatOr(Automix.Profile p) {
        return p.bpm() > 0 ? p.beat() : 0.5;
    }

    /** {@code seconds} moved onto the nearest of {@code p}'s beats, if they're known. */
    private static double onBeat(Automix.Profile p, double seconds) {
        return p.onBeat(seconds);
    }

    private static int timeX(double seconds, double t0, double span, int x0, int x1) {
        return x0 + (int) Math.round((seconds - t0) / span * (x1 - x0));
    }

    /** A small rounded label button. Returns its width. */
    private int chip(GuiGraphicsExtractor g, int x, int y, String label, boolean on, int mx, int my, Runnable click) {
        int w = font.width(label) + 12;
        if (audit != null) audit.box(label, x, y, x + w, y + 13);
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 13 && my >= centerY0 && my < centerY1;
        g.fill(x, y, x + w, y + 13, on ? WHITE : hover ? 0xFF3A3A3A : 0xFF2A2A2A);
        g.text(font, label, x + 6, y + 3, on ? BLACK : WHITE, false);
        int top = Math.max(y, centerY0), bottom = Math.min(y + 13, centerY1);
        if (bottom > top) nextHits.add(new Hit(x, top, x + w, bottom, click));
        return w;
    }

    // ----------------------------------------------------------------- search

    private static final String SEARCH_FIELD = "search";

    private void openSearch() {
        open(View.SEARCH, null);
        focusSearch = true;
    }

    /** The artist's page on YouTube Music, from Search: their songs to download, as from the artist card in the results. */
    private void openArtistOnline(String artist) {
        fields.remove(SEARCH_FIELD);
        searchQuery = artist;
        open(View.SEARCH, null);
        DownloadsPanel.INSTANCE.openArtist(artist);
    }

    /** True if the page open is a list of songs, with its own search. */
    private boolean hasSongList() {
        return switch (view) {
            case PLAYLIST, LIKED, DISLIKED, RADIO, LIST, ARTIST, PACK -> mixFrom == null;
            default -> false;
        };
    }

    /**
     * A search box, the artists whose names match, and every song whose title, artist or album does;
     * then the same search on YouTube Music, to download from, or a pasted link to download.
     */
    private int drawSearch(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
        Canvas c = new Canvas(g, x0, y, x1, mx, my);
        bigText(g, tr("cuemymusic.search.title"), c.left(), y + 10, 2, WHITE);
        c.y += 36;
        boolean fresh = !fields.containsKey(SEARCH_FIELD);
        DownloadsPanel online = DownloadsPanel.INSTANCE;
        // YouTube Music is searched only in Add-ons, where downloads play; Vanilla + FX searches the game's music alone.
        boolean web = mode().equals("addons");
        // Enter plays the results from the top and searches online at once; a link downloads.
        int boxY = c.y, clearW = 20;
        Component hint = Component.translatable(web ? "cuemymusic.search.hint" : "cuemymusic.search.hint_local");
        String typed = c.textField(SEARCH_FIELD, hint, c.right() - c.left() - clearW + 1, text -> {
            if (!text.strip().toLowerCase(java.util.Locale.ROOT).matches("https?://.*")) {
                List<Track> songs = searchSongs(text);
                if (!songs.isEmpty()) player.play("search:" + text, songs, 0);
            }
            if (web) online.submit(text);
        });
        if (fresh && !searchQuery.isEmpty()) c.setText(SEARCH_FIELD, searchQuery);
        else searchQuery = typed;
        searchClear(g, c, boxY, clearW, mx, my);
        List<Track> found = searchSongs(searchQuery);
        if (focusSearch) {
            focusSearch = false;
            EditBox box = fields.get(SEARCH_FIELD);
            unfocusField();
            focusedField = box;
            box.setFocused(true);
            setFocused(box);
        }
        c.space(c.buttonHeight() + 12);

        // An artist or album page from the online results takes the whole page.
        if (web && online.browsing()) {
            online.drawOnline(c, searchQuery);
            suggestions(c, boxY);
            return c.y;
        }
        List<String> terms = terms(searchQuery);
        List<String> artists = MusicLibrary.all().stream().filter(Modes::allows).map(Track::artist).distinct()
                .filter(a -> terms.isEmpty() || matches(normalize(a), terms)).sorted(String.CASE_INSENSITIVE_ORDER).limit(24).toList();
        if (terms.isEmpty()) {
            c.text(Component.translatable(web ? "cuemymusic.search.empty" : "cuemymusic.search.empty_local", MAC ? "Cmd" : "Ctrl"), DIM);
            c.space(6);
        } else if (artists.isEmpty() && found.isEmpty()) {
            c.text(Component.translatable("cuemymusic.search.none", searchQuery.strip()), DIM);
            c.space(6);
        }
        if (!artists.isEmpty()) {
            c.heading(tr(terms.isEmpty() ? "cuemymusic.search.browse" : "cuemymusic.search.artists"));
            c.y = artistChips(g, c.left(), c.y, c.right(), mx, my, artists) + 10;
        }
        if (!found.isEmpty()) {
            c.heading(tr("cuemymusic.search.songs", found.size()));
            c.y -= 6;
            // A long list of your own songs is cut short, so the online results aren't far below.
            List<Track> shown = web && found.size() > SEARCH_SHOWN && !searchAllShown ? found.subList(0, SEARCH_SHOWN) : found;
            c.tracks("search:" + searchQuery, shown);
            if (web && found.size() > SEARCH_SHOWN) {
                String more = tr(searchAllShown ? "cuemymusic.now_playing.show_less" : "cuemymusic.now_playing.show_more");
                c.button(c.left(), more, PanelCanvas.ButtonStyle.SECONDARY, true, () -> searchAllShown = !searchAllShown);
                c.space(c.buttonHeight() + 6);
            }
            c.space(6);
        }
        if (!web) {
            online.noSuggestions();
            return c.y;
        }
        c.heading(tr("cuemymusic.search.online"));
        online.drawOnline(c, searchQuery);
        suggestions(c, boxY);
        return c.y;
    }

    /**
     * The rest of the search box, past where it takes typing: × to empty it and the search,
     * as Spotify's. Drawn as one with the box, so it reads as inside it.
     */
    private void searchClear(GuiGraphicsExtractor g, Canvas c, int y, int w, int mx, int my) {
        EditBox box = fields.get(SEARCH_FIELD);
        boolean focused = box != null && box == focusedField;
        int x0 = c.right() - w, x1 = c.right(), h = c.buttonHeight();
        boolean boxHover = mx >= c.left() && mx < x1 && my >= y && my < y + h;
        g.fill(x0 - 1, y, x1, y + h, focused ? WHITE : boxHover ? 0xFF8A8A8A : 0xFF3A3A3A);
        g.fill(x0 - 1, y + 1, x1 - 1, y + h - 1, 0xFF242424);
        if (searchQuery.isEmpty()) return;
        boolean hover = mx >= x0 && mx < x1 && my >= y && my < y + h;
        g.text(font, "×", x0 + (w - font.width("×")) / 2 - 1, y + (h - 8) / 2, hover ? WHITE : DIM, false);
        c.click(x0, y, x1, y + h, () -> {
            if (box != null) box.setValue("");
            searchQuery = "";
            DownloadsPanel.INSTANCE.clearSearch();
        });
    }

    /** Spotify's dropdown under the search box, while it has the keyboard. */
    private void suggestions(Canvas c, int boxY) {
        EditBox box = fields.get(SEARCH_FIELD);
        if (box == null || box != focusedField) {
            DownloadsPanel.INSTANCE.noSuggestions();
            return;
        }
        DownloadsPanel.INSTANCE.drawSuggestions(c, c.left(), boxY + c.buttonHeight() + 2, c.right(), box.getValue());
    }

    private static final int SEARCH_SHOWN = 5;
    private boolean searchAllShown;

    /** Artists as clickable chips, wrapping onto new lines. Returns the y below them. */
    private int artistChips(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, List<String> artists) {
        int cx = x0, h = 20;
        for (String artist : artists) {
            String name = clip(artist, x1 - x0 - 34);
            int w = 30 + font.width(name);
            if (cx > x0 && cx + w > x1) {
                cx = x0;
                y += h + 4;
            }
            boolean hover = mx >= cx && mx < cx + w && my >= y && my < y + h && my >= centerY0 && my < centerY1;
            g.fill(cx, y, cx + w, y + h, hover ? 0xFF333333 : 0xFF242424);
            art(g, artistArt(artist), cx + 2, y + 2, 16);
            g.text(font, name, cx + 22, y + 6, hover ? WHITE : DIM, false);
            int top = Math.max(y, centerY0), bottom = Math.min(y + h, centerY1);
            if (bottom > top) nextHits.add(new Hit(cx, top, cx + w, bottom, () -> open(View.ARTIST, artist)));
            cx += w + 4;
        }
        return y + h;
    }

    /**
     * Songs matching every word of {@code query} in their title, artist or album. Titles that
     * start with the query come first, then titles that contain it, then the rest.
     */
    private static List<Track> searchSongs(String query) {
        List<String> terms = terms(query);
        if (terms.isEmpty()) return List.of();
        String whole = String.join(" ", terms);
        List<Track> found = new ArrayList<>();
        for (Track t : Modes.only(MusicLibrary.all())) {
            if (matches(normalize(t.title() + " " + t.artist() + " " + t.album()), terms)) found.add(t);
        }
        found.sort(Comparator.comparingInt((Track t) -> {
            String title = normalize(t.title());
            return title.startsWith(whole) ? 0 : title.contains(whole) ? 1 : normalize(t.artist()).contains(whole) ? 2 : 3;
        }).thenComparing(Track::title, String.CASE_INSENSITIVE_ORDER));
        return found;
    }

    private static List<String> terms(String query) {
        String q = normalize(query).strip();
        return q.isEmpty() ? List.of() : List.of(q.split("\\s+"));
    }

    private static boolean matches(String text, List<String> terms) {
        for (String term : terms) {
            if (!text.contains(term)) return false;
        }
        return true;
    }

    /** Lower case, without accents, so "beyonce" finds "Beyoncé". */
    private static String normalize(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /**
     * An artist's art: theirs, for the game's own artists; otherwise their
     * initials over a block picked from their name, or on a gradient if that
     * block isn't in this version of the game.
     */
    private Art artistArt(String artist) {
        if (Catalog.ARTIST_ART.containsKey(artist)) return Art.block(Catalog.ARTIST_ART.get(artist).texture());
        String block = ARTIST_BLOCKS.get(Math.floorMod(artist.hashCode(), ARTIST_BLOCKS.size()));
        Identifier id = Identifier.withDefaultNamespace("textures/block/" + block + ".png");
        boolean exists = TEXTURE_EXISTS.computeIfAbsent(id, i -> minecraft.getResourceManager().getResource(i).isPresent());
        return exists ? new Art.Stamp(PackNames.initials(artist), id) : Art.initials(artist);
    }

    // ------------------------------------------------------------------ radio

    /**
     * Radio: endless music picked for you, from a song or from everything,
     * with a choice of the game's music, add-on songs, or both. Its songs so far
     * and next are listed, and play like any other list.
     */
    private int drawRadio(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
        Track seed = player.radioSeed();
        String title = seed == null ? tr("cuemymusic.radio.title") : tr("cuemymusic.radio.song", seed.title());
        String summary = seed == null ? tr("cuemymusic.radio.summary") : tr("cuemymusic.radio.based_on", seed.title(), seed.artist());
        // The mode says where its songs come from, so the page doesn't ask again.
        y = drawHeader(g, x0, y, x1, seed == null ? RADIO_ART : seed.art(), tr("cuemymusic.radio.kind." + mode()), title, summary,
                0xFF24456B);
        int left = x0 + 10, right = x1 - 10;
        if (seed != null) {
            chip(g, left, y, tr("cuemymusic.radio.everything"), false, mx, my, () -> {
                player.clearRadioSeed();
                showToast(tr("cuemymusic.radio.from_everything"));
            });
            y += 22;
        }
        List<Track> tracks = player.radioTracks();
        if (tracks.isEmpty()) {
            g.textWithWordWrap(font, Component.translatable("cuemymusic.radio.empty"), left, y + 4, right - left, DIM, false);
            return y + 24;
        }
        return drawTrackList(g, x0, y, x1, mx, my, CuePlayer.RADIO, tracks);
    }

    // ------------------------------------------------------------------- home

    /** A 9×9 magnifying glass. */
    private static void searchIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        String[] rows = {".XXXX....", "X....X...", "X....X...", "X....X...", "X....X...", ".XXXX....", ".....XX..", "......XX.", ".......XX"};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < 9; c++) {
                if (rows[r].charAt(c) == 'X') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
            }
        }
    }

    // ------------------------------------------------------------------ stats

    /** A Minecraft day, sunrise to sunrise. */
    private static final double MINECRAFT_DAY = 20 * 60;
    /** C418's Sweden is 3:35. */
    private static final double SWEDEN = 215;
    /** Calendar cells from no listening to the most in a day. */
    private static final int[] HEAT = {0xFF242424, 0xFF0E4429, 0xFF006D32, 0xFF26A641, 0xFF39D353};
    private static final int GAME_BLUE = 0xFF5A8DEE;
    private static final int GOLD = 0xFFFFC94A;
    private static final int ARTIST_PURPLE = 0xFF9B7BFF;
    private static final long RESET_MILLIS = 3000;

    private int drawStats(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
        ListeningStats s = ListeningStats.INSTANCE;
        String summary = s.isEmpty() ? tr("cuemymusic.stats.summary.empty")
                : tr("cuemymusic.stats.summary", longDuration(s.totalSeconds()),
                        Instant.ofEpochMilli(s.since()).atZone(ZoneId.systemDefault()).toLocalDate()
                                .format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())));
        y = drawHeader(g, x0, y, x1, STATS_ART, tr("cuemymusic.stats.kind"), tr("cuemymusic.stats.title"), summary, 0xFF1E3A5A) + 8;
        int left = x0 + 12, right = x1 - 12, w = right - left;
        if (s.isEmpty()) {
            Component empty = Component.translatable("cuemymusic.stats.empty");
            g.textWithWordWrap(font, empty, left, y, w, DIM, false);
            return y + font.wordWrapHeight(empty, w) + 8;
        }
        LocalDate today = LocalDate.now();
        Map<String, ListeningStats.Song> songs = s.songs();

        y = statTiles(g, left, y, right, s, songs.size(), today) + 8;
        Component fun = Component.translatable("cuemymusic.stats.fun", times(s.totalSeconds() / MINECRAFT_DAY), times(s.totalSeconds() / SWEDEN));
        g.textWithWordWrap(font, fun, left, y, w, FAINT, false);
        y += font.wordWrapHeight(fun, w) + 14;

        // Two columns when there's room, one under the other when there isn't.
        boolean wide = w >= 300;
        int clockW = 128;
        if (wide) {
            int a = topSongs(g, left, y, right - clockW - 16, mx, my, s, songs);
            int b = listeningClock(g, right - clockW, y, right, s);
            y = Math.max(a, b) + 14;
        } else {
            y = topSongs(g, left, y, right, mx, my, s, songs) + 14;
            y = listeningClock(g, left + (w - clockW) / 2, y, left + (w + clockW) / 2, s) + 14;
        }
        y = calendar(g, left, y, right, mx, my, s, today) + 14;
        if (wide) {
            int half = (w - 16) / 2;
            int a = topArtists(g, left, y, left + half, songs);
            int b = whereAndWho(g, left + half + 16, y, right, s);
            y = Math.max(a, b) + 14;
        } else {
            y = topArtists(g, left, y, right, songs) + 14;
            y = whereAndWho(g, left, y, right, s) + 14;
        }

        Canvas c = new Canvas(g, x0, y, x1, mx, my);
        Track skipped = statsTrack(s.mostSkipped());
        if (skipped != null) {
            c.heading(tr("cuemymusic.stats.skipped"));
            art(g, skipped.art(), left, c.y, 16);
            String count = tr("cuemymusic.stats.skips", songs.get(skipped.location().toString()).skips);
            int tw = right - left - 22 - font.width(count) - 8;
            g.text(font, clip(skipped.title(), tw), left + 22, c.y, WHITE, false);
            g.text(font, clip(skipped.artist(), tw), left + 22, c.y + 9, DIM, false);
            g.text(font, count, right - font.width(count), c.y + 4, DIM, false);
            c.y += 22;
            if (dislikable(skipped) && !isDisliked(skipped)) {
                c.text(Component.translatable("cuemymusic.stats.skipped.hint"), FAINT);
                c.space(2);
                c.button(left, tr("cuemymusic.menu.dislike"), PanelCanvas.ButtonStyle.SECONDARY, true, () -> toggleDisliked(skipped));
                c.space(c.buttonHeight());
            }
            c.space(14);
        }
        boolean armed = System.currentTimeMillis() - resetArmedAt < RESET_MILLIS;
        c.button(left, tr(armed ? "cuemymusic.stats.reset.confirm" : "cuemymusic.stats.reset"),
                armed ? PanelCanvas.ButtonStyle.DANGER : PanelCanvas.ButtonStyle.SECONDARY, true, () -> {
                    if (System.currentTimeMillis() - resetArmedAt < RESET_MILLIS) {
                        resetArmedAt = 0;
                        ListeningStats.INSTANCE.reset();
                        StatsFile.save();
                        showToast(tr("cuemymusic.stats.reset.done"));
                    } else {
                        resetArmedAt = System.currentTimeMillis();
                    }
                });
        return c.y + c.buttonHeight();
    }

    /** The song a stats id names, or null if it's gone (its pack was taken out). */
    private static Track statsTrack(String id) {
        Identifier location = id == null ? null : Identifier.tryParse(id);
        return location == null ? null : MusicLibrary.get(location);
    }

    /** Four tiles: time, plays, songs, and the streak. Two rows of two when narrow. */
    /** A count for the stats' comparison: one decimal while it's small, whole from 10 up, as "103 times". */
    private static String times(double n) {
        return n >= 10 ? String.valueOf(Math.round(n)) : String.format("%.1f", n);
    }

    private int statTiles(GuiGraphicsExtractor g, int x0, int y, int x1, ListeningStats s, int songCount, LocalDate today) {
        String[] values = {longDuration(s.totalSeconds()), Integer.toString(s.totalPlays()), Integer.toString(songCount),
                Integer.toString(s.currentStreak(today))};
        String[] labels = {tr("cuemymusic.stats.tile.time"), tr("cuemymusic.stats.tile.plays"), tr("cuemymusic.stats.tile.songs"),
                tr("cuemymusic.stats.tile.streak", s.longestStreak())};
        int[] colors = {GREEN, WHITE, WHITE, 0xFFFFB347};
        int cols = x1 - x0 >= 300 ? 4 : 2, gap = 6, th = 36;
        int tw = (x1 - x0 - gap * (cols - 1)) / cols;
        for (int i = 0; i < 4; i++) {
            int tx = x0 + (i % cols) * (tw + gap), ty = y + (i / cols) * (th + gap);
            g.fill(tx, ty, tx + tw, ty + th, 0xFF1C1C1C);
            g.fill(tx, ty, tx + 2, ty + th, colors[i]);
            float scale = font.width(values[i]) * 1.5f <= tw - 14 ? 1.5f : 1;
            bigText(g, clip(values[i], (int) ((tw - 14) / scale)), tx + 8, ty + 7, scale, colors[i]);
            g.text(font, clip(labels[i], tw - 14), tx + 8, ty + 23, DIM, false);
        }
        return y + (4 / cols) * (th + gap) - gap;
    }

    /** The five most played songs, each with a bar for its plays. Click one to play the five from there. */
    private int topSongs(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, ListeningStats s,
            Map<String, ListeningStats.Song> songs) {
        g.text(font, tr("cuemymusic.stats.top_songs"), x0, y, WHITE, false);
        y += 14;
        List<Track> top = new ArrayList<>();
        for (String id : s.top(20)) {
            Track t = statsTrack(id);
            if (t != null && top.size() < 5) top.add(t);
        }
        if (top.isEmpty()) {
            g.text(font, tr("cuemymusic.stats.none"), x0, y, FAINT, false);
            return y + 12;
        }
        int max = songs.get(top.get(0).location().toString()).plays;
        for (int i = 0; i < top.size(); i++) {
            Track t = top.get(i);
            int plays = songs.get(t.location().toString()).plays;
            int ry = y + i * 22;
            boolean hover = mx >= x0 && mx < x1 && my >= ry && my < ry + 20 && my >= centerY0 && my < centerY1;
            if (hover) g.fill(x0 - 2, ry, x1 + 2, ry + 20, ROW_HOVER);
            String rank = Integer.toString(i + 1);
            g.text(font, rank, x0 + 4 - font.width(rank) / 2, ry + 6, i == 0 ? GOLD : DIM, false);
            art(g, t.art(), x0 + 12, ry + 2, 16);
            int tx = x0 + 32;
            String label = hover ? t.artist() : tr("cuemymusic.stats.plays", plays);
            int lw = font.width(label);
            g.text(font, clip(t.title(), x1 - tx - lw - 6), tx, ry + 2, i == 0 ? GREEN : WHITE, false);
            g.text(font, clip(label, x1 - tx), x1 - Math.min(lw, x1 - tx), ry + 2, DIM, false);
            int bw = (int) Math.round((x1 - tx) * plays / (double) Math.max(1, max));
            g.fill(tx, ry + 13, x1, ry + 16, 0xFF262626);
            g.fill(tx, ry + 13, tx + bw, ry + 16, i == 0 ? GREEN : 0xFF1F7A43);
            int index = i, top0 = Math.max(ry, centerY0), bottom = Math.min(ry + 20, centerY1);
            if (bottom > top0) nextHits.add(new Hit(x0, top0, x1, bottom, () -> player.play("stats", top, index)));
        }
        return y + top.size() * 22;
    }

    /**
     * A 24-hour clock with a petal for each hour, as long as the listening in that
     * hour. Midnight is at the top. The busiest hour is green, and a white dot on
     * the rim is the time now.
     */
    private int listeningClock(GuiGraphicsExtractor g, int x0, int y, int x1, ListeningStats s) {
        g.text(font, tr("cuemymusic.stats.clock"), x0, y, WHITE, false);
        y += 16;
        double[] hours = s.hours();
        double max = 0;
        for (double h : hours) max = Math.max(max, h);
        int peak = s.peakHour();
        int r = Math.min(50, (x1 - x0) / 2 - 12), inner = Math.max(8, r / 4);
        int cx = (x0 + x1) / 2, cy = y + r + 10;
        for (int h = 0; h < 24; h++) {
            int len = max > 0 ? (int) Math.round((r - inner) * hours[h] / max) : 0;
            int color = h == peak ? GREEN : 0xFF2E7D4F;
            if (len == 0) {
                double a = (h + 0.5) / 24 * 2 * Math.PI - Math.PI / 2;
                int px = cx + (int) Math.round(Math.cos(a) * inner), py = cy + (int) Math.round(Math.sin(a) * inner);
                g.fill(px, py, px + 1, py + 1, 0xFF3A3A3A);
                continue;
            }
            // Three rays across the hour make a petal.
            for (int k = -1; k <= 1; k++) {
                double a = (h + 0.5 + k * 0.28) / 24 * 2 * Math.PI - Math.PI / 2;
                double cos = Math.cos(a), sin = Math.sin(a);
                int reach = inner + (k == 0 ? len : len * 4 / 5);
                for (int d = inner; d <= reach; d++) {
                    int px = cx + (int) Math.round(cos * d), py = cy + (int) Math.round(sin * d);
                    g.fill(px, py, px + 2, py + 2, color);
                }
            }
        }
        // The rim: a dot every hour, bigger every six.
        for (int h = 0; h < 24; h++) {
            double a = h / 24.0 * 2 * Math.PI - Math.PI / 2;
            int px = cx + (int) Math.round(Math.cos(a) * (r + 4)), py = cy + (int) Math.round(Math.sin(a) * (r + 4));
            int size = h % 6 == 0 ? 2 : 1;
            g.fill(px, py, px + size, py + size, FAINT);
        }
        g.text(font, "0", cx - font.width("0") / 2 + 1, cy - r - 13, FAINT, false);
        g.text(font, "12", cx - font.width("12") / 2 + 1, cy + r + 7, FAINT, false);
        g.text(font, "6", cx + r + 8, cy - 3, FAINT, false);
        g.text(font, "18", cx - r - 8 - font.width("18"), cy - 3, FAINT, false);
        LocalTime now = LocalTime.now();
        double a = (now.getHour() + now.getMinute() / 60.0) / 24 * 2 * Math.PI - Math.PI / 2;
        int nx = cx + (int) Math.round(Math.cos(a) * (r + 4)), ny = cy + (int) Math.round(Math.sin(a) * (r + 4));
        g.fill(nx - 1, ny - 1, nx + 2, ny + 2, WHITE);

        y = cy + r + 20;
        if (peak >= 0) {
            String type = tr("cuemymusic.stats.type." + (peak < 5 || peak >= 22 ? "night" : peak < 11 ? "morning"
                    : peak < 17 ? "day" : "evening"));
            String when = tr("cuemymusic.stats.peak", LocalTime.of(peak, 0).format(DateTimeFormatter.ofPattern("h a", Locale.getDefault())));
            g.text(font, type, cx - font.width(type) / 2, y, GREEN, false);
            g.text(font, clip(when, x1 - x0), cx - Math.min(font.width(when), x1 - x0) / 2, y + 11, DIM, false);
            y += 22;
        }
        return y;
    }

    /** A cell per day for the last weeks, Monday at the top, greener the more was heard. Hover a day for its time. */
    private int calendar(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my, ListeningStats s, LocalDate today) {
        g.text(font, tr("cuemymusic.stats.calendar"), x0, y, WHITE, false);
        y += 14;
        int cell = 7, step = 9, labelW = 12;
        int weeks = Math.clamp((x1 - x0 - labelW) / step, 4, 30);
        LocalDate first = today.minusDays(today.getDayOfWeek().getValue() - 1).minusWeeks(weeks - 1);
        double max = 0;
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) max = Math.max(max, s.day(d));
        Locale locale = Locale.getDefault();
        int gx = x0 + labelW, gy = y + 11;
        LocalDate hovered = null;
        int monthEnd = Integer.MIN_VALUE;
        for (int w = 0; w < weeks; w++) {
            LocalDate monday = first.plusWeeks(w);
            int cx = gx + w * step;
            if ((w == 0 || monday.getMonth() != monday.minusWeeks(1).getMonth()) && cx >= monthEnd) {
                String month = monday.getMonth().getDisplayName(TextStyle.SHORT, locale);
                g.text(font, month, cx, y, FAINT, false);
                monthEnd = cx + font.width(month) + 4;
            }
            for (int d = 0; d < 7; d++) {
                LocalDate date = monday.plusDays(d);
                if (date.isAfter(today)) continue;
                double sec = s.day(date);
                int level = sec <= 0 || max <= 0 ? 0 : 1 + Math.min(3, (int) (sec / max * 4 - 1e-9));
                int cy = gy + d * step;
                boolean hover = mx >= cx && mx < cx + step && my >= cy && my < cy + step && my >= centerY0 && my < centerY1;
                if (hover) hovered = date;
                if (date.equals(today) || hover) g.fill(cx - 1, cy - 1, cx + cell + 1, cy + cell + 1, hover ? WHITE : DIM);
                g.fill(cx, cy, cx + cell, cy + cell, HEAT[level]);
            }
        }
        for (int d = 0; d < 7; d += 2) {
            String day = java.time.DayOfWeek.of(d + 1).getDisplayName(TextStyle.NARROW, locale);
            g.text(font, day, x0, gy + d * step, FAINT, false);
        }
        int bottom = gy + 7 * step + 2, gridRight = gx + weeks * step - 2;
        if (hovered != null) {
            double sec = s.day(hovered);
            String label = hovered.format(DateTimeFormatter.ofPattern("EEE, MMM d", locale)) + "  "
                    + (sec > 0 ? longDuration(Math.max(60, sec)) : tr("cuemymusic.stats.nothing"));
            g.text(font, clip(label, x1 - gx), gx, bottom, WHITE, false);
        } else {
            // Less ■■■■■ More
            String less = tr("cuemymusic.stats.less"), more = tr("cuemymusic.stats.more");
            int lx = gridRight - font.width(more);
            g.text(font, more, lx, bottom, FAINT, false);
            for (int i = HEAT.length - 1; i >= 0; i--) {
                lx -= step;
                g.fill(lx, bottom, lx + cell, bottom + cell, HEAT[i]);
            }
            g.text(font, less, lx - 3 - font.width(less), bottom, FAINT, false);
        }
        return bottom + 10;
    }

    /** The five artists heard longest. */
    private int topArtists(GuiGraphicsExtractor g, int x0, int y, int x1, Map<String, ListeningStats.Song> songs) {
        g.text(font, tr("cuemymusic.stats.top_artists"), x0, y, WHITE, false);
        y += 14;
        Map<String, Double> byArtist = new HashMap<>();
        songs.forEach((id, song) -> {
            Track t = statsTrack(id);
            if (t != null && song.seconds > 0) byArtist.merge(t.artist(), song.seconds, Double::sum);
        });
        List<Map.Entry<String, Double>> top = byArtist.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(5).toList();
        if (top.isEmpty()) {
            g.text(font, tr("cuemymusic.stats.none"), x0, y, FAINT, false);
            return y + 12;
        }
        double max = top.get(0).getValue();
        for (int i = 0; i < top.size(); i++) {
            String artist = top.get(i).getKey();
            double sec = top.get(i).getValue();
            Art art = artistArt(artist);
            int ry = y + i * 20;
            art(g, art, x0, ry + 1, 16);
            int tx = x0 + 20;
            String time = longDuration(sec);
            int lw = font.width(time);
            g.text(font, clip(artist, x1 - tx - lw - 6), tx, ry + 1, WHITE, false);
            g.text(font, time, x1 - lw, ry + 1, DIM, false);
            int bw = (int) Math.round((x1 - tx) * sec / max);
            g.fill(tx, ry + 12, x1, ry + 15, 0xFF262626);
            g.fill(tx, ry + 12, tx + bw, ry + 15, i == 0 ? ARTIST_PURPLE : 0xFF5C4A99);
        }
        return y + top.size() * 20;
    }

    /** Time per dimension as a bar of that dimension's blocks, then who picked the music: you or the game. */
    private int whereAndWho(GuiGraphicsExtractor g, int x0, int y, int x1, ListeningStats s) {
        g.text(font, tr("cuemymusic.stats.where"), x0, y, WHITE, false);
        y += 14;
        record Place(String name, Art art, double seconds) {
        }
        List<Place> places = new ArrayList<>();
        double inWorlds = 0;
        for (Map.Entry<String, Double> e : s.dimensions().entrySet()) {
            String id = e.getKey();
            String path = id.substring(id.indexOf(':') + 1);
            String block = switch (id) {
                case "minecraft:overworld" -> "block/moss_block";
                case "minecraft:the_nether" -> "block/netherrack";
                case "minecraft:the_end" -> "block/end_stone";
                default -> "block/stone";
            };
            String name = id.startsWith("minecraft:") ? tr("cuemymusic.stats.dimension." + path)
                    : Character.toUpperCase(path.charAt(0)) + path.substring(1).replace('_', ' ');
            places.add(new Place(name, Art.block(block), e.getValue()));
            inWorlds += e.getValue();
        }
        double menus = s.totalSeconds() - inWorlds;
        if (menus > s.totalSeconds() * 0.01) places.add(new Place(tr("cuemymusic.stats.menus"), Art.block("block/oak_planks"), menus));
        places.sort(Comparator.comparingDouble(Place::seconds).reversed());
        double total = places.stream().mapToDouble(Place::seconds).sum();
        int barH = 12;
        g.fill(x0, y, x1, y + barH, 0xFF262626);
        double sum = 0;
        int px = x0;
        for (Place p : places) {
            sum += p.seconds;
            int ex = x0 + (int) Math.round((x1 - x0) * sum / total);
            if (ex <= px) continue;
            g.enableScissor(px, y, ex, y + barH);
            for (int tx = px; tx < ex; tx += barH) art(g, p.art, tx, y, barH);
            g.disableScissor();
            if (ex < x1) g.fill(ex, y, ex + 1, y + barH, BLACK);
            px = ex;
        }
        y += barH + 4;
        int lx = x0;
        for (Place p : places) {
            String label = p.name + " " + Math.round(100 * p.seconds / total) + "%";
            int iw = 11 + font.width(label) + 8;
            if (lx > x0 && lx + iw > x1) {
                lx = x0;
                y += 11;
            }
            art(g, p.art, lx, y, 8);
            g.text(font, label, lx + 11, y, DIM, false);
            lx += iw;
        }
        y += 18;

        g.text(font, tr("cuemymusic.stats.who"), x0, y, WHITE, false);
        y += 14;
        double you = s.pickedSeconds(), game = s.gameSeconds();
        double youShare = you + game > 0 ? you / (you + game) : 0;
        int split = x0 + (int) Math.round((x1 - x0) * youShare);
        g.fill(x0, y, x1, y + 8, GAME_BLUE);
        g.fill(x0, y, split, y + 8, GREEN);
        y += 11;
        String youLabel = tr("cuemymusic.stats.who.you", Math.round(100 * youShare));
        String gameLabel = tr("cuemymusic.stats.who.game", 100 - Math.round(100 * youShare));
        g.text(font, youLabel, x0, y, GREEN, false);
        g.text(font, gameLabel, x1 - font.width(gameLabel), y, GAME_BLUE, false);
        y += 12;
        if (s.effectSeconds() > 0) {
            Component effects = Component.translatable("cuemymusic.stats.effects", longDuration(s.effectSeconds()));
            g.textWithWordWrap(font, effects, x0, y, x1 - x0, FAINT, false);
            y += font.wordWrapHeight(effects, x1 - x0);
        }
        return y;
    }

    private int drawSettings(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
        int pad = 12;
        int left = x0 + pad;
        int right = x1 - pad;
        bigText(g, tr("cuemymusic.settings"), left, y + 10, 2, WHITE);
        cardButton(g, right, y + 12, tr("cuemymusic.tour.take"), false, mx, my, this::startTour);
        y += 36;
        Updates.Release update = Updates.available();
        if (update != null) {
            g.fill(left, y, right, y + 30, 0xFF1F3527);
            g.text(font, tr("cuemymusic.update.title", update.version()), left + 10, y + 6, WHITE, false);
            g.text(font, tr("cuemymusic.update.line"), left + 10, y + 17, DIM, false);
            cardButton(g, right - 24, y + 6, tr("cuemymusic.update.get"), true, mx, my, () -> Updates.open(update));
            closeButton(g, right - 18, y + 9, mx, my, () -> Updates.dismiss(update));
            y += 30 + SECTION_GAP;
        }

        // The mode first: everything below depends on it.
        g.text(font, tr("cuemymusic.settings.mode"), left, y, WHITE, false);
        y = section(y);
        y = drawModeSwitch(g, left, y, right, mx, my);
        y = drawModeKey(g, left, y + 4, right, mx, my);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.mode_cycle"), tr("cuemymusic.option.mode_cycle.desc"),
                cfg.modeKeyCyclesAll, () -> cfg.modeKeyCyclesAll = !cfg.modeKeyCyclesAll);
        y = drawPackMusic(g, left, y + 4, right, mx, my);
        y += SECTION_GAP;

        g.text(font, tr("cuemymusic.settings.playback"), left, y, WHITE, false);
        y = section(y);
        if (mode().equals("fx")) y = drawSongGap(g, left, y, right);
        y = sliderRow(g, left, y, right, tr("cuemymusic.option.crossfade"),
                cfg.crossfadeSeconds == 0 ? tr("cuemymusic.option.crossfade.off")
                        : tr("cuemymusic.option.crossfade.value", cfg.crossfadeSeconds),
                cfg.crossfadeSeconds / 12.0, f -> cfg.crossfadeSeconds = (int) Math.round(f * 12), 4 / 12.0, -1, true,
                "setting.crossfade", String.valueOf(cfg.crossfadeSeconds), text -> {
                    double v = text.equalsIgnoreCase(tr("cuemymusic.option.crossfade.off")) ? 0 : number(text);
                    if (Double.isFinite(v)) cfg.crossfadeSeconds = (int) Math.clamp(Math.round(v), 0, 12);
                }, mx, my);
        y = sliderRow(g, left, y, right, tr("cuemymusic.option.hold_seek"), tr("cuemymusic.option.crossfade.value", cfg.holdSeekSeconds),
                (cfg.holdSeekSeconds - 1) / 14.0, f -> cfg.holdSeekSeconds = 1 + (int) Math.round(f * 14), 4 / 14.0, -1, true,
                "setting.hold_seek", String.valueOf(cfg.holdSeekSeconds), text -> {
                    double v = number(text);
                    if (Double.isFinite(v)) cfg.holdSeekSeconds = (int) Math.clamp(Math.round(v), 1, 15);
                }, mx, my);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.skip_blend"), tr("cuemymusic.option.skip_blend.desc"),
                cfg.skipWithTransition, () -> cfg.skipWithTransition = !cfg.skipWithTransition);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.autoplay"), tr("cuemymusic.option.autoplay.desc"),
                cfg.autoplay, () -> cfg.autoplay = !cfg.autoplay);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.travel"), tr("cuemymusic.option.travel.desc"), cfg.pauseOnTravel,
                () -> cfg.pauseOnTravel = !cfg.pauseOnTravel);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.focus"), tr("cuemymusic.option.focus.desc"), cfg.pauseOnLostFocus,
                () -> cfg.pauseOnLostFocus = !cfg.pauseOnLostFocus);
        y = toggleRow(g, left, y, right, tr("cuemymusic.device.pause"), tr("cuemymusic.device.pause.desc"), cfg.pauseWhenDeviceGoes,
                () -> cfg.pauseWhenDeviceGoes = !cfg.pauseWhenDeviceGoes);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.skyblock"), tr("cuemymusic.option.skyblock.desc"),
                cfg.stopSkyBlockMusic, () -> cfg.stopSkyBlockMusic = !cfg.stopSkyBlockMusic);
        if (!CuePanels.all().isEmpty()) {
            // Only songs on add-on pages are affected, so these only show with an add-on.
            y = toggleRow(g, left, y, right, tr("cuemymusic.option.automix"), tr("cuemymusic.option.automix.desc"), cfg.automix,
                    () -> cfg.automix = !cfg.automix);
            y = toggleRow(g, left, y, right, tr("cuemymusic.option.outside"), tr("cuemymusic.option.outside.desc"),
                    cfg.keepOutOfRecordings, () -> cfg.keepOutOfRecordings = !cfg.keepOutOfRecordings);
        }
        y += SECTION_GAP;

        // Playlists downloaded from a link, brought up to date.
        g.text(font, tr("cuemymusic.settings.downloads"), left, y, WHITE, false);
        y = section(y);
        y = syncRow(g, left, y, right, mx, my);
        y += SECTION_GAP;

        g.text(font, tr("cuemymusic.settings.lyrics"), left, y, WHITE, false);
        y = section(y);
        y = drawLyricsStyle(g, left, y, right, mx, my);
        y += SECTION_GAP;

        g.text(font, tr("cuemymusic.settings.display"), left, y, WHITE, false);
        y = section(y);
        y = drawPlayerScale(g, left, y, right, mx, my);
        y += SECTION_GAP;

        g.text(font, tr("cuemymusic.settings.updates"), left, y, WHITE, false);
        y = section(y);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.updates"), tr("cuemymusic.option.updates.desc"), cfg.checkUpdates, () -> {
            cfg.checkUpdates = !cfg.checkUpdates;
            Updates.check();
        });
        y += SECTION_GAP;

        // Pitch, speed and the equalizer: what changes the sound itself.
        g.text(font, tr("cuemymusic.settings.sound"), left, y, WHITE, false);
        y = section(y);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.enabled"), tr("cuemymusic.option.enabled.desc"), cfg.enabled,
                () -> cfg.enabled = !cfg.enabled);
        double applying = applying();
        CueStream.Params heard = CueStream.heard(), target = CueStream.Params.now();
        boolean live = applying >= 0 && heard != null;
        y = sliderRow(g, left, y, right, tr("cuemymusic.option.pitch"),
                tr("cuemymusic.option.pitch.value", signed(cfg.pitchSemitones)), (cfg.pitchSemitones + 12) / 24.0,
                f -> cfg.pitchSemitones = (int) Math.round(f * 24) - 12, 0.5,
                live && heard.pitch() != target.pitch() ? applying : -1, cfg.enabled,
                "setting.pitch", signed(cfg.pitchSemitones), text -> {
                    double v = number(text);
                    if (Double.isFinite(v)) cfg.pitchSemitones = (int) Math.clamp(Math.round(v), -12, 12);
                }, mx, my);
        y = sliderRow(g, left, y, right, tr("cuemymusic.option.speed"),
                tr("cuemymusic.option.speed.value", String.format("%.2f", cfg.speed)), (cfg.speed - 0.5) / 1.5,
                f -> cfg.speed = Math.round((0.5 + f * 1.5) * 20) / 20.0, (1.0 - 0.5) / 1.5,
                live && heard.tempo() != target.tempo() ? applying : -1, cfg.enabled,
                "setting.speed", String.format("%.2f", cfg.speed), text -> {
                    double v = number(text);
                    if (Double.isFinite(v)) cfg.speed = Math.clamp(Math.round(v * 20) / 20.0, 0.5, 2.0);
                }, mx, my);
        y += SECTION_GAP;

        g.text(font, tr("cuemymusic.settings.equalizer"), left, y, WHITE, false);
        if (live && !java.util.Arrays.equals(heard.eq(), target.eq())) {
            applyingIcon(g, left + font.width(tr("cuemymusic.settings.equalizer")) + 5, y, applying);
        }
        y += 14;
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.eq"), tr("cuemymusic.option.eq.desc"), cfg.eqEnabled,
                () -> cfg.eqEnabled = !cfg.eqEnabled);

        // Preset chips, wrapping onto new lines as needed.
        int cx = left;
        for (Map.Entry<String, double[]> p : PRESETS.entrySet()) {
            String label = tr("cuemymusic.eq.preset." + p.getKey());
            int w = font.width(label) + 12;
            if (cx + w > right) {
                cx = left;
                y += 16;
            }
            boolean on = p.getKey().equals(cfg.eqPreset);
            boolean hover = mx >= cx && mx < cx + w && my >= y && my < y + 13;
            g.fill(cx, y, cx + w, y + 13, on ? WHITE : hover ? 0xFF3A3A3A : 0xFF2A2A2A);
            g.text(font, label, cx + 6, y + 3, on ? BLACK : WHITE, false);
            double[] gains = p.getValue();
            String presetKey = p.getKey();
            nextHits.add(new Hit(cx, y, cx + w, y + 13, () -> {
                cfg.eqGains = gains.clone();
                cfg.eqPreset = presetKey;
                cfg.eqEnabled = true;
                cfg.save();
            }));
            cx += w + 4;
        }
        y += 22;

        // Band sliders.
        int bands = Equalizer.FREQUENCIES.length;
        int areaW = Math.min(right - left, 260);
        int slotW = areaW / bands;
        int sliderH = 64;
        int dimColor = cfg.eqEnabled ? WHITE : FAINT;
        g.text(font, "+12", left, y, FAINT, false);
        g.text(font, "-12", left, y + sliderH - 8, FAINT, false);
        for (int b = 0; b < bands; b++) {
            int cxm = left + 18 + b * slotW + slotW / 2;
            int ty = y, by = y + sliderH;
            g.fill(cxm - 1, ty, cxm + 1, by, TRACK_BG);
            g.fill(cxm - 3, (ty + by) / 2, cxm + 3, (ty + by) / 2 + 1, FAINT);
            double gain = cfg.eqGains[b];
            double f = (gain + Equalizer.MAX_GAIN_DB) / (2 * Equalizer.MAX_GAIN_DB);
            int ky = by - (int) Math.round(f * (by - ty));
            int mid = (ty + by) / 2;
            if (cfg.eqEnabled && gain != 0) g.fill(cxm - 1, Math.min(ky, mid), cxm + 1, Math.max(ky, mid), GREEN);
            g.fill(cxm - 4, ky - 2, cxm + 4, ky + 2, dimColor);
            String label = frequencyLabel(Equalizer.FREQUENCIES[b]);
            g.text(font, label, cxm - font.width(label) / 2, by + 5, DIM, false);
            int band = b;
            nextDrags.add(new Drag(cxm - slotW / 2 + 2, ty - 3, cxm + slotW / 2 - 2, by + 3, true, v -> {
                double[] gains = cfg.eqGains.clone();
                gains[band] = Math.round((v * 2 - 1) * Equalizer.MAX_GAIN_DB * 2) / 2.0;
                cfg.eqGains = gains;
                cfg.eqPreset = "custom";
                cfg.eqEnabled = true;
            }, cfg::save));
        }
        y += sliderH + 18;
        return y;
    }

    // ----------------------------------------------------------------- lyrics

    /** The lyrics button: opens the Lyrics page, or goes back to the page it was opened from. */
    private void toggleLyrics() {
        if (view == View.LYRICS) {
            // Reopened on the Lyrics page, there's no page they came from: Home.
            if (lyricsFrom == null || lyricsFrom == View.LYRICS) openStart();
            else open(lyricsFrom, lyricsFromKey);
        } else {
            lyricsFrom = view;
            lyricsFromKey = key;
            open(View.LYRICS, null);
            lyricsScrolledAt = 0;
        }
    }

    /**
     * The song's lyrics, following the singing, in the look picked in Settings.
     * Line by line, as Spotify: big lines on the song's colour, the line being
     * sung in white, those sung already faded, those to come dark. Word by
     * word, as Apple Music: every line soft, and the line being sung filling
     * in with white a word at a time as each is sung. The page keeps the line
     * being sung in view unless you've just scrolled; a click on a line plays
     * from it.
     */
    private int drawLyrics(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
        Track t = player.current();
        boolean byWord = cfg.lyricsAnimation.equals("word");
        int[] colors = PackNames.gradient(t == null ? "" : t.title());
        if (t == null) g.fill(x0, centerY0, x1, centerY1, 0xFF2A2A2A);
        else if (byWord) g.fillGradient(x0, centerY0, x1, centerY1, shade(colors[0], 0.45f), shade(colors[1], 0.5f));
        else g.fill(x0, centerY0, x1, centerY1, shade(colors[0], 0.8f));
        int pad = 16, left = x0 + pad, w = x1 - x0 - 2 * pad, top = y;
        float scale = w >= 300 ? 2f : 1.5f;
        int wrap = (int) (w / scale);
        y += 20;
        if (t == null) return message(g, left, y, wrap, scale, tr("cuemymusic.lyrics.nothing"));
        LyricsLookup.Result r = CueLyrics.of(t);
        switch (r.status()) {
            case LOADING -> {
                return message(g, left, y, wrap, scale, tr("cuemymusic.lyrics.loading"));
            }
            case INSTRUMENTAL -> {
                return message(g, left, y, wrap, scale, tr("cuemymusic.lyrics.instrumental"));
            }
            case NONE -> {
                return message(g, left, y, wrap, scale, tr("cuemymusic.lyrics.none"));
            }
            case FAILED -> {
                y = message(g, left, y, wrap, scale, tr("cuemymusic.lyrics.failed"));
                String again = tr("cuemymusic.lyrics.retry");
                int bw = font.width(again) + 16;
                boolean hover = mx >= left && mx < left + bw && my >= y && my < y + 16;
                g.fill(left, y, left + bw, y + 16, hover ? 0xFFFFFFFF : 0xE6FFFFFF);
                g.text(font, again, left + 8, y + 4, BLACK, false);
                nextHits.add(new Hit(left, y, left + bw, y + 16, () -> CueLyrics.retry(t)));
                return y + 24;
            }
            default -> {
            }
        }
        Lyrics lyrics = r.lyrics();
        if (!lyrics.timed()) {
            g.text(font, tr("cuemymusic.lyrics.untimed"), left, y, 0xB3FFFFFF, false);
            y += 16;
        }
        long ms = (long) ((seekPreview >= 0 ? seekPreview : player.smoothPosition()) * 1000);
        int now = lyrics.lineAt(ms);
        int nowY = -1;
        int rowH = (int) Math.ceil(font.lineHeight * scale);
        for (int i = 0; i < lyrics.lines().size(); i++) {
            Lyrics.Line line = lyrics.lines().get(i);
            List<Placed> words = layout(line, wrap);
            int rows = words.isEmpty() ? 1 : words.getLast().row() + 1, h = rows * rowH;
            boolean onScreen = y + h >= centerY0 && y < centerY1;
            boolean hover = lyrics.timed() && onScreen && mx >= left && mx < left + w && my >= y && my < y + h;
            if (i == now) nowY = y;
            if (onScreen) {
                for (Placed p : words) {
                    int wx = left + Math.round(p.x() * scale), wy = y + p.row() * rowH;
                    if (!lyrics.timed()) {
                        word(g, p.word().text(), wx, wy, scale, WHITE);
                    } else if (!byWord) {
                        word(g, p.word().text(), wx, wy, scale,
                                i == now ? WHITE : hover ? 0xE6FFFFFF : i < now ? 0xB3FFFFFF : 0xE6000000);
                    } else {
                        // The line being sung fills in; the one before fades back once the next starts.
                        double lit = i == now ? 1 : i == now - 1 ? 1 - Math.clamp((ms - lyrics.lines().get(now).ms()) / LINE_FADE_MS, 0, 1) : 0;
                        double sung = lit > 0 ? Lyrics.sung(p.word(), ms) : 0;
                        boolean held = p.word().ms() >= 0 && p.word().endMs() - p.word().ms() >= HELD_MS;
                        appleWord(g, p.word().text(), wx, wy, scale, hover ? 0x99 : 0x59, sung, lit, held);
                    }
                }
            }
            if (lyrics.timed()) {
                double at = line.ms() / 1000.0;
                nextHits.add(new Hit(left, y, left + w, y + h, () -> {
                    player.seek(at);
                    lyricsScrolledAt = 0;
                }));
            }
            y += h + (int) (6 * scale);
        }
        y += 12;
        g.text(font, tr("cuemymusic.lyrics.source", lyrics.source()), left, y, 0xB3FFFFFF, false);
        y += 20;
        // Following the singing: the line being sung a third of the way down, eased there.
        int visible = centerY1 - centerY0;
        if (nowY >= 0 && System.currentTimeMillis() - lyricsScrolledAt > 3000) {
            double want = Math.max(0, nowY - top - visible / 3.0);
            scroll += (want - scroll) * 0.15;
        }
        // Room below the last line, so it too can come up to the third.
        return y + visible / 2;
    }

    /** A word of a line, where it goes: its row, and how far in at scale 1. */
    private record Placed(Lyrics.Word word, int row, int x) {
    }

    /** A line's words in rows {@code wrap} wide at scale 1. Lines without words of their own are split into them, untimed. */
    private List<Placed> layout(Lyrics.Line line, int wrap) {
        List<Lyrics.Word> words = line.words();
        if (words.isEmpty()) {
            List<Lyrics.Word> split = new ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+\\s*").matcher(line.text());
            while (m.find()) split.add(new Lyrics.Word(-1, -1, m.group()));
            words = split;
        }
        List<Placed> out = new ArrayList<>();
        int row = 0, x = 0;
        for (Lyrics.Word word : words) {
            int ww = font.width(word.text().stripTrailing());
            if (x > 0 && x + ww > wrap) {
                row++;
                x = 0;
            }
            out.add(new Placed(word, row, x));
            x += font.width(word.text());
        }
        return out;
    }

    /** How long a sung line takes to fade back, and how long a held note must be to glow. */
    private static final double LINE_FADE_MS = 450;
    private static final long HELD_MS = 1000;
    /** How wide the fill's soft edge is, and how far a sung word rises, at scale 1. */
    private static final double FILL_EDGE = 5;
    private static final float RISE = 1.5f;

    /**
     * A word as Apple Music sings it: lit white from its left as it's sung, the edge
     * soft over a few pixels rather than a hard cut, rising a little as it fills,
     * and glowing while a held note is sung. {@code soft} is the alpha of a word not
     * lit; {@code lit} dims the whole word, for a line fading back.
     */
    private void appleWord(GuiGraphicsExtractor g, String text, int x, int y, float scale, int soft, double sung, double lit, boolean held) {
        float rise = (float) (RISE * lit * (1 - Math.pow(1 - sung, 3)));
        int total = font.width(text.stripTrailing());
        g.pose().pushMatrix();
        g.pose().translate(x, y - rise * scale);
        g.pose().scale(scale, scale);
        double glow = held ? lit * Math.sin(Math.PI * sung) : 0;
        if (glow > 0.02) {
            // A soft halo: the word again, faint, a little way round it.
            int halo = (int) Math.round(0x40 * glow) << 24 | 0xFFFFFF;
            for (float[] o : new float[][]{{-0.75f, 0}, {0.75f, 0}, {0, -0.75f}, {0, 0.75f}, {-0.5f, -0.5f}, {0.5f, 0.5f}}) {
                g.pose().pushMatrix();
                g.pose().translate(o[0], o[1]);
                g.text(font, text, 0, 0, halo, false);
                g.pose().popMatrix();
            }
        }
        int cx = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String letter = new String(Character.toChars(cp));
            int w = font.width(letter);
            double fill = total == 0 ? sung : Math.clamp((sung * total - (cx + w / 2.0)) / FILL_EDGE + 0.5, 0, 1);
            int alpha = (int) Math.round(soft + (255 - soft) * fill * lit);
            g.text(font, letter, cx, 0, alpha << 24 | 0xFFFFFF, false);
            cx += w;
            i += Character.charCount(cp);
        }
        g.pose().popMatrix();
    }

    private void word(GuiGraphicsExtractor g, String text, int x, int y, float scale, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, color, false);
        g.pose().popMatrix();
    }

    /** A message in place of lyrics, big as they'd be. Returns the y below. */
    private int message(GuiGraphicsExtractor g, int left, int y, int wrap, float scale, String text) {
        Component c = Component.literal(text);
        g.pose().pushMatrix();
        g.pose().translate(left, y);
        g.pose().scale(scale, scale);
        g.textWithWordWrap(font, c, 0, 0, wrap, WHITE, false);
        g.pose().popMatrix();
        return y + (int) Math.ceil(font.wordWrapHeight(c, wrap) * scale) + 12;
    }

    /** The player's own GUI scale: the game's, or 1 up to the biggest the window takes. */
    private int drawPlayerScale(GuiGraphicsExtractor g, int left, int y, int right, int mx, int my) {
        int most = Math.min(8, minecraft.getWindow().calculateScale(0, minecraft.options.forceUnicodeFont().get()));
        // While dragging, the player keeps its size: it changes on letting go, so the slider stays under the mouse.
        int at = Math.min(scaleDraft >= 0 ? scaleDraft : cfg.playerScale, most);
        String game = tr("cuemymusic.option.scale.game");
        y = sliderRow(g, left, y, right, tr("cuemymusic.option.scale"), at == 0 ? game : String.valueOf(at), at / (double) most,
                f -> scaleDraft = (int) Math.round(f * most), 0, -1, true,
                "setting.scale", at == 0 ? game : String.valueOf(at), text -> {
                    double v = text.equalsIgnoreCase(game) ? 0 : number(text);
                    if (Double.isFinite(v)) cfg.playerScale = (int) Math.clamp(Math.round(v), 0, most);
                }, mx, my, () -> {
                    if (scaleDraft >= 0) cfg.playerScale = scaleDraft;
                    scaleDraft = -1;
                    cfg.save();
                });
        Component what = Component.translatable("cuemymusic.option.scale.desc");
        g.textWithWordWrap(font, what, left, y - 4, right - left, DIM, false);
        return y - 4 + font.wordWrapHeight(what, right - left) + 6;
    }

    /** Which mode resource packs' songs play in: with the game's music, as the game plays them, or with downloads. */
    private int drawPackMusic(GuiGraphicsExtractor g, int left, int y, int right, int mx, int my) {
        g.text(font, tr("cuemymusic.option.pack_music"), left, y, WHITE, false);
        y += 12;
        y = segmented(g, left, y, right, mx, my, List.of(tr("cuemymusic.mode.fx"), tr("cuemymusic.mode.addons")),
                cfg.packMusicInAddOns ? 1 : 0, i -> {
                    cfg.packMusicInAddOns = i == 1;
                    cfg.save();
                });
        Component how = Component.translatable(cfg.packMusicInAddOns ? "cuemymusic.option.pack_music.addons.desc"
                : "cuemymusic.option.pack_music.fx.desc");
        g.textWithWordWrap(font, how, left, y, right - left, FAINT, false);
        return y + font.wordWrapHeight(how, right - left) + 8;
    }

    /** Where lyrics show in game, besides the Lyrics page, and how the page follows the singing. */
    private int drawLyricsStyle(GuiGraphicsExtractor g, int left, int y, int right, int mx, int my) {
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.lyrics_subtitles"), tr("cuemymusic.option.lyrics_subtitles.desc"),
                cfg.lyricsInSubtitles, () -> cfg.lyricsInSubtitles = !cfg.lyricsInSubtitles);
        y = toggleRow(g, left, y, right, tr("cuemymusic.option.censor_lyrics"), tr("cuemymusic.option.censor_lyrics.desc"),
                cfg.censorLyrics, () -> cfg.censorLyrics = !cfg.censorLyrics);
        // The subtitles only show with the game's Show Subtitles on: offered here rather than turned on behind your back.
        if (cfg.lyricsInSubtitles && !minecraft.options.showSubtitles().get()) {
            String on = tr("cuemymusic.lyrics.subtitles_on");
            int w = font.width(on) + 12;
            boolean hover = mx >= left && mx < left + w && my >= y && my < y + 15;
            g.fill(left, y, left + w, y + 15, hover ? 0xFF3A3A3A : 0xFF2A2A2A);
            g.text(font, on, left + 6, y + 4, WHITE, false);
            nextHits.add(new Hit(left, y, left + w, y + 15, () -> {
                minecraft.options.showSubtitles().set(true);
                minecraft.options.save();
            }));
            y += 21;
        }
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("evergreenhud")) {
            y = toggleRow(g, left, y, right, tr("cuemymusic.option.lyrics_evergreen"), tr("cuemymusic.option.lyrics_evergreen.desc"),
                    cfg.lyricsInEvergreen, () -> cfg.lyricsInEvergreen = !cfg.lyricsInEvergreen);
        }
        // How the Lyrics page follows the singing.
        g.text(font, tr("cuemymusic.lyrics.animation"), left, y, WHITE, false);
        y += 12;
        List<String> looks = List.of("line", "word");
        y = segmented(g, left, y, right, mx, my, looks.stream().map(a -> tr("cuemymusic.lyrics.animation." + a)).toList(),
                looks.indexOf(cfg.lyricsAnimation), i -> {
                    cfg.lyricsAnimation = looks.get(i);
                    cfg.save();
                });
        Component how = Component.translatable("cuemymusic.lyrics.animation." + cfg.lyricsAnimation + ".desc");
        g.textWithWordWrap(font, how, left, y, right - left, FAINT, false);
        y += font.wordWrapHeight(how, right - left) + 4;
        return y;
    }

    /** The mode key: what it's bound to, which opens the game's Controls to change it, and what it does. */
    private int drawModeKey(GuiGraphicsExtractor g, int left, int y, int right, int mx, int my) {
        net.minecraft.client.KeyMapping k = CueMyMusicClient.modeKey();
        String bound = k.isUnbound() ? tr("cuemymusic.option.mode_key.unbound") : k.getTranslatedKeyMessage().getString();
        String change = tr("cuemymusic.option.mode_key.change");
        g.text(font, tr("cuemymusic.option.mode_key"), left, y + 1, WHITE, false);
        String desc = tr(cfg.modeKeyCyclesAll ? "cuemymusic.option.mode_key.desc_all" : "cuemymusic.option.mode_key.desc");
        int cw = font.width(change) + 12, cx = right - cw;
        g.text(font, clip(desc, cx - left - font.width(bound) - 16), left, y + 11, DIM, false);
        g.text(font, bound, cx - 8 - font.width(bound), y + 6, k.isUnbound() ? FAINT : GREEN, false);
        boolean hover = mx >= cx && mx < right && my >= y + 2 && my < y + 17;
        g.fill(cx, y + 2, right, y + 17, hover ? 0xFF3A3A3A : 0xFF2A2A2A);
        g.text(font, change, cx + 6, y + 6, WHITE, false);
        nextHits.add(new Hit(cx, y + 2, right, y + 17, () -> openKeyBinds(k)));
        return y + 24;
    }

    /** The game's Key Binds, scrolled so {@code key} is in the middle, rather than at the top of every key in the game. */
    private void openKeyBinds(net.minecraft.client.KeyMapping key) {
        var screen = new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(this, minecraft.options);
        minecraft.gui.setScreen(screen);
        try {
            java.lang.reflect.Field listField = screen.getClass().getDeclaredField("keyBindsList");
            listField.setAccessible(true);
            var list = (net.minecraft.client.gui.screens.options.controls.KeyBindsList) listField.get(screen);
            java.lang.reflect.Field field = net.minecraft.client.gui.screens.options.controls.KeyBindsList.KeyEntry.class.getDeclaredField("key");
            field.setAccessible(true);
            for (int i = 0; i < list.children().size(); i++) {
                if (list.children().get(i) instanceof net.minecraft.client.gui.screens.options.controls.KeyBindsList.KeyEntry e && field.get(e) == key) {
                    list.setScrollAmount(list.getRowTop(i) - list.getY() + list.scrollAmount() - list.getHeight() / 2.0 + 10);
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Left at the top, as the game opens it.
        }
    }

    /** Vanilla + FX's time between the game's songs: the game's Frequency, or a set time; short enough, its songs blend. */
    private int drawSongGap(GuiGraphicsExtractor g, int left, int y, int right) {
        List<Integer> steps = CueConfig.SONG_GAPS;
        int at = Math.max(0, steps.indexOf(cfg.songGap));
        y = sliderRow(g, left, y, right, tr("cuemymusic.option.gap"), gapLabel(cfg.songGap), at / (double) (steps.size() - 1),
                f -> {
                    int gap = steps.get((int) Math.round(f * (steps.size() - 1)));
                    if (gap == cfg.songGap) return;
                    cfg.songGap = gap;
                    player.songGapChanged();
                }, 0, -1);
        boolean constant = minecraft.options.musicFrequency().get() == net.minecraft.client.sounds.MusicManager.MusicFrequency.CONSTANT;
        boolean blends = cfg.songGap >= 0 ? cfg.songGap <= 5 : constant;
        Component note = Component.translatable(blends ? "cuemymusic.option.gap.blends"
                : cfg.songGap < 0 ? "cuemymusic.option.gap.game" : "cuemymusic.option.gap.desc");
        g.textWithWordWrap(font, note, left, y - 4, right - left, FAINT, false);
        return y + font.wordWrapHeight(note, right - left);
    }

    /** "Game's Frequency", "None", "15 s" or "2 min". */
    private static String gapLabel(int seconds) {
        if (seconds < 0) return tr("cuemymusic.option.gap.frequency");
        if (seconds == 0) return tr("cuemymusic.option.gap.none");
        return seconds < 60 ? tr("cuemymusic.option.gap.seconds", seconds) : tr("cuemymusic.option.gap.minutes", seconds / 60);
    }

    private int toggleRow(GuiGraphicsExtractor g, int left, int y, int right, String label, String desc, boolean on, Runnable flip) {
        g.text(font, label, left, y + 1, WHITE, false);
        // The description wraps rather than being cut off, as a setting's text is the only place it's explained.
        Component text = Component.literal(desc);
        int tw = right - left - 34;
        g.textWithWordWrap(font, text, left, y + 11, tw, DIM, false);
        int more = Math.max(0, font.wordWrapHeight(text, tw) - font.lineHeight);
        int sw = 22, sh = 11;
        int sx = right - sw;
        g.fill(sx, y + 4, sx + sw, y + 4 + sh, on ? GREEN : TRACK_BG);
        int knob = on ? sx + sw - sh + 1 : sx + 1;
        g.fill(knob, y + 5, knob + sh - 2, y + 4 + sh - 1, on ? BLACK : WHITE);
        nextHits.add(new Hit(sx - 4, y, sx + sw + 4, y + 20, () -> {
            flip.run();
            cfg.save();
        }));
        return y + 24 + more;
    }

    private int sliderRow(GuiGraphicsExtractor g, int left, int y, int right, String label, String value, double fraction,
            DoubleConsumer set, double defaultFraction, double applying) {
        return sliderRow(g, left, y, right, label, value, fraction, set, defaultFraction, applying, cfg.enabled, null, null, null, 0, 0, cfg::save);
    }

    /**
     * A slider with its value at the right. With a {@code key}, the value can also be typed: clicked, it takes
     * {@code edit} to change, and Enter hands the text to {@code typed}.
     */
    private int sliderRow(GuiGraphicsExtractor g, int left, int y, int right, String label, String value, double fraction,
            DoubleConsumer set, double defaultFraction, double applying, boolean active, String key, String edit,
            Consumer<String> typed, int mx, int my) {
        return sliderRow(g, left, y, right, label, value, fraction, set, defaultFraction, applying, active, key, edit, typed, mx, my,
                cfg::save);
    }

    private int sliderRow(GuiGraphicsExtractor g, int left, int y, int right, String label, String value, double fraction,
            DoubleConsumer set, double defaultFraction, double applying, boolean active, String key, String edit,
            Consumer<String> typed, int mx, int my, Runnable release) {
        g.text(font, label, left, y + 1, WHITE, false);
        // While the change is on its way, the value is dimmed with a ring that fills until it's heard.
        int color = applying >= 0 ? DIM : GREEN;
        int vx = key == null ? right - font.width(value) : valueField(g, right, y, key, value, edit, color, typed, mx, my);
        if (key == null) g.text(font, value, vx, y + 1, color, false);
        if (applying >= 0) applyingIcon(g, vx - 11, y + 1, applying);
        int bx0 = left, bx1 = right, by = y + 15;
        g.fill(bx0, by, bx1, by + 3, TRACK_BG);
        int dx = bx0 + (int) Math.round(defaultFraction * (bx1 - bx0));
        g.fill(dx, by - 2, dx + 1, by + 5, FAINT);
        int kx = bx0 + (int) Math.round(Math.clamp(fraction, 0, 1) * (bx1 - bx0));
        g.fill(bx0, by, kx, by + 3, active ? GREEN : FAINT);
        g.fill(kx - 3, by - 3, kx + 3, by + 6, WHITE);
        nextDrags.add(new Drag(bx0 - 4, by - 6, bx1 + 4, by + 9, false, set, release));
        return y + 26;
    }

    /** A slider's value that can be typed into: the value, boxed on hover, an edit box once clicked. Returns its left edge. */
    private int valueField(GuiGraphicsExtractor g, int right, int y, String key, String value, String edit, int color,
            Consumer<String> typed, int mx, int my) {
        EditBox box = fields.computeIfAbsent(key, k -> {
            EditBox b = new EditBox(font, 0, 0, 40, 9, Component.empty());
            b.setBordered(false);
            b.setMaxLength(8);
            b.setTextShadow(false);
            return b;
        });
        fieldSubmits.put(key, text -> {
            typed.accept(text.trim());
            cfg.save();
            unfocusField();
        });
        boolean focused = box == focusedField;
        if (!focused) box.setValue(edit);
        int x0 = right - Math.max(font.width(value), 24) - 8, y0 = y - 2, y1 = y + 11;
        boolean hover = mx >= x0 && mx < right && my >= y0 && my < y1;
        if (focused || hover) {
            g.fill(x0, y0, right, y1, focused ? WHITE : 0xFF3A3A3A);
            g.fill(x0 + 1, y0 + 1, right - 1, y1 - 1, 0xFF242424);
        }
        if (focused) {
            box.setX(x0 + 4);
            box.setY(y + 1);
            box.setWidth(right - x0 - 8);
            box.extractRenderState(g, mx, my, partialTick);
        } else {
            g.text(font, value, right - 4 - font.width(value), y + 1, color, false);
        }
        int top = Math.max(y0, centerY0), bottom = Math.min(y1, centerY1);
        if (bottom > top) nextFieldHits.add(new FieldHit(x0, top, right, bottom, key, nextHits.size()));
        return x0;
    }

    /** The number in typed text, ignoring signs of units like "x" or "s"; NaN with none. */
    private static double number(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[-+]?\\d*[.,]?\\d+").matcher(text);
        return m.find() ? Double.parseDouble(m.group().replace(',', '.')) : Double.NaN;
    }

    /** Sync playlists: what it does, and a button with how many there are, or how to get one. */
    private int syncRow(GuiGraphicsExtractor g, int left, int y, int right, int mx, int my) {
        int links = DownloadsPanel.syncedPlaylists();
        g.text(font, tr("cuemymusic.option.sync"), left, y + 1, WHITE, false);
        String desc = tr(links == 0 ? "cuemymusic.option.sync.none" : "cuemymusic.option.sync.desc");
        boolean busy = DownloadsPanel.syncing();
        String label = tr(busy ? "cuemymusic.option.sync.running" : "cuemymusic.option.sync.button", links);
        int bw = font.width(label) + 12, bx = right - bw;
        Component text = Component.literal(desc);
        g.textWithWordWrap(font, text, left, y + 11, bx - left - 8, DIM, false);
        int more = Math.max(0, font.wordWrapHeight(text, bx - left - 8) - font.lineHeight);
        if (links > 0) {
            boolean hover = !busy && mx >= bx && mx < right && my >= y + 3 && my < y + 18;
            g.fill(bx, y + 3, right, y + 18, busy ? 0xFF242424 : hover ? 0xFF3A3A3A : 0xFF2A2A2A);
            g.text(font, label, bx + 6, y + 7, busy ? DIM : WHITE, false);
            if (!busy) nextHits.add(new Hit(bx, y + 3, right, y + 18, () -> {
                DownloadsPanel.syncNow();
                showToast(tr("cuemymusic_downloads.sync.started", links));
            }));
        }
        return y + 24 + more;
    }

    /** The space below a section's heading. */
    private static int section(int y) {
        return y + 14;
    }

    private static final int SECTION_GAP = 10;
    /** The GUI scale being dragged to, or -1. */
    private int scaleDraft = -1;

    // ------------------------------------------------------ now playing, queue

    /** The now playing panel pushed away: a thin strip with an arrow in the middle that brings it back. */
    private void drawCollapsedNowPlaying(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int mx, int my) {
        g.fill(x0, y0, x1, y1, PANEL);
        int bh = 28, by = (y0 + y1 - bh) / 2;
        boolean hover = mx >= x0 && mx < x1 && my >= y0 && my < y1;
        if (hover) g.fill(x0, y0, x1, y1, ROW_HOVER);
        int color = hover ? WHITE : DIM, cx = (x0 + x1) / 2 - 2, cy = (by + bh / 2) - 3;
        // A chevron pointing left: the panel comes out that way.
        for (int i = 0; i < 4; i++) {
            g.fill(cx + i, cy + 3 - i, cx + i + 1, cy + 4 + i, color);
        }
        // The whole strip opens the panel.
        nextHits.add(new Hit(x0, y0, x1, y1, () -> {
            cfg.nowPlayingWidth = 0;
            cfg.save();
        }));
        npScrollMax = 0;
    }

    private void drawNowPlaying(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int mx, int my) {
        g.fill(x0, y0, x1, y1, PANEL);
        Track t = player.current();
        int pad = 8;
        int w = x1 - x0 - pad * 2;
        int left = x0 + pad;
        queueRows = 0;
        queueFit = 0;
        if (t == null) {
            g.text(font, tr("cuemymusic.now_playing"), left, y0 + 7, WHITE, false);
            // Add-ons with no add-on songs stays quiet: say why.
            Component none = Component.translatable(mode().equals("addons") && MusicLibrary.addOnMusic().isEmpty()
                    ? "cuemymusic.now_playing.no_addons" : "cuemymusic.now_playing.none");
            g.textWithWordWrap(font, none, left, y0 + 24, w, DIM, false);
            drawQueue(g, x0, y0 + 24 + font.wordWrapHeight(none, w) + 12, x1, y1, mx, my);
            return;
        }
        if (queueOpen) {
            drawQueuePanel(g, t, x0, y0, x1, y1, mx, my);
            return;
        }
        // As Spotify's Now playing view: where it's playing from, the art, title and artist, then cards
        // for the lyrics, the artist, the credits and the next song. It scrolls when it's taller than the panel.
        npX0 = x0;
        npX1 = x1;
        npTop = y0;
        npBottom = y1;
        npScroll = Math.clamp(npScroll, 0, npScrollMax);
        g.enableScissor(x0, y0, x1, y1);
        int y = y0 + 7 - (int) Math.round(npScroll);
        Object list = player.playingList();
        String from = list == null ? tr("cuemymusic.now_playing.from_game") : tr("cuemymusic.now_playing.from", listName(list));
        marquee(g, from, left, y, w, WHITE, 1);
        int size = Math.min(w, (y1 - y0) * 3 / 5);
        art(g, t.art(), left + (w - size) / 2, y + 13, size);
        y += 18 + size;
        marquee(g, t.title(), left, y, w, WHITE, 1.5f);
        y += 15;
        marquee(g, t.artist(), left, y, w - 24, DIM, 1);
        boolean liked = isLiked(t);
        int hx = left + w - 7;
        boolean heartHover = mx >= hx - 2 && mx < hx + 9 && my >= y - 2 && my < y + 8;
        heartIcon(g, hx, y + 1, liked, liked ? GREEN : heartHover ? WHITE : DIM);
        npHit(hx - 2, y - 2, hx + 9, y + 8, () -> toggleLiked(t));
        if (dislikable(t)) {
            int dx = hx - 14;
            boolean disliked = isDisliked(t);
            boolean dislikeHover = mx >= dx - 2 && mx < dx + 11 && my >= y - 2 && my < y + 11;
            dislikeIcon(g, dx, y, disliked, disliked ? RED : dislikeHover ? WHITE : DIM);
            npHit(dx - 2, y - 2, dx + 11, y + 11, () -> toggleDisliked(t));
        }
        y += 18;
        y = lyricsCard(g, t, left, y, left + w, mx, my);
        y = artistCard(g, t, left, y, left + w, mx, my);
        y = creditsCard(g, t, left, y, left + w, mx, my);
        y = nextCard(g, left, y, left + w, mx, my);
        g.disableScissor();
        npScrollMax = Math.max(0, y + (int) Math.round(npScroll) - y1);
        if (npScrollMax > 0) {
            // Scrollbar along the right edge.
            int barH = y1 - y0, thumbH = Math.max(12, barH * barH / (barH + npScrollMax));
            int thumbY = y0 + (int) Math.round((barH - thumbH) * npScroll / npScrollMax);
            g.fill(x1 - 3, thumbY, x1 - 2, thumbY + thumbH, FAINT);
        }
    }

    /** A click on the Now playing view, only where it's in sight. */
    private void npHit(int x0, int y0, int x1, int y1, Runnable run) {
        int top = Math.max(y0, npTop), bottom = Math.min(y1, npBottom);
        if (bottom > top) nextHits.add(new Hit(x0, top, x1, bottom, run));
    }

    /** A card's background and heading, as Spotify's. Returns where its content starts. */
    private int card(GuiGraphicsExtractor g, int left, int y, int right, int bottom, int color, String heading) {
        g.fill(left, y, right, bottom, color);
        g.text(font, clip(heading, right - left - 16), left + 8, y + 8, WHITE, false);
        return y + 22;
    }

    private static final int CARD = 0xFF1F1F1F;

    /** A key as the player's key handling takes it. */
    private static final java.util.function.Function<KeyEvent, KeyEvent> MEDIA_KEY = e -> e;

    /**
     * The lines being sung, on the song's colour, as Spotify's lyrics card: a preview of three
     * lines with Show more, which opens it in place to more lines, each a click away from
     * playing, with Show less and a button to the Lyrics page. Only for songs with lyrics.
     */
    private int lyricsCard(GuiGraphicsExtractor g, Track t, int left, int y, int right, int mx, int my) {
        LyricsLookup.Result r = CueLyrics.of(t);
        if (r.lyrics() == null) return y;
        Lyrics lyrics = r.lyrics();
        List<Lyrics.Line> lines = lyrics.lines();
        int wrap = right - left - 16;
        long ms = (long) (player.smoothPosition() * 1000);
        // From the line being sung; before the first, from the start.
        int at = lyrics.timed() ? lyrics.lineAt(ms) : -1;
        int most = lyricsCardOpen ? 10 : 3, mostRows = lyricsCardOpen ? 16 : 5;
        List<Integer> shown = new ArrayList<>();
        List<List<Placed>> placed = new ArrayList<>();
        int rows = 0;
        for (int i = Math.max(0, at); i < lines.size() && shown.size() < most && rows < mostRows; i++) {
            if (lines.get(i).text().equals(Lyrics.BREAK) && i != at) continue;
            List<Placed> p = layout(lines.get(i), wrap);
            shown.add(i);
            placed.add(p);
            rows += p.isEmpty() ? 1 : p.getLast().row() + 1;
        }
        int h = 22 + rows * 11 + 4 + 18;
        int[] colors = PackNames.gradient(t.title());
        boolean hover = !lyricsCardOpen && mx >= left && mx < right && my >= y && my < y + h && my >= npTop && my < npBottom;
        int top = card(g, left, y, right, y + h, shade(colors[0], hover ? 0.9f : 0.8f),
                tr(lyricsCardOpen ? "cuemymusic.now_playing.lyrics" : "cuemymusic.now_playing.lyrics_preview"));
        // A click on the preview opens it, as Show more does.
        if (!lyricsCardOpen) npHit(left, y, right, y + h, () -> lyricsCardOpen = true);
        int row = 0;
        for (int k = 0; k < shown.size(); k++) {
            int i = shown.get(k);
            List<Placed> p = placed.get(k);
            int lineRows = p.isEmpty() ? 1 : p.getLast().row() + 1, ly = top + row * 11;
            boolean lineHover = lyricsCardOpen && lyrics.timed() && mx >= left && mx < right && my >= ly - 1 && my < ly + lineRows * 11
                    && my >= npTop && my < npBottom;
            // The line being sung in white, the rest dark, as on Spotify.
            int color = at < 0 || i == at || lineHover ? WHITE : 0xE6000000;
            for (Placed pl : p) g.text(font, pl.word().text(), left + 8 + pl.x(), ly + pl.row() * 11, color, false);
            if (lyricsCardOpen && lyrics.timed()) {
                double from = lines.get(i).ms() / 1000.0;
                npHit(left, ly - 1, right, ly + lineRows * 11, () -> player.seek(from));
            }
            row += lineRows;
        }
        // Show more or less, a white pill at the bottom right.
        String pill = tr(lyricsCardOpen ? "cuemymusic.now_playing.show_less" : "cuemymusic.now_playing.show_more");
        int pw = font.width(pill) + 12, px = right - 8 - pw, py = y + h - 8 - 13;
        boolean pillHover = mx >= px && mx < px + pw && my >= py && my < py + 13 && my >= npTop && my < npBottom;
        g.fill(px + 1, py, px + pw - 1, py + 13, pillHover ? 0xFFFFFFFF : 0xFFF0F0F0);
        g.fill(px, py + 1, px + pw, py + 12, pillHover ? 0xFFFFFFFF : 0xFFF0F0F0);
        g.text(font, pill, px + 6, py + 3, BLACK, false);
        npHit(px, py, px + pw, py + 13, () -> lyricsCardOpen = !lyricsCardOpen);
        if (lyricsCardOpen) {
            // To the Lyrics page, as Spotify's full screen button.
            int ix = right - 15, iy = y + 8;
            boolean iconHover = mx >= ix - 3 && mx < ix + 10 && my >= iy - 3 && my < iy + 10 && my >= npTop && my < npBottom;
            expandIcon(g, ix, iy, iconHover ? WHITE : 0xCCFFFFFF);
            if (iconHover) tooltip = List.of(tr("cuemymusic.lyrics.open"));
            npHit(ix - 3, iy - 3, ix + 10, iy + 10, () -> {
                if (view != View.LYRICS) toggleLyrics();
            });
        }
        return y + h + 8;
    }

    /** The Lyrics page's ×, fixed at its top right over the lyrics: back to the page they were opened from. */
    private void lyricsClose(GuiGraphicsExtractor g, int x1, int mx, int my) {
        int cx = x1 - 20, cy = centerY0 + 12;
        boolean hover = mx >= cx - 5 && mx < cx + 12 && my >= cy - 5 && my < cy + 12;
        if (hover) g.fill(cx - 5, cy - 5, cx + 12, cy + 12, 0x33FFFFFF);
        crossIcon(g, cx, cy, hover ? WHITE : 0xCCFFFFFF);
        if (hover) tooltip = List.of(tr("cuemymusic.lyrics.close"));
        nextHits.add(new Hit(cx - 5, cy - 5, cx + 12, cy + 12, this::toggleLyrics));
    }

    /** Two corners and a line between: open bigger. */
    private static void expandIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x + 3, y, x + 7, y + 1, color);
        g.fill(x + 6, y, x + 7, y + 4, color);
        for (int k = 0; k < 5; k++) g.fill(x + 5 - k, y + 1 + k, x + 6 - k, y + 2 + k, color);
        g.fill(x, y + 3, x + 1, y + 7, color);
        g.fill(x, y + 6, x + 4, y + 7, color);
    }

    /** The artist: their picture, how many of their songs there are and how often you've played them. A click opens their page. */
    private int artistCard(GuiGraphicsExtractor g, Track t, int left, int y, int right, int mx, int my) {
        String artist = t.artist();
        if (artist == null || artist.isBlank()) return y;
        List<Track> songs = Modes.only(MusicLibrary.songsBy(artist));
        Map<String, ListeningStats.Song> stats = ListeningStats.INSTANCE.songs();
        int plays = 0;
        for (Track s : songs) {
            ListeningStats.Song st = stats.get(id(s));
            if (st != null) plays += st.plays;
        }
        int h = 22 + 32 + 8 + 18;
        boolean hover = mx >= left && mx < right && my >= y && my < y + h && my >= npTop && my < npBottom;
        int top = card(g, left, y, right, y + h, hover ? ROW_HOVER : CARD, tr("cuemymusic.now_playing.about"));
        art(g, artistArt(artist), left + 8, top, 32);
        int tx = left + 48, tw = right - tx - 8;
        g.text(font, clip(artist, tw), tx, top + 7, WHITE, false);
        g.text(font, clip(tr("cuemymusic.now_playing.artist_stats", songs.size(), plays), tw), tx, top + 18, DIM, false);
        npHit(left, y, right, y + h, () -> open(View.ARTIST, artist));
        // Their page on YouTube Music: popular songs and albums, to download.
        String more = clip(tr("cuemymusic.now_playing.artist_page"), right - left - 16);
        int oy = top + 40, ow = font.width(more);
        boolean oHover = mx >= left + 6 && mx < left + 10 + ow && my >= oy - 3 && my < oy + 12 && my >= npTop && my < npBottom;
        g.text(font, more, left + 8, oy, oHover ? WHITE : DIM, false);
        if (audit != null) audit.box(more, left + 8, oy, left + 8 + ow, oy + 9);
        npHit(left + 6, oy - 3, left + 10 + ow, oy + 12, () -> openArtistOnline(artist));
        return y + h + 8;
    }

    /** Who made the song and where it's from: the artist, the album, and the pack that adds it. */
    private int creditsCard(GuiGraphicsExtractor g, Track t, int left, int y, int right, int mx, int my) {
        List<String[]> credits = new ArrayList<>();
        if (t.artist() != null && !t.artist().isBlank()) credits.add(new String[]{t.artist(), tr("cuemymusic.now_playing.main_artist")});
        if (t.album() != null && !t.album().isBlank()) credits.add(new String[]{t.album(), tr("cuemymusic.now_playing.album")});
        // Downloaded songs aren't credited to the pack they're kept in: it's the mod's own.
        var pack = t.packId() == null || DownloadsPanel.isDownloadsPack(t.packId()) ? null : MusicLibrary.pack(t.packId());
        if (pack != null) credits.add(new String[]{pack.name(), tr("cuemymusic.now_playing.pack")});
        if (credits.isEmpty()) return y;
        int h = 22 + credits.size() * 22;
        int top = card(g, left, y, right, y + h, CARD, tr("cuemymusic.now_playing.credits"));
        int w = right - left - 16;
        for (int i = 0; i < credits.size(); i++) {
            int ry = top + i * 22;
            g.text(font, clip(credits.get(i)[0], w), left + 8, ry, WHITE, false);
            g.text(font, clip(credits.get(i)[1], w), left + 8, ry + 10, DIM, false);
        }
        if (pack != null && panelFor(pack.id()) == null) {
            int ry = top + (credits.size() - 1) * 22;
            if (mx >= left && mx < right && my >= ry - 2 && my < ry + 20 && my >= npTop && my < npBottom) {
                g.text(font, clip(credits.getLast()[0], w), left + 8, ry, GREEN, false);
            }
            npHit(left, ry - 2, right, ry + 20, () -> open(View.PACK, pack.id()));
        }
        return y + h + 8;
    }

    /** The song that plays next, with Open queue, as Spotify's Next in queue. */
    private int nextCard(GuiGraphicsExtractor g, int left, int y, int right, int mx, int my) {
        List<Track> queue = player.queue();
        Track next = !queue.isEmpty() ? queue.getFirst() : player.listNext();
        String below = next == null ? null : next.artist();
        Runnable play = player::next;
        if (next == null && player.upcoming() != null) {
            next = player.upcoming();
            below = gameWhen(queue);
        }
        int h = 22 + (next == null ? 12 : ROW) + 6;
        int top = card(g, left, y, right, y + h, CARD, "");
        String heading = tr("cuemymusic.now_playing.next"), open = tr("cuemymusic.now_playing.open_queue");
        int ox = right - 8 - font.width(open);
        // Open queue only where it fits beside the heading; the queue button in the bottom bar does the same.
        if (left + 8 + font.width(heading) + 8 <= ox) {
            boolean openHover = mx >= ox - 2 && mx < right && my >= y + 6 && my < y + 18;
            g.text(font, open, ox, y + 8, openHover ? WHITE : DIM, false);
            npHit(ox - 2, y + 6, right, y + 18, this::toggleQueue);
        }
        g.text(font, clip(heading, right - left - 16), left + 8, y + 8, WHITE, false);
        if (next == null) {
            g.text(font, clip(tr("cuemymusic.queue.empty"), right - left - 16), left + 8, top, FAINT, false);
        } else {
            boolean hover = mx >= left && mx < right && my >= top && my < top + ROW && my >= npTop && my < npBottom;
            if (hover) g.fill(left + 4, top, right - 4, top + ROW, ROW_HOVER);
            queueRow(g, next, left + 8, top, right - left - 16, WHITE, below == null ? "" : below);
            npHit(left, top, right, top + ROW, play);
        }
        return y + h + 8;
    }

    /** When the game's next song comes: right after, after the break, or in so long. */
    private String gameWhen(List<Track> queue) {
        String wait = time(player.ticksUntilUpcoming() / 20.0);
        return !player.waitingForGame() && player.ticksUntilUpcoming() < 20 ? tr("cuemymusic.queue.right_after")
                : player.waitingForGame() && queue.isEmpty() ? tr("cuemymusic.queue.in", wait)
                : tr("cuemymusic.queue.after_break", wait);
    }

    /** The queue button: the right panel shows the queue, or goes back to the song playing. */
    private void toggleQueue() {
        queueOpen = !queueOpen;
        npScroll = 0;
        if (queueOpen && cfg.nowPlayingWidth == PanelLayout.COLLAPSED) {
            cfg.nowPlayingWidth = 0;
            cfg.save();
        }
    }

    /** Spotify's Queue panel: the song playing, then the queue and what follows. */
    private void drawQueuePanel(GuiGraphicsExtractor g, Track t, int x0, int y0, int x1, int y1, int mx, int my) {
        int left = x0 + 8, right = x1 - 8;
        word(g, tr("cuemymusic.queue.title"), left, y0 + 7, 1.5f, WHITE);
        // Close, back to the song playing.
        int cx = right - 7;
        boolean closeHover = mx >= cx - 3 && mx < right + 2 && my >= y0 + 5 && my < y0 + 17;
        crossIcon(g, cx, y0 + 8, closeHover ? WHITE : DIM);
        nextHits.add(new Hit(cx - 3, y0 + 5, right + 2, y0 + 17, this::toggleQueue));
        int y = y0 + 26;
        if (t != null) {
            g.text(font, clip(tr("cuemymusic.now_playing"), right - left), left, y, WHITE, false);
            queueRow(g, t, left, y + 12, right - left, GREEN, t.artist());
            y += 12 + ROW + 10;
        }
        drawQueue(g, x0, y, x1, y1, mx, my);
    }

    private void drawQueue(GuiGraphicsExtractor g, int x0, int y, int x1, int y1, int mx, int my) {
        // Next from's rows count only where they're drawn this frame.
        nextFromRows = 0;
        int pad = 8;
        int left = x0 + pad, right = x1 - pad;
        List<Track> queue = player.queue();
        // The game's next song comes after the queue, with the break before it.
        Track game = player.upcoming();
        String gameWhen = game == null ? null : gameWhen(queue);

        Track listNext = player.listNext();
        if (queue.isEmpty() && listNext != null) {
            if (y + 12 + ROW > y1) return;
            // Repeat one, or the list going round again, has one next song; otherwise all that's left, as on Spotify.
            List<Track> rest = player.upNext(Math.max(1, (y1 - y - 12 - 4) / QROW));
            // Repeat one: the song playing comes round again, so it's "On repeat", not next up.
            boolean again = listNext.equals(player.current());
            if (audit != null && !again) audit.fact("next up", listNext.title());
            if (rest.isEmpty() || !rest.getFirst().equals(listNext)) {
                g.text(font, clip(tr(again ? "cuemymusic.queue.on_repeat" : "cuemymusic.queue.next_up"), right - left), left, y, WHITE, false);
                nextRow(g, listNext, listNext.artist(), x0, y + 12, x1, mx, my, player::next);
                return;
            }
            drawNextFrom(g, rest, x0, y, x1, y1, mx, my);
            return;
        }

        if (queue.isEmpty()) {
            if (game == null || y + 12 + ROW > y1) {
                if (y + 20 < y1) {
                    g.text(font, clip(tr("cuemymusic.queue"), right - left), left, y, WHITE, false);
                    g.textWithWordWrap(font, Component.translatable("cuemymusic.queue.empty"), left, y + 12, right - left, FAINT, false);
                }
                return;
            }
            g.text(font, clip(tr("cuemymusic.queue.next_up"), right - left), left, y, WHITE, false);
            if (audit != null) audit.fact("next up", game.title());
            gameRow(g, game, gameWhen, x0, y + 12, x1, mx, my);
            int hy = y + 12 + ROW + 8;
            Component hint = Component.translatable("cuemymusic.queue.empty");
            if (hy + font.wordWrapHeight(hint, right - left) < y1) g.textWithWordWrap(font, hint, left, hy, right - left, FAINT, false);
            return;
        }

        int gameH = game != null ? 12 + ROW + 6 : 0;
        g.text(font, clip(tr("cuemymusic.now_playing.next"), right - left - 30), left, y, WHITE, false);
        // Clear, as on Spotify.
        String clear = tr("cuemymusic.queue.clear");
        int cw = font.width(clear), cx = right - cw;
        boolean clearHover = queueDrag < 0 && mx >= cx - 2 && mx < right + 2 && my >= y - 2 && my < y + 10;
        g.text(font, clear, cx, y, clearHover ? WHITE : DIM, false);
        nextHits.add(new Hit(cx - 2, y - 2, right + 2, y + 10, () -> {
            player.clearQueue();
            queueScroll = 0;
            showToast(tr("cuemymusic.queue.cleared"));
        }));
        queueX0 = x0;
        queueX1 = x1;
        queueTop = y + 12;
        // The queue gets the room first; the game's song only shows if the whole queue fits above it.
        // A longer queue scrolls.
        int fit = Math.max(0, (y1 - queueTop - 4) / QROW);
        boolean showGame = game != null && queue.size() <= (y1 - gameH - queueTop - 4) / QROW;
        queueFit = fit;
        // Dragging a row past the top or bottom edge scrolls the queue.
        if (queueDrag >= 0 && queueDragY < queueTop + 4) queueScroll -= 0.15;
        if (queueDrag >= 0 && queueDragY > queueTop + fit * QROW - 4) queueScroll += 0.15;
        queueScroll = Math.clamp(queueScroll, 0, Math.max(0, queue.size() - fit));
        int first = (int) Math.round(queueScroll);
        queueRows = Math.min(fit, queue.size() - first);

        for (int k = 0; k < queueRows; k++) {
            int i = first + k;
            if (i == queueDrag) continue;
            int ry = queueTop + k * QROW;
            boolean hover = queueDrag < 0 && mx >= x0 && mx < x1 && my >= ry && my < ry + QROW;
            if (hover) g.fill(x0 + 4, ry, x1 - 4, ry + QROW, ROW_HOVER);
            compactQueueRow(g, queue.get(i), left, ry, right - left - (hover ? 10 : 0));
            if (hover) {
                boolean xHover = mx >= right - 9;
                crossIcon(g, right - 7, ry + 3, xHover ? WHITE : DIM);
            }
        }
        int end = queueTop + queueRows * QROW;
        if (queue.size() > fit && fit > 0) {
            // Scrollbar along the right edge.
            int barH = fit * QROW;
            int thumbH = Math.max(6, barH * fit / queue.size());
            int thumbY = queueTop + (int) Math.round((barH - thumbH) * queueScroll / (queue.size() - fit));
            g.fill(x1 - 3, queueTop, x1 - 2, queueTop + barH, 0xFF2A2A2A);
            g.fill(x1 - 3, thumbY, x1 - 2, thumbY + thumbH, FAINT);
        }
        List<Track> rest = queue.size() <= fit ? player.upNext(Math.max(0, (y1 - end - 6 - 12 - 4) / QROW)) : List.of();
        if (!rest.isEmpty()) {
            // Then the rest of the list, as Spotify's Next from.
            drawNextFrom(g, rest, x0, end + 6, x1, y1, mx, my);
        } else if (showGame && player.playingList() == null) {
            g.text(font, clip(tr("cuemymusic.queue.from_game"), right - left), left, end + 6, WHITE, false);
            gameRow(g, game, gameWhen, x0, end + 18, x1, mx, my);
        }

        // The row being dragged follows the mouse, with a line where it will land.
        if (queueDrag >= 0 && queueDrag < queue.size()) {
            int slot = dropSlot(queueDragY);
            int ly = queueTop + (slot - first) * QROW;
            g.fill(x0 + 4, ly - 1, x1 - 4, ly + 1, GREEN);
            int ry = (int) Math.round(queueDragY) - QROW / 2;
            g.fill(x0 + 4, ry, x1 - 4, ry + QROW, 0xFF333333);
            compactQueueRow(g, queue.get(queueDrag), left, ry, right - left);
        }
    }

    /** Repeat off, all, one; while Radio plays, says why it can't. */
    private void cycleRepeat() {
        if (player.isPlayingList(CuePlayer.RADIO)) {
            showToast(tr("cuemymusic.repeat.radio"));
            return;
        }
        PlayOrder.Repeat next = cfg.repeatMode().cycle();
        cfg.setRepeat(next);
        showToast(tr("cuemymusic.repeat." + next.name().toLowerCase(java.util.Locale.ROOT)));
    }

    /** "Next from" the list playing, and its songs to come; clicking one skips the list to it. */
    private void drawNextFrom(GuiGraphicsExtractor g, List<Track> rest, int x0, int y, int x1, int y1, int mx, int my) {
        int left = x0 + 8, right = x1 - 8;
        g.text(font, clip(tr("cuemymusic.queue.next_from", listName(player.playingList())), right - left), left, y, WHITE, false);
        // Clicking a row plays it; dragging one moves it, as in the queue.
        nextFromX0 = x0;
        nextFromX1 = x1;
        nextFromTop = y + 12;
        nextFromRows = 0;
        boolean dragging = nextFromDrag >= 0 && nextFromDrag < rest.size() && Math.abs(nextFromDragY - nextFromPressY) > 4;
        for (int k = 0; k < rest.size(); k++) {
            int ry = nextFromTop + k * QROW;
            if (ry + QROW > y1) break;
            nextFromRows++;
            if (dragging && k == nextFromDrag) continue;
            boolean hover = queueDrag < 0 && nextFromDrag < 0 && mx >= x0 && mx < x1 && my >= ry && my < ry + QROW;
            if (hover) g.fill(x0 + 4, ry, x1 - 4, ry + QROW, ROW_HOVER);
            compactQueueRow(g, rest.get(k), left, ry, right - left);
        }
        if (dragging) {
            int ly = nextFromTop + nextFromSlot(nextFromDragY) * QROW;
            g.fill(x0 + 4, ly - 1, x1 - 4, ly + 1, GREEN);
            int ry = (int) Math.round(nextFromDragY) - QROW / 2;
            g.fill(x0 + 4, ry, x1 - 4, ry + QROW, 0xFF333333);
            compactQueueRow(g, rest.get(nextFromDrag), left, ry, right - left);
        }
    }

    /** Where a dragged Next from row would land, as a place between its rows. */
    private int nextFromSlot(double y) {
        return Math.clamp((int) Math.round((y - nextFromTop) / QROW), 0, nextFromRows);
    }

    /** Pressing a Next from row: it plays on release, or moves if it's dragged first. */
    private boolean nextFromClicked(double x, double y) {
        if (nextFromRows == 0 || x < nextFromX0 || x >= nextFromX1 || y < nextFromTop || y >= nextFromTop + nextFromRows * QROW) return false;
        if (!pointer.fire(PointerEvent.GRAB_UP_NEXT)) return true;
        nextFromDrag = (int) ((y - nextFromTop) / QROW);
        nextFromDragY = nextFromPressY = y;
        return true;
    }

    /** What a list the player plays through is called, from its key. */
    private String listName(Object listKey) {
        String k = String.valueOf(listKey);
        int colon = k.indexOf(':');
        String kind = colon < 0 ? k : k.substring(0, colon), rest = colon < 0 ? "" : k.substring(colon + 1);
        return switch (kind) {
            case CuePlayer.ALL -> tr("cuemymusic.playlist.title");
            case CuePlayer.RADIO -> tr("cuemymusic.radio.title");
            case "liked" -> tr("cuemymusic.liked.title");
            case "disliked" -> tr("cuemymusic.disliked.title");
            case "artist" -> rest;
            case "pack" -> {
                // An add-on's page names its list "pack:<id>", or "pack:<id>:filter:<words>" while filtered. A page
                // can end it with its sort, as Downloads does with ":<order>", so a new order is a new list.
                int filter = rest.indexOf(":filter:");
                String id = filter < 0 ? rest : rest.substring(0, filter);
                String words = filter < 0 ? null : rest.substring(filter + ":filter:".length());
                CuePanel panel = panelFor(id);
                PackInfo p = MusicLibrary.pack(id);
                int sort = id.lastIndexOf(':');
                if (panel == null && p == null && sort > 0) {
                    id = id.substring(0, sort);
                    panel = panelFor(id);
                    p = MusicLibrary.pack(id);
                } else if (words != null && panel != null && words.lastIndexOf(':') >= 0) {
                    words = words.substring(0, words.lastIndexOf(':'));
                }
                String name = panel != null ? panel.title() : p != null ? p.name() : tr("cuemymusic.queue.a_pack");
                yield words == null ? name : tr("cuemymusic.queue.filtered", name, words);
            }
            case "stats" -> tr("cuemymusic.home.top_songs");
            case "list" -> {
                CueConfig.Playlist p = cfg.playlist(rest);
                yield p == null ? tr("cuemymusic.playlist") : p.name();
            }
            case "pool" -> {
                Identifier p = Identifier.tryParse(rest);
                yield p == null ? rest : poolName(p);
            }
            case "search" -> tr("cuemymusic.queue.search", rest);
            default -> tr("cuemymusic.queue.the_list");
        };
    }

    /** The game's next song. Clicking it plays it now. */
    private void gameRow(GuiGraphicsExtractor g, Track t, String when, int x0, int y, int x1, int mx, int my) {
        nextRow(g, t, when, x0, y, x1, mx, my, player::playUpcoming);
    }

    /** The song that plays next, with a line below it; clicking plays it now. */
    private void nextRow(GuiGraphicsExtractor g, Track t, String below, int x0, int y, int x1, int mx, int my, Runnable play) {
        boolean hover = queueDrag < 0 && mx >= x0 && mx < x1 && my >= y && my < y + ROW;
        if (hover) g.fill(x0 + 4, y, x1 - 4, y + ROW, ROW_HOVER);
        // The wait can be wider than the panel, so it scrolls like the song names.
        queueRow(g, t, x0 + 8, y, x1 - x0 - 16, DIM, "");
        marquee(g, below, x0 + 28, y + 11, x1 - x0 - 36, DIM, 1);
        nextHits.add(new Hit(x0, y, x1, y + ROW, play));
    }

    private void queueRow(GuiGraphicsExtractor g, Track t, int x, int y, int w, int titleColor, String below) {
        art(g, t.art(), x, y + 2, 16);
        g.text(font, clip(t.title(), w - 20), x + 20, y + 2, titleColor, false);
        g.text(font, clip(below, w - 20), x + 20, y + 11, DIM, false);
    }

    /** A queued song on one line: small art, the title, then the artist dimmed. */
    private void compactQueueRow(GuiGraphicsExtractor g, Track t, int x, int y, int w) {
        art(g, t.art(), x, y + 2, 9);
        int tx = x + 13, avail = w - 13;
        String title = clip(t.title(), avail);
        g.text(font, title, tx, y + 3, WHITE, false);
        int aw = avail - font.width(title) - 5;
        if (aw > 12) g.text(font, clip(t.artist(), aw), tx + font.width(title) + 5, y + 3, DIM, false);
    }

    /** Where a dragged queue row would land, as an index between rows. */
    private int dropSlot(double y) {
        int first = (int) Math.round(queueScroll);
        return first + Math.clamp((int) Math.round((y - queueTop) / QROW), 0, queueRows);
    }

    // ------------------------------------------------------------- bottom bar

    private void drawBottomBar(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int mx, int my) {
        Track t = player.current();
        // Current song on the left.
        // Narrower on small windows, so the lyrics and volume keep their place beside it.
        int barW = Math.min(360, (x1 - x0) * 2 / 5 - 80);
        // Stops short of the elapsed time left of the progress bar.
        int leftW = Math.min(170, (x0 + x1) / 2 - barW / 2 - 12 - font.width("00:00") - x0 - GAP);
        if (t != null) {
            art(g, t.art(), x0 + GAP + 2, y0 + 7, 28);
            int tx = x0 + GAP + 36, room = leftW - 36 - 16;
            String title = clip(t.title(), room), artist = clip(t.artist(), room);
            g.text(font, title, tx, y0 + 12, WHITE, false);
            g.text(font, artist, tx, y0 + 22, DIM, false);
            // Like, right of the song, as Spotify's save button.
            int hx = tx + Math.max(font.width(title), font.width(artist)) + 8, hy = y0 + 17;
            boolean liked = isLiked(t);
            heartIcon(g, hx, hy, liked, liked ? GREEN : hoverColor(hx - 2, hy - 2, 13, 12, mx, my));
            nextHits.add(new Hit(hx - 2, hy - 2, hx + 11, hy + 10, () -> toggleLiked(t)));
        }

        // Controls in the middle.
        int cx = (x0 + x1) / 2;
        int cy = y0 + 5;
        int btn = 14;
        int shx = cx - btn / 2 - 42;
        shuffleIcon(g, shx, cy + 2, player.shuffle() ? GREEN : hoverColor(shx - 2, cy, 13, 12, mx, my));
        if (player.shuffle()) g.fill(shx + 4, cy + 12, shx + 6, cy + 13, GREEN);
        nextHits.add(new Hit(shx - 2, cy, shx + 11, cy + 12, this::toggleShuffle));
        nextHits.add(new Hit(cx - btn / 2 - 22, cy, cx - btn / 2 - 10, cy + 12, () -> holdStart(-1, -1)));
        previousIcon(g, cx - btn / 2 - 20, cy + 2, 8, hoverColor(cx - btn / 2 - 22, cy, 12, 12, mx, my));
        roundButton(g, cx - btn / 2, cy - 1, btn, WHITE);
        if (player.isPlaying()) pauseIcon(g, cx - 3, cy + 2, 7, BLACK);
        else playIcon(g, cx - 2, cy + 2, 7, BLACK);
        nextHits.add(new Hit(cx - btn / 2, cy - 1, cx + btn / 2, cy - 1 + btn, player::togglePause));
        nextHits.add(new Hit(cx + btn / 2 + 10, cy, cx + btn / 2 + 22, cy + 12, () -> holdStart(1, -1)));
        nextIcon(g, cx + btn / 2 + 12, cy + 2, 8, hoverColor(cx + btn / 2 + 10, cy, 12, 12, mx, my));
        // Repeat: off, all, one.
        // Radio never ends, so repeat is greyed out while it plays.
        PlayOrder.Repeat repeat = player.repeat();
        boolean radio = player.isPlayingList(CuePlayer.RADIO);
        int rx = cx + btn / 2 + 32;
        repeatIcon(g, rx, cy + 2, repeat, radio ? 0xFF3A3A3A : repeat != PlayOrder.Repeat.OFF ? GREEN : hoverColor(rx - 2, cy, 13, 12, mx, my));
        nextHits.add(new Hit(rx - 2, cy, rx + 11, cy + 12, this::cycleRepeat));

        // Progress bar under the controls.
        int bx0 = cx - barW / 2, bx1 = cx + barW / 2, by = y0 + 27;
        double len = t == null || Double.isNaN(t.seconds()) ? 0 : t.seconds();
        double pos = seekPreview >= 0 ? seekPreview : player.position();
        String posText = t == null ? "-:--" : time(pos);
        String lenText = len == 0 ? "-:--" : time(len);
        g.text(font, posText, bx0 - 6 - font.width(posText), by - 3, DIM, false);
        g.text(font, lenText, bx1 + 6, by - 3, DIM, false);
        g.fill(bx0, by, bx1, by + 3, TRACK_BG);
        boolean barHover = mx >= bx0 && mx < bx1 && my >= by - 5 && my < by + 8;
        if (len > 0) {
            int px = bx0 + (int) Math.round(Math.clamp(pos / len, 0, 1) * (bx1 - bx0));
            g.fill(bx0, by, px, by + 3, barHover || dragging != null && seekPreview >= 0 ? GREEN : WHITE);
            if (barHover || seekPreview >= 0) g.fill(px - 3, by - 2, px + 3, by + 5, WHITE);
            nextDrags.add(new Drag(bx0, by - 5, bx1, by + 8, false, f -> seekPreview = f * len, () -> {
                player.seek(seekPreview);
                seekPreview = -1;
            }));
        }

        // Right of the progress bar, from the right: pitch and speed (opens settings), the ring that shows a
        // change on its way, the music volume, the queue, lyrics. Those always have their place; pitch and speed
        // are left out first when the bar is narrow, as on a big GUI scale.
        String fx = cfg.enabled ? tr("cuemymusic.bar.fx", signed(cfg.pitchSemitones), String.format("%.2f", cfg.speed))
                : tr("cuemymusic.bar.fx_off");
        int roomLeft = bx1 + font.width(lenText) + 16;
        int right = x1 - GAP - 4;
        // Lyrics, queue and device 60, speaker 15, slider 56, the ring's place 24: the ring has room kept for it, so nothing shifts when it shows.
        // Where the full readout doesn't fit, a short one: still says what it is, and still opens Settings.
        if (right - font.width(fx) - 24 - 56 - 15 - 60 <= roomLeft) {
            fx = cfg.enabled ? tr("cuemymusic.bar.fx_short", signed(cfg.pitchSemitones), String.format("%.2f", cfg.speed))
                    : tr("cuemymusic.bar.fx_off_short");
        }
        int fw = font.width(fx);
        boolean showFx = right - fw - 24 - 24 - 15 - 60 > roomLeft;
        int fx0 = showFx ? right - fw : right + 10;
        if (showFx) {
            if (audit != null) audit.text("readout", fx, fx);
            if (audit != null) audit.box(fx, fx0, y0 + 13, fx0 + fw, y0 + 28);
            g.text(font, fx, fx0, y0 + 17, cfg.enabled && (cfg.pitchSemitones != 0 || cfg.speed != 1) ? GREEN : DIM, false);
            nextHits.add(new Hit(fx0, y0 + 12, x1, y0 + 30, () -> open(View.SETTINGS, null)));
        }
        double applying = applying();
        if (applying >= 0) applyingIcon(g, fx0 - 11, y0 + 17, applying);
        // The slider narrows before it would go.
        int vx1 = fx0 - 24, vx0 = Math.min(vx1 - 24, Math.max(vx1 - 56, roomLeft + 55)), ix = vx0 - 15;
        // The output device, then lyrics and the queue, left of the volume, as on Spotify. The queue needs the right panel.
        // When the bar is narrow, lyrics go first, then the queue, then the device.
        int dx = ix - 20, qx = dx - 20, lx = PanelLayout.resolve(width, cfg.libraryWidth, cfg.nowPlayingWidth).nowPlaying() > 0 ? qx - 20 : qx;
        if (dx - 2 > roomLeft) {
            String device = Devices.current();
            boolean away = device != null && !Devices.followsSystem();
            deviceIcon(g, dx, y0 + 15, away || overlay.is(OverlayState.DEVICES) ? GREEN : hoverColor(dx - 2, y0 + 13, 13, 14, mx, my));
            if (device != null && mx >= dx - 2 && mx < dx + 11 && my >= y0 + 13 && my < y0 + 27) {
                tooltip = List.of(tr("cuemymusic.device.button", Devices.display(device)));
            }
            if (away) g.fill(dx + 3, y0 + 27, dx + 6, y0 + 28, GREEN);
            deviceButton = new int[] {dx - 2, y0 + 13, dx + 11, y0 + 27};
            nextHits.add(new Hit(dx - 2, y0 + 13, dx + 11, y0 + 27, this::toggleDevices));
        }
        if (lx != qx && qx - 2 > roomLeft) {
            boolean open = queueOpen;
            queueIcon(g, qx, y0 + 15, open ? GREEN : hoverColor(qx - 2, y0 + 13, 13, 14, mx, my));
            if (mx >= qx - 2 && mx < qx + 11 && my >= y0 + 13 && my < y0 + 27) tooltip = List.of(tr("cuemymusic.queue.title"));
            if (open) g.fill(qx + 4, y0 + 27, qx + 6, y0 + 28, GREEN);
            nextHits.add(new Hit(qx - 2, y0 + 13, qx + 11, y0 + 27, this::toggleQueue));
        }
        if (ix > roomLeft - 2 && lx - 2 > roomLeft) {
            boolean open = view == View.LYRICS;
            micIcon(g, lx, y0 + 15, open ? GREEN : hoverColor(lx - 2, y0 + 13, 11, 14, mx, my));
            if (mx >= lx - 2 && mx < lx + 9 && my >= y0 + 13 && my < y0 + 27) tooltip = List.of(tr("cuemymusic.lyrics.button"));
            if (open) g.fill(lx + 2, y0 + 27, lx + 5, y0 + 28, GREEN);
            nextHits.add(new Hit(lx - 2, y0 + 13, lx + 9, y0 + 27, this::toggleLyrics));
        }
        if (ix > roomLeft - 2) {
            drawVolume(g, ix, vx0, vx1, y0 + 20, mx, my);
            if (audit != null) audit.box("Volume", ix - 2, y0 + 13, vx1 + 2, y0 + 28);
        }
        if (audit != null) audit.fact("volume shown", ix > roomLeft - 2);
    }

    /**
     * The game's music volume, as a speaker and a slider: the same setting as
     * Music in the game's sound options. Clicking the speaker mutes and unmutes.
     */
    private void drawVolume(GuiGraphicsExtractor g, int ix, int vx0, int vx1, int vy, int mx, int my) {
        OptionInstance<Double> music = minecraft.options.getSoundSourceOptionInstance(SoundSource.MUSIC);
        double v = music.get();
        boolean iconHover = mx >= ix - 2 && mx < ix + 12 && my >= vy - 7 && my < vy + 7;
        speakerIcon(g, ix, vy - 5, v, iconHover ? WHITE : DIM);
        nextHits.add(new Hit(ix - 2, vy - 7, ix + 12, vy + 7, () -> {
            if (music.get() > 0) {
                unmutedVolume = music.get();
                music.set(0.0);
            } else {
                music.set(unmutedVolume > 0 ? unmutedVolume : 1.0);
            }
            minecraft.options.save();
        }));
        boolean hover = mx >= vx0 - 2 && mx < vx1 + 2 && my >= vy - 6 && my < vy + 8;
        boolean held = dragging != null && dragging.y0() == vy - 6 && dragging.x0() == vx0 - 2;
        g.fill(vx0, vy, vx1, vy + 3, TRACK_BG);
        int px = vx0 + (int) Math.round(Math.clamp(v, 0, 1) * (vx1 - vx0));
        g.fill(vx0, vy, px, vy + 3, hover || held ? GREEN : WHITE);
        if (hover || held) g.fill(px - 3, vy - 2, px + 3, vy + 5, WHITE);
        nextDrags.add(new Drag(vx0 - 2, vy - 6, vx1 + 2, vy + 8, false, f -> music.set(Math.round(f * 100) / 100.0), minecraft.options::save));
    }

    /** A speaker with sound waves for how loud {@code v} is, or a cross when it's 0. 11 wide, 11 high. */
    private static void speakerIcon(GuiGraphicsExtractor g, int x, int y, double v, int color) {
        g.fill(x, y + 4, x + 3, y + 7, color);
        g.fill(x + 3, y + 3, x + 4, y + 8, color);
        g.fill(x + 4, y + 2, x + 5, y + 9, color);
        g.fill(x + 5, y + 1, x + 6, y + 10, color);
        if (v <= 0) {
            for (int i = 0; i < 4; i++) {
                g.fill(x + 7 + i, y + 4 + i, x + 8 + i, y + 5 + i, color);
                g.fill(x + 10 - i, y + 4 + i, x + 11 - i, y + 5 + i, color);
            }
            return;
        }
        g.fill(x + 7, y + 4, x + 8, y + 7, color);
        if (v > 0.33) g.fill(x + 9, y + 2, x + 10, y + 9, color);
        if (v > 0.66) g.fill(x + 11, y, x + 12, y + 11, color);
    }

    /** Three lines, the top one after a small square: Spotify's queue. */
    private static void queueIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x, y + 1, x + 3, y + 4, color);
        g.fill(x + 4, y + 2, x + 10, y + 3, color);
        g.fill(x, y + 6, x + 10, y + 7, color);
        g.fill(x, y + 10, x + 10, y + 11, color);
    }

    /** A speaker with a small screen on top, as Spotify's devices button. 9 wide, 13 high. */
    static void deviceIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x, y, x + 9, y + 1, color);
        g.fill(x, y + 12, x + 9, y + 13, color);
        g.fill(x, y, x + 1, y + 13, color);
        g.fill(x + 8, y, x + 9, y + 13, color);
        g.fill(x + 4, y + 2, x + 5, y + 3, color);
        g.fill(x + 3, y + 6, x + 6, y + 7, color);
        g.fill(x + 2, y + 7, x + 3, y + 10, color);
        g.fill(x + 6, y + 7, x + 7, y + 10, color);
        g.fill(x + 3, y + 10, x + 6, y + 11, color);
    }

    /** Where the device button was drawn, for its list to open above. */
    private int[] deviceButton;

    /**
     * The output devices, above the device button: where music plays now, in green, the other devices
     * a click away, and how it switches. Picking one sets the game's own Device option; the song carries
     * on from the same place, and the EQ the device keeps comes with it.
     */
    private void drawDevices(GuiGraphicsExtractor g, int mx, int my) {
        if (!overlay.is(OverlayState.DEVICES)) return;
        if (deviceButton == null) {
            closeOverlay(OverlayState.DEVICES);
            return;
        }
        List<String> devices = Devices.all();
        String now = Devices.current();
        if (devices.isEmpty() || now == null) {
            closeOverlay(OverlayState.DEVICES);
            return;
        }
        int w = Math.min(240, width - 8), rowH = 26, toggleH = 20;
        int others = devices.size() - 1;
        int h = 10 + 12 + rowH + 6 + 12 + Math.max(1, others) * (others == 0 ? 14 : rowH) + 8 + 2 * toggleH + 6;
        int x1 = Math.min(width - 4, deviceButton[2] + 30), x0 = Math.max(4, x1 - w), y1 = deviceButton[1] - 4, y0 = y1 - h;
        g.nextStratum();
        // A click anywhere else closes the list and does nothing more.
        nextHits.add(new Hit(0, 0, width, height, () -> closeOverlay(OverlayState.DEVICES)));
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, MENU_LINE);
        g.fill(x0, y0, x1, y1, MENU_BG);
        nextHits.add(new Hit(x0, y0, x1, y1, () -> {
        }));
        int y = y0 + 10;
        g.text(font, tr("cuemymusic.device.playing_on"), x0 + 10, y, DIM, false);
        y += 12;
        deviceRow(g, now, true, x0, y, x1, rowH, mx, my);
        y += rowH + 6;
        g.text(font, tr("cuemymusic.device.others"), x0 + 10, y, DIM, false);
        y += 12;
        if (others == 0) {
            g.text(font, tr("cuemymusic.device.none_other"), x0 + 10, y + 2, FAINT, false);
            y += 14;
        }
        for (String d : devices) {
            if (d.equals(now)) continue;
            deviceRow(g, d, false, x0, y, x1, rowH, mx, my);
            y += rowH;
        }
        g.fill(x0 + 8, y + 3, x1 - 8, y + 4, MENU_LINE);
        y += 8;
        y = deviceToggle(g, tr("cuemymusic.device.follow"), Devices.followsSystem(), x0, y, x1, toggleH, () -> {
            if (Devices.followsSystem()) Devices.use(now);
            else Devices.followSystem();
        });
        deviceToggle(g, tr("cuemymusic.device.pause"), cfg.pauseWhenDeviceGoes, x0, y, x1, toggleH, () -> {
            cfg.pauseWhenDeviceGoes = !cfg.pauseWhenDeviceGoes;
            cfg.save();
        });
    }

    /** A device in the list: its name, and the EQ it keeps. The one playing is green; the others switch on a click. */
    private void deviceRow(GuiGraphicsExtractor g, String device, boolean current, int x0, int y, int x1, int h, int mx, int my) {
        boolean hover = !current && mx >= x0 + 4 && mx < x1 - 4 && my >= y && my < y + h;
        if (hover) g.fill(x0 + 4, y, x1 - 4, y + h, MENU_HOVER);
        deviceIcon(g, x0 + 10, y + 6, current ? GREEN : DIM);
        g.text(font, clip(Devices.display(device), x1 - x0 - 40), x0 + 28, y + 4, current ? GREEN : WHITE, false);
        CueConfig.DeviceEq eq = Devices.eqOf(device);
        String under = eq == null ? tr("cuemymusic.device.eq_as_now") : !eq.enabled() ? tr("cuemymusic.device.eq_off")
                : tr("cuemymusic.device.eq", PRESETS.containsKey(eq.preset()) ? tr("cuemymusic.eq.preset." + eq.preset()) : tr("cuemymusic.eq.custom"));
        g.text(font, clip(under, x1 - x0 - 40), x0 + 28, y + 14, DIM, false);
        if (!current) nextHits.add(new Hit(x0 + 4, y, x1 - 4, y + h, () -> {
            closeOverlay(OverlayState.DEVICES);
            Devices.use(device);
        }));
    }

    private int deviceToggle(GuiGraphicsExtractor g, String label, boolean on, int x0, int y, int x1, int h, Runnable flip) {
        g.text(font, clip(label, x1 - x0 - 44), x0 + 10, y + 6, WHITE, false);
        int sw = 18, sx = x1 - 10 - sw, sy = y + 4;
        g.fill(sx + 1, sy, sx + sw - 1, sy + 10, on ? GREEN : TRACK_BG);
        g.fill(sx, sy + 1, sx + sw, sy + 9, on ? GREEN : TRACK_BG);
        int kx = on ? sx + sw - 9 : sx + 1;
        g.fill(kx, sy + 1, kx + 8, sy + 9, on ? BLACK : WHITE);
        nextHits.add(new Hit(x0 + 4, y, x1 - 4, y + h, flip));
        return y + h;
    }

    private static void micIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        pixels(g, x, y, color, "..XXX..", ".XXXXX.", ".XXXXX.", ".XXXXX.", "X.XXX.X", "X.....X", ".X...X.", "..XXX..", "...X...",
                ".XXXXX.");
    }

    private static int hoverColor(int x, int y, int w, int h, int mx, int my) {
        return mx >= x && mx < x + w && my >= y && my < y + h ? WHITE : DIM;
    }

    private void showToast(String text) {
        toast = text;
        toastUntil = System.currentTimeMillis() + TOAST_MILLIS;
    }

    /** Says {@code text} in the player, from code outside it, such as a device change. */
    public static void notice(String text) {
        pendingNotice = text;
    }

    private void drawToast(GuiGraphicsExtractor g) {
        if (toast == null || System.currentTimeMillis() > toastUntil) return;
        int w = font.width(toast) + 16;
        int x = (centerX0 + centerX1 - w) / 2, y = centerY1 - (selected.isEmpty() ? 22 : 42);
        g.fill(x, y, x + w, y + 16, WHITE);
        g.text(font, toast, x + 8, y + 4, BLACK, false);
    }

    // -------------------------------------------------------------- selection

    private static String id(Track t) {
        return t.location().toString();
    }

    private void clearSelection() {
        selected.clear();
        anchor = -1;
        focusRow = -1;
        selectDragging = false;
        if (pointer.is(PointerState.SELECTING)) pointer.fire(PointerEvent.CANCEL);
    }

    /** The selected songs, in the order shown. */
    private List<Track> selectedTracks() {
        return shownTracks.stream().filter(t -> selected.contains(id(t))).toList();
    }

    /** Selects the rows from {@code a} to {@code b}, either way round, and nothing else. */
    private void selectRange(int a, int b) {
        selected.clear();
        if (shownTracks.isEmpty()) return;
        int last = shownTracks.size() - 1;
        int lo = Math.clamp(Math.min(a, b), 0, last), hi = Math.clamp(Math.max(a, b), 0, last);
        for (int i = lo; i <= hi; i++) selected.add(id(shownTracks.get(i)));
    }

    /** The row at screen height {@code y}, held to the list's ends, or -1 with no list. */
    private int rowAt(double y) {
        if (shownTracks.isEmpty()) return -1;
        double inside = Math.clamp(y, centerY0, centerY1 - 1);
        return Math.clamp((int) Math.floor((inside - shownTop) / ROW), 0, shownTracks.size() - 1);
    }

    /** Songs can be dragged into a new order on a playlist shown in its own order, without a search. */
    private boolean canReorder() {
        return view == View.LIST && sort == Sort.NONE && pageFilter().isBlank() && !shownTracks.isEmpty();
    }

    /** Where a dragged song would go: the gap before row n, from 0 to the number of rows. */
    private int dropGap(double y) {
        double inside = Math.clamp(y, centerY0, centerY1 - 1);
        return Math.clamp((int) Math.round((inside - shownTop) / ROW), 0, shownTracks.size());
    }

    /** Drops the dragged song, or the selection if it was in it, into the gap at {@code y}. */
    private void dropRows(RowHit r, double y) {
        if (view != View.LIST) return;
        List<String> moving = selected.contains(id(r.track())) && selected.size() > 1 ? List.copyOf(selected) : List.of(id(r.track()));
        int gap = dropGap(y);
        String before = gap < shownTracks.size() ? id(shownTracks.get(gap)) : null;
        // Dropped just under itself: no change.
        if (moving.size() == 1 && gap == r.index() + 1) return;
        cfg.movePlaylistSongs(key, moving, before);
    }

    /** While a song is dragged: a green line where it would go, and its title by the pointer. */
    private void drawReorder(GuiGraphicsExtractor g, int mx, int my) {
        if (pressed == null || !reordering) return;
        int gy = shownTop + dropGap(my) * ROW;
        if (gy >= centerY0 - 1 && gy <= centerY1) {
            g.fill(centerX0 + 8, gy - 1, centerX1 - 8, gy + 1, GREEN);
            g.fill(centerX0 + 6, gy - 3, centerX0 + 10, gy + 3, GREEN);
        }
        int n = selected.contains(id(pressed.track())) && selected.size() > 1 ? selected.size() : 1;
        String label = n > 1 ? tr("cuemymusic.page.moving", n) : pressed.track().title();
        int w = font.width(label) + 10;
        g.fill(mx + 10, my - 4, mx + 10 + w, my + 10, 0xEE282828);
        g.text(font, label, mx + 15, my, WHITE, false);
    }

    /** Scrolls just enough to show row {@code i}. */
    private void revealRow(int i) {
        int top = shownTop + i * ROW;
        if (top < centerY0) scroll -= centerY0 - top;
        else if (top + ROW > centerY1) scroll += top + ROW - centerY1;
        scroll = Math.clamp(scroll, 0, scrollMax);
    }

    /**
     * Shift+click selects from the last row clicked, and dragging on carries the
     * selection along. Cmd (Ctrl elsewhere)+click adds or removes one row. A plain
     * click on a row clears the selection and plays the row as before.
     */
    /** True if a click drawn after the first {@code order}, such as a popup's, covers the point. */
    private boolean drawnOver(int order, double x, double y) {
        for (int i = hits.size() - 1; i >= order; i--) {
            if (hits.get(i).contains(x, y)) return true;
        }
        return false;
    }

    private boolean rowClicked(MouseButtonEvent event) {
        boolean shift = event.hasShiftDown(), toggle = event.hasControlDownWithQuirk();
        for (RowHit r : rowHits) {
            if (!r.contains(event.x(), event.y())) continue;
            if (!shift && !toggle) {
                if (!canReorder()) {
                    clearSelection();
                    return false;
                }
                // Wait to see if it's a click (play, like...) or a drag to move the song.
                if (!pointer.fire(PointerEvent.PRESS_ROW)) return true;
                pressed = r;
                pressX = event.x();
                pressY = event.y();
                reordering = false;
                return true;
            }
            if (toggle && !shift) {
                if (!selected.remove(id(r.track()))) selected.add(id(r.track()));
                anchor = r.index();
                focusRow = r.index();
            } else {
                if (anchor < 0) anchor = r.index();
                focusRow = r.index();
                selectRange(anchor, focusRow);
                selectDragging = pointer.fire(PointerEvent.SELECT);
            }
            return true;
        }
        return false;
    }

    /**
     * Spotify's keys. With Option (Alt elsewhere): left and right for previous and next, held to seek, up
     * and down for the music volume, S for shuffle and R for repeat; with Shift too, the pages and panels.
     * Cmd/Ctrl+left and right go back and forward through the pages opened, and with Shift seek.
     * Cmd/Ctrl+/ or ? lists them.
     */
    private boolean playerKey(KeyEvent event) {
        int k = event.key();
        boolean cmd = event.hasControlDownWithQuirk(), alt = event.hasAltDown(), shift = event.hasShiftDown();
        if (cmd && !alt && (k == InputConstants.KEY_LEFT || k == InputConstants.KEY_RIGHT)) {
            int dir = k == InputConstants.KEY_LEFT ? -1 : 1;
            if (shift) seekBy(dir * cfg.holdSeekSeconds);
            else revisit(dir);
            return true;
        }
        if (k == InputConstants.KEY_SLASH && !alt && cmd != shift) {
            toggleShortcuts();
            return true;
        }
        if (!alt || cmd) return false;
        if (shift) return panelKey(k);
        switch (k) {
            case InputConstants.KEY_LEFT -> holdStart(-1, k);
            case InputConstants.KEY_RIGHT -> holdStart(1, k);
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                OptionInstance<Double> music = minecraft.options.getSoundSourceOptionInstance(SoundSource.MUSIC);
                double step = event.key() == InputConstants.KEY_UP ? 0.1 : -0.1;
                music.set(Math.clamp(Math.round((music.get() + step) * 10) / 10.0, 0, 1));
                minecraft.options.save();
                showToast(tr("cuemymusic.volume", (int) Math.round(music.get() * 100)));
            }
            case InputConstants.KEY_S -> toggleShuffle();
            case InputConstants.KEY_R -> cycleRepeat();
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Option/Alt+Shift: like, the pages and the panels, as Spotify's. */
    private boolean panelKey(int k) {
        switch (k) {
            case InputConstants.KEY_B -> {
                Track t = player.current();
                if (t != null) toggleLiked(t);
            }
            case InputConstants.KEY_S -> open(View.LIKED, null);
            case InputConstants.KEY_P -> newPlaylist();
            case InputConstants.KEY_Q -> toggleQueue();
            case InputConstants.KEY_J -> {
                boolean shown = !queueOpen && cfg.nowPlayingWidth != PanelLayout.COLLAPSED;
                queueOpen = false;
                npScroll = 0;
                cfg.nowPlayingWidth = shown ? PanelLayout.COLLAPSED : 0;
                cfg.save();
            }
            case InputConstants.KEY_D -> toggleDevices();
            case InputConstants.KEY_L -> {
                cfg.libraryWidth = PanelLayout.iconOnly(cfg.libraryWidth) ? 0 : PanelLayout.ICON_W;
                cfg.save();
            }
            case InputConstants.KEY_R -> {
                cfg.nowPlayingWidth = cfg.nowPlayingWidth == PanelLayout.COLLAPSED ? 0 : PanelLayout.COLLAPSED;
                cfg.save();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Previous or next pressed: a tap skips when let go, and a hold seeks a step at a time until then. */
    private void holdStart(int dir, int key) {
        // A held key repeats.
        if (!hold.is(HoldState.IDLE) && holdDir == dir && holdKey == key) return;
        hold.fire(HoldEvent.PRESS);
        holdDir = dir;
        holdKey = key;
        holdSince = System.currentTimeMillis();
    }

    private void holdTick() {
        long now = System.currentTimeMillis();
        if (hold.is(HoldState.IDLE) || now - holdSince < HOLD_MILLIS || now - lastHoldSeek < HOLD_STEP_MILLIS) return;
        lastHoldSeek = now;
        hold.fire(HoldEvent.SEEK);
        seekBy(holdDir * cfg.holdSeekSeconds);
    }

    private void holdEnd(int key) {
        if (hold.is(HoldState.IDLE) || holdKey != key) return;
        boolean tapped = hold.is(HoldState.HELD);
        hold.fire(HoldEvent.RELEASE);
        if (tapped) {
            if (holdDir < 0) player.previous();
            else player.next();
        }
        holdDir = 0;
    }

    private void seekBy(double seconds) {
        if (player.current() != null) player.seek(player.position() + seconds);
    }

    /**
     * The tour's cards, in order, each with the part it lights up; a part not on screen, such as a closed
     * right panel, is left out. Add-ons adds downloading: its search, and the Downloads page.
     */
    private List<String[]> tourSteps() {
        boolean addons = mode().equals("addons");
        List<String[]> steps = new ArrayList<>();
        for (String[] s : new String[][] {{"welcome", null}, {"library", "library"}, {"search", "search"},
                {"downloads", addons ? "downloads" : ""}, {"songs", "songs"}, {"bar", "bar"}, {"now", "now"},
                {"settings", "settings"}, {"keys", null}}) {
            if (s[1] == null || tourTargets.containsKey(s[1])) steps.add(s);
        }
        return steps;
    }

    private void closeMenu() {
        menu = null;
        if (overlay.is(OverlayState.MENU)) overlay.fire(OverlayEvent.CLOSE);
    }

    private void toggleDevices() {
        if (!overlay.fire(OverlayEvent.OPEN_DEVICES)) closeOverlay(OverlayState.DEVICES);
    }

    private void toggleShortcuts() {
        if (!overlay.fire(OverlayEvent.OPEN_SHORTCUTS)) closeOverlay(OverlayState.SHORTCUTS);
    }

    /** Closes {@code which} if it's the one open. */
    private void closeOverlay(OverlayState which) {
        if (overlay.is(which)) overlay.fire(OverlayEvent.CLOSE);
    }

    /** The tour takes the player over, closing whatever was open. */
    private void startTour() {
        menu = null;
        overlay.fire(OverlayEvent.START_TOUR);
        tourStep = 0;
    }

    private boolean touring() {
        return overlay.is(OverlayState.TOUR);
    }

    private void tourNext() {
        if (tourStep + 1 >= tourSteps().size()) endTour();
        else tourStep++;
    }

    private void endTour() {
        overlay.fire(OverlayEvent.END_TOUR);
        tourStep = -1;
        cfg.tourDone = true;
        cfg.save();
    }

    /** A card's title or text, Add-ons' own where it has one, the keys Cmd on a Mac and Ctrl elsewhere. */
    private String tourText(String id, String part) {
        String key = "cuemymusic.tour." + id + part, own = key + "." + mode(), cmd = MAC ? "Cmd" : "Ctrl";
        String text = tr(own, cmd);
        return text.equals(own) ? tr(key, cmd) : text;
    }

    /**
     * The tour, on a player's first open: the rest of the player dimmed, the part a card is about lit and
     * outlined in green, and the card beside it pointing at it, with dots for how far along it is.
     */
    private void drawTour(GuiGraphicsExtractor g, int mx, int my) {
        if (!touring()) return;
        List<String[]> steps = tourSteps();
        if (tourStep >= steps.size()) tourStep = steps.size() - 1;
        String id = steps.get(tourStep)[0];
        int[] lit = steps.get(tourStep)[1] == null ? null : tourTargets.get(steps.get(tourStep)[1]);
        // A little room around the part, inside the window.
        int[] t = lit == null ? null : new int[] {Math.max(0, lit[0] - 2), Math.max(0, lit[1] - 2), Math.min(width, lit[2] + 2),
                Math.min(height, lit[3] + 2)};
        g.nextStratum();
        int shade = 0xC0000000;
        if (t == null) {
            g.fill(0, 0, width, height, shade);
        } else {
            g.fill(0, 0, width, t[1], shade);
            g.fill(0, t[3], width, height, shade);
            g.fill(0, t[1], t[0], t[3], shade);
            g.fill(t[2], t[1], width, t[3], shade);
            g.fill(t[0], t[1], t[2], t[1] + 1, GREEN);
            g.fill(t[0], t[3] - 1, t[2], t[3], GREEN);
            g.fill(t[0], t[1], t[0] + 1, t[3], GREEN);
            g.fill(t[2] - 1, t[1], t[2], t[3], GREEN);
        }
        nextHits.add(new Hit(0, 0, width, height, () -> {
        }));

        int pad = 12, w = Math.min(id.equals("welcome") ? 260 : 220, width - 24);
        Component body = Component.literal(tourText(id, ""));
        int bodyH = font.wordWrapHeight(body, w - 2 * pad);
        int h = pad + 13 + 6 + bodyH + 14 + 18 + pad;
        int[] at = tourCardAt(t, w, h);
        int x0 = at[0], y0 = at[1], x1 = x0 + w, y1 = y0 + h;
        g.fill(x0 + 1, y0, x1 - 1, y1, MENU_BG);
        g.fill(x0, y0 + 1, x1, y1 - 1, MENU_BG);
        tourPointer(g, t, at[2], x0, y0, x1, y1);
        word(g, tourText(id, ".title"), x0 + pad, y0 + pad, 1.3f, WHITE);
        g.textWithWordWrap(font, body, x0 + pad, y0 + pad + 19, w - 2 * pad, DIM, false);
        closeButton(g, x1 - 18, y0 + 6, mx, my, this::endTour);

        // How far along: a dot a card, this one long and green.
        int dy = y1 - pad - 10, dx = x0 + pad;
        for (int i = 0; i < steps.size(); i++) {
            int dw = i == tourStep ? 8 : 3;
            g.fill(dx, dy, dx + dw, dy + 3, i == tourStep ? GREEN : i < tourStep ? DIM : 0xFF4D4D4D);
            dx += dw + 3;
        }
        boolean last = tourStep == steps.size() - 1;
        int by = y1 - pad - 18;
        int nx = cardButton(g, x1 - pad, by, tr(last ? "cuemymusic.tour.done" : "cuemymusic.tour.next"), true, mx, my, this::tourNext);
        if (tourStep > 0) {
            String back = tr("cuemymusic.tour.back");
            int bw = font.width(back), bx = nx - 10 - bw;
            g.text(font, back, bx, by + 5, hoverColor(bx - 4, by, bw + 8, 18, mx, my), false);
            nextHits.add(new Hit(bx - 4, by, nx - 4, by + 18, () -> tourStep--));
        }
    }

    /** A small notch on the card's edge, toward the middle of the part lit. */
    private void tourPointer(GuiGraphicsExtractor g, int[] t, int side, int x0, int y0, int x1, int y1) {
        if (t == null || side == 0) return;
        if (side == 1 || side == 2) {
            int cy = Math.clamp((t[1] + t[3]) / 2, y0 + 10, y1 - 10);
            for (int i = 0; i < 5; i++) {
                int x = side == 1 ? x0 - 1 - i : x1 + i;
                g.fill(x, cy - 4 + i, x + 1, cy + 5 - i, MENU_BG);
            }
        } else {
            int cx = Math.clamp((t[0] + t[2]) / 2, x0 + 10, x1 - 10);
            for (int i = 0; i < 5; i++) {
                int y = side == 3 ? y1 + i : y0 - 1 - i;
                g.fill(cx - 4 + i, y, cx + 5 - i, y + 1, MENU_BG);
            }
        }
    }

    /** A button ending at {@code right}, anywhere on screen, unlike a page's; returns its left edge. */
    private int cardButton(GuiGraphicsExtractor g, int right, int y, String label, boolean primary, int mx, int my, Runnable click) {
        int x = right - font.width(label) - 20;
        boolean hover = mx >= x && mx < right && my >= y && my < y + 18;
        int bg = primary ? hover ? 0xFF3BE477 : GREEN : hover ? 0xFF3A3A3A : 0xFF2A2A2A;
        g.fill(x + 1, y, right - 1, y + 18, bg);
        g.fill(x, y + 1, right, y + 17, bg);
        g.text(font, label, x + 10, y + 5, primary ? BLACK : WHITE, false);
        nextHits.add(new Hit(x, y, right, y + 18, click));
        return x;
    }

    /**
     * Beside the part lit, to its right, left, above or below, wherever the card fits, with the side
     * it's on (1 right, 2 left, 3 above, 4 below); with none, in the middle, overlapping it.
     */
    private int[] tourCardAt(int[] t, int w, int h) {
        int[] middle = {(width - w) / 2, Math.max(4, (height - h) / 2), 0};
        if (t == null) return middle;
        int gap = 10, y = Math.clamp((t[1] + t[3] - h) / 2, 6, Math.max(6, height - h - 6));
        if (t[2] + gap + w <= width - 6) return new int[] {t[2] + gap, y, 1};
        if (t[0] - gap - w >= 6) return new int[] {t[0] - gap - w, y, 2};
        int x = Math.clamp((t[0] + t[2] - w) / 2, 6, Math.max(6, width - w - 6));
        if (t[1] - gap - h >= 6) return new int[] {x, t[1] - gap - h, 3};
        if (t[3] + gap + h <= height - 6) return new int[] {x, t[3] + gap, 4};
        return middle;
    }

    /** A × in a 12-pixel square at {@code x}, {@code y}, white on hover. */
    private void closeButton(GuiGraphicsExtractor g, int x, int y, int mx, int my, Runnable close) {
        boolean hover = mx >= x && mx < x + 12 && my >= y && my < y + 12;
        g.text(font, "×", x + (12 - font.width("×")) / 2, y + 2, hover ? WHITE : DIM, false);
        nextHits.add(new Hit(x, y, x + 12, y + 12, close));
    }

    /** The player's keys, over it, as Spotify's list of them. */
    private void drawShortcuts(GuiGraphicsExtractor g, int mx, int my) {
        if (!overlay.is(OverlayState.SHORTCUTS)) return;
        String cmd = MAC ? "Cmd+" : "Ctrl+", alt = MAC ? "Option+" : "Alt+", panel = alt + "Shift+";
        String[][] rows = {
                {"play", "Space"}, {"skip", alt + "← / →"}, {"seek", cmd + "Shift+← / →"}, {"volume", alt + "↑ / ↓"},
                {"shuffle", alt + "S"}, {"repeat", alt + "R"}, {"like", panel + "B"},
                {"pages", cmd + "← / →"}, {"search", cmd + "Shift+L"}, {"find", cmd + "F"}, {"liked", panel + "S"},
                {"playlist", panel + "P"}, {"queue", panel + "Q"}, {"now_playing", panel + "J"}, {"devices", panel + "D"},
                {"library", panel + "L"}, {"right", panel + "R"}, {"list", cmd + "/"}};
        int w = Math.min(300, width - 16), h = 34 + rows.length * 12;
        int x0 = (width - w) / 2, x1 = x0 + w, y0 = Math.max(4, (height - h) / 2), y1 = y0 + h;
        g.nextStratum();
        // A click anywhere closes it.
        nextHits.add(new Hit(0, 0, width, height, () -> closeOverlay(OverlayState.SHORTCUTS)));
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, MENU_LINE);
        g.fill(x0, y0, x1, y1, MENU_BG);
        g.text(font, tr("cuemymusic.shortcuts"), x0 + 10, y0 + 10, WHITE, false);
        closeButton(g, x1 - 18, y0 + 6, mx, my, () -> closeOverlay(OverlayState.SHORTCUTS));
        int y = y0 + 28;
        for (String[] r : rows) {
            g.text(font, tr("cuemymusic.shortcuts." + r[0]), x0 + 10, y, DIM, false);
            g.text(font, r[1], x1 - 10 - font.width(r[1]), y, WHITE, false);
            y += 12;
        }
    }

    /** The song row last clicked and when, so a second click on it soon after plays it. */
    private String lastRowClick;
    private long lastRowClickAt;
    /** The list and its shown songs that rows were last clicked in, so Enter can play the selected one. */
    private String rowListKey;
    private List<Track> rowList = List.of();
    private static final long DOUBLE_CLICK_MILLIS = 400;

    /** As on Spotify: a click selects the song, and a double click plays it from there. */
    private void rowClick(String listKey, List<Track> tracks, int index) {
        String id = id(tracks.get(index));
        long now = System.currentTimeMillis();
        rowListKey = listKey;
        rowList = tracks;
        if (id.equals(lastRowClick) && now - lastRowClickAt < DOUBLE_CLICK_MILLIS) {
            lastRowClick = null;
            clearSelection();
            player.play(listKey, tracks, index);
            return;
        }
        lastRowClick = id;
        lastRowClickAt = now;
        clearSelection();
        selected.add(id);
        anchor = index;
        focusRow = index;
    }

    /** Shift+up/down grows or shrinks the selection, Cmd/Ctrl+A selects all, Esc clears, Delete removes, Enter plays. */
    private boolean selectionKey(KeyEvent event) {
        if (shownTracks.isEmpty()) return false;
        int key = event.key(), last = shownTracks.size() - 1;
        if (event.isSelectAll()) {
            anchor = 0;
            focusRow = last;
            selectRange(0, last);
            return true;
        }
        if (event.hasShiftDown() && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
            if (focusRow < 0) {
                int playing = shownTracks.indexOf(player.current());
                focusRow = playing >= 0 ? playing : 0;
                anchor = focusRow;
            } else {
                focusRow = Math.clamp(focusRow + (key == InputConstants.KEY_UP ? -1 : 1), 0, last);
                if (anchor < 0) anchor = focusRow;
            }
            selectRange(anchor, focusRow);
            revealRow(focusRow);
            return true;
        }
        if (selected.isEmpty()) return false;
        if (key == InputConstants.KEY_ESCAPE) {
            clearSelection();
            return true;
        }
        if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && rowListKey != null) {
            // The first selected song, from the list it's in.
            for (int i = 0; i < rowList.size(); i++) {
                if (selected.contains(id(rowList.get(i)))) {
                    player.play(rowListKey, rowList, i);
                    clearSelection();
                    return true;
                }
            }
        }
        if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
            MenuItem delete = deleteItem(selectedTracks());
            if (delete != null) delete.action().run();
            return true;
        }
        return false;
    }

    /** What Delete does on this page: take the songs out of the playlist, Liked Songs, Disliked Songs, or the add-on's page. */
    private MenuItem deleteItem(List<Track> tracks) {
        if (tracks.isEmpty()) return null;
        int n = tracks.size();
        Runnable done = this::clearSelection;
        return switch (view) {
            case LIST -> {
                String listId = key;
                yield new MenuItem(MenuIcon.REMOVE, tr("cuemymusic.bulk.remove", n), () -> {
                    for (Track t : tracks) cfg.removeFromPlaylist(listId, id(t));
                    showToast(tr("cuemymusic.bulk.removed", n));
                    done.run();
                });
            }
            case POOL -> {
                String pool = key;
                yield new MenuItem(MenuIcon.REMOVE, tr("cuemymusic.bulk.remove_from_pool", n), () -> {
                    removeFromPool(tracks, pool);
                    done.run();
                });
            }
            case LIKED -> new MenuItem(MenuIcon.LIKED, tr("cuemymusic.bulk.unlike", n), () -> {
                for (Track t : tracks) {
                    if (isLiked(t)) cfg.toggleLiked(id(t));
                }
                showToast(tr("cuemymusic.bulk.unliked", n));
                done.run();
            });
            case DISLIKED -> new MenuItem(MenuIcon.DISLIKED, tr("cuemymusic.bulk.undislike", n), () -> {
                for (Track t : tracks) {
                    if (isDisliked(t)) player.toggleDisliked(t);
                }
                showToast(tr("cuemymusic.bulk.undisliked", n));
                done.run();
            });
            case PANEL -> {
                CuePanel panel = CuePanels.get(key);
                CuePanel.Action a = panel != null ? panel.deleteAction(tracks) : null;
                yield a == null ? null : confirmDelete(a.label(), a.label(), () -> {
                    a.run().run();
                    done.run();
                });
            }
            default -> {
                // Anywhere else, such as search or an artist's page: the add-on whose songs they all are deletes them, as on its own page.
                CuePanel panel = panelFor(tracks.getFirst());
                for (Track t : tracks) {
                    if (panel != null && panel != panelFor(t)) panel = null;
                }
                CuePanel.Action a = panel != null ? panel.deleteAction(tracks) : null;
                yield a == null ? null : confirmDelete(a.label(), a.label(), () -> {
                    a.run().run();
                    done.run();
                });
            }
        };
    }

    /** The add-on page whose pack {@code t} is in, or null. */
    private static CuePanel panelFor(Track t) {
        if (t.packId() == null) return null;
        for (CuePanel p : CuePanels.all()) {
            if (t.packId().equals(p.packId())) return p;
        }
        return null;
    }

    /** The right-click menu for several selected songs. */
    private void openBulkMenu(List<Track> tracks, int x, int y) {
        int n = tracks.size();
        List<MenuItem> items = new ArrayList<>();
        items.add(MenuItem.playlists(tr("cuemymusic.bulk.add_to_playlist", n), new PlaylistPick(view == View.LIST ? key : null,
                p -> {
                    int added = 0;
                    for (Track t : tracks) {
                        if (cfg.addToPlaylist(p.id(), id(t))) added++;
                    }
                    showToast(tr("cuemymusic.bulk.added", added, p.name()));
                },
                () -> {
                    String listId = cfg.createPlaylist(tr("cuemymusic.playlists.default_name", cfg.playlists.size() + 1));
                    for (Track t : tracks) cfg.addToPlaylist(listId, id(t));
                    open(View.LIST, listId);
                    startRename(listId);
                })));
        if (mode().equals("fx") && !MusicLibrary.pools().isEmpty()) {
            items.add(new MenuItem(MenuIcon.POOL, tr("cuemymusic.bulk.add_to_pool", n),
                    () -> showMenu(new Menu(x, y, poolItems(x, y, pools -> addToPools(tracks, pools))))));
        }
        boolean allLiked = tracks.stream().allMatch(this::isLiked);
        if (view != View.LIKED || !allLiked) {
            items.add(new MenuItem(allLiked ? MenuIcon.LIKED : MenuIcon.LIKE, tr(allLiked ? "cuemymusic.bulk.unlike" : "cuemymusic.bulk.like", n), () -> {
                for (Track t : tracks) {
                    if (isLiked(t) == allLiked) cfg.toggleLiked(id(t));
                }
                showToast(tr(allLiked ? "cuemymusic.bulk.unliked" : "cuemymusic.bulk.liked", n));
            }));
        }
        items.add(new MenuItem(MenuIcon.QUEUE, tr("cuemymusic.bulk.queue", n), () -> {
            player.enqueueAll(tracks);
            showToast(tr(n == 1 ? "cuemymusic.queue.added_all_one" : "cuemymusic.queue.added_all", n));
        }));
        List<Track> game = tracks.stream().filter(this::dislikable).toList();
        boolean allDisliked = !game.isEmpty() && game.stream().allMatch(this::isDisliked);
        if (!game.isEmpty() && view != View.DISLIKED) {
            items.add(new MenuItem(allDisliked ? MenuIcon.DISLIKED : MenuIcon.DISLIKE,
                    tr(allDisliked ? "cuemymusic.bulk.undislike" : "cuemymusic.bulk.dislike", game.size()), () -> {
                for (Track t : game) {
                    if (isDisliked(t) == allDisliked) player.toggleDisliked(t);
                }
                showToast(tr(allDisliked ? "cuemymusic.bulk.undisliked" : "cuemymusic.bulk.disliked", game.size()));
            }));
        }
        MenuItem delete = deleteItem(tracks);
        if (delete != null && delete.icon() != MenuIcon.LIKED && delete.icon() != MenuIcon.DISLIKED) {
            items.add(MenuItem.DIVIDER);
            items.add(delete);
        }
        showMenu(new Menu(x, y, items));
    }

    /** While songs are selected: how many, and what to do with them. */
    private void drawSelectionBar(GuiGraphicsExtractor g) {
        // One clicked song is just highlighted, as on Spotify.
        if (selected.size() < 2 || shownTracks.isEmpty()) return;
        String text = tr("cuemymusic.selection", selected.size());
        int w = font.width(text) + 16;
        int x = (centerX0 + centerX1 - w) / 2, y = centerY1 - 22;
        g.fill(x, y, x + w, y + 16, 0xFF2C3A31);
        g.fill(x, y, x + 2, y + 16, GREEN);
        g.text(font, text, x + 9, y + 4, WHITE, false);
    }

    // ------------------------------------------------------------- add-on pages

    private void unfocusField() {
        if (focusedField == null) return;
        focusedField.setFocused(false);
        focusedField = null;
        setFocused(null);
    }

    private void submitField() {
        for (Map.Entry<String, EditBox> e : fields.entrySet()) {
            if (e.getValue() == focusedField) {
                Consumer<String> submit = fieldSubmits.get(e.getKey());
                if (submit != null) submit.accept(focusedField.getValue());
                return;
            }
        }
    }

    /** Draws an add-on's page with the player's own pieces. Each call draws at {@link #y} and moves it down. */
    private final class Canvas implements PanelCanvas {
        private static final int PAD = 10;
        private static final int BUTTON_H = 18;
        private final GuiGraphicsExtractor g;
        private final int x0, x1, mx, my;
        private int y;

        Canvas(GuiGraphicsExtractor g, int x0, int y, int x1, int mx, int my) {
            this.g = g;
            this.x0 = x0;
            this.x1 = x1;
            this.y = y;
            this.mx = mx;
            this.my = my;
        }

        @Override public int left() { return x0 + PAD; }
        @Override public int right() { return x1 - PAD; }
        @Override public int y() { return y; }
        @Override public void space(int pixels) { y += pixels; }
        @Override public int mouseX() { return mx; }
        @Override public int mouseY() { return my; }
        @Override public net.minecraft.client.gui.Font font() { return font; }
        @Override public GuiGraphicsExtractor graphics() { return g; }
        @Override public int buttonHeight() { return BUTTON_H; }

        @Override
        public void menu(int x, int y, List<String> labels, List<Runnable> actions) {
            List<MenuItem> items = new ArrayList<>();
            for (int i = 0; i < labels.size(); i++) items.add(new MenuItem(labels.get(i), actions.get(i)));
            showMenu(new Menu(x, y, items));
        }

        @Override
        public void copy(String text) {
            minecraft.keyboardHandler.setClipboard(text);
        }

        @Override
        public void click(int x0, int y0, int x1, int y1, Runnable click) {
            int top = Math.max(y0, centerY0), bottom = Math.min(y1, centerY1);
            if (bottom > top) nextHits.add(new Hit(x0, top, x1, bottom, click));
        }

        @Override
        public void header(Art art, String kind, String title, String summary, int color) {
            y = drawHeader(g, x0, y, x1, art, kind, title, summary, color) + 8;
        }

        @Override
        public void heading(String text) {
            g.text(font, clip(text, right() - left()), left(), y, WHITE, false);
            y += 14;
        }

        @Override
        public void text(Component text, int color) {
            int w = right() - left();
            g.textWithWordWrap(font, text, left(), y, w, color, false);
            y += font.wordWrapHeight(text, w) + 2;
        }

        @Override
        public String textField(String key, Component hint, int width, Consumer<String> onSubmit) {
            return textField(key, hint, left(), y, width, onSubmit);
        }

        @Override
        public String textField(String key, Component hint, int x, int y, int width, Consumer<String> onSubmit) {
            EditBox box = fields.computeIfAbsent(key, k -> {
                EditBox b = new EditBox(font, 0, 0, 100, 9, hint);
                b.setBordered(false);
                b.setMaxLength(2048);
                b.setHint(hint.copy().withColor(FAINT));
                b.setTextShadow(false);
                return b;
            });
            fieldSubmits.put(key, onSubmit);
            if (view == View.PANEL && panelField == null) panelField = key;
            int fx0 = x, fx1 = Math.min(right() + 10, x + width);
            // A hint too long for the box ends in "..." instead of running out of it.
            box.setHint(Component.literal(clip("hint", hint.getString(), fx1 - fx0 - 14)).withColor(FAINT));
            boolean focused = box == focusedField;
            boolean hover = mx >= fx0 && mx < fx1 && my >= y && my < y + BUTTON_H;
            g.fill(fx0, y, fx1, y + BUTTON_H, focused ? WHITE : hover ? 0xFF8A8A8A : 0xFF3A3A3A);
            g.fill(fx0 + 1, y + 1, fx1 - 1, y + BUTTON_H - 1, 0xFF242424);
            box.setX(fx0 + 6);
            box.setY(y + (BUTTON_H - 8) / 2);
            box.setWidth(fx1 - fx0 - 12);
            box.extractRenderState(g, mx, my, partialTick);
            int top = Math.max(y, centerY0), bottom = Math.min(y + BUTTON_H, centerY1);
            if (bottom > top) nextFieldHits.add(new FieldHit(fx0, top, fx1, bottom, key, nextHits.size()));
            return box.getValue();
        }

        @Override
        public void setText(String key, String text) {
            EditBox box = fields.get(key);
            if (box != null) box.setValue(text);
        }

        @Override
        public int bottom() {
            return centerY1;
        }

        @Override
        public int buttonWidth(String label) {
            return font.width(label) + 20;
        }

        @Override
        public void tabs(List<String> labels, int picked, java.util.function.IntConsumer pick) {
            y = segmented(g, left(), y, right(), mx, my, labels, picked, pick) + 4;
        }

        @Override
        public int button(int x, String label, ButtonStyle style, boolean enabled, Runnable click) {
            int w = buttonWidth(label), bx1 = x + w;
            boolean hover = enabled && mx >= x && mx < bx1 && my >= y && my < y + BUTTON_H && my >= centerY0 && my < centerY1;
            int fg;
            switch (style) {
                case PRIMARY -> {
                    int bg = !enabled ? 0xFF2F5E40 : hover ? 0xFF3BE477 : GREEN;
                    g.fill(x + 1, y, bx1 - 1, y + BUTTON_H, bg);
                    g.fill(x, y + 1, bx1, y + BUTTON_H - 1, bg);
                    fg = enabled ? BLACK : 0xFF1B3324;
                }
                default -> {
                    int edge = !enabled ? 0xFF3A3A3A : style == ButtonStyle.DANGER ? RED : hover ? WHITE : 0xFF8A8A8A;
                    g.fill(x, y, bx1, y + BUTTON_H, edge);
                    g.fill(x + 1, y + 1, bx1 - 1, y + BUTTON_H - 1, hover ? 0xFF2A2A2A : PANEL);
                    fg = !enabled ? FAINT : style == ButtonStyle.DANGER ? RED : WHITE;
                }
            }
            g.text(font, label, x + 10, y + (BUTTON_H - 8) / 2, fg, false);
            if (enabled) {
                int top = Math.max(y, centerY0), bottom = Math.min(y + BUTTON_H, centerY1);
                if (bottom > top) nextHits.add(new Hit(x, top, bx1, bottom, click));
            }
            return w;
        }

        @Override
        public void progress(double fraction, String label) {
            if (label != null && !label.isEmpty()) {
                g.text(font, clip(label, right() - left()), left(), y, DIM, false);
                y += 11;
            }
            int bx0 = left(), bx1 = right(), w = bx1 - bx0;
            g.fill(bx0, y, bx1, y + 4, TRACK_BG);
            if (fraction >= 0) {
                g.fill(bx0, y, bx0 + (int) Math.round(w * Math.min(1, fraction)), y + 4, GREEN);
            } else {
                // Unknown progress: a segment sweeping across.
                int seg = Math.max(20, w / 4);
                double t = (System.currentTimeMillis() % 1400) / 1400.0;
                int sx = bx0 - seg + (int) ((w + seg) * t);
                g.fill(Math.max(bx0, sx), y, Math.min(bx1, sx + seg), y + 4, GREEN);
            }
            y += 10;
        }

        @Override
        public void tracks(String listKey, List<Track> tracks) {
            y = drawTrackList(g, x0, y, x1, mx, my, listKey, tracks);
        }

        @Override
        public void toast(String text) {
            showToast(text);
        }
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean keyPressed(KeyEvent event) {
        // The player's keys, while typing or in a menu, unless the key types; and the mode key in Vanilla.
        boolean typing = renameBox != null || focusedField != null || menu != null;
        if ((cfg.vanilla || typing && !CueMyMusicClient.typesText(event)) && CueMyMusicClient.mediaKey(MEDIA_KEY.apply(event))) return true;
        if (cfg.vanilla) return super.keyPressed(event);
        // A drag under way keeps the keys from cutting into it; Esc ends it where it is.
        if (!pointer.is(PointerState.IDLE)) {
            if (event.key() == InputConstants.KEY_ESCAPE) cancelPointer();
            return true;
        }
        if (touring()) {
            switch (event.key()) {
                case InputConstants.KEY_ESCAPE -> endTour();
                case InputConstants.KEY_LEFT -> tourStep = Math.max(0, tourStep - 1);
                case InputConstants.KEY_RIGHT, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> tourNext();
                default -> {
                }
            }
            return true;
        }
        if (renameBox != null) {
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                finishRename(true);
            } else if (event.key() == InputConstants.KEY_ESCAPE) {
                finishRename(false);
            } else {
                renameBox.keyPressed(event);
            }
            return true;
        }
        if (focusedField != null) {
            // Only Add-ons' search has YouTube Music's suggestions.
            boolean search = focusedField == fields.get(SEARCH_FIELD) && mode().equals("addons");
            DownloadsPanel online = DownloadsPanel.INSTANCE;
            if (search && (event.key() == InputConstants.KEY_UP || event.key() == InputConstants.KEY_DOWN)
                    && online.moveSuggestion(event.key() == InputConstants.KEY_UP ? -1 : 1)) {
                return true;
            }
            if (search && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
                String picked = online.chooseSuggestion();
                // A song or playlist picked opens; a search picked is searched, as if typed.
                if (picked != null && picked.isEmpty()) return true;
                if (picked != null) {
                    focusedField.setValue(picked);
                    searchQuery = picked;
                }
                online.hideSuggestions(focusedField.getValue());
                submitField();
                return true;
            }
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                submitField();
            } else if (event.key() == InputConstants.KEY_ESCAPE) {
                unfocusField();
            } else {
                focusedField.keyPressed(event);
            }
            return true;
        }
        if (menu != null && event.key() == InputConstants.KEY_ESCAPE) {
            closeMenu();
            return true;
        }
        // Esc closes the shortcuts sheet or the devices list, not the player under them.
        if (overlay.in(OverlayState.SHORTCUTS, OverlayState.DEVICES) && event.key() == InputConstants.KEY_ESCAPE) {
            overlay.fire(OverlayEvent.CLOSE);
            return true;
        }
        if (menu == null && mixFrom != null && event.key() == InputConstants.KEY_ESCAPE) {
            closeTransition();
            return true;
        }
        // Esc closes the lyrics, back to the page they were opened from, as their × does.
        if (menu == null && view == View.LYRICS && event.key() == InputConstants.KEY_ESCAPE) {
            toggleLyrics();
            return true;
        }
        if (menu != null && event.key() == InputConstants.KEY_BACKSPACE && !menuFilter.isEmpty()) {
            menuFilter = menuFilter.substring(0, menuFilter.offsetByCodePoints(menuFilter.length(), -1));
            subScroll = 0;
            return true;
        }
        // While a menu is open, keys type into its playlist search rather than playing, pausing or seeking.
        if (menu != null) return true;
        // Cmd/Ctrl+Shift+L searches everything, as in Spotify; Cmd/Ctrl+F searches the page open, if it's a list of songs.
        if (event.key() == InputConstants.KEY_L && event.hasControlDownWithQuirk() && event.hasShiftDown()) {
            if (view == View.SEARCH) focusSearch = true;
            else openSearch();
            return true;
        }
        if (event.key() == InputConstants.KEY_F && event.hasControlDownWithQuirk()) {
            if (view == View.SEARCH) {
                focusSearch = true;
            } else if (hasSongList()) {
                pageFilterOpen = true;
                focusPageFilter = true;
            } else if (view == View.PANEL && panelField != null && fields.get(panelField) != null) {
                EditBox box = fields.get(panelField);
                unfocusField();
                focusedField = box;
                box.setFocused(true);
                setFocused(box);
            } else {
                openSearch();
            }
            return true;
        }
        if (playerKey(event)) return true;
        if (selectionKey(event)) return true;
        if (event.key() == InputConstants.KEY_SPACE) {
            if (player.current() == null && shownListKey != null && !shownList.isEmpty()) player.playAll(shownListKey, shownList);
            else player.togglePause();
            return true;
        }
        if (CueMyMusicClient.openKey(event)) {
            onClose();
            return true;
        }
        if (CueMyMusicClient.mediaKey(event)) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        holdEnd(event.key());
        return super.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (renameBox != null) return renameBox.charTyped(event);
        if (focusedField != null) return focusedField.charTyped(event);
        if (menu != null && menuTyped(event)) return true;
        return super.charTyped(event);
    }

    private boolean clicked(MouseButtonEvent event, boolean doubleClick) {
        // One drag at a time: a press of any button while one is under way does nothing.
        if (!pointer.is(PointerState.IDLE)) return true;
        // The tour takes every click: only its card's buttons do anything. Over the devices list or the shortcuts,
        // a click outside closes them and does nothing more, whatever is under it.
        if (touring() || overlay.in(OverlayState.DEVICES, OverlayState.SHORTCUTS)) {
            if (!touring() && event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
                overlay.fire(OverlayEvent.CLOSE);
                return true;
            }
            for (int i = hits.size() - 1; i >= 0; i--) {
                if (hits.get(i).contains(event.x(), event.y())) {
                    hits.get(i).click().run();
                    break;
                }
            }
            return true;
        }
        if (menu != null) {
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) menuClicked(event.x(), event.y());
            else closeMenu();
            return true;
        }
        if (renameBox != null) {
            if (renameBox.isMouseOver(event.x(), event.y())) return renameBox.mouseClicked(event, doubleClick);
            finishRename(true);
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int divider = dividerAt(event.x(), event.y());
            if (divider != 0) {
                if (doubleClick) {
                    // Back to following the window.
                    if (divider == 1) cfg.libraryWidth = 0;
                    else cfg.nowPlayingWidth = 0;
                    cfg.save();
                } else if (pointer.fire(PointerEvent.GRAB_DIVIDER)) {
                    dividerDrag = divider;
                }
                return true;
            }
        }
        for (FieldHit f : fieldHits) {
            EditBox box = fields.get(f.key());
            if (box != null && f.contains(event.x(), event.y()) && event.button() == InputConstants.MOUSE_BUTTON_LEFT
                    && !drawnOver(f.order(), event.x(), event.y())) {
                boolean opened = focusedField != box;
                if (opened) {
                    unfocusField();
                    focusedField = box;
                    box.setFocused(true);
                    setFocused(box);
                }
                box.mouseClicked(event, doubleClick);
                // A setting's value opens selected, as a number field does, so typing replaces it.
                if (opened && f.key().startsWith("setting.")) {
                    box.moveCursorToEnd(false);
                    box.setHighlightPos(0);
                }
                return true;
            }
        }
        unfocusField();
        // Over the songs, such as Downloads' list: its clicks come before the rows under it.
        boolean onRow = rowHits.stream().anyMatch(r -> r.contains(event.x(), event.y()));
        for (int i = hits.size() - 1; onRow && i >= rowsEnd; i--) {
            if (!hits.get(i).contains(event.x(), event.y())) continue;
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) hits.get(i).click().run();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            for (LibraryMenu m : libraryMenus) {
                if (m.contains(event.x(), event.y())) {
                    List<MenuItem> items = m.items().get();
                    if (!items.isEmpty()) showMenu(new Menu((int) event.x(), (int) event.y(), items));
                    return true;
                }
            }
            for (RowHit r : rowHits) {
                if (r.contains(event.x(), event.y())) {
                    if (selected.size() > 1 && selected.contains(r.track().location().toString())) {
                        openBulkMenu(selectedTracks(), (int) event.x(), (int) event.y());
                    } else {
                        clearSelection();
                        openMenu(r.track(), (int) event.x(), (int) event.y());
                    }
                    return true;
                }
            }
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double x = event.x(), y = event.y();
            if (queueClicked(x, y, doubleClick)) return true;
            if (nextFromClicked(x, y)) return true;
            if (rowClicked(event)) return true;
            for (Drag d : drags) {
                if (d.contains(x, y) && pointer.fire(PointerEvent.GRAB_SLIDER)) {
                    dragging = d;
                    d.onFraction().accept(d.fraction(x, y));
                    return true;
                }
            }
            for (int i = hits.size() - 1; i >= 0; i--) {
                if (hits.get(i).contains(x, y)) {
                    hits.get(i).click().run();
                    return true;
                }
            }
            // The transition editor's songs drag sideways.
            if (mixLaneScroll != null && x >= mixLaneX0 && x < mixLaneX1 && y >= mixLaneY0 && y < mixLaneY1
                    && pointer.fire(PointerEvent.GRAB_MIX_LANE)) {
                laneDrag = y < mixLaneSplit ? 1 : 2;
                laneDragX = x;
                laneDragBase = laneDrag == 1 ? mixLaneValueA : mixLaneValueB;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** Queue rows: × removes, a double click plays, and pressing anywhere else starts a drag to reorder. */
    private boolean queueClicked(double x, double y, boolean doubleClick) {
        if (queueRows == 0 || x < queueX0 || x >= queueX1 || y < queueTop || y >= queueTop + queueRows * QROW) return false;
        int i = (int) Math.round(queueScroll) + (int) ((y - queueTop) / QROW);
        if (x >= queueX1 - 17) {
            player.unqueue(i);
        } else if (doubleClick) {
            player.playQueued(i);
        } else if (pointer.fire(PointerEvent.GRAB_QUEUE)) {
            queueDrag = i;
            queueDragY = y;
        }
        return true;
    }

    private boolean dragged(MouseButtonEvent event, double dx, double dy) {
        if (pointer.is(PointerState.DIVIDER)) {
            dragDivider(event.x());
            return true;
        }
        if (pressed != null) {
            if (Math.abs(event.y() - pressY) > 4 && pointer.fire(PointerEvent.MOVE_ROW)) reordering = true;
            return true;
        }
        if (selectDragging) {
            int row = rowAt(event.y());
            if (row >= 0) {
                focusRow = row;
                selectRange(anchor, row);
            }
            return true;
        }
        if (queueDrag >= 0) {
            queueDragY = event.y();
            return true;
        }
        if (nextFromDrag >= 0) {
            nextFromDragY = event.y();
            return true;
        }
        if (dragging != null) {
            dragging.onFraction().accept(dragging.fraction(event.x(), event.y()));
            return true;
        }
        if (laneDrag != 0) {
            // The song follows the mouse: the first one's start moves later as it's dragged left, the next one comes in later.
            double moved = (event.x() - laneDragX) * mixLaneSpp;
            if (laneDrag == 1 && mixLaneSetA != null) mixLaneSetA.accept(laneDragBase + moved);
            if (laneDrag == 2 && mixLaneSetB != null) mixLaneSetB.accept(laneDragBase - moved);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    private boolean released(MouseButtonEvent event) {
        holdEnd(-1);
        // Only the left button ends a drag: the others' presses did nothing while it went on.
        if (!pointer.is(PointerState.IDLE) && event.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
        if (!pointer.fire(PointerEvent.RELEASE)) return super.mouseReleased(event);
        if (dividerDrag != 0) {
            dividerDrag = 0;
            cfg.save();
            return true;
        }
        if (pressed != null) {
            RowHit r = pressed;
            pressed = null;
            if (reordering) {
                reordering = false;
                dropRows(r, event.y());
            } else {
                // Just a click: what it would have done straight away.
                clearSelection();
                for (int i = hits.size() - 1; i >= 0; i--) {
                    if (hits.get(i).contains(pressX, pressY)) {
                        hits.get(i).click().run();
                        break;
                    }
                }
            }
            return true;
        }
        if (selectDragging) {
            selectDragging = false;
            return true;
        }
        if (queueDrag >= 0) {
            int from = queueDrag, slot = dropSlot(queueDragY);
            queueDrag = -1;
            player.moveQueued(from, slot > from ? slot - 1 : slot);
            return true;
        }
        if (nextFromDrag >= 0) {
            int from = nextFromDrag;
            nextFromDrag = -1;
            if (Math.abs(event.y() - nextFromPressY) <= 4) {
                player.playUpNext(from);
            } else {
                int slot = nextFromSlot(event.y());
                player.moveUpNext(from, slot > from ? slot - 1 : slot);
            }
            return true;
        }
        if (dragging != null) {
            Drag d = dragging;
            dragging = null;
            d.onRelease().run();
            return true;
        }
        if (laneDrag != 0) {
            laneDrag = 0;
            return true;
        }
        return super.mouseReleased(event);
    }

    /**
     * Ends a drag without dropping or clicking: the page changed under it, Escape, or the screen was laid out
     * again or left. A slider stays where it was let go, and a divider keeps its width.
     */
    private void cancelPointer() {
        if (pointer.is(PointerState.IDLE)) return;
        Drag d = pointer.is(PointerState.SLIDER) ? dragging : null;
        boolean divider = pointer.is(PointerState.DIVIDER);
        pointer.fire(PointerEvent.CANCEL);
        dividerDrag = 0;
        pressed = null;
        reordering = false;
        selectDragging = false;
        queueDrag = -1;
        nextFromDrag = -1;
        dragging = null;
        laneDrag = 0;
        if (d != null) d.onRelease().run();
        if (divider) cfg.save();
    }

    private boolean scrolled(double x, double y, double horizontal, double vertical) {
        if (touring()) return true;
        if (menu != null && menuScrolled(x, y, vertical)) return true;
        if (queueFit > 0 && x >= queueX0 && x < queueX1 && y >= queueTop && y < queueTop + queueFit * QROW) {
            queueScroll -= vertical;
            return true;
        }
        if (!queueOpen && npScrollMax > 0 && x >= npX0 && x < npX1 && y >= npTop && y < npBottom) {
            npScroll = Math.clamp(npScroll - vertical * 24, 0, npScrollMax);
            return true;
        }
        if (x >= libraryX0 && x < libraryX1 && y >= libraryScrollTop && y < libraryScrollBottom && libraryScrollMax > 0) {
            libraryScroll = Math.clamp(libraryScroll - vertical * 24, 0, libraryScrollMax);
            return true;
        }
        boolean sideways = Math.abs(horizontal) > Math.abs(vertical) || minecraft.hasShiftDown();
        if (presetScrollMax > 0 && mixFrom != null && x >= presetX0 && x < presetX1 && y >= presetY0 && y < presetY1) {
            presetScroll = Math.clamp(presetScroll - (horizontal != 0 ? horizontal : vertical) * 24, 0, presetScrollMax);
            return true;
        }
        if (mixLaneScroll != null && sideways && x >= mixLaneX0 && x < mixLaneX1 && y >= mixLaneY0 && y < mixLaneY1) {
            // Whole beats only: what's left over waits for more scrolling.
            mixScrollRest += horizontal != 0 ? horizontal : vertical;
            int steps = (int) mixScrollRest;
            mixScrollRest -= steps;
            if (steps != 0) (y < mixLaneSplit ? mixLaneScroll : mixLaneScrollNext).accept(steps);
            return true;
        }
        if (x >= centerX0 && x < centerX1 && y >= centerY0 && y < centerY1) {
            scroll = Math.clamp(scroll - vertical * 24, 0, scrollMax);
            if (view == View.LYRICS) lyricsScrolledAt = System.currentTimeMillis();
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    // ---------------------------------------------------------------- drawing

    private void art(GuiGraphicsExtractor g, Art art, int x, int y, int size) {
        switch (art) {
            case Art.Texture tex -> g.blit(RenderPipelines.GUI_TEXTURED, tex.id(), x, y, 0, 0, size, size,
                    tex.width(), tex.height(), tex.width(), tex.height());
            case Art.Sheet sheet -> g.blit(RenderPipelines.GUI_TEXTURED, sheet.id(), x, y, 0, 0, size, size, 16, 16, 16, sheet.height());
            case Art.Sprite sp -> {
                g.fillGradient(x, y, x + size, y + size, sp.top(), sp.bottom());
                int s = Math.max(5, size * 9 / 16);
                g.blitSprite(RenderPipelines.GUI_TEXTURED, sp.sprite(), x + (size - s) / 2, y + (size - s) / 2, s, s);
            }
            case Art.Stamp st -> {
                g.blit(RenderPipelines.GUI_TEXTURED, st.block(), x, y, 0, 0, size, size, 16, 16, 16, 16);
                g.fill(x, y, x + size, y + size, 0x66000000);
                float scale = Math.min(size * 0.7f / Math.max(1, font.width(st.text())), size * 0.45f / 8);
                g.pose().pushMatrix();
                // The advance has a pixel of spacing after the last letter, and the letters are 7 high: centre the ink.
                g.pose().translate(x + size / 2f - (font.width(st.text()) - 1) / 2f * scale, y + size / 2f - 3.5f * scale);
                g.pose().scale(scale, scale);
                g.text(font, st.text(), 0, 0, WHITE, true);
                g.pose().popMatrix();
            }
            case Art.Initials ini -> {
                g.fillGradient(x, y, x + size, y + size, ini.top(), ini.bottom());
                float scale = Math.min(size * 0.7f / Math.max(1, font.width(ini.text())), size * 0.45f / 8);
                g.pose().pushMatrix();
                g.pose().translate(x + size / 2f - (font.width(ini.text()) - 1) / 2f * scale, y + size / 2f - 3.5f * scale);
                g.pose().scale(scale, scale);
                g.text(font, ini.text(), 0, 0, WHITE, false);
                g.pose().popMatrix();
            }
        }
    }

    private void bigText(GuiGraphicsExtractor g, String s, int x, int y, float scale, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, s, 0, 0, color, false);
        g.pose().popMatrix();
    }

    /** Text that fits is drawn as is; longer text waits, scrolls to its end, waits, and scrolls back. */
    private void marquee(GuiGraphicsExtractor g, String s, int x, int y, int w, int color, float scale) {
        float textW = font.width(s) * scale;
        if (textW <= w) {
            bigText(g, s, x, y, scale, color);
            return;
        }
        // Back and forth, pausing at each end: one copy of the text, never its end run into its start.
        float travel = textW - w;
        double pauseMs = 2000, speed = 25 * scale / 1000.0, move = travel / speed;
        double t = System.currentTimeMillis() % (long) (2 * (pauseMs + move));
        double out = t < pauseMs ? 0 : t < pauseMs + move ? (t - pauseMs) / move : t < 2 * pauseMs + move ? 1
                : 1 - (t - 2 * pauseMs - move) / move;
        float offset = (float) (out * travel);
        g.enableScissor(x, y - 1, x + w, y + (int) Math.ceil(9 * scale) + 1);
        g.pose().pushMatrix();
        g.pose().translate(x - offset, y);
        g.pose().scale(scale, scale);
        g.text(font, s, 0, 0, color, false);
        g.pose().popMatrix();
        g.disableScissor();
    }

    private String clip(String s, int maxWidth) {
        return clip("row", s, maxWidth);
    }

    /** {@code s} cut to fit {@code maxWidth}, ending in "..." if it had to be. {@code role} says to the audit what it is. */
    private String clip(String role, String s, int maxWidth) {
        String shown = maxWidth <= 0 ? "" : font.width(s) <= maxWidth ? s
                : font.plainSubstrByWidth(s, Math.max(0, maxWidth - font.width("..."))) + "...";
        if (audit != null && !shown.equals(s)) audit.text(role, s, shown);
        return shown;
    }

    private static void roundButton(GuiGraphicsExtractor g, int x, int y, int size, int color) {
        // A square with its corners knocked off reads as round at this size.
        g.fill(x + 2, y, x + size - 2, y + size, color);
        g.fill(x, y + 2, x + size, y + size - 2, color);
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, color);
    }

    private static void playIcon(GuiGraphicsExtractor g, int x, int y, int h, int color) {
        for (int i = 0; i < h; i++) {
            int w = Math.min(i, h - 1 - i) + 1;
            g.fill(x, y + i, x + w, y + i + 1, color);
        }
    }

    private static void pauseIcon(GuiGraphicsExtractor g, int x, int y, int h, int color) {
        g.fill(x, y, x + 2, y + h, color);
        g.fill(x + 4, y, x + 6, y + h, color);
    }

    private static void nextIcon(GuiGraphicsExtractor g, int x, int y, int h, int color) {
        playIcon(g, x, y, h, color);
        g.fill(x + h / 2 + 1, y, x + h / 2 + 3, y + h, color);
    }

    private static void previousIcon(GuiGraphicsExtractor g, int x, int y, int h, int color) {
        g.fill(x, y, x + 2, y + h, color);
        for (int i = 0; i < h; i++) {
            int w = Math.min(i, h - 1 - i) + 1;
            g.fill(x + 2 + h / 2 + 1 - w, y + i, x + 2 + h / 2 + 1, y + i + 1, color);
        }
    }

    private static void clockIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x + 1, y, x + 6, y + 1, color);
        g.fill(x + 1, y + 6, x + 6, y + 7, color);
        g.fill(x, y + 1, x + 1, y + 6, color);
        g.fill(x + 6, y + 1, x + 7, y + 6, color);
        g.fill(x + 3, y + 2, x + 4, y + 4, color);
        g.fill(x + 4, y + 3, x + 5, y + 4, color);
    }

    /** A small triangle: pointing up for ascending, down for descending. */
    private static void arrow(GuiGraphicsExtractor g, int x, int y, boolean up, int color) {
        for (int i = 0; i < 3; i++) {
            int row = up ? i : 2 - i;
            g.fill(x + 2 - row, y + i + 1, x + 3 + row, y + i + 2, color);
        }
    }

    /** A 9×9 thumbs down, filled when the song is disliked: the game won't play it. */
    private static void dislikeIcon(GuiGraphicsExtractor g, int x, int y, boolean filled, int color) {
        String[] rows = filled
                ? new String[] {"XX.XXXXX.", "XX.XXXXX.", "XX.XXXXXX", "XX.XXXXX.", "XX.XXXXXX", "XX.XXXXX.", "...XXX...", "...XX....", "....X...."}
                : new String[] {"XX.XXXXX.", "XX.X...X.", "XX.X....X", "XX.X...X.", "XX.X....X", "XX.XX..X.", "...X.XX..", "...X.X...", "....X...."};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < 9; c++) {
                if (rows[r].charAt(c) == 'X') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
            }
        }
    }

    /** A 7×6 heart, filled when the song is liked. */
    private static void heartIcon(GuiGraphicsExtractor g, int x, int y, boolean filled, int color) {
        String[] rows = filled
                ? new String[] {".XX.XX.", "XXXXXXX", "XXXXXXX", ".XXXXX.", "..XXX..", "...X..."}
                : new String[] {".XX.XX.", "X..X..X", "X.....X", ".X...X.", "..X.X..", "...X..."};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < 7; c++) {
                if (rows[r].charAt(c) == 'X') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
            }
        }
    }

    /** How far a pitch, speed or EQ change has got to the speakers, 0 to 1, or -1 once it's heard. */
    private double applying() {
        CueStream.Params target = CueStream.Params.now();
        long due = CueStream.audibleAt(target);
        long now = System.nanoTime();
        if (due == 0) {
            applyTarget = null;
            return -1;
        }
        if (!target.equals(applyTarget)) {
            applyTarget = target;
            applyStart = now;
        }
        return due <= applyStart ? 1 : Math.clamp((now - applyStart) / (double) (due - applyStart), 0, 1);
    }

    /** A ring of 8 dots that fills as a change reaches the speakers, with one dot circling so it reads as working. */
    private static void applyingIcon(GuiGraphicsExtractor g, int x, int y, double progress) {
        int[][] dots = {{3, 0}, {5, 1}, {6, 3}, {5, 5}, {3, 6}, {1, 5}, {0, 3}, {1, 1}};
        int lit = (int) Math.ceil(progress * dots.length);
        int spin = (int) (System.currentTimeMillis() / 100 % dots.length);
        for (int i = 0; i < dots.length; i++) {
            int color = i < lit ? GREEN : i == spin ? WHITE : FAINT;
            g.fill(x + dots[i][0], y + dots[i][1], x + dots[i][0] + 1, y + dots[i][1] + 1, color);
        }
    }

    /** A loop of two arrows, 9 by 8; with a 1 inside for repeat one. */
    private static void repeatIcon(GuiGraphicsExtractor g, int x, int y, PlayOrder.Repeat mode, int color) {
        g.fill(x + 1, y + 1, x + 8, y + 2, color);
        g.fill(x + 8, y + 2, x + 9, y + 4, color);
        g.fill(x + 6, y, x + 7, y + 1, color);
        g.fill(x + 6, y + 2, x + 7, y + 3, color);
        g.fill(x + 1, y + 6, x + 8, y + 7, color);
        g.fill(x, y + 3, x + 1, y + 6, color);
        g.fill(x + 2, y + 5, x + 3, y + 6, color);
        g.fill(x + 2, y + 7, x + 3, y + 8, color);
        if (mode == PlayOrder.Repeat.ONE) {
            g.fill(x + 4, y + 2, x + 5, y + 6, color);
            g.fill(x + 3, y + 3, x + 4, y + 4, color);
        }
    }

    /** Two crossing arrows, 9×8. */
    private static void shuffleIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        pixels(g, x, y, color, "......X..", "XX...XXX.", "..X.X.X..", "...X.....", "...X.....", "..X.X.X..", "XX...XXX.", "......X..");
    }

    private void toggleShuffle() {
        boolean on = !player.shuffle();
        player.setShuffle(on);
        showToast(tr(on ? "cuemymusic.shuffle.on" : "cuemymusic.shuffle.off"));
    }

    private static void plusIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x, y + 4, x + 9, y + 5, color);
        g.fill(x + 4, y, x + 5, y + 9, color);
    }

    private static void crossIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        for (int i = 0; i < 7; i++) {
            g.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            g.fill(x + 6 - i, y + i, x + 7 - i, y + i + 1, color);
        }
    }

    private void equalizerIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        // Three bars bouncing at different rates.
        long t = System.currentTimeMillis();
        for (int i = 0; i < 3; i++) {
            int h = 2 + (int) Math.round(3.5 * (1 + Math.sin(t / (140.0 + i * 45) + i * 1.7)));
            g.fill(x + i * 3, y + 9 - h, x + i * 3 + 2, y + 9, color);
        }
    }

    // ------------------------------------------------------------- formatting

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    /** "+1", "-1" or "0". */
    private static String signed(int v) {
        return (v > 0 ? "+" : "") + v;
    }

    private static String time(double seconds) {
        int s = (int) Math.floor(seconds);
        return s / 60 + ":" + String.format("%02d", s % 60);
    }

    private static String longDuration(double seconds) {
        int minutes = (int) Math.round(seconds / 60);
        return minutes >= 60 ? tr("cuemymusic.duration.hours", minutes / 60, minutes % 60)
                : tr("cuemymusic.duration.minutes", minutes);
    }

    private static String frequencyLabel(double hz) {
        return hz >= 1000 ? (hz % 1000 == 0 ? (int) (hz / 1000) + "k" : String.format("%.1fk", hz / 1000)) : (int) hz + "";
    }

    private static int artistColor(String artist) {
        int[] palette = {0xFF2B4A2B, 0xFF4A1F2A, 0xFF4A3A1F, 0xFF1F334A, 0xFF2A2A4A, 0xFF3A4A1F, 0xFF1F4A44, 0xFF4A2A1F, 0xFF333333};
        int i = Catalog.ARTISTS.indexOf(artist);
        return palette[i < 0 ? palette.length - 1 : i];
    }
}
