package mix.cuemymusic.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.SoundPool;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundEngine;
import net.minecraft.client.sound.system.SoundManager;

import mix.cuemymusic.CueConfig;
import mix.cuemymusic.CuePlayer;

@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
    @Shadow @Final private SoundManager manager;

    /** While the player holds the music, other music (another mod's) doesn't start over it. Records are left alone. */
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void cuemymusic$holdMusic(SoundInstance sound, CallbackInfo ci) {
        if (CueConfig.INSTANCE.vanilla || !CuePlayer.INSTANCE.holdsMusic()) return;
        SoundPool pool = manager.get(sound.getLocation());
        if (pool != null && pool.getCategory() == SoundCategory.MUSIC) ci.cancel();
    }
}
