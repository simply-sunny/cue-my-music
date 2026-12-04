package mix.cuemymusic.compat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.DynamicTexture;

/** Textures for 1.8.9: the newer game's paths turned into its own, sprites found in their sheets, and pictures loaded. */
public final class Textures {
    /** A sprite's place in its sheet. */
    public record Sprite(Identifier texture, int u, int v, int width, int height, int textureWidth, int textureHeight) {
    }

    /** Block textures the player shows, by the newer game's names, as 1.8.9 calls them. */
    private static final Map<String, String> BLOCKS = Map.ofEntries(
            Map.entry("grass_block_side", "grass_side"),
            Map.entry("mossy_cobblestone", "cobblestone_mossy"),
            Map.entry("dark_prismarine", "prismarine_dark"),
            Map.entry("dragon_egg", "dragon_egg"),
            Map.entry("note_block", "noteblock"),
            Map.entry("crimson_nylium", "netherrack"),
            Map.entry("amethyst_block", "stone_granite_smooth"),
            Map.entry("mud", "dirt"),
            Map.entry("cherry_leaves", "red_sand"),
            Map.entry("chiseled_copper", "hardened_clay_stained_orange"),
            Map.entry("blue_ice", "ice_packed"),
            Map.entry("chiseled_sulfur", "end_stone"),
            Map.entry("jukebox_top", "jukebox_top"),
            Map.entry("oak_planks", "planks_oak"),
            Map.entry("oak_log", "log_oak"),
            Map.entry("jungle_log", "log_jungle"),
            Map.entry("jungle_planks", "planks_jungle"),
            Map.entry("packed_ice", "ice_packed"),
            Map.entry("podzol_top", "dirt_podzol_top"),
            Map.entry("prismarine", "prismarine_rough"),
            // Stand-ins for blocks 1.8.9 doesn't have.
            Map.entry("moss_block", "grass_side"),
            Map.entry("cartography_table_top", "enchanting_table_top"),
            Map.entry("jukebox_side", "jukebox_side"));

    private static final Map<String, Sprite> SPRITES = Map.of(
            "minecraft:hud/heart/full", new Sprite(Identifier.withDefaultNamespace("textures/gui/icons.png"), 52, 0, 9, 9, 256, 256));

    private static int count;
    /** The pictures loaded into textures here, so their pixels can be read back. */
    private static final Map<Identifier, BufferedImage> IMAGES = new java.util.concurrent.ConcurrentHashMap<>();

    private Textures() {
    }

    /** The game's id for a texture, with block paths in 1.8.9's names. */
    public static net.minecraft.resource.Identifier mc(Identifier id) {
        String p = id.getPath();
        if (id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && p.startsWith("textures/block/") && p.endsWith(".png")) {
            String name = p.substring("textures/block/".length(), p.length() - 4);
            return new net.minecraft.resource.Identifier("textures/blocks/" + BLOCKS.getOrDefault(name, name) + ".png");
        }
        return id.mc();
    }

    public static Sprite sprite(Identifier id) {
        Sprite s = SPRITES.get(id.toString());
        if (s != null) return s;
        // A mod's own sprite: one picture, under textures/gui/sprites, drawn whole.
        return new Sprite(id.withPath(p -> "textures/gui/sprites/" + p + ".png"), 0, 0, 16, 16, 16, 16);
    }

    /** A picture loaded as a texture, and its size. */
    public record Loaded(Identifier id, int width, int height) {
    }

    /** Reads a PNG (or anything ImageIO reads) into a new texture under {@code cuemymusic:<kind>/n}. */
    public static Loaded load(String kind, InputStream in) throws IOException {
        BufferedImage image = ImageIO.read(in);
        if (image == null) throw new IOException("Not a picture");
        return register(kind, image);
    }

    public static Loaded register(String kind, BufferedImage image) {
        Identifier id = Identifier.fromNamespaceAndPath("cuemymusic", kind + "/" + count++);
        Minecraft.getInstance().getTextureManager().register(id.mc(), new DynamicTexture(image));
        IMAGES.put(id, image);
        return new Loaded(id, image.getWidth(), image.getHeight());
    }

    /** The picture behind a texture made here, or null. */
    public static BufferedImage image(Identifier id) {
        return IMAGES.get(id);
    }

    public static byte[] png(BufferedImage image) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** Frees a texture made with {@link #register}. */
    public static void release(Identifier id) {
        IMAGES.remove(id);
        Minecraft.getInstance().getTextureManager().close(id.mc());
    }

    /** True if the game's resources have the texture. */
    public static boolean exists(Identifier id) {
        try (InputStream in = open(id)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static InputStream open(Identifier id) throws IOException {
        return Minecraft.getInstance().getResourceManager().getResource(mc(id)).asStream();
    }
}
