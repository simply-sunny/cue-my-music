package mix.cuemymusic.mixins.client;

//? if >= 26.1 {
import com.mojang.blaze3d.audio.DeviceTracker;
//?}
import com.mojang.blaze3d.audio.Library;
import mix.cuemymusic.client.player.Devices;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class Mixin_SoundEngine_DeviceLost {
    @Shadow @Final private Library library;
    //? if >= 26.1 {
    @Shadow @Final private DeviceTracker deviceTracker;
    //?}

    @Inject(method = "shouldChangeDevice", at = @At("RETURN"))
    private void cuemymusic$deviceLost(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue()) return;
        //? if >= 26.1 {
        String was = library.currentDeviceName();
        if (was == null || was.isEmpty()) return;
        boolean gone = library.isCurrentDeviceDisconnected() || !deviceTracker.currentDevices().allDevices().contains(was);
        //?} else {
        /*String was = library.getCurrentDeviceName();
        if (was == null || was.isEmpty()) return;
        boolean gone = library.isCurrentDeviceDisconnected() || !library.getAvailableSoundDevices().contains(was);*/
        //?}
        if (gone) Devices.INSTANCE.lost(was);
    }
}
