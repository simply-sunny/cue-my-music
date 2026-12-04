package mix.cuemymusic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class CueMyMusicClient implements ClientModInitializer {
    public static final String MODID = "cuemymusic";

    private static KeyMapping openPlayer;
    private static KeyMapping toggle;
    private static KeyMapping playPause;
    private static KeyMapping previous;
    private static KeyMapping next;
    private static KeyMapping switchMode;

    @Override
    public void onInitializeClient() {
        CueConfig.INSTANCE.load();
        StatsFile.load();
        Updates.check();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            StatsFile.save();
            OutsideAudio.shutdown();
        });

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MODID, "keys"));
        openPlayer = key("key.cuemymusic.open_player", InputConstants.UNKNOWN.getValue(), category);
        toggle = key("key.cuemymusic.toggle", InputConstants.UNKNOWN.getValue(), category);
        switchMode = key("key.cuemymusic.mode", InputConstants.UNKNOWN.getValue(), category);

        previous = key("key.cuemymusic.previous", InputConstants.UNKNOWN.getValue(), category);
        playPause = key("key.cuemymusic.play_pause", InputConstants.UNKNOWN.getValue(), category);
        next = key("key.cuemymusic.next", InputConstants.UNKNOWN.getValue(), category);

        ClientTickEvents.END_CLIENT_TICK.register(CueMyMusicClient::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> CueCommands.register(dispatcher));
        // Key mappings only fire in game, so the keys are also handled on every other screen.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof CueScreen) return;
            if (screen instanceof TitleScreen) addToIconRow(screen);
            ScreenKeyboardEvents.afterKeyPress(screen).register((s, event) -> {
                if (typing(s, event)) return;
                if (openPlayer.matches(event)) client.gui.setScreen(new CueScreen(s));
                else mediaKey(event);
            });
        });
    }

    /** The music button that opens the player, for the title screen's and pause menu's rows of icons. */
    public static SpriteIconButton playerButton(Screen parent) {
        return SpriteIconButton.builder(Component.translatable("cuemymusic.title"),
                        button -> Minecraft.getInstance().gui.setScreen(new CueScreen(parent)), true)
                .width(20)
                .sprite(Identifier.fromNamespaceAndPath(MODID, "music"), 16, 16)
                .withTootip()
                .build();
    }

    /**
     * Adds the music button to the end of the title screen's row of square icons (friends, language,
     * accessibility, and any other mod's) and centres the row again, the way the title screen spaces it.
     */
    private static void addToIconRow(Screen screen) {
        List<AbstractWidget> buttons = Screens.getWidgets(screen);
        AbstractWidget anchor = buttons.stream()
                .filter(b -> b instanceof SpriteIconButton && b.getWidth() == 20 && b.getHeight() == 20)
                .findFirst().orElse(null);
        if (anchor == null) return;
        int y = anchor.getY();
        List<AbstractWidget> row = new ArrayList<>(buttons.stream()
                .filter(b -> b.getY() == y && b.getWidth() == 20 && b.getHeight() == 20)
                .sorted(Comparator.comparingInt(AbstractWidget::getX))
                .toList());
        SpriteIconButton ours = playerButton(screen);
        buttons.add(ours);
        row.add(ours);
        int x = screen.width / 2 - (row.size() * 24 - 4) / 2;
        for (AbstractWidget b : row) {
            b.setPosition(x, y);
            x += 24;
        }
    }

    /** True while {@code event} goes somewhere else: into a key being rebound, or typed into a text box. */
    private static boolean typing(Screen screen, KeyEvent event) {
        if (screen instanceof KeyBindsScreen) return true;
        boolean box = screen.getFocused() instanceof EditBox || screen.getFocused() instanceof MultiLineEditBox;
        return box && typesText(event);
    }

    /**
     * True if {@code event} would type into a text box. A function key, or a key with Ctrl, Cmd or
     * Alt held, doesn't, so the player's keys bound to those work while typing too.
     */
    static boolean typesText(KeyEvent event) {
        int k = event.key();
        boolean function = k >= InputConstants.KEY_F1 && k <= InputConstants.KEY_F12 || k >= InputConstants.KEY_F13 && k <= InputConstants.KEY_F24;
        return !function && !event.hasControlDownWithQuirk() && !event.hasAltDown();
    }

    /** True if {@code event} is the open player key. */
    static boolean openKey(KeyEvent event) {
        return openPlayer.matches(event);
    }

    private static KeyMapping key(String name, int key, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, InputConstants.Type.KEYBOARD, key, category));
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
            client.player.sendOverlayMessage(Component.translatable("cuemymusic.mode." + m + ".toast"));
        }
    }

    /** The mode key's mapping, for Settings to say which key it is. */
    static KeyMapping modeKey() {
        return switchMode;
    }

    /** Handles previous, play/pause and next while a screen has the keyboard. */
    static boolean mediaKey(KeyEvent event) {
        CuePlayer player = CuePlayer.INSTANCE;
        if (switchMode.matches(event)) {
            switchMode(Minecraft.getInstance());
            return true;
        }
        if (CueConfig.INSTANCE.vanilla) return false;
        if (playPause.matches(event)) player.togglePause();
        else if (next.matches(event)) player.next();
        else if (previous.matches(event)) player.previous();
        else return false;
        return true;
    }

    private static boolean updateSaid;

    private static void tick(Minecraft client) {
        CuePlayer player = CuePlayer.INSTANCE;
        if (!CueConfig.INSTANCE.vanilla) player.tick();
        Devices.tick();
        // A newer version, said once a session, outside the player; inside it, Settings offers it.
        Updates.Release update = Updates.available();
        if (update != null && !updateSaid && !(client.gui.screen() instanceof CueScreen)) {
            updateSaid = true;
            client.gui.toastManager().addToast(new net.minecraft.client.gui.components.toasts.SystemToast(
                    net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                    Component.translatable("cuemymusic.update.title", update.version()), Component.translatable("cuemymusic.update.toast")));
        }
        AutomixProfiles.tick(client);
        EvergreenMedia.tick();
        while (openPlayer.consumeClick()) {
            client.gui.setScreen(new CueScreen(client.gui.screen()));
        }
        if (openSoon && client.gui.screen() == null) {
            openSoon = false;
            client.gui.setScreen(new CueScreen(null));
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
                client.player.sendOverlayMessage(Component.translatable(
                        cfg.enabled ? "cuemymusic.toggle.on" : "cuemymusic.toggle.off"));
            }
        }
    }
}
