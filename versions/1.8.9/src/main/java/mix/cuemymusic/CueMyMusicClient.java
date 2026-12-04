package mix.cuemymusic;

import org.lwjgl.input.Keyboard;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.gui.screen.menu.options.ControlsOptionsScreen;
import net.minecraft.client.options.KeyBinding;
import net.ornithemc.osl.keybinds.api.KeybindEvents;
import net.ornithemc.osl.keybinds.api.KeybindRegistry;
import net.ornithemc.osl.lifecycle.api.client.MinecraftClientEvents;
import net.ornithemc.osl.resource.loader.api.client.ClientResourceLoaderEvents;

import mix.cuemymusic.compat.ClientCommands;
import mix.cuemymusic.compat.Component;
import mix.cuemymusic.compat.KeyEvent;
import mix.cuemymusic.library.MusicLibrary;

public final class CueMyMusicClient implements ClientModInitializer {
    public static final String MODID = "cuemymusic";
    private static final String CATEGORY = "key.category.cuemymusic.keys";

    private static KeyBinding openPlayer;
    private static KeyBinding toggle;
    private static KeyBinding playPause;
    private static KeyBinding previous;
    private static KeyBinding next;
    private static KeyBinding switchMode;
    /** True once the game has finished loading its resources. */
    private static volatile boolean ready;

    @Override
    public void onInitializeClient() {
        CueConfig.INSTANCE.load();
        StatsFile.load();
        Updates.check();
        MinecraftClientEvents.STOP.register(client -> {
            StatsFile.save();
            OutsideAudio.shutdown();
            MusicOut.stopAll();
        });
        MinecraftClientEvents.READY.register(client -> ready = true);
        // Packs changed: the library is read again when it's next shown.
        ClientResourceLoaderEvents.END_RESOURCE_RELOAD.register((resources, context) -> {
            if (ready) MusicLibrary.refresh();
        });

        KeybindEvents.REGISTER_KEYBINDS.register(() -> {
            openPlayer = KeybindRegistry.register("key.cuemymusic.open_player", Keyboard.KEY_NONE, CATEGORY);
            toggle = KeybindRegistry.register("key.cuemymusic.toggle", Keyboard.KEY_NONE, CATEGORY);
            switchMode = KeybindRegistry.register("key.cuemymusic.mode", Keyboard.KEY_NONE, CATEGORY);
            previous = KeybindRegistry.register("key.cuemymusic.previous", Keyboard.KEY_NONE, CATEGORY);
            playPause = KeybindRegistry.register("key.cuemymusic.play_pause", Keyboard.KEY_NONE, CATEGORY);
            next = KeybindRegistry.register("key.cuemymusic.next", Keyboard.KEY_NONE, CATEGORY);
        });

        MinecraftClientEvents.TICK_END.register(CueMyMusicClient::tick);
        CueCommands.register(ClientCommands.DISPATCHER);
    }

    /** True once the game has loaded, so resources can be read. */
    static boolean ready() {
        return ready;
    }

    /** Opens the player over {@code parent}. */
    public static void openPlayer(Screen parent) {
        Minecraft.getInstance().openScreen(new CueScreen(parent));
    }

    /**
     * A key pressed on another screen, where key bindings don't fire: the player's keys still
     * work, except while typing (in chat, or rebinding keys).
     */
    public static void screenKey(Screen screen, int key) {
        if (screen instanceof CueScreen || screen instanceof ControlsOptionsScreen || openPlayer == null || key == Keyboard.KEY_NONE) return;
        // In chat, only keys that don't type.
        if (screen instanceof ChatScreen && typesText(KeyEvent.now(key))) return;
        if (is(openPlayer, key)) openPlayer(screen);
        else mediaKey(key);
    }

    /**
     * True if {@code event} would type into a text box. A function key, or a key with Ctrl, Cmd or
     * Alt held, doesn't, so the player's keys bound to those work while typing too.
     */
    static boolean typesText(KeyEvent event) {
        int k = event.key();
        boolean function = k >= Keyboard.KEY_F1 && k <= Keyboard.KEY_F10 || k == Keyboard.KEY_F11 || k == Keyboard.KEY_F12
                || k >= Keyboard.KEY_F13 && k <= Keyboard.KEY_F18 || k == Keyboard.KEY_F19;
        return !function && !event.hasControlDownWithQuirk() && !event.hasAltDown();
    }

    private static boolean is(KeyBinding k, int key) {
        return k != null && k.getKeyCode() != Keyboard.KEY_NONE && k.getKeyCode() == key;
    }

    /** True if {@code key} is the open player key. */
    static boolean openKey(int key) {
        return is(openPlayer, key);
    }

    private static volatile boolean openSoon;

    /** Opens the player once no other screen is open, as after a chat command. */
    static void openPlayerSoon() {
        openSoon = true;
    }

    /** The mode key: on to the next mode, said over the hotbar. */
    private static void switchMode(Minecraft client) {
        String m = Modes.afterCurrent();
        if (Modes.set(m) && client.player != null) {
            client.gui.setOverlayMessage(Component.translatable("cuemymusic.mode." + m + ".toast").getString(), false);
        }
    }

    /** The mode key's binding, for Settings to say which key it is. */
    static KeyBinding modeKey() {
        return switchMode;
    }

    /** Handles previous, play/pause and next while a screen has the keyboard. */
    static boolean mediaKey(int key) {
        CuePlayer player = CuePlayer.INSTANCE;
        if (is(switchMode, key)) {
            switchMode(Minecraft.getInstance());
            return true;
        }
        if (CueConfig.INSTANCE.vanilla) return false;
        if (is(playPause, key)) player.togglePause();
        else if (is(next, key)) player.next();
        else if (is(previous, key)) player.previous();
        else return false;
        return true;
    }

    private static boolean updateSaid;

    private static void tick(Minecraft client) {
        if (openPlayer == null) return;
        CuePlayer player = CuePlayer.INSTANCE;
        if (!CueConfig.INSTANCE.vanilla) player.tick();
        Devices.tick();
        // A newer version, said once a session, outside the player; inside it, Settings offers it.
        Updates.Release update = Updates.available();
        if (update != null && !updateSaid && !(client.screen instanceof CueScreen)) {
            updateSaid = true;
            mix.cuemymusic.compat.Toasts.add(Component.translatable("cuemymusic.update.title", update.version()).getString(),
                    Component.translatable("cuemymusic.update.toast").getString());
        }
        AutomixProfiles.tick(client);
        EvergreenMedia.tick();
        while (openPlayer.consumeClick()) {
            openPlayer(client.screen);
        }
        if (openSoon && client.screen == null) {
            openSoon = false;
            openPlayer(null);
        }
        // Works in every mode, so it can turn vanilla back off too.
        while (switchMode.consumeClick()) switchMode(client);
        if (CueConfig.INSTANCE.vanilla) {
            // Off: the keys do nothing, but presses mustn't pile up for when it's back on.
            while (playPause.consumeClick() | next.consumeClick() | previous.consumeClick() | toggle.consumeClick()) {
            }
            return;
        }
        while (playPause.consumeClick()) player.togglePause();
        while (next.consumeClick()) player.next();
        while (previous.consumeClick()) player.previous();
        while (toggle.consumeClick()) {
            CueConfig cfg = CueConfig.INSTANCE;
            cfg.enabled = !cfg.enabled;
            cfg.save();
            if (client.player != null) {
                client.gui.setOverlayMessage(Component.translatable(
                        cfg.enabled ? "cuemymusic.toggle.on" : "cuemymusic.toggle.off").getString(), false);
            }
        }
    }
}
