package mix.cuemymusic;

import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.ConfigEntrypoint;
import org.polyfrost.oneconfig.api.config.v1.annotations.Button;

import net.minecraft.client.Minecraft;

/**
 * Cue My Music in OneConfig's (OneClient's) mods, as Mod Menu lists it in the newer game: a card
 * whose page is a button that opens the player, which keeps its settings in its own screen.
 * OneConfig runs it from the {@code oneconfig:config} entrypoint, so nothing here loads without it.
 */
public final class CueOneConfig implements ConfigEntrypoint {
    @Override
    public void registerConfigs(Context context) {
        context.register(new Page());
        // OneConfig's "open the mod's own screen" button, at the top of the page.
        context.originalScreen(CueOneConfig::open);
    }

    /** OneConfig may call from its own thread: the player opens on the game's. */
    private static void open() {
        Minecraft mc = Minecraft.getInstance();
        mc.executeTask(() -> CueMyMusicClient.openPlayer(mc.screen));
    }

    static final class Page extends Config {
        Page() {
            super("cuemymusic-oneconfig.json", "Cue My Music", Category.OTHER);
        }

        @Button(title = "Cue My Music", description = "Its settings are in the player, under Settings.", text = "Open")
        private void openPlayer() {
            open();
        }
    }
}
