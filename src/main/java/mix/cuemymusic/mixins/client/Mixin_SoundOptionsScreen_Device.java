package mix.cuemymusic.mixins.client;

//? if > 1.8.9 {
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mix.cuemymusic.client.gui.MusicPage;
import mix.cuemymusic.client.player.Devices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SoundOptionsScreen.class)
abstract class Mixin_SoundOptionsScreen_Device {
    @WrapOperation(
            method = "addOptions",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/OptionsList;addBig(Lnet/minecraft/client/OptionInstance;)V"))
    private void cuemymusic$managedDevice(OptionsList list, OptionInstance<?> option, Operation<Void> original) {
        if (option != Minecraft.getInstance().options.soundDevice()) {
            original.call(list, option);
            return;
        }
        String device = Devices.INSTANCE.selected();
        Tooltip tooltip = Tooltip.create(Component.literal("Managed by Cue My Music. Click to choose a device."));
        Button label = Button.builder(Component.literal("Output Device: CMM"), pressed -> MusicPage.INSTANCE.openDevices()).tooltip(tooltip).build();
        Button name = Button.builder(Component.literal(device == null ? "System default" : device), pressed -> MusicPage.INSTANCE.openDevices()).tooltip(tooltip).build();
        list.addSmall(label, name);
    }
}
//?}
