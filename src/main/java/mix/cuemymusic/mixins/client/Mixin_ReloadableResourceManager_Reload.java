package mix.cuemymusic.mixins.client;

//? if > 1.8.9 {
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import mix.cuemymusic.client.library.MusicLibrary;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.Unit;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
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
//?}
