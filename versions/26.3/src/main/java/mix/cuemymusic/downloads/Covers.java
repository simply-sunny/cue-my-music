package mix.cuemymusic.downloads;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Cover art for search results: fetched in the background, made square,
 * and made into a texture. Until it's ready, or if it can't be, there's none.
 */
final class Covers {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final ExecutorService FETCH = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "Cue My Music covers");
        t.setDaemon(true);
        return t;
    });
    /** A loaded cover: its texture and its width and height in pixels (it's square). */
    record Cover(Identifier id, int size) {
    }

    /** By link: the cover once loaded, or {@link #PENDING} while loading or after failing. */
    private static final Map<String, Cover> LOADED = new ConcurrentHashMap<>();
    private static final Cover PENDING = new Cover(Identifier.fromNamespaceAndPath("cuemymusic_downloads", "pending"), 0);
    private static int next;

    private Covers() {
    }

    /** The cover at {@code url} as a texture, or null if it isn't loaded (it starts loading). */
    static Cover get(String url) {
        if (url == null || url.isEmpty()) return null;
        Cover c = LOADED.get(url);
        if (c == null && LOADED.putIfAbsent(url, PENDING) == null) FETCH.execute(() -> fetch(url));
        return c == PENDING ? null : c;
    }

    /**
     * The album cover of {@code artist}'s {@code title}, from the iTunes Search API, as a PNG
     * {@code size} pixels across. Null if iTunes doesn't have that song by that artist.
     *
     * @throws java.io.IOException if iTunes can't be reached or asks to slow down: ask again later
     */
    static byte[] albumCover(String artist, String title, int size) throws java.io.IOException {
        String wantArtist = plain(artist), wantTitle = plain(title);
        if (wantArtist.isEmpty() || wantTitle.isEmpty()) return null;
        try {
            String term = java.net.URLEncoder.encode(artist + " " + title, java.nio.charset.StandardCharsets.UTF_8);
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(
                    "https://itunes.apple.com/search?entity=song&limit=10&term=" + term)).timeout(Duration.ofSeconds(10)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new java.io.IOException("iTunes answered " + r.statusCode());
            var results = com.google.gson.JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("results");
            for (var e : results) {
                var o = e.getAsJsonObject();
                if (!o.has("artistName") || !o.has("trackName") || !o.has("artworkUrl100")) continue;
                String gotArtist = plain(o.get("artistName").getAsString()), gotTitle = plain(o.get("trackName").getAsString());
                // The same song by the same artist: a remix or a namesake's song would have the wrong cover.
                if (!(gotArtist.contains(wantArtist) || wantArtist.contains(gotArtist)) || !gotTitle.equals(wantTitle)) continue;
                String url = o.get("artworkUrl100").getAsString().replace("100x100bb", "600x600bb");
                HttpResponse<byte[]> art = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                return art.statusCode() == 200 ? squarePng(art.body(), size) : null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.io.IOException(e);
        } catch (RuntimeException e) {
            // An answer that isn't what iTunes sends: no cover to be had from it.
            DownloadsClient.LOG.debug("Couldn't read iTunes' answer for {} - {}: {}", artist, title, e.toString());
        }
        return null;
    }

    /** {@code s} lower case, without anything in brackets ("(feat. ...)", "[Official Video]") or punctuation. */
    private static String plain(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("\\([^)]*\\)|\\[[^]]*\\]", " ").replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    /** How many pixels across a song's cover is saved: sharp in the player's panel, small enough to load hundreds. */
    static final int SIZE = 320;

    /** A song's cover from its YouTube video: the biggest thumbnail it has, made square. Null if there's none. */
    static byte[] songCover(String videoId) {
        // Not every video has the full-size one; YouTube answers 404 for those.
        for (String name : new String[]{"maxresdefault", "sddefault", "hqdefault"}) {
            try {
                HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create("https://i.ytimg.com/vi/" + videoId + "/" + name + ".jpg"))
                        .timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() == 200) return squarePng(r.body(), SIZE);
            } catch (Exception e) {
                DownloadsClient.LOG.debug("Couldn't get the cover of {}: {}", videoId, e.toString());
                return null;
            }
        }
        return null;
    }

    /**
     * {@code image} (JPEG or PNG) as a square PNG, {@code size} pixels across (or as it is, for 0), with
     * none of the picture cut off. Bars of one colour around it are dropped first, so album art on a
     * video's black background comes out alone. A picture that's nearly square fills the square; a
     * wider or taller one fits inside it, on a blurred, darkened copy of itself. Null if it can't be read.
     */
    static byte[] squarePng(byte[] image, int size) throws java.io.IOException {
        // Covers come as JPEG; the game reads PNG.
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(image));
        if (img == null) return null;
        img = trimBars(img);
        int w = img.getWidth(), h = img.getHeight();
        int side = size > 0 ? size : Math.max(w, h);
        BufferedImage square = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = square.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
        if (Math.max(w, h) <= Math.min(w, h) * 1.12) {
            // Nearly square: a sliver off the long sides, no bars.
            int s = Math.min(w, h);
            g.drawImage(img.getSubimage((w - s) / 2, (h - s) / 2, s, s), 0, 0, side, side, null);
        } else {
            // Behind it, the picture itself blown up and blurred: shrunk to a few pixels, then stretched back smooth.
            int s = Math.min(w, h);
            BufferedImage tiny = new BufferedImage(12, 12, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D t = tiny.createGraphics();
            t.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            t.drawImage(img.getSubimage((w - s) / 2, (h - s) / 2, s, s), 0, 0, 12, 12, null);
            t.dispose();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(tiny, 0, 0, side, side, null);
            g.setColor(new java.awt.Color(0, 0, 0, 110));
            g.fillRect(0, 0, side, side);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int fw = w >= h ? side : Math.round(side * w / (float) h), fh = w >= h ? Math.round(side * h / (float) w) : side;
            g.drawImage(img, (side - fw) / 2, (side - fh) / 2, fw, fh, null);
        }
        g.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(square, "png", png);
        return png.toByteArray();
    }

    /** {@code img} without the rows and columns at its edges that are all one colour, like a video's black bars. */
    private static BufferedImage trimBars(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int bar = img.getRGB(0, 0);
        int top = 0, bottom = h, left = 0, right = w;
        while (top < bottom - 1 && rowIs(img, top, left, right, bar)) top++;
        while (bottom - 1 > top && rowIs(img, bottom - 1, left, right, bar)) bottom--;
        while (left < right - 1 && columnIs(img, left, top, bottom, bar)) left++;
        while (right - 1 > left && columnIs(img, right - 1, top, bottom, bar)) right--;
        // Most of it one colour: a plain picture rather than bars round one, so it stays whole.
        if ((right - left) * 4 < w || (bottom - top) * 4 < h) return img;
        return top == 0 && left == 0 && bottom == h && right == w ? img : img.getSubimage(left, top, right - left, bottom - top);
    }

    private static boolean rowIs(BufferedImage img, int y, int x0, int x1, int color) {
        for (int x = x0; x < x1; x++) if (!near(img.getRGB(x, y), color)) return false;
        return true;
    }

    private static boolean columnIs(BufferedImage img, int x, int y0, int y1, int color) {
        for (int y = y0; y < y1; y++) if (!near(img.getRGB(x, y), color)) return false;
        return true;
    }

    /** Close enough to count as the same colour, through a JPEG's noise. */
    private static boolean near(int a, int b) {
        for (int shift = 0; shift <= 16; shift += 8) {
            if (Math.abs((a >> shift & 0xFF) - (b >> shift & 0xFF)) > 24) return false;
        }
        return true;
    }

    private static void fetch(String url) {
        try {
            byte[] body;
            if (url.startsWith("file:")) {
                // A download's own cover, saved in the pack.
                body = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(URI.create(url)));
            } else {
                HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() != 200) return;
                body = r.body();
            }
            byte[] png = squarePng(body, 0);
            if (png == null) return;
            NativeImage image = NativeImage.read(png);
            Minecraft.getInstance().execute(() -> {
                Identifier id = Identifier.fromNamespaceAndPath("cuemymusic_downloads", "cover/" + (next++));
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "cover " + url, image));
                LOADED.put(url, new Cover(id, image.getWidth()));
            });
        } catch (Exception e) {
            DownloadsClient.LOG.debug("Couldn't load cover {}: {}", url, e.toString().toLowerCase(Locale.ROOT));
        }
    }
}
