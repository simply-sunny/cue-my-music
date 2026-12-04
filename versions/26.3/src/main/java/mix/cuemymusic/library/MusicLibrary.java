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
import com.mojang.blaze3d.platform.NativeImage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.client.sounds.Weighted;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import mix.cuemymusic.mixin.WeighedSoundEventsAccessor;

/**
 * Every background-music file the game can currently play: the vanilla ones
 * with credits from {@link Catalog}, plus anything resource packs add or
 * replace. Pack files are credited to the pack: its name as the album, its
 * icon as the art, and the "By ..." line of its description as the artist.
 *
 * <p>A pack can name each song itself with {@code assets/<namespace>/cuemymusic.json}:
 * <pre>{"tracks": {"namespace:music/file": {"title": "...", "artist": "...", "album": "...", "art": "namespace:covers/file.png"}}}</pre>
 * {@code art} is a square PNG in the pack, the song's own cover. Any field it leaves out falls back to the above.
 */
public final class MusicLibrary {
    private static final Logger LOG = LoggerFactory.getLogger("cuemymusic");
    private static final String VANILLA = "vanilla";
    private static final Map<Identifier, Track> TRACKS = new LinkedHashMap<>();
    /** {@link #TRACKS}' songs, and the game's among them, kept between refreshes since pages ask for them every frame. */
    private static List<Track> all, gameMusic;
    private static final Map<String, PackInfo> PACKS = new LinkedHashMap<>();
    /** Pack details by id, kept across reloads so icons are only loaded once. */
    private static final Map<String, PackInfo> PACK_CACHE = new HashMap<>();
    private static final Map<Identifier, Double> MEASURED = new ConcurrentHashMap<>();
    /** Each file's entry in sounds.json, with its volume and pitch, so the player plays it as the game would. */
    private static final Map<Identifier, Sound> SOUNDS = new HashMap<>();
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
        for (Identifier event : sounds.getAvailableSounds()) {
            boolean disc = event.getPath().startsWith("music_disc.");
            if (!event.getPath().startsWith("music.") && !disc) continue;
            WeighedSoundEvents weighed = sounds.getSoundEvent(event);
            if (weighed == null) continue;
            for (Weighted<Sound> entry : ((WeighedSoundEventsAccessor) weighed).cuemymusic$list()) {
                if (entry instanceof Sound sound && sound.getType() == Sound.Type.FILE) {
                    files.add(sound.getLocation());
                    SOUNDS.putIfAbsent(sound.getLocation(), sound);
                    if (disc) discs.putIfAbsent(sound.getLocation(), event.getPath().substring("music_disc.".length()));
                    else direct.computeIfAbsent(event, e -> new LinkedHashSet<>()).add(sound.getLocation());
                } else if (!disc) {
                    Identifier ref = referencedEvent(entry);
                    if (ref != null) refs.computeIfAbsent(event, e -> new LinkedHashSet<>()).add(ref);
                }
            }
        }
        // A pool can take in another's songs ("music.creative" plays all of "music.game" too).
        POOLS.clear();
        for (Identifier event : direct.keySet()) POOLS.put(event, poolFiles(event, direct, refs, new HashSet<>()));
        for (Identifier event : refs.keySet()) POOLS.computeIfAbsent(event, e -> poolFiles(e, direct, refs, new HashSet<>()));
        POOLS.values().removeIf(Set::isEmpty);

        // Where each file actually comes from. Files that don't exist (packs written for older versions) are dropped.
        Map<Identifier, Resource> sources = new HashMap<>();
        for (Identifier id : files) {
            resources.getResource(file(id)).ifPresent(r -> sources.put(id, r));
        }

        TRACKS.clear();
        PACKS.clear();
        all = null;
        gameMusic = null;
        for (Map.Entry<String, Catalog.Entry> e : Catalog.TRACKS.entrySet()) {
            Identifier id = Identifier.withDefaultNamespace(e.getKey());
            Resource r = sources.get(id);
            if (r == null || !VANILLA.equals(r.sourcePackId())) continue;
            Catalog.Entry c = e.getValue();
            TRACKS.put(id, new Track(id, c.title(), c.artist(), c.album().name(), Art.block(c.album().texture()), null,
                    c.seconds()));
            sources.remove(id);
        }
        // Then the discs, named as the game names them: "C418 - cat".
        for (Identifier id : discs.keySet().stream().sorted(Comparator.comparing(Identifier::toString)).toList()) {
            Resource r = sources.get(id);
            if (r == null || !VANILLA.equals(r.sourcePackId())) continue;
            String name = discs.get(id), key = "jukebox_song." + id.getNamespace() + "." + name;
            String[] credit = Catalog.disc(net.minecraft.locale.Language.getInstance().getOrDefault(key, Catalog.titleFromPath(name)));
            Track t = new Track(id, credit[1], credit[0], Catalog.MUSIC_DISCS, Art.block("item/music_disc_" + name), null,
                    MEASURED.getOrDefault(id, Double.NaN));
            TRACKS.put(id, t);
            sources.remove(id);
            if (Double.isNaN(t.seconds())) measure(t);
        }

        // Everything else: unknown game files, then pack files grouped by pack.
        List<Identifier> extra = new ArrayList<>(sources.keySet());
        extra.sort(Comparator.comparing((Identifier id) -> !VANILLA.equals(sources.get(id).sourcePackId()))
                .thenComparing(id -> sources.get(id).sourcePackId())
                .thenComparing(Identifier::toString));
        Map<String, JsonObject> credits = new HashMap<>();
        for (Identifier id : extra) {
            Resource r = sources.get(id);
            String title = Catalog.titleFromPath(id.getPath());
            double seconds = MEASURED.getOrDefault(id, Double.NaN);
            Track t;
            if (VANILLA.equals(r.sourcePackId())) {
                t = new Track(id, title, Catalog.UNKNOWN_ARTIST, Catalog.UNKNOWN_ALBUM.name(),
                        Art.block(Catalog.UNKNOWN_ALBUM.texture()), null, seconds);
            } else {
                PackInfo pack = pack(r.source());
                PACKS.putIfAbsent(pack.id(), pack);
                String artist = pack.author() != null ? pack.author() : Catalog.UNKNOWN_ARTIST;
                JsonObject named = credits.computeIfAbsent(id.getNamespace(), ns -> credits(resources, ns));
                JsonObject c = named.has(id.toString()) && named.get(id.toString()).isJsonObject()
                        ? named.getAsJsonObject(id.toString()) : new JsonObject();
                t = new Track(id, text(c, "title", title), text(c, "artist", artist), text(c, "album", pack.name()),
                        cover(resources, text(c, "art", ""), pack.art()), pack.id(), seconds);
            }
            TRACKS.put(id, t);
            if (Double.isNaN(t.seconds())) measure(t);
        }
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
     * only a stand-in that looks it up when drawn, holding the entry's sound,
     * whose location is the event.
     */
    private static Identifier referencedEvent(Weighted<Sound> entry) {
        for (java.lang.reflect.Field f : entry.getClass().getDeclaredFields()) {
            if (f.getType() != Sound.class) continue;
            try {
                f.setAccessible(true);
                if (f.get(entry) instanceof Sound s && s.getType() == Sound.Type.SOUND_EVENT) return s.getLocation();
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

    /** The sounds.json entry for a music file, or null if no music event lists it. */
    public static synchronized Sound sound(Identifier location) {
        if (TRACKS.isEmpty()) refresh();
        return SOUNDS.get(location);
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
        Optional<Resource> file = resources.getResource(Identifier.fromNamespaceAndPath(namespace, "cuemymusic.json"));
        if (file.isEmpty()) return new JsonObject();
        try (var reader = file.get().openAsReader()) {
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
        Catalog.Entry c = Catalog.TRACKS.get(location.getPath());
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

    private static PackInfo pack(PackResources source) {
        String id = source.packId();
        PackInfo cached = PACK_CACHE.get(id);
        if (cached != null) return cached;
        Pack pack = Minecraft.getInstance().getResourcePackRepository().getPack(id);
        String raw = pack != null ? pack.getTitle().getString() : source.location().title().getString();
        String name = PackNames.prettify(raw.isBlank() ? id : raw);
        String author = pack != null ? PackNames.author(pack.getDescription().getString()) : null;
        PackInfo info = new PackInfo(id, name, author, icon(source, name));
        PACK_CACHE.put(id, info);
        return info;
    }

    /** The song's own cover, the PNG at {@code file} in its pack, or {@code otherwise} if there isn't one (yet). */
    private static Art cover(ResourceManager resources, String file, Art otherwise) {
        Identifier id = file.isEmpty() ? null : Identifier.tryParse(file);
        if (id == null) return otherwise;
        Art cached = COVERS.get(id);
        if (cached != null) return cached;
        Optional<Resource> res = resources.getResource(id);
        if (res.isEmpty()) return otherwise;
        try (InputStream in = res.get().open()) {
            NativeImage image = NativeImage.read(in);
            Identifier texture = Identifier.fromNamespaceAndPath("cuemymusic", "cover/" + iconCount++);
            Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(() -> "cuemymusic " + file, image));
            Art art = new Art.Texture(texture, image.getWidth(), image.getHeight());
            COVERS.put(id, art);
            return art;
        } catch (Exception e) {
            LOG.warn("Couldn't load the cover {}", file, e);
            return otherwise;
        }
    }

    /** The pack's pack.png as a texture, or initials on a gradient if it has none. */
    private static Art icon(PackResources source, String name) {
        IoSupplier<InputStream> png = source.getRootResource("pack.png");
        if (png != null) {
            try (InputStream in = png.get()) {
                NativeImage image = NativeImage.read(in);
                Identifier id = Identifier.fromNamespaceAndPath("cuemymusic", "pack_icon/" + iconCount++);
                int w = image.getWidth(), h = image.getHeight();
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "cuemymusic " + name, image));
                return new Art.Texture(id, w, h);
            } catch (Exception e) {
                LOG.warn("Couldn't load the icon of {}", source.packId(), e);
            }
        }
        return Art.initials(name);
    }

    private static void measure(Track track) {
        Identifier file = file(track.location());
        CompletableFuture.runAsync(() -> {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(file);
            if (res.isEmpty()) return;
            try (InputStream in = res.get().open()) {
                double s = OggDuration.seconds(in.readAllBytes());
                if (!Double.isNaN(s)) {
                    MEASURED.put(track.location(), s);
                    track.setSeconds(s);
                }
            } catch (Exception e) {
                LOG.warn("Couldn't measure {}", file, e);
            }
        });
    }
}
