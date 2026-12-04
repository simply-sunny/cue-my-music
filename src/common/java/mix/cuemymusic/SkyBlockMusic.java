package mix.cuemymusic;

/**
 * Hypixel SkyBlock's music: newer clients get its own songs as sounds of their own; older ones a note
 * at a time, as note block sounds.
 * On SkyBlock those are dropped, or only while the player's song plays with Stop SkyBlock's music off.
 * A note on its own, such as a ding, still plays: only notes that come close together are music.
 */
public final class SkyBlockMusic {
    /** Notes this close to the last are a song's. */
    private static final long RUN_NS = 2_000_000_000L;
    private static long lastNote;

    private SkyBlockMusic() {
    }

    /** True if the server's {@code sound} should be dropped. On the client thread. */
    public static boolean drops(String sound, String sidebarTitle) {
        // Newer clients get SkyBlock's own songs, such as hypixel_skyblock:music.hub.
        boolean song = sound.startsWith("hypixel_skyblock:music");
        if (!song && !sound.contains("note")) return false;
        long now = System.nanoTime(), before = lastNote;
        if (!song) lastNote = now;
        CueConfig cfg = CueConfig.INSTANCE;
        if (cfg.vanilla || !isSkyBlock(sidebarTitle)) return false;
        if (!cfg.stopSkyBlockMusic && !CuePlayer.INSTANCE.holdsMusic()) return false;
        return song || before != 0 && now - before < RUN_NS;
    }

    /** SkyBlock names itself at the top of the sidebar, in colour codes, which are dropped here. */
    private static boolean isSkyBlock(String title) {
        return title != null && title.replaceAll("§.", "").toUpperCase(java.util.Locale.ROOT).contains("SKYBLOCK");
    }
}
