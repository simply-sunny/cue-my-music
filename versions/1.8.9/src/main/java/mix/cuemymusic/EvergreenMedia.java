package mix.cuemymusic;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import mix.cuemymusic.library.Art;
import mix.cuemymusic.library.Track;
import net.minecraft.client.Minecraft;
import mix.cuemymusic.compat.Identifier;
import mix.cuemymusic.compat.Textures;

/**
 * The player's song in EvergreenHUD's music and lyrics HUDs. EvergreenHUD reads the system's
 * media players, which never see the game's own sounds, so its reader is wrapped: the player's
 * song comes first while it plays, and its buttons work the player. Lyrics follow on their own,
 * looked up by title, artist and length. Reached by reflection, so EvergreenHUD stays optional.
 */
public final class EvergreenMedia {
    /** The name EvergreenHUD shows as the source, and sends commands back with. */
    static final String PLAYER = "Cue My Music";
    private static final String MEDIA = "org.polyfrost.evergreenhud.client.utils.media.";
    private static final Logger LOG = LoggerFactory.getLogger("cuemymusic");

    // Set on EvergreenHUD's thread, read on the client's.
    private static volatile Constructor<?> info;
    private static volatile Method infoPlaying;
    /** The song as EvergreenHUD's MediaInfo, made on the client thread each tick; null with nothing to show. */
    private static volatile Object song;
    /** True when EvergreenHUD last read the player's song, rather than another player's. */
    private static volatile boolean showingOurs;
    private static volatile Art artOf;
    private static volatile byte[] art;
    /** Makes covers into PNGs away from the game, one at a time: a big cover takes long enough to stutter a frame. */
    private static final java.util.concurrent.ExecutorService ENCODE = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Cue My Music EvergreenHUD cover");
        t.setDaemon(true);
        return t;
    });

    private EvergreenMedia() {
    }

    /** EvergreenHUD's reader of the system's players, or null on a system it can't read, wrapped with the player's song. */
    public static Object wrap(Object system) {
        try {
            Class<?> backend = Class.forName(MEDIA + "MediaBackend");
            Class<?> media = Class.forName(MEDIA + "MediaInfo");
            Class<?> command = Class.forName(MEDIA + "MediaCommand");
            Method poll = backend.getMethod("poll"), send = backend.getMethod("send", String.class, command);
            infoPlaying = media.getMethod("getPlaying");
            info = media.getConstructor(String.class, String.class, String.class, String.class, boolean.class, long.class,
                    long.class, boolean.class, boolean.class, boolean.class, byte[].class, long.class);
            return Proxy.newProxyInstance(backend.getClassLoader(), new Class<?>[]{backend}, (proxy, method, args) ->
                    switch (method.getName()) {
                        case "poll" -> {
                            Object other = system == null ? null : call(poll, system);
                            Object ours = song;
                            // A paused song still shows, unless another player is playing.
                            showingOurs = ours != null && ((boolean) infoPlaying.invoke(ours) || other == null
                                    || !(boolean) infoPlaying.invoke(other));
                            yield showingOurs ? ours : other;
                        }
                        case "send" -> {
                            if (PLAYER.equals(args[0])) Minecraft.getInstance().executeTask(() -> command(((Enum<?>) args[1]).name()));
                            else if (system != null) call(send, system, args);
                            yield null;
                        }
                        case "close" -> system == null ? null : call(method, system);
                        case "equals" -> proxy == args[0];
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "toString" -> PLAYER + " and " + system;
                        default -> system == null ? null : call(method, system, args);
                    });
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("Couldn't show songs in EvergreenHUD", e);
            info = null;
            return system;
        }
    }

    /** True when EvergreenHUD shows the player's song with its lyrics turned off, so its lyrics HUD stays empty. */
    public static boolean hidesLyrics() {
        return showingOurs && !CueLyrics.inEvergreen();
    }

    /** Makes the song EvergreenHUD reads next. On the client thread; the cover follows when it's made. */
    static void tick() {
        if (info == null) return;
        CuePlayer player = CuePlayer.INSTANCE;
        Track t = CueConfig.INSTANCE.vanilla ? null : player.current();
        if (t == null) {
            song = null;
            return;
        }
        if (t.art() != artOf) {
            Art want = t.art();
            artOf = want;
            art = null;
            ENCODE.execute(() -> {
                byte[] png = png(want);
                if (artOf == want) art = png;
            });
        }
        double seconds = t.seconds();
        try {
            song = info.newInstance(PLAYER, t.title(), t.artist() == null ? "" : t.artist(), null, player.isPlaying(),
                    (long) (player.smoothPosition() * 1000), Double.isNaN(seconds) ? 0L : (long) (seconds * 1000),
                    true, true, true, art, System.currentTimeMillis());
        } catch (ReflectiveOperationException e) {
            LOG.warn("Couldn't show songs in EvergreenHUD", e);
            info = null;
            song = null;
        }
    }

    private static void command(String name) {
        switch (name) {
            case "Previous" -> CuePlayer.INSTANCE.previous();
            case "Toggle" -> CuePlayer.INSTANCE.togglePause();
            case "Next" -> CuePlayer.INSTANCE.next();
            default -> {
            }
        }
    }

    private static Object call(Method method, Object target, Object... args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    /** The cover as a PNG: a loaded cover's pixels, or a block's file, its first frame if it's animated. Null for drawn art. */
    private static byte[] png(Art art) {
        try {
            if (art instanceof Art.Texture t) {
                // A pack's cover is only in memory; anything else is a file the game ships.
                java.awt.image.BufferedImage loaded = Textures.image(t.id());
                return loaded != null ? Textures.png(loaded) : file(t.id());
            }
            if (art instanceof Art.Sheet s) {
                byte[] sheet = file(s.id());
                if (sheet == null) return null;
                java.awt.image.BufferedImage all = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(sheet));
                return all == null ? null : Textures.png(all.getSubimage(0, 0, Math.min(16, all.getWidth()), Math.min(16, all.getHeight())));
            }
        } catch (Exception e) {
            LOG.warn("Couldn't give EvergreenHUD the cover", e);
        }
        return null;
    }

    private static byte[] file(Identifier id) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().getResource(Textures.mc(id)).asStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }
}
