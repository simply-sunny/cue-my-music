package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;

import mix.cuemymusic.CueConfig;
import mix.cuemymusic.CuePlayer;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    /** Joining a world, a dimension change, or leaving: the player's song plays on, or fades and waits for the new level. */
    @Inject(method = "setWorld(Lnet/minecraft/client/world/ClientWorld;Ljava/lang/String;)V", at = @At("HEAD"))
    private void cuemymusic$levelChanged(ClientWorld world, String message, CallbackInfo ci) {
        if (!CueConfig.INSTANCE.vanilla) CuePlayer.INSTANCE.levelChanged(world != null);
    }
}
