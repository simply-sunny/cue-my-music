package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;

import mix.cuemymusic.SkyBlockMusic;

/** Drops SkyBlock's music, by SkyBlockMusic's rules. */
@Mixin(ClientPacketListener.class)
abstract class SkyBlockSoundMixin {
    @Inject(method = "handleSoundEvent", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void cuemymusic$skyBlockMusic(ClientboundSoundPacket packet, CallbackInfo ci) {
        if (cuemymusic$drops(packet.getSound())) ci.cancel();
    }

    // A sound can also be played at an entity, such as the player.
    @Inject(method = "handleSoundEntityEvent", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void cuemymusic$skyBlockEntityMusic(ClientboundSoundEntityPacket packet, CallbackInfo ci) {
        if (cuemymusic$drops(packet.getSound())) ci.cancel();
    }

    private static boolean cuemymusic$drops(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> holder) {
        Minecraft mc = Minecraft.getInstance();
        Objective sidebar = mc.level == null ? null : mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        String sound = holder.unwrapKey().map(k -> k.identifier().toString()).orElseGet(() -> holder.value().location().toString());
        return SkyBlockMusic.drops(sound, sidebar == null ? null : sidebar.getDisplayName().getString());
    }
}
