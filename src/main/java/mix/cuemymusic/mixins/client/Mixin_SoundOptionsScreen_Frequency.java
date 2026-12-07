package mix.cuemymusic.mixins.client;

//? if >= 1.21.8 {
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mix.cuemymusic.client.gui.MusicPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SoundOptionsScreen.class)
abstract class Mixin_SoundOptionsScreen_Frequency {
    @WrapOperation(
            method = "addOptions",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/OptionsList;addSmall([Lnet/minecraft/client/OptionInstance;)V", ordinal = 2))
    private void cuemymusic$managedFrequency(OptionsList list, OptionInstance<?>[] choices, Operation<Void> original) {
        Options options = Minecraft.getInstance().options;
        if (choices.length == 2 && choices[0] == options.musicFrequency()) {
            Button button = Button.builder(Component.literal("Music Frequency: CMM"), pressed -> MusicPage.INSTANCE.openSettings())
                    .tooltip(Tooltip.create(Component.literal("Managed by Cue My Music. Click to open its settings.")))
                    .build();
            list.addSmall(button, choices[1].createButton(options));
            return;
        }
        original.call(list, choices);
    }
}
//?} else {
/*import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Minecraft.class)
abstract class Mixin_SoundOptionsScreen_Frequency {}*/
//?}
