package mix.cuemymusic.mixins.client;

import java.util.List;
//? if > 1.8.9 {
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import mix.cuemymusic.client.library.MusicLibrary;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.util.Unit;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ReloadableResourceManager.class)
abstract class Mixin_ReloadableResourceManager_Reload {
    @Shadow @Final private PackType type;

    @Unique private long cuemymusic$reloadToken;

    @Inject(method = "createReload", at = @At("HEAD"))
    private void cuemymusic$beginResourceReload(
            Executor backgroundExecutor,
            Executor gameExecutor,
            CompletableFuture<Unit> initialTask,
            List<PackResources> packs,
            CallbackInfoReturnable<ReloadInstance> cir) {
        if (type != PackType.CLIENT_RESOURCES) return;
        cuemymusic$reloadToken = MusicLibrary.INSTANCE.beginResourceReload();
    }

    @Inject(method = "createReload", at = @At("RETURN"))
    private void cuemymusic$watchResourceReload(
            Executor backgroundExecutor,
            Executor gameExecutor,
            CompletableFuture<Unit> initialTask,
            List<PackResources> packs,
            CallbackInfoReturnable<ReloadInstance> cir) {
        if (type != PackType.CLIENT_RESOURCES) return;
        long token = cuemymusic$reloadToken;
        cir.getReturnValue().done().whenComplete((result, throwable) ->
                Minecraft.getInstance().execute(() -> MusicLibrary.INSTANCE.finishOrAbortReload(token)));
    }
}
//?} else {
/*import mix.cuemymusic.client.library.MusicLibrary;
import net.minecraft.client.resource.manager.SimpleReloadableResourceManager;
import net.minecraft.client.resource.pack.ResourcePack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SimpleReloadableResourceManager.class)
abstract class Mixin_ReloadableResourceManager_Reload {
    @Unique private long cuemymusic$reloadToken;

    @Inject(method = "reload", at = @At("HEAD"))
    private void cuemymusic$beginResourceReload(List<ResourcePack> packs, CallbackInfo ci) {
        cuemymusic$reloadToken = MusicLibrary.INSTANCE.beginResourceReload();
    }

    @Inject(method = "reload", at = @At("RETURN"))
    private void cuemymusic$finishOrAbortReload(List<ResourcePack> packs, CallbackInfo ci) {
        MusicLibrary.INSTANCE.finishOrAbortReload(cuemymusic$reloadToken);
    }
}*/
//?}
