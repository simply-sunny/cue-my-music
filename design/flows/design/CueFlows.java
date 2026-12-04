package design;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

import mix.cuemymusic.CueConfig;
import mix.cuemymusic.CuePlayer;
import mix.cuemymusic.CueScreen;
import mix.cuemymusic.api.CuePanels;
import mix.cuemymusic.downloads.DownloadsPanel;
import screencapture.Board;
import screencapture.Capture;
import screencapture.Flows;

/**
 * Cue My Music's user flows, on the player's real screen with the player's own library, packs and
 * settings. Run with {@code screens <cue-my-music.jar> view}.
 */
public final class CueFlows implements Flows {
    /** Cmd on a Mac, Ctrl elsewhere: what the player's shortcuts take. */
    private static final int SHORTCUT = System.getProperty("os.name").startsWith("Mac") ? InputConstants.MOD_SUPER : InputConstants.MOD_CONTROL;

    private Path config;
    private Path saved;

    @Override
    public String title() {
        return "Cue My Music";
    }

    @Override
    public String about() {
        return "User flows, drawn by the player's own code";
    }

    @Override
    public void setUp(Capture c) throws Exception {
        // As the mod's initializers: the config, stats, the Downloads add-on and the keys. Not the
        // parts that go online or write to the downloads pack.
        CueConfig.INSTANCE.load();
        stats();
        CuePanels.register(DownloadsPanel.INSTANCE);
        keys(c.minecraft.gameDirectory.toPath().resolve("options.txt"));
        // Each flow starts from the player's files as they were.
        config = c.minecraft.gameDirectory.toPath().resolve("config/cuemymusic");
        saved = Files.createTempDirectory("cue-config");
        copy(config, saved);
    }

    @Override
    public void reset(Capture c) throws Exception {
        CuePlayer.INSTANCE.stopForVanilla();
        Capture.renew(CuePlayer.INSTANCE);
        copy(saved, config);
        CueConfig.INSTANCE.load();
        stats();
        // The layout a new player sees: both side panels at their widths for the window.
        CueConfig.INSTANCE.libraryWidth = 0;
        CueConfig.INSTANCE.nowPlayingWidth = 0;
        CueConfig.INSTANCE.lastPage = "";
        // The tour has a flow of its own.
        CueConfig.INSTANCE.tourDone = true;
        c.minecraft.gui.toastManager().clear();
        mix.cuemymusic.downloads.Reset.downloads();
        mix.cuemymusic.DeviceStage.reset();
    }

    @Override
    public void define(Book book) {
        // ------------------------------------------------------------ getting started
        book.flow("Getting started", "Open the player",
                "As a player, I want my music a key away, so that I can change what plays without leaving the game.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("The music button in the pause menu, or your Open player key, opens it on Downloads", c.frame(), "Point at Radio", c.find("Radio"));
                    c.hover("Radio");
                    f.step("The library: Radio, Downloads, playlists; Stats and Settings at the bottom", c.frame());
                });

        book.flow("Getting started", "Switch modes",
                "As a player, I want to go between the game's music and my own, so that each world sounds as I want.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Settings sits at the bottom of the library", c.frame(), "Click Settings", c.find("Settings"));
                    c.click("Settings");
                    f.step("Mode comes first: Vanilla, Vanilla + FX, Add-ons", c.frame(), "Click Vanilla + FX", c.find("Vanilla + FX"));
                    c.click("Vanilla + FX");
                    f.step("The library turns to the game's music; a toast names the mode", c.frame(), "Click Add-ons", c.find("Add-ons"));
                    c.click("Add-ons");
                    f.step("Back to downloads and Radio", c.frame());
                });

        book.flow("Getting started", "Turn the mod off",
                "As a player, I want the game exactly as it was, without uninstalling, so that I can compare or troubleshoot.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    f.step("Settings", c.frame(), "Click Vanilla", c.find("Vanilla"));
                    c.click("Vanilla");
                    f.step("The player steps aside: only a way back", c.frame(), "Click Turn Cue My Music on", c.find("Turn Cue My Music on"));
                    c.click("Turn Cue My Music on");
                    f.step("Back on", c.frame());
                });

        book.flow("Getting started", "Set a mode key",
                "As a player, I want one key to swap the game's music and mine, so that I don't open the player for it.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    f.step("Mode key: Not set. It switches Vanilla + FX and Add-ons", c.frame(), "Turn on Mode key cycles all three", rowSpot(c, "Mode key cycles all three"));
                    clickRow(c, "Mode key cycles all three");
                    f.step("Now it cycles Vanilla too", c.frame(), "Click Change", c.find("Change"));
                    c.click("Change");
                    c.move(-1, -1);
                    f.step("The game's Key Binds, to bind it", c.frame());
                });

        book.flow("Getting started", "Turn effects off",
                "As a player, I want to hear a song unchanged for a moment, so that I can compare it with my effects.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    scrollTo(c, "Off: hear the music unchanged.");
                    f.step("Effects on: the bar shows the pitch and speed", c.frame(), "Turn off Effects", rowSpot(c, "Off: hear the music unchanged."));
                    clickRow(c, "Off: hear the music unchanged.");
                    f.step("Off: FX off in the bar", c.frame());
                });

        // ------------------------------------------------------------ library
        book.flow("Library", "The game's music",
                "As a player, I want to see every song the game can play, so that I find the one I heard.", (c, f) -> {
                    CueConfig.INSTANCE.mode = "fx";
                    c.open(new CueScreen(null));
                    f.step("In Vanilla + FX the player opens on All game music: every song in the game. The library lists track pools", c.frame(), "Scroll down");
                    c.scroll(c.screen(), c.guiWidth() / 2.0, c.guiHeight() / 2.0, -8);
                    c.move(-1, -1);
                    f.step("More of the game's songs", c.settle(400));
                });

        book.flow("Library", "Narrow the library",
                "As a player with many lists, I want to see only playlists or only artists.", (c, f) -> {
                    CueConfig.INSTANCE.mode = "fx";
                    c.open(new CueScreen(null));
                    f.step("Everything", c.frame(), "Click Playlists", c.find("Playlists"));
                    c.click("Playlists");
                    f.step("Only playlists", c.frame(), "Click Artists", c.find("Artists"));
                    c.click("Artists");
                    f.step("Only artists", c.frame());
                });

        book.flow("Library", "Sort the library",
                "As a player, I want the lists I use most on top.", (c, f) -> {
                    CueConfig.INSTANCE.mode = "fx";
                    c.open(new CueScreen(null));
                    f.step("Default order", c.frame(), "Click Default order", c.find("Default order"));
                    c.click("Default order");
                    f.step("Recents, Alphabetical or Default order", c.frame(), "Click Recents", c.find("Recents"));
                    c.click("Recents");
                    c.move(-1, -1);
                    f.step("Recents: what you played last on top", c.frame(), "Click Recents", c.find("Recents"));
                    c.click("Recents");
                    f.step("The sort menu again", c.frame(), "Click Alphabetical", c.find("Alphabetical"));
                    c.click("Alphabetical");
                    c.move(-1, -1);
                    f.step("A to Z", c.frame());
                });

        book.flow("Library", "Browse by artist",
                "As a player, I want every artist in one place, so that I play all of someone's songs.", (c, f) -> {
                    CueConfig.INSTANCE.mode = "fx";
                    c.open(new CueScreen(null));
                    f.step("The library", c.frame(), "Click Artists", c.find("Artists"));
                    c.click("Artists");
                    // The library's C418, not the artist column of the page beside it.
                    Capture.Text artist = c.frame().texts().stream().filter(t -> t.text().equals("C418"))
                            .min(java.util.Comparator.comparingDouble(Capture.Text::x0)).orElseThrow();
                    f.step("Every artist, with round pictures", c.frame(), "Click C418", artist);
                    c.click(c.screen(), artist.centerX(), artist.centerY());
                    c.move(-1, -1);
                    f.step("C418's songs", c.frame());
                });

        book.flow("Library", "Edit what the game plays",
                "As a player, I want to choose which songs the game picks in survival, so that I never hear one I'm tired of.", (c, f) -> {
                    CueConfig.INSTANCE.mode = "fx";
                    c.open(new CueScreen(null));
                    f.step("Track pools: what the game plays where", c.frame(), "Click Survival", c.find("Survival"));
                    c.click("Survival");
                    Capture.Text song = firstSong(c.frame());
                    f.step("Survival's songs", c.frame(), "Right-click " + song.text(), song);
                    c.rightClick(song.text());
                    f.step("The song's menu", c.frame(), "Click Remove from this track pool", c.find("Remove from this track pool"));
                    c.click("Remove from this track pool");
                    f.step("Gone from the pool, which is marked edited, with Reset", c.frame());
                });

        book.flow("Library", "A list's menu",
                "As a player, I want to play, queue or rename a list from the library, without opening it.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Your playlists in the library", c.frame(), "Right-click meaning?", c.find("meaning?"));
                    c.rightClick("meaning?");
                    f.step("Play, queue, radio, rename or delete", c.frame(), "Click Rename", c.find("Rename"));
                    c.click("Rename");
                    c.move(-1, -1);
                    f.step("The name, selected, to type over", c.frame(), "Type Night drive");
                    c.type(c.screen(), "Night drive");
                    f.step("The new name", c.frame(), "Press Enter");
                    c.key(c.screen(), InputConstants.KEY_RETURN, 0);
                    f.step("Renamed", c.frame());
                });

        book.flow("Library", "Resize the panels",
                "As a player, I want more room for songs, so that long titles fit.", (c, f) -> {
                    c.open(new CueScreen(null));
                    Capture.Frame first = c.frame();
                    double edge = divider(first);
                    f.step("Three panels", first, "Drag the library's edge right", new double[] {edge - 3, 150, edge + 3, 170});
                    c.drag(c.screen(), edge, 160, edge + 60, 160, 10);
                    c.move(-1, -1);
                    f.step("A wider library", c.frame(), "Drag it to the window's edge");
                    c.drag(c.screen(), edge + 60, 160, 2, 160, 12);
                    c.move(-1, -1);
                    f.step("Pictures only", c.frame());
                });

        // ------------------------------------------------------------ listening
        book.flow("Listening", "Play a song",
                "As a player, I want to play a song I downloaded, so that it plays now instead of the game's.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads lists every song", c.frame(), "Double-click Pure Spirit", c.find("Pure Spirit"));
                    c.doubleClick("Pure Spirit");
                    f.step("Now playing fills the right panel: the song, its artist, credits", c.frame());
                });

        book.flow("Listening", "Play a page",
                "As a player, I want a whole list to play without picking each song.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads", c.frame(), "Press Space");
                    c.key(c.screen(), InputConstants.KEY_SPACE, 0);
                    c.move(-1, -1);
                    f.step("The page plays from the top", c.frame(), "Press Space");
                    c.key(c.screen(), InputConstants.KEY_SPACE, 0);
                    c.move(-1, -1);
                    f.step("Paused", c.frame());
                });

        book.flow("Listening", "Seek",
                "As a player, I want to skip to my favourite part of a song.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.doubleClick("Pure Spirit");
                    Capture.Frame playing = c.frame();
                    double[] bar = progress(playing);
                    f.step("A song plays", playing, "Click halfway along the bar", new double[] {bar[0], bar[1] - 4, bar[2], bar[1] + 4});
                    c.click(c.screen(), (bar[0] + bar[2]) / 2, bar[1]);
                    c.move(-1, -1);
                    f.step("Halfway through", c.frame());
                });

        book.flow("Listening", "Like a song",
                "As a player, I want to keep the songs I love together.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads", c.frame(), "Right-click Pure Spirit", c.find("Pure Spirit"));
                    c.rightClick("Pure Spirit");
                    f.step("The song's menu", c.frame(), "Click Add to Liked Songs", c.find("Add to Liked Songs"));
                    c.click("Add to Liked Songs");
                    f.step("Liked Songs shows in the library", c.frame(), "Click Liked Songs", c.find("Liked Songs"));
                    c.click("Liked Songs");
                    f.step("Liked Songs", c.frame());
                });

        book.flow("Listening", "Dislike a song",
                "As a player, I want the game never to pick a song I can't stand, without deleting it.", (c, f) -> {
                    CueConfig.INSTANCE.mode = "fx";
                    c.open(new CueScreen(null));
                    c.click("All game music");
                    c.move(-1, -1);
                    f.step("The game's songs. Downloads have no dislike: the game never picks them", c.frame(), "Right-click Sweden", c.find("Sweden"));
                    c.rightClick("Sweden");
                    f.step("The song's menu", c.frame(), "Click Dislike", c.find("Dislike"));
                    c.click("Dislike");
                    c.move(-1, -1);
                    f.step("Greyed, with a red thumbs down", c.frame(), "Click Disliked Songs", c.find("Disliked Songs"));
                    c.click("Disliked Songs");
                    f.step("Disliked Songs: the game won't pick these", c.frame());
                });

        book.flow("Listening", "Queue a song",
                "As a player, I want to line up what plays next, so that I don't have to come back after every song.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.doubleClick("Pure Spirit");
                    f.step("A song plays", c.frame(), "Right-click Without You", c.find("Without You"));
                    c.rightClick("Without You");
                    f.step("The song's menu", c.frame(), "Click Add to queue", c.find("Add to queue"));
                    c.click("Add to queue");
                    f.step("It shows under Next in queue", c.frame());
                });

        book.flow("Listening", "Queue a whole page",
                "As a player, I want a whole list after the song I'm on.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.doubleClick("Pure Spirit");
                    f.step("A song plays", c.frame(), "Click Add all to queue", c.find("Add all to queue"));
                    c.click("Add all to queue");
                    c.move(-1, -1);
                    f.step("Every song queued", c.frame());
                });

        book.flow("Listening", "The queue",
                "As a player, I want to see and change everything coming up.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.doubleClick("Pure Spirit");
                    c.rightClick("Without You");
                    c.click("Add to queue");
                    c.rightClick("Y2K");
                    c.click("Add to queue");
                    c.move(-1, -1);
                    f.step("Two songs queued", c.frame(), "Click the queue button");
                    call(c, "toggleQueue");
                    f.step("The queue: playing now, next, then the page and the game", c.frame());
                });

        book.flow("Listening", "Repeat and shuffle",
                "As a player, I want a song or a list on repeat, or in any order.", (c, f) -> {
                    CueConfig.INSTANCE.repeat = "off";
                    CueConfig.INSTANCE.shuffle = false;
                    c.open(new CueScreen(null));
                    c.doubleClick("Pure Spirit");
                    c.move(-1, -1);
                    f.step("Repeat and shuffle beside play", c.frame(), "Click repeat");
                    call(c, "cycleRepeat");
                    f.step("Repeat all", c.frame(), "Click repeat");
                    call(c, "cycleRepeat");
                    f.step("Repeat one", c.frame(), "Click shuffle");
                    call(c, "toggleShuffle");
                    f.step("Shuffle on", c.frame());
                });

        book.flow("Listening", "Sort a page",
                "As a player, I want a list by title or length.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads in the order they came", c.frame(), "Click Title", c.find("Title"));
                    c.click("Title");
                    f.step("A to Z", c.frame(), "Click Title", c.find("Title"));
                    c.click("Title");
                    f.step("Z to A", c.frame(), "Click Album", c.find("Album"));
                    c.click("Album");
                    f.step("By album", c.frame());
                });

        book.flow("Listening", "Select several songs",
                "As a player, I want to act on many songs at once.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads", c.frame(), "Click Park Way Universe", c.find("Park Way Universe"));
                    c.click("Park Way Universe");
                    Capture.Text y2k = c.find("Y2K");
                    f.step("One selected", c.frame(), "Shift-click Y2K", y2k);
                    c.click(c.screen(), y2k.centerX(), y2k.centerY(), InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOD_SHIFT);
                    Capture.Text pop = c.find("Popcorn Castle");
                    f.step("A run of three", c.frame(), "Cmd-click Popcorn Castle", pop);
                    c.click(c.screen(), pop.centerX(), pop.centerY(), InputConstants.MOUSE_BUTTON_LEFT, SHORTCUT);
                    f.step("Four, and a bar saying so", c.frame(), "Right-click Y2K", c.find("Y2K"));
                    c.rightClick("Y2K");
                    f.step("One menu for all of them", c.frame());
                });

        book.flow("Listening", "Go to an artist",
                "As a player, I want to see more by an artist I like, so that I find songs I'd forgotten.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads", c.frame(), "Right-click Feather", c.find("Feather"));
                    c.rightClick("Feather");
                    f.step("The song's menu", c.frame(), "Click Go to artist", c.find("Go to artist"));
                    c.click("Go to artist");
                    f.step("The artist's page", c.frame());
                });

        book.flow("Listening", "Song radio",
                "As a player, I want endless music like one song, so that I don't pick each one.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.rightClick("Pure Spirit");
                    f.step("The song's menu", c.frame(), "Click Go to song radio", c.find("Go to song radio"));
                    c.click("Go to song radio");
                    c.move(-1, -1);
                    f.step("Radio based on Pure Spirit", c.frame());
                });

        // ------------------------------------------------------------ finding music
        book.flow("Finding music", "Search",
                "As a player, I want to find any song by name, so that I can play it or download it.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads", c.frame(), "Press Cmd Shift L");
                    c.key(c.screen(), InputConstants.KEY_L, SHORTCUT | InputConstants.MOD_SHIFT);
                    f.step("Search: every artist, and what it can do", c.frame(), "Type luv");
                    c.type(c.screen(), "luv");
                    f.step("Your songs that match, as you type", c.frame(), "Press Enter");
                    c.key(c.screen(), InputConstants.KEY_RETURN, 0);
                    c.awaitGone("Searching", 15000);
                    c.settle(2500);
                    c.move(-1, -1);
                    f.step("The top hit plays; YouTube Music's results below yours", c.frame(), "Scroll down");
                    // Until YouTube Music's top result is high enough for its card to show under it.
                    for (int i = 0; i < 40; i++) {
                        Capture.Text top = c.frame().find("Top result");
                        if (top != null && top.y0() < c.guiHeight() / 3.0) break;
                        c.scroll(c.screen(), c.guiWidth() / 2.0, c.guiHeight() / 2.0, -2);
                    }
                    c.move(-1, -1);
                    c.settle(1000);
                    f.step("YouTube Music's top result and songs, to download", c.frame());
                });

        book.flow("Finding music", "Search in a list",
                "As a player, I want to find a song on the page I'm on.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("meaning?");
                    f.step("A playlist", c.frame(), "Press Cmd F");
                    c.key(c.screen(), InputConstants.KEY_F, SHORTCUT);
                    f.step("Search in this list", c.frame(), "Type nu");
                    c.type(c.screen(), "nu");
                    f.step("Only what matches", c.frame());
                });

        book.flow("Finding music", "Filter downloads",
                "As a player with many downloads, I want to narrow the list, so that I find one song quickly.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads, with a filter above the list", c.frame(), "Click the filter", c.find("Filter, or paste a link"));
                    c.click("Filter, or paste a link");
                    f.step("The filter, ready to type", c.frame(), "Type nujabes");
                    c.type(c.screen(), "nujabes");
                    f.step("Typing narrows the list as you go", c.frame());
                });

        book.flow("Finding music", "An artist online",
                "As a player, I want all of an artist's songs at once.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.key(c.screen(), InputConstants.KEY_L, SHORTCUT | InputConstants.MOD_SHIFT);
                    c.type(c.screen(), "nujabes");
                    c.awaitGone("Searching", 15000);
                    c.settle(2500);
                    c.move(-1, -1);
                    Capture.Frame results = c.frame();
                    Capture.Text artist = results.find("Artist");
                    f.step("Results for nujabes", results, "Click the artist", artist);
                    if (artist != null) {
                        c.click(c.screen(), artist.centerX(), artist.centerY());
                        c.awaitGone("Searching", 15000);
                        c.settle(2500);
                        c.move(-1, -1);
                        f.step("The artist: popular songs, releases, Download all", c.frame());
                    }
                });

        book.flow("Finding music", "Delete a download",
                "As a player, I want to get rid of a song I downloaded by mistake.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.rightClick("Brilliant");
                    f.step("A download's menu", c.frame(), "Click Delete download", c.find("Delete download"));
                    c.click("Delete download");
                    c.move(-1, -1);
                    f.step("It asks once more, naming the song: deleting removes the file", c.frame());
                    f.note("Not deleted here: a capture doesn't change the pack.");
                });

        // ------------------------------------------------------------ playlists
        book.flow("Playlists", "Make a playlist",
                "As a player, I want my own playlists, so that I can keep songs for building, exploring or fighting.", (c, f) -> {
                    c.open(new CueScreen(null));
                    double[] plus = plus(c);
                    f.step("The + beside Your Library", c.frame(), "Click +", new double[] {plus[0] - 8, plus[1] - 8, plus[0] + 8, plus[1] + 8});
                    c.click(c.screen(), plus[0], plus[1]);
                    f.step("A new playlist, its name ready to type", c.frame(), "Type a name, press Enter");
                    c.key(c.screen(), InputConstants.KEY_A, SHORTCUT);
                    c.type(c.screen(), "Late night mining");
                    c.key(c.screen(), InputConstants.KEY_RETURN, 0);
                    f.step("Named. Empty, with a way to find songs", c.frame(), "Click Downloads", c.find("Downloads"));
                    c.click("Downloads");
                    c.move(-1, -1);
                    f.step("Downloads", c.frame(), "Right-click Pure Spirit", c.find("Pure Spirit"));
                    c.rightClick("Pure Spirit");
                    f.step("The song's menu", c.frame(), "Click Add to playlist", c.find("Add to playlist"));
                    c.click("Add to playlist");
                    f.step("Pick the playlist", c.frame(), "Click Late night mining", c.find("Late night mining"));
                    c.click("Late night mining");
                    f.step("Added", c.frame());
                });

        book.flow("Playlists", "Reorder a playlist",
                "As a player, I want my playlist in my order.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("meaning?");
                    c.move(-1, -1);
                    Capture.Frame list = c.frame();
                    Capture.Text a = firstSong(list), b = nthSong(list, 4);
                    f.step("A playlist", list, "Drag " + a.text() + " down three rows", a);
                    c.drag(c.screen(), a.centerX(), a.centerY(), b.centerX(), b.centerY() + 4, 8);
                    c.move(-1, -1);
                    f.step("Moved", c.frame());
                });

        book.flow("Playlists", "Delete a playlist",
                "As a player, I want to delete a playlist I don't use, and not by accident.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Your playlists", c.frame(), "Right-click meaning?", c.find("meaning?"));
                    c.rightClick("meaning?");
                    Capture.Text delete = c.find("Delete");
                    f.step("The list's menu", c.frame(), "Click " + delete.text(), delete);
                    c.click(delete.text());
                    c.move(-1, -1);
                    Capture.Frame confirm = c.frame();
                    Capture.Text again = confirm.find("Delete \"meaning?\"");
                    if (again != null) {
                        f.step("It asks once more, naming the list", confirm, "Click " + again.text(), again);
                        c.click(again.text());
                        c.move(-1, -1);
                    }
                    f.step("Deleted", c.frame());
                });

        // ------------------------------------------------------------ radio and mix
        book.flow("Radio and Mix", "Radio",
                "As a player, I want music that never runs out, picked from what I like.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Radio in the library", c.frame(), "Click Radio", c.find("Radio"));
                    c.click("Radio");
                    c.move(-1, -1);
                    f.step("Picked from what you like", c.frame(), "Press Space");
                    c.key(c.screen(), InputConstants.KEY_SPACE, 0);
                    c.move(-1, -1);
                    f.step("Playing", c.frame());
                });

        book.flow("Radio and Mix", "See a page as a mix",
                "As a player, I want to see how my songs flow into each other.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Downloads", c.frame(), "Click Mix", c.find("Mix"));
                    c.click("Mix");
                    c.awaitGone("Reading tempo", 30000);
                    c.move(-1, -1);
                    f.step("Tempo, key and length for each song, a transition between", c.frame(), "Click Mix", c.find("Mix"));
                    c.click("Mix");
                    c.move(-1, -1);
                    f.step("The plain list", c.frame());
                });

        book.flow("Radio and Mix", "Shape a transition",
                "As a player, I want songs to flow into each other, so that the music never stops with a gap.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Radio never runs out", c.frame(), "Click Radio", c.find("Radio"));
                    c.click("Radio");
                    f.step("Each song, with the transition into the next", c.frame(), "Click a transition", c.find("✦ Auto"));
                    c.click("✦ Auto");
                    // Radio's songs are picked anew each run, and one not read before takes a while.
                    c.awaitGone("Reading tempo", 120000);
                    f.step("The transition editor: both waveforms, presets", c.frame(), "Click Fade", c.find("Fade"));
                    c.click("Fade");
                    f.step("Fade picked", c.frame(), "Click Volume", c.find("Volume"));
                    List<String> parts = List.of("Volume", "EQ", "Filter", "Effects");
                    for (int i = 0; i < parts.size(); i++) {
                        c.click(parts.get(i));
                        c.move(-1, -1);
                        String next = i + 1 < parts.size() ? parts.get(i + 1) : null;
                        f.step("The " + parts.get(i) + " menu", c.frame(), next == null ? null : "Close it, click " + next);
                        // A click away closes the menu, as in the game.
                        c.click("Presets");
                    }
                });

        // ------------------------------------------------------------ lyrics
        book.flow("Lyrics", "Lyrics",
                "As a player, I want to sing along.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.doubleClick("Feather");
                    c.awaitGone("Loading lyrics", 15000);
                    c.move(-1, -1);
                    f.step("A song plays; Now playing previews its lyrics", c.frame(), "Click the microphone");
                    call(c, "toggleLyrics");
                    c.awaitGone("Loading lyrics", 15000);
                    c.settle(500);
                    c.move(-1, -1);
                    f.step("The lyrics, the line being sung a third of the way down", c.frame());
                });

        // ------------------------------------------------------------ your listening
        book.flow("Your listening", "See your stats",
                "As a player, I want to see what I listen to, so that I know my favourites.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Your Stats in the library", c.frame(), "Click Your Stats", c.find("Your Stats"));
                    c.click("Your Stats");
                    c.move(-1, -1);
                    f.step("Time listened, top songs, the listening clock", c.frame(), "Scroll down");
                    pages(c, f, "Your Stats", "Reset stats");
                });

        book.flow("Your listening", "Reset stats",
                "As a player, I want to start my stats over, and not by accident.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("Your Stats");
                    while (c.frame().find("Reset stats") == null) c.scroll(c.screen(), c.guiWidth() / 2.0, c.guiHeight() / 2.0, -3);
                    c.move(-1, -1);
                    c.settle(300);
                    f.step("Reset stats at the bottom", c.frame(), "Click Reset stats", c.find("Reset stats"));
                    c.click("Reset stats");
                    f.step("Click again to reset", c.frame());
                });

        // ------------------------------------------------------------ settings
        book.flow("Settings", "Pitch and speed",
                "As a player, I want the music lower or faster, without one changing the other.", (c, f) -> {
                    CueConfig.INSTANCE.pitchSemitones = 0;
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    scrollTo(c, "Pitch");
                    f.step("Pitch and speed, apart", c.frame(), "Click the pitch value", valueBeside(c.frame(), "Pitch"));
                    Capture.Text v = valueBeside(c.frame(), "Pitch");
                    c.click(c.screen(), v.centerX(), v.centerY());
                    f.step("The value, selected, to type over", c.frame(), "Type 2, then Enter");
                    c.type(c.screen(), "2");
                    c.key(c.screen(), InputConstants.KEY_RETURN, 0);
                    c.move(-1, -1);
                    f.step("Up 2 semitones, same speed", c.frame());
                });

        book.flow("Settings", "Equalizer",
                "As a player, I want more bass or clearer vocals.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    scrollTo(c, "15k");
                    f.step("Six bands and presets", c.frame(), "Click Bass Booster", c.find("Bass Booster"));
                    c.click("Bass Booster");
                    c.move(-1, -1);
                    f.step("Bass Booster: the equalizer turns on", c.frame());
                });

        book.flow("Settings", "Lyrics word by word",
                "As a player, I want the lyrics to fill in as they're sung.", (c, f) -> {
                    CueConfig.INSTANCE.lyricsAnimation = "line";
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    scrollTo(c, "Word by word");
                    f.step("Lyrics page: Line by line", c.frame(), "Click Word by word", c.find("Word by word"));
                    c.click("Word by word");
                    c.move(-1, -1);
                    f.step("Word by word", c.frame());
                });

        book.flow("Settings", "Every setting",
                "As a player, I want to see everything I can change.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    c.move(-1, -1);
                    f.step("Settings", c.frame(), "Scroll down");
                    pages(c, f, "Settings", "15k");
                    f.note("On 1.8.9, which has no Music Frequency or Show Subtitles, Time between songs starts at As the game, Lyrics over the game shows the line at the bottom right, and there is no Stop SkyBlock's music.");
                });

        // ------------------------------------------------------------ window
        book.flow("Window", "Resize the window",
                "As a player on any screen, I want the player to fit my window, so that nothing is cut off.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("Full screen", c.frame(), "Make the window 1920 by 1080, GUI Scale 3");
                    c.resizeWindow(1920, 1080, 3);
                    f.step("1920 by 1080 at GUI Scale 3", c.frame(), "Shrink to 854 by 480, GUI Scale Auto");
                    c.resizeWindow(854, 480, 0);
                    f.step("854 by 480, the game's smallest window", c.frame());
                });

        book.flow("Window", "The player's own GUI scale",
                "As a player, I want the player bigger or smaller than the rest of the game.", (c, f) -> {
                    c.open(new CueScreen(null));
                    c.click("Settings");
                    scrollTo(c, "GUI scale");
                    Capture.Text v = valueBeside(c.frame(), "GUI scale");
                    f.step("GUI scale: " + v.text(), c.frame(), "Click the value, type 3", v);
                    c.click(c.screen(), v.centerX(), v.centerY());
                    c.key(c.screen(), InputConstants.KEY_A, SHORTCUT);
                    c.type(c.screen(), "3");
                    c.key(c.screen(), InputConstants.KEY_RETURN, 0);
                    c.move(-1, -1);
                    f.step("The player at GUI scale 3, the rest of the game as it was", c.settle(300));
                });

        // ------------------------------------------------------------ downloading, and where music plays
        DownloadFlows.define(book);
        DeviceFlows.define(book);

        // ------------------------------------------------------------ first open
        book.flow("First open", "The tour",
                "As a new player, I want to be shown around, so that I find the features without reading about them.", (c, f) -> {
                    CueConfig.INSTANCE.tourDone = false;
                    c.open(new CueScreen(null));
                    for (int i = 1; c.frame().find("Done") == null && i < 12; i++) {
                        f.step("Card " + i, c.frame(), "Click Next", c.find("Next"));
                        c.click("Next");
                        c.move(-1, -1);
                    }
                    f.step("The last card", c.frame(), "Click Done", c.find("Done"));
                    c.click("Done");
                    c.move(-1, -1);
                    f.step("The player, which won't open on the tour again", c.frame());
                });

        book.flow("First open", "The tour in Add-ons",
                "As a new player in Add-ons, I want to learn how downloading works.", (c, f) -> {
                    CueConfig.INSTANCE.tourDone = false;
                    CueConfig.INSTANCE.mode = "addons";
                    c.open(new CueScreen(null));
                    for (int i = 1; c.frame().find("Done") == null && i < 12; i++) {
                        f.step("Card " + i, c.frame(), "Click Next", c.find("Next"));
                        c.click("Next");
                        c.move(-1, -1);
                    }
                    f.step("The last card", c.frame());
                });

        book.flow("First open", "An update",
                "As a player, I want to know when a newer version is out, without it getting in my way.", (c, f) -> {
                    var latest = mix.cuemymusic.Updates.class.getDeclaredField("latest");
                    latest.setAccessible(true);
                    latest.set(null, new mix.cuemymusic.Updates.Release("1.6.0", "https://modrinth.com/mod/dCISwMOO"));
                    c.open(new CueScreen(null));
                    f.step("A green dot on Settings", c.frame(), "Click Settings", c.find("Settings"));
                    c.click("Settings");
                    c.move(-1, -1);
                    f.step("Update opens its page; × hides it until a newer one", c.frame());
                    latest.set(null, null);
                });

        // ------------------------------------------------------------ keys
        book.flow("Keys", "Keyboard shortcuts",
                "As a player who knows Spotify's keys, I want them here, and a list of them.", (c, f) -> {
                    c.open(new CueScreen(null));
                    f.step("The player", c.frame(), "Press Cmd /");
                    c.key(c.screen(), InputConstants.KEY_SLASH, SHORTCUT);
                    f.step("Every shortcut, Option (Alt) for playing, Option Shift for the pages and panels", c.frame(), "Press Esc");
                    c.key(c.screen(), InputConstants.KEY_ESCAPE, 0);
                    c.click("Settings");
                    scrollTo(c, "Hold previous or next to seek");
                    c.move(-1, -1);
                    f.step("How far a held previous or next seeks each step: 1 to 15 s, 5 s at first", c.frame());
                });
    }

    // ------------------------------------------------------------ helpers

    /** Scrolls the page down a screen at a time, a step each, until it stops moving or {@code until} shows. */
    private static void pages(Capture c, Board.Flow f, String name, String until) throws Exception {
        Capture.Frame last = c.frame();
        for (int i = 2; i < 12; i++) {
            c.scroll(c.screen(), c.guiWidth() / 2.0, c.guiHeight() / 2.0, -8);
            c.move(-1, -1);
            Capture.Frame next = c.settle(400);
            if (next.texts().equals(last.texts())) return;
            boolean end = until != null && next.find(until) != null;
            f.step(name + ", page " + i, next, end ? null : "Scroll down");
            if (end) return;
            last = next;
        }
    }

    /** Scrolls the page down until {@code label} shows. */
    private static void scrollTo(Capture c, String label) throws Exception {
        // Until it's whole: a row half under the list's edge can't be clicked.
        for (int i = 0; i < 40; i++) {
            Capture.Text t = c.frame().find(label);
            if (t != null && t.y1() - t.y0() >= 7) break;
            c.scroll(c.screen(), c.guiWidth() / 2.0, c.guiHeight() / 2.0, -2);
        }
        c.move(-1, -1);
        c.settle(300);
    }

    /** One of the player's own actions by name, for icon buttons with no text to find. */
    private static void call(Capture c, String method) throws Exception {
        var m = CueScreen.class.getDeclaredMethod(method);
        m.setAccessible(true);
        m.invoke(c.screen());
        c.minecraft.runTasks();
        c.move(-1, -1);
    }

    /** The control on {@code label}'s row: the clickable area to the label's right on the same line. */
    private static double[] rowSpot(Capture c, String label) throws Exception {
        Capture.Frame frame = c.frame();
        Capture.Text t = frame.find(label);
        float s = scale(c);
        double best = -1, bx = 0, by = 0;
        for (Object hit : (List<?>) Capture.get(c.screen(), "hits")) {
            int x0 = (int) Capture.get(hit, "x0"), y0 = (int) Capture.get(hit, "y0"), x1 = (int) Capture.get(hit, "x1"), y1 = (int) Capture.get(hit, "y1");
            double cy = (y0 + y1) / 2.0 * s, cx = (x0 + x1) / 2.0 * s;
            if (cx > t.x1() && Math.abs(cy - t.centerY()) < 10 * s && cx > best) {
                best = cx;
                bx = cx;
                by = cy;
            }
        }
        if (best < 0) throw new IllegalStateException("No control beside " + label);
        return new double[] {bx - 8, by - 6, bx + 8, by + 6};
    }

    private static void clickRow(Capture c, String label) throws Exception {
        double[] r = rowSpot(c, label);
        c.click(c.screen(), (r[0] + r[2]) / 2, (r[1] + r[3]) / 2);
        c.move(-1, -1);
    }

    /** The value shown to the right of {@code label} on its row. */
    private static Capture.Text valueBeside(Capture.Frame frame, String label) {
        Capture.Text row = frame.find(label);
        return frame.texts().stream().filter(t -> t != row && t.x0() > row.x1() && Math.abs(t.centerY() - row.centerY()) < 6)
                .reduce((a, b) -> b).orElseThrow(() -> new IllegalStateException("No value beside " + label));
    }

    private static float scale(Capture c) throws Exception {
        var scale = CueScreen.class.getDeclaredMethod("scale");
        scale.setAccessible(true);
        return (float) scale.invoke(c.screen());
    }

    /** The first song row's title: the text right of row number 1. */
    private static Capture.Text firstSong(Capture.Frame frame) {
        return nthSong(frame, 1);
    }

    private static Capture.Text nthSong(Capture.Frame frame, int n) {
        Capture.Text number = frame.texts().stream().filter(t -> t.text().equals(String.valueOf(n))).findFirst()
                .orElseThrow(() -> new IllegalStateException("No row " + n));
        return frame.texts().stream().filter(t -> t.x0() > number.x1() && t.x0() < number.x1() + 40 && Math.abs(t.centerY() - number.centerY()) < 5)
                .findFirst().orElseThrow(() -> new IllegalStateException("No title on row " + n));
    }

    /** Where the library meets the page: halfway between the library's text and the page's. */
    private static double divider(Capture.Frame frame) {
        Capture.Text library = frame.find("Your Library"), number = frame.find("#");
        return (library.x1() + 40 + number.x0()) / 2.0;
    }

    /** The progress bar: from the elapsed time's right to the length's left, at their height. */
    private static double[] progress(Capture.Frame frame) {
        var times = frame.texts().stream().filter(t -> t.text().matches("\\d+:\\d\\d|-:--") && t.y0() > frame.height() - 30).toList();
        Capture.Text a = times.getFirst(), b = times.getLast();
        return new double[] {a.x1() + 4, a.centerY(), b.x0() - 4};
    }

    /** The + for a new playlist: it's drawn, not written, so it's found where the player puts it, its first button. */
    private static double[] plus(Capture c) throws Exception {
        c.frame();
        Object hit = ((List<?>) Capture.get(c.screen(), "hits")).getFirst();
        var scale = CueScreen.class.getDeclaredMethod("scale");
        scale.setAccessible(true);
        float s = (float) scale.invoke(c.screen());
        int x0 = (int) Capture.get(hit, "x0"), y0 = (int) Capture.get(hit, "y0"), x1 = (int) Capture.get(hit, "x1"), y1 = (int) Capture.get(hit, "y1");
        return new double[] {(x0 + x1) / 2.0 * s, (y0 + y1) / 2.0 * s};
    }

    private static void stats() throws Exception {
        // Package-private in the mod.
        var load = Class.forName("mix.cuemymusic.StatsFile").getDeclaredMethod("load");
        load.setAccessible(true);
        load.invoke(null);
    }

    /** The mod's keys, bound as the player's options.txt has them. */
    private static void keys(Path options) throws Exception {
        java.util.Map<String, String> bound = new java.util.HashMap<>();
        for (String line : Files.readAllLines(options)) {
            int colon = line.lastIndexOf(':');
            if (line.startsWith("key_") && colon > 0) bound.put(line.substring(4, colon), line.substring(colon + 1));
        }
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("cuemymusic", "keys"));
        String[][] fields = {{"openPlayer", "open_player"}, {"toggle", "toggle"}, {"switchMode", "mode"},
                {"previous", "previous"}, {"playPause", "play_pause"}, {"next", "next"}};
        for (String[] f : fields) {
            String name = "key.cuemymusic." + f[1];
            KeyMapping key = new KeyMapping(name, InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category);
            if (bound.containsKey(name)) key.setKey(InputConstants.getKey(bound.get(name)));
            var field = mix.cuemymusic.CueMyMusicClient.class.getDeclaredField(f[0]);
            field.setAccessible(true);
            field.set(null, key);
        }
        KeyMapping.resetMapping();
    }

    private static void copy(Path from, Path to) throws Exception {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path p : s.toList()) {
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else Files.copy(p, t, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
