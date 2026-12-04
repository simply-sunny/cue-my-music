package mix.cuemymusic.library;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resource.Resource;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.client.resource.pack.ResourcePack;
import net.minecraft.client.resource.pack.ResourcePacks;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundContainer;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.system.FileSoundContainer;
import net.minecraft.client.sound.system.SoundManager;

import mix.cuemymusic.compat.Identifier;
import mix.cuemymusic.compat.Textures;
import mix.cuemymusic.mixin.FileSoundContainerAccessor;
import mix.cuemymusic.mixin.SoundManagerAccessor;
import mix.cuemymusic.mixin.SoundPoolAccessor;

/**
 * Every background-music file the game can currently play: the vanilla ones
 * with credits from {@link Catalog}, plus anything resource packs add or
 * replace. Pack files are credited to the pack: its name as the album, its
 * icon as the art, and the "By ..." line of its description as the artist.
 *
 * <p>A pack can name each song itself with {@code assets/<namespace>/cuemymusic.json}:
 * <pre>{"tracks": {"namespace:music/file": {"title": "...", "artist": "...", "album": "...", "art": "namespace:covers/file.png"}}}</pre>
 * {@code art} is a square PNG in the pack, the song's own cover. Any field it leaves out falls back to the above.
 *
 * <p>1.8.9 names the game's songs by number ({@code music/game/calm1}); they're credited as the
 * same recordings under their newer names.
 */
public final class MusicLibrary {
    private static final Logger LOG = LoggerFactory.getLogger("cuemymusic");
    /** The name 1.8.9 gives the game's own files. */
    private static final String VANILLA = "Default";
    private static final Map<Identifier, Track> TRACKS = new LinkedHashMap<>();
    /** {@link #TRACKS}' songs, and the game's among them, kept between refreshes since pages ask for them every frame. */
    private static List<Track> all, gameMusic;
    private static final Map<String, PackInfo> PACKS = new LinkedHashMap<>();
    /** Pack details by id, kept across reloads so icons are only loaded once. */
    private static final Map<String, PackInfo> PACK_CACHE = new HashMap<>();
    private static final Map<Identifier, Double> MEASURED = new ConcurrentHashMap<>();
    /** Each file's volume in sounds.json, so the player plays it as the game would. */
    private static final Map<Identifier, Float> SOUNDS = new HashMap<>();
    /** The game's songs by their 1.8.9 file names, as the newer game names the same recordings. */
    private static final Map<String, String> OLD_NAMES = Map.ofEntries(
            Map.entry("music/game/calm1", "music/game/minecraft"), Map.entry("music/game/calm2", "music/game/clark"),
            Map.entry("music/game/calm3", "music/game/sweden"), Map.entry("music/game/hal1", "music/game/subwoofer_lullaby"),
            Map.entry("music/game/hal2", "music/game/living_mice"), Map.entry("music/game/hal3", "music/game/haggstrom"),
            Map.entry("music/game/hal4", "music/game/danny"), Map.entry("music/game/nuance1", "music/game/key"),
            Map.entry("music/game/nuance2", "music/game/oxygene"), Map.entry("music/game/piano1", "music/game/dry_hands"),
            Map.entry("music/game/piano2", "music/game/wet_hands"), Map.entry("music/game/piano3", "music/game/mice_on_venus"),
            Map.entry("music/game/creative/creative1", "music/game/creative/biome_fest"),
            Map.entry("music/game/creative/creative2", "music/game/creative/blind_spots"),
            Map.entry("music/game/creative/creative3", "music/game/creative/haunt_muskie"),
            Map.entry("music/game/creative/creative4", "music/game/creative/aria_math"),
            Map.entry("music/game/creative/creative5", "music/game/creative/dreiton"),
            Map.entry("music/game/creative/creative6", "music/game/creative/taswell"),
            Map.entry("music/menu/menu1", "music/menu/mutation"), Map.entry("music/menu/menu2", "music/menu/moog_city_2"),
            Map.entry("music/menu/menu3", "music/menu/beginning_2"), Map.entry("music/menu/menu4", "music/menu/floating_trees"),
            Map.entry("music/game/nether/nether1", "music/game/nether/concrete_halls"),
            Map.entry("music/game/nether/nether2", "music/game/nether/dead_voxel"),
            Map.entry("music/game/nether/nether3", "music/game/nether/warmth"),
            Map.entry("music/game/nether/nether4", "music/game/nether/ballad_of_the_cats"),
            Map.entry("music/game/end/end", "music/game/end/the_end"), Map.entry("music/game/end/boss", "music/game/end/boss"),
            Map.entry("music/game/end/credits", "music/game/end/alpha"));

    /** The credits for a game file, by its 1.8.9 name or its newer one. */
    private static Catalog.Entry catalog(String path) {
        Catalog.Entry c = Catalog.TRACKS.get(OLD_NAMES.getOrDefault(path, path));
        return c;
    }
    private static int iconCount;
    /** Songs' own covers by file, kept across reloads so each is only loaded once. */
    private static final Map<Identifier, Art> COVERS = new HashMap<>();

    private MusicLibrary() {
    }

    /** Rebuilds the list from the loaded sound events. Call on the client thread. */
    public static synchronized void refresh() {
        Minecraft mc = Minecraft.getInstance();
        SoundManager sounds = mc.getSoundManager();
        ResourceManager resources = mc.getResourceManager();
        Set<Identifier> files = new HashSet<>();
        SOUNDS.clear();
        Map<Identifier, Set<Identifier>> direct = new HashMap<>(), refs = new HashMap<>();
        // Music discs' songs, with the disc each is on ("cat"). They're in no track pool: the game
        // plays them only from a jukebox, so they're there to play, and to put in a pool by hand.
        Map<Identifier, String> discs = new HashMap<>();
        for (net.minecraft.resource.Identifier key : ((SoundManagerAccessor) sounds).cuemymusic$registry().keySet()) {
            Identifier event = Identifier.of(key);
            boolean disc = event.getPath().startsWith("records.");
            if (!event.getPath().startsWith("music.") && !disc) continue;
            SoundPool pool = sounds.get(key);
            if (pool == null) continue;
            for (SoundContainer<Sound> entry : ((SoundPoolAccessor) pool).cuemymusic$containers()) {
                if (entry instanceof FileSoundContainer f) {
                    Sound sound = ((FileSoundContainerAccessor) f).cuemymusic$sound();
                    Identifier track = track(sound);
                    if (track == null) continue;
                    files.add(track);
                    SOUNDS.putIfAbsent(track, (float) sound.getVolume());
                    if (disc) discs.putIfAbsent(track, event.getPath().substring("records.".length()));
                    else direct.computeIfAbsent(event, e -> new LinkedHashSet<>()).add(track);
                } else if (!disc) {
                    Identifier ref = referencedEvent(entry);
                    if (ref != null) refs.computeIfAbsent(event, e -> new LinkedHashSet<>()).add(ref);
                }
            }
        }
        // A pool can take in another's songs ("music.game.creative" plays all of "music.game" too).
        POOLS.clear();
        for (Identifier event : direct.keySet()) POOLS.put(event, poolFiles(event, direct, refs, new HashSet<>()));
        for (Identifier event : refs.keySet()) POOLS.computeIfAbsent(event, e -> poolFiles(e, direct, refs, new HashSet<>()));
        POOLS.values().removeIf(Set::isEmpty);

        // Where each file actually comes from: the name of its pack.
        Map<Identifier, String> sources = new HashMap<>();
        for (Identifier id : files) {
            try {
                sources.put(id, resources.getResource(file(id).mc()).getSourceName());
            } catch (java.io.IOException | RuntimeException e) {
                // Listed, but the file isn't there.
            }
        }

        TRACKS.clear();
        PACKS.clear();
        all = null;
        gameMusic = null;
        // The game's songs first, in the catalog's order.
        List<Identifier> game = new ArrayList<>();
        for (Identifier id : sources.keySet()) {
            if (VANILLA.equals(sources.get(id)) && catalog(id.getPath()) != null) game.add(id);
        }
        List<String> order = new ArrayList<>(Catalog.TRACKS.keySet());
        game.sort(Comparator.comparingInt(id -> order.indexOf(OLD_NAMES.getOrDefault(id.getPath(), id.getPath()))));
        for (Identifier id : game) {
            Catalog.Entry c = catalog(id.getPath());
            TRACKS.put(id, new Track(id, c.title(), c.artist(), c.album().name(), Art.block(c.album().texture()), null,
                    MEASURED.getOrDefault(id, Double.NaN)));
            sources.remove(id);
        }
        // Then the discs, named as the game names them: "C418 - cat".
        for (Identifier id : discs.keySet().stream().sorted(Comparator.comparing(Identifier::toString)).toList()) {
            if (!VANILLA.equals(sources.get(id))) continue;
            String name = discs.get(id), key = "item.record." + name + ".desc";
            String named = net.minecraft.client.resource.language.I18n.translate(key);
            String[] credit = Catalog.disc(named.equals(key) ? Catalog.titleFromPath(name) : named);
            TRACKS.put(id, new Track(id, credit[1], credit[0], Catalog.MUSIC_DISCS, Art.block("items/record_" + name), null,
                    MEASURED.getOrDefault(id, Double.NaN)));
            sources.remove(id);
        }

        // Everything else: unknown game files, then pack files grouped by pack.
        List<Identifier> extra = new ArrayList<>(sources.keySet());
        extra.sort(Comparator.comparing((Identifier id) -> !VANILLA.equals(sources.get(id)))
                .thenComparing(id -> sources.get(id))
                .thenComparing(Identifier::toString));
        Map<String, JsonObject> credits = new HashMap<>();
        for (Identifier id : extra) {
            String source = sources.get(id);
            String title = Catalog.titleFromPath(id.getPath());
            double seconds = MEASURED.getOrDefault(id, Double.NaN);
            Track t;
            if (VANILLA.equals(source)) {
                t = new Track(id, title, Catalog.UNKNOWN_ARTIST, Catalog.UNKNOWN_ALBUM.name(),
                        Art.block(Catalog.UNKNOWN_ALBUM.texture()), null, seconds);
            } else {
                PackInfo pack = packFor(source);
                PACKS.putIfAbsent(pack.id(), pack);
                String artist = pack.author() != null ? pack.author() : Catalog.UNKNOWN_ARTIST;
                JsonObject named = credits.computeIfAbsent(id.getNamespace(), ns -> credits(resources, ns));
                JsonObject c = named.has(id.toString()) && named.get(id.toString()).isJsonObject()
                        ? named.getAsJsonObject(id.toString()) : new JsonObject();
                t = new Track(id, text(c, "title", title), text(c, "artist", artist), text(c, "album", pack.name()),
                        cover(resources, text(c, "art", ""), pack.art()), pack.id(), seconds);
            }
            TRACKS.put(id, t);
        }
        for (Track t : TRACKS.values()) {
            if (Double.isNaN(t.seconds())) measure(t);
        }
    }

    /** The track a sounds.json entry plays: its file without "sounds/" and ".ogg". */
    private static Identifier track(Sound sound) {
        String p = sound.getLocation().getPath();
        if (!p.startsWith("sounds/") || !p.endsWith(".ogg")) return null;
        return Identifier.fromNamespaceAndPath(sound.getLocation().getNamespace(), p.substring(7, p.length() - 4));
    }

    /** The track the game drew from a pool, or null for silence (an entry that's missing). */
    public static Identifier drawn(Sound sound) {
        return sound == null || sound == SoundManager.MISSING_SOUND ? null : track(sound);
    }

    /** The game's music pools (sound events such as "music.game"), each with the files it plays from. */
    private static final Map<Identifier, Set<Identifier>> POOLS = new HashMap<>();

    private static Set<Identifier> poolFiles(Identifier event, Map<Identifier, Set<Identifier>> direct,
            Map<Identifier, Set<Identifier>> refs, Set<Identifier> seen) {
        Set<Identifier> out = new LinkedHashSet<>(direct.getOrDefault(event, Set.of()));
        if (!seen.add(event)) return out;
        for (Identifier ref : refs.getOrDefault(event, Set.of())) out.addAll(poolFiles(ref, direct, refs, seen));
        return out;
    }

    /**
     * The event an entry of {@code "type": "event"} plays from. The game keeps
     * only a stand-in that looks it up when drawn, holding the event's id.
     */
    private static Identifier referencedEvent(SoundContainer<Sound> entry) {
        for (java.lang.reflect.Field f : entry.getClass().getDeclaredFields()) {
            if (f.getType() != net.minecraft.resource.Identifier.class) continue;
            try {
                f.setAccessible(true);
                if (f.get(entry) instanceof net.minecraft.resource.Identifier id) return Identifier.of(id);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    /** The music pools with songs, as sound events. */
    public static synchronized List<Identifier> pools() {
        all();
        return POOLS.keySet().stream().sorted(java.util.Comparator.comparing(Identifier::toString)).toList();
    }

    /** True if the game can pick {@code t} for the music pool {@code event}. */
    public static synchronized boolean inPool(Track t, Identifier event) {
        Set<Identifier> files = POOLS.get(event);
        return files != null && files.contains(t.location());
    }

    public static synchronized List<Track> all() {
        if (TRACKS.isEmpty()) refresh();
        if (all == null) all = List.copyOf(TRACKS.values());
        return all;
    }

    /**
     * The game's music, which Vanilla + FX plays: its own songs and the ones resource
     * packs add or replace, since sound packs are the game's own way of changing its music.
     * Only an add-on's songs (such as downloads) are left out.
     */
    public static synchronized List<Track> gameMusic() {
        List<Track> songs = all();
        List<mix.cuemymusic.api.CuePanel> panels = mix.cuemymusic.api.CuePanels.all();
        boolean packsInAddOns = mix.cuemymusic.CueConfig.INSTANCE.packMusicInAddOns;
        if (gameMusic == null || gameMusicPanels != panels || gameMusicPacksInAddOns != packsInAddOns) {
            gameMusic = songs.stream().filter(MusicLibrary::isGameMusic).toList();
            gameMusicPacksInAddOns = packsInAddOns;
            gameMusicPanels = panels;
        }
        return gameMusic;
    }

    private static List<mix.cuemymusic.api.CuePanel> gameMusicPanels;
    private static boolean gameMusicPacksInAddOns;

    /** Songs from add-ons, such as downloads. Add-ons plays these. */
    public static synchronized List<Track> addOnMusic() {
        return all().stream().filter(MusicLibrary::isAddOnMusic).toList();
    }

    /**
     * True for a song of an add-on: one in a pack that an add-on's page stands in for, or
     * any resource pack's song with Resource pack music set to Add-ons.
     */
    public static boolean isAddOnMusic(Track t) {
        String pack = t.packId();
        if (pack == null) return false;
        if (mix.cuemymusic.CueConfig.INSTANCE.packMusicInAddOns) return true;
        for (mix.cuemymusic.api.CuePanel p : mix.cuemymusic.api.CuePanels.all()) {
            if (pack.equals(p.packId())) return true;
        }
        return false;
    }

    /** True for the game's music, from the game or (unless they're set to play in Add-ons) a resource pack. */
    public static boolean isGameMusic(Track t) {
        return !isAddOnMusic(t);
    }

    /** Game music credited to {@code artist}. */
    public static synchronized List<Track> byArtist(String artist) {
        return all().stream().filter(t -> t.packId() == null && t.artist().equals(artist)).toList();
    }

    /** Every song credited to {@code artist}, alone or with others, from the game or any pack: an artist's page. */
    public static synchronized List<Track> songsBy(String artist) {
        return all().stream().filter(t -> t.artist().equals(artist) || artistNames(t.artist()).contains(artist)).toList();
    }

    /** The artists a credit names: "Nujabes, Cise Starr" and "Nujabes feat. Cise Starr" are both two. */
    public static List<String> artistNames(String credit) {
        List<String> names = new ArrayList<>();
        for (String name : credit.split("\\s*,\\s*|\\s+(?i:feat\\.?|ft\\.|featuring)\\s+")) {
            if (!name.isBlank()) names.add(name.strip());
        }
        return names;
    }

    /** Everyone credited on resource packs' songs, A to Z, without the game's own artists. */
    public static synchronized List<String> packArtists() {
        return artistsOf(false);
    }

    /** Everyone credited on add-ons' songs (downloads), A to Z. */
    public static synchronized List<String> addOnArtists() {
        return artistsOf(true);
    }

    private static List<String> artistsOf(boolean addOns) {
        java.util.TreeSet<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Track t : all()) {
            if (t.packId() != null && isAddOnMusic(t) == addOns) names.addAll(artistNames(t.artist()));
        }
        if (!addOns) names.removeAll(Catalog.ARTISTS);
        names.remove(Catalog.UNKNOWN_ARTIST);
        return List.copyOf(names);
    }

    public static synchronized List<Track> byPack(String packId) {
        return all().stream().filter(t -> packId.equals(t.packId())).toList();
    }

    /** Packs that add music, in the order their tracks are listed. */
    public static synchronized List<PackInfo> packs() {
        all();
        return List.copyOf(PACKS.values());
    }

    public static synchronized PackInfo pack(String packId) {
        all();
        return PACKS.get(packId);
    }

    /** True if some game file isn't in the catalog (a newer game version, say). */
    public static synchronized boolean hasUnknown() {
        return !byArtist(Catalog.UNKNOWN_ARTIST).isEmpty();
    }

    /** True if a music event lists the file. */
    public static synchronized boolean listed(Identifier location) {
        if (TRACKS.isEmpty()) refresh();
        return SOUNDS.containsKey(location);
    }

    /** The volume sounds.json plays a music file at, as a share of full volume. */
    public static synchronized float volume(Identifier location) {
        if (TRACKS.isEmpty()) refresh();
        return Math.min(1, SOUNDS.getOrDefault(location, 1f));
    }

    /** Liked songs, most recently liked first. Songs whose files are gone are skipped. */
    public static synchronized List<Track> liked(List<String> ids) {
        all();
        List<Track> out = new ArrayList<>();
        for (int i = ids.size() - 1; i >= 0; i--) {
            Identifier id = Identifier.tryParse(ids.get(i));
            Track t = id == null ? null : TRACKS.get(id);
            if (t != null) out.add(t);
        }
        return out;
    }

    /** The {@code tracks} object of a namespace's {@code cuemymusic.json}, or empty if there's none or it's broken. */
    private static JsonObject credits(ResourceManager resources, String namespace) {
        Resource file;
        try {
            file = resources.getResource(new net.minecraft.resource.Identifier(namespace, "cuemymusic.json"));
        } catch (java.io.IOException e) {
            return new JsonObject();
        }
        try (var reader = new java.io.InputStreamReader(file.asStream(), java.nio.charset.StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (root.isJsonObject() && root.getAsJsonObject().get("tracks") instanceof JsonObject tracks) return tracks;
        } catch (Exception e) {
            LOG.warn("Couldn't read {}:cuemymusic.json", namespace, e);
        }
        return new JsonObject();
    }

    private static String text(JsonObject o, String field, String fallback) {
        JsonElement e = o.get(field);
        if (e == null || !e.isJsonPrimitive()) return fallback;
        String s = e.getAsString().strip();
        return s.isEmpty() ? fallback : s;
    }

    /** The tracks for these sound file ids, in order, skipping any that aren't loaded. */
    public static synchronized List<Track> tracks(List<String> ids) {
        all();
        List<Track> out = new ArrayList<>();
        for (String s : ids) {
            Identifier id = Identifier.tryParse(s);
            Track t = id == null ? null : TRACKS.get(id);
            if (t != null) out.add(t);
        }
        return out;
    }

    /** The track for a sound file, creating an uncredited one if it isn't known. */
    public static synchronized Track get(Identifier location) {
        Track t = TRACKS.get(location);
        if (t != null) return t;
        Catalog.Entry c = catalog(location.getPath());
        t = c != null
                ? new Track(location, c.title(), c.artist(), c.album().name(), Art.block(c.album().texture()), null, c.seconds())
                : new Track(location, Catalog.titleFromPath(location.getPath()), Catalog.UNKNOWN_ARTIST,
                        Catalog.UNKNOWN_ALBUM.name(), Art.block(Catalog.UNKNOWN_ALBUM.texture()), null,
                        MEASURED.getOrDefault(location, Double.NaN));
        if (Double.isNaN(t.seconds())) measure(t);
        return t;
    }

    /** The ogg file a track plays, as a resource. */
    public static Identifier file(Identifier track) {
        return track.withPath(p -> "sounds/" + p + ".ogg");
    }

    /** Opens the ogg file a track plays. */
    public static InputStream openFile(Identifier track) throws java.io.IOException {
        return Minecraft.getInstance().getResourceManager().getResource(file(track).mc()).asStream();
    }

    /** The selected pack called {@code name}, or null (the game's own, or a mod's). */
    private static ResourcePacks.UnopenedPack selected(String name) {
        for (ResourcePacks.UnopenedPack p : Minecraft.getInstance().getResourcePacks().getSelectedPacks()) {
            if (p.getName().equals(name)) return p;
        }
        return null;
    }

    private static PackInfo packFor(String id) {
        PackInfo cached = PACK_CACHE.get(id);
        if (cached != null) return cached;
        ResourcePacks.UnopenedPack pack = selected(id);
        String raw = id.replaceFirst("\\.zip$", "");
        String name = PackNames.prettify(raw.isBlank() ? id : raw);
        String author = pack != null ? PackNames.author(pack.getDescription()) : null;
        PackInfo info = new PackInfo(id, name, author, icon(pack, id, name));
        PACK_CACHE.put(id, info);
        return info;
    }

    /** The song's own cover, the PNG at {@code file} in its pack, or {@code otherwise} if there isn't one (yet). */
    private static Art cover(ResourceManager resources, String file, Art otherwise) {
        Identifier id = file.isEmpty() ? null : Identifier.tryParse(file);
        if (id == null) return otherwise;
        Art cached = COVERS.get(id);
        if (cached != null) return cached;
        try (InputStream in = resources.getResource(id.mc()).asStream()) {
            Textures.Loaded t = Textures.load("cover", in);
            Art art = new Art.Texture(t.id(), t.width(), t.height());
            COVERS.put(id, art);
            return art;
        } catch (java.io.FileNotFoundException e) {
            return otherwise;
        } catch (Exception e) {
            LOG.warn("Couldn't load the cover {}", file, e);
            return otherwise;
        }
    }

    /** The pack's pack.png as a texture, or initials on a gradient if it has none. */
    private static Art icon(ResourcePacks.UnopenedPack pack, String id, String name) {
        if (pack != null) {
            try {
                ResourcePack open = pack.open();
                java.awt.image.BufferedImage image = open.getIcon();
                if (image != null) {
                    Textures.Loaded t = Textures.register("pack_icon", image);
                    return new Art.Texture(t.id(), t.width(), t.height());
                }
            } catch (Exception e) {
                LOG.warn("Couldn't load the icon of {}", id, e);
            }
        }
        return Art.initials(name);
    }

    private static void measure(Track track) {
        Identifier location = track.location();
        CompletableFuture.runAsync(() -> {
            try (InputStream in = openFile(location)) {
                double s = OggDuration.seconds(in.readAllBytes());
                if (!Double.isNaN(s)) {
                    MEASURED.put(location, s);
                    track.setSeconds(s);
                }
            } catch (Exception e) {
                LOG.warn("Couldn't measure {}", file(location), e);
            }
        });
    }
}
