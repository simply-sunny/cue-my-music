package mix.cuemymusic.mixins.client;

import mix.cuemymusic.client.library.MusicLibrary;
import mix.cuemymusic.client.player.CuePlayer;
import net.minecraft.client.sounds.SoundManager;
//? if > 1.8.9 {
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
//?} else {
/*import net.minecraft.client.resource.manager.ResourceManager;*/
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundManager.class)
abstract class Mixin_SoundManager_Reload {
    //? if > 1.8.9 {
    @Inject(
            method = "apply(Ljava/lang/Object;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"))
    private void cuemymusic$holdForSoundReload(
            Object preparations,
            ResourceManager resourceManager,
            ProfilerFiller profiler,
            CallbackInfo ci) {
        CuePlayer.INSTANCE.hold(CuePlayer.Hold.RELOAD);
    }

    @Inject(
            method = "apply(Ljava/lang/Object;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("TAIL"))
    private void cuemymusic$refreshAfterSoundReload(
            Object preparations,
            ResourceManager resourceManager,
            ProfilerFiller profiler,
            CallbackInfo ci) {
        MusicLibrary.INSTANCE.finishResourceReload();
    }
    //?} else {
    /*@Inject(method = "reload", at = @At("HEAD"))
    private void cuemymusic$holdForSoundReload(ResourceManager resourceManager, CallbackInfo ci) {
        CuePlayer.INSTANCE.hold(CuePlayer.Hold.RELOAD);
    }

    @Inject(method = "reload", at = @At("TAIL"))
    private void cuemymusic$refreshAfterSoundReload(ResourceManager resourceManager, CallbackInfo ci) {
        MusicLibrary.INSTANCE.finishResourceReload();
    }*/
    //?}
}
