package mix.cuemymusic;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Whether a newer Cue My Music is out for this game version, asked of Modrinth once a session in the
 * background. Offline, or with the check off in Settings, nothing is asked and nothing shows.
 */
public final class Updates {
    private static final String PROJECT = "dCISwMOO";
    private static final String AGENT = "Cue My Music (https://github.com/simply-sunny/cue-my-music)";

    /** A release newer than this one, and its page. */
    public record Release(String version, String url) {
    }

    private static volatile Release latest;
    private static boolean asked;

    private Updates() {
    }

    /** Asks Modrinth, once a session, unless the check is off. */
    public static synchronized void check() {
        if (asked || !CueConfig.INSTANCE.checkUpdates) return;
        asked = true;
        Thread t = new Thread(Updates::ask, "cuemymusic-updates");
        t.setDaemon(true);
        t.start();
    }

    /** The newer release, unless there's none or it was dismissed. */
    public static Release available() {
        Release r = latest;
        if (r == null || !CueConfig.INSTANCE.checkUpdates || r.version().equals(CueConfig.INSTANCE.skippedUpdate)) return null;
        return r;
    }

    /** Hides {@code r} until a newer one is out. */
    public static void dismiss(Release r) {
        CueConfig.INSTANCE.skippedUpdate = r.version();
        CueConfig.INSTANCE.save();
    }

    /** Opens the release's page in the browser. */
    public static void open(Release r) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String[] command = os.contains("mac") ? new String[] {"open", r.url()}
                : os.contains("win") ? new String[] {"rundll32", "url.dll,FileProtocolHandler", r.url()}
                : new String[] {"xdg-open", r.url()};
        try {
            new ProcessBuilder(command).start();
        } catch (java.io.IOException e) {
            org.slf4j.LoggerFactory.getLogger("cuemymusic").warn("Couldn't open {}", r.url(), e);
        }
    }

    private static void ask() {
        try {
            FabricLoader loader = FabricLoader.getInstance();
            String current = loader.getModContainer("cuemymusic").orElseThrow().getMetadata().getVersion().getFriendlyString();
            String game = loader.getModContainer("minecraft").orElseThrow().getMetadata().getVersion().getFriendlyString();
            String query = URLEncoder.encode("[\"" + game + "\"]", StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.modrinth.com/v2/project/" + PROJECT
                    + "/version?game_versions=" + query)).timeout(Duration.ofSeconds(15)).header("User-Agent", AGENT).GET().build();
            HttpResponse<String> response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return;
            JsonArray versions = JsonParser.parseString(response.body()).getAsJsonArray();
            // Newest first; alphas are for testers.
            for (JsonElement e : versions) {
                JsonObject v = e.getAsJsonObject();
                if (v.get("version_type").getAsString().equals("alpha")) continue;
                String number = v.get("version_number").getAsString();
                if (newer(number, current)) {
                    latest = new Release(core(number), "https://modrinth.com/mod/" + PROJECT + "/version/" + v.get("id").getAsString());
                }
                return;
            }
        } catch (Exception e) {
            // Offline, or Modrinth answered oddly: no alert, and the player works the same.
        }
    }

    /** True if version {@code a} is after {@code b}, by their numbers, ignoring what follows a + or -. */
    static boolean newer(String a, String b) {
        String[] x = core(a).split("\\."), y = core(b).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? number(x[i]) : 0, q = i < y.length ? number(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    private static String core(String v) {
        return v.split("[+-]", 2)[0].replaceFirst("^v", "");
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s.replaceAll("\\D.*", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
