package mix.cuemymusic.compat;

import java.util.Locale;
import java.util.function.UnaryOperator;

/**
 * A namespaced id, as in the newer game: 1.8.9's own lacks most of what the shared player code
 * uses, so this stands in for it and turns into the game's with {@link #mc()}.
 */
public final class Identifier implements Comparable<Identifier> {
    public static final String DEFAULT_NAMESPACE = "minecraft";

    private final String namespace;
    private final String path;

    private Identifier(String namespace, String path) {
        this.namespace = namespace;
        this.path = path;
    }

    public static Identifier withDefaultNamespace(String path) {
        return new Identifier(DEFAULT_NAMESPACE, path);
    }

    public static Identifier fromNamespaceAndPath(String namespace, String path) {
        return new Identifier(namespace, path);
    }

    /** {@code namespace:path}, or a bare path in the game's namespace. Null if it isn't a valid id. */
    public static Identifier tryParse(String id) {
        if (id == null) return null;
        int colon = id.indexOf(':');
        String ns = colon < 0 ? DEFAULT_NAMESPACE : id.substring(0, colon);
        String path = colon < 0 ? id : id.substring(colon + 1);
        if (ns.isEmpty()) ns = DEFAULT_NAMESPACE;
        if (!ns.matches("[a-z0-9_.-]+") || !path.matches("[a-z0-9_./-]+")) return null;
        return new Identifier(ns, path);
    }

    public static Identifier parse(String id) {
        Identifier i = tryParse(id);
        if (i == null) throw new IllegalArgumentException("Not a valid id: " + id);
        return i;
    }

    public static Identifier of(net.minecraft.resource.Identifier id) {
        return new Identifier(id.getNamespace(), id.getPath());
    }

    public net.minecraft.resource.Identifier mc() {
        return new net.minecraft.resource.Identifier(namespace, path);
    }

    public String getNamespace() {
        return namespace;
    }

    public String getPath() {
        return path;
    }

    public Identifier withPath(String path) {
        return new Identifier(namespace, path);
    }

    public Identifier withPath(UnaryOperator<String> change) {
        return new Identifier(namespace, change.apply(path));
    }

    /** The path as a language key, with the namespace only when it isn't the game's. */
    public String toShortLanguageKey() {
        return namespace.equals(DEFAULT_NAMESPACE) ? path : namespace + "." + path;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Identifier i && i.namespace.equals(namespace) && i.path.equals(path);
    }

    @Override
    public int hashCode() {
        return 31 * namespace.hashCode() + path.hashCode();
    }

    @Override
    public int compareTo(Identifier o) {
        int c = path.compareTo(o.path);
        return c != 0 ? c : namespace.compareTo(o.namespace);
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
