package mix.cuemymusic.api;

import java.util.concurrent.CompletableFuture;

import net.minecraft.client.Minecraft;

import mix.cuemymusic.library.MusicLibrary;

/**
 * For add-ons that write songs into a resource pack: picks up what changed
 * without reloading every resource. Only the sound list is read again, and
 * the sound engine keeps running, so the song that's on carries on.
 */
public final class CueSounds {
    /** True while a refresh's sound list is going in, so the engine isn't restarted. Read by a mixin. */
    public static volatile boolean keepEngine;

    private CueSounds() {
    }

    /**
     * Reads the sound list again and refreshes the player's library. Call on
     * the client thread. Returns false, doing nothing, if the resources loaded
     * now don't have {@code namespace} yet (a pack's first songs): then only a
     * full resource reload finds them.
     */
    public static boolean refresh(String namespace) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.getResourceManager().getNamespaces().contains(namespace)) return false;
        keepEngine = true;
        try {
            mc.getSoundManager().reload(mc.getResourceManager());
        } catch (RuntimeException e) {
            // Without this the library would keep showing songs that are gone, with nothing said.
            org.slf4j.LoggerFactory.getLogger("cuemymusic").warn("Couldn't read {}'s sounds again; reloading resources", namespace, e);
            mc.reloadResources();
            return true;
        } finally {
            keepEngine = false;
        }
        MusicLibrary.refresh();
        return true;
    }
}
