package mix.cuemymusic.downloads;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

import mix.cuemymusic.api.CuePanels;

/**
 * Downloading, as part of the player: the Downloads page, and synced playlists catching up once a
 * session. Everything is done from the player; there are no commands for it.
 */
public final class DownloadsClient implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("cuemymusic_downloads");

    @Override
    public void onInitializeClient() {
        DownloadPack.refreshMeta();
        // Songs downloaded before covers were saved get theirs.
        DownloadPack.fillCovers();
        CuePanels.register(DownloadsPanel.INSTANCE);
        // Synced playlists catch up once a session, on joining the first world.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (synced || mix.cuemymusic.CueConfig.INSTANCE.vanilla) return;
            synced = true;
            Synced.syncAll(true);
        });
    }

    private static boolean synced;
}
