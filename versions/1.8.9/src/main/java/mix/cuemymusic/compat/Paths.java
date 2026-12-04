package mix.cuemymusic.compat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/** Opens a folder in the system's file manager, as the newer game can. */
public final class Paths {
    private Paths() {
    }

    public static void open(Path path) {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        run(os.contains("win") ? new String[] {"explorer", path.toString()} : opener(os, path.toString()));
    }

    private static String[] opener(String os, String target) {
        return os.contains("mac") ? new String[] {"open", target} : new String[] {"xdg-open", target};
    }

    private static void run(String[] command) {
        try {
            new ProcessBuilder(command).start();
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger("cuemymusic").warn("Couldn't open {}", command[command.length - 1], e);
        }
    }
}
