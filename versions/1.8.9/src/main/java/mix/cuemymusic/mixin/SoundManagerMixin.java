package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.client.sound.system.SoundEngine;
import net.minecraft.client.sound.system.SoundManager;

import mix.cuemymusic.api.CueSounds;

@Mixin(SoundManager.class)
abstract class SoundManagerMixin {
    /** An add-on's sound refresh only swaps the sound list: the engine keeps running, and the game's sounds with it. */
    @Redirect(method = "reload", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/system/SoundEngine;reload()V"))
    private void cuemymusic$keepEngine(SoundEngine engine) {
        if (!CueSounds.keepEngine) engine.reload();
    }
}
