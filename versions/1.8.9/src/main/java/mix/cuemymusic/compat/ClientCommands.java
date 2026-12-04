package mix.cuemymusic.compat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.client.Minecraft;

/**
 * Commands that run on the client, as Fabric API's do in the newer game: typed in chat, they're
 * taken here and never sent to the server. Others go on to the server as usual.
 */
public final class ClientCommands {
    public static final CommandDispatcher<FabricClientCommandSource> DISPATCHER = new CommandDispatcher<>();
    private static final FabricClientCommandSource SOURCE = new FabricClientCommandSource();

    private ClientCommands() {
    }

    public static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    public static <T> RequiredArgumentBuilder<FabricClientCommandSource, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    /** Runs {@code message} if it's one of these commands. False for anything else, which goes to the server. */
    public static boolean run(String message) {
        if (!message.startsWith("/")) return false;
        String command = message.substring(1);
        String root = command.split(" ", 2)[0];
        var node = DISPATCHER.getRoot().getChild(root);
        if (node == null || !node.canUse(SOURCE)) return false;
        try {
            DISPATCHER.execute(command, SOURCE);
        } catch (CommandSyntaxException e) {
            SOURCE.sendError(Component.literal(e.getMessage()));
        } catch (RuntimeException e) {
            SOURCE.sendError(Component.literal(String.valueOf(e.getMessage())));
            org.slf4j.LoggerFactory.getLogger("cuemymusic").warn("Command {} failed", message, e);
        }
        return true;
    }

    /**
     * Completions for the last word of {@code text}, as 1.8.9's chat takes them, or null if it isn't
     * one of these commands. A song's name has spaces, so a completion can run on past the word.
     */
    public static String[] complete(String text) {
        if (!text.startsWith("/")) return null;
        String command = text.substring(1);
        var node = DISPATCHER.getRoot().getChild(command.split(" ", 2)[0]);
        if (node == null || !node.canUse(SOURCE)) return null;
        int wordStart = command.lastIndexOf(' ') + 1;
        try {
            var suggestions = DISPATCHER.getCompletionSuggestions(DISPATCHER.parse(command, SOURCE)).get();
            java.util.List<String> out = new java.util.ArrayList<>();
            for (var s : suggestions.getList()) {
                String full = s.apply(command);
                if (full.length() >= wordStart && full.regionMatches(true, 0, command, 0, wordStart)) out.add(full.substring(wordStart));
            }
            return out.toArray(new String[0]);
        } catch (InterruptedException | java.util.concurrent.ExecutionException | RuntimeException e) {
            return new String[0];
        }
    }
}
