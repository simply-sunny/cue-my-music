package mix.cuemymusic.compat;

import net.minecraft.client.Minecraft;

/** Who ran a client command: the player, told the result in chat. */
public final class FabricClientCommandSource {
    public void sendFeedback(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) mc.gui.getChat().addMessage(message.toText());
    }

    public void sendError(Component message) {
        sendFeedback(Component.empty().append(message.copy().withStyle(ChatFormatting.RED)));
    }

    public Minecraft getClient() {
        return Minecraft.getInstance();
    }
}
