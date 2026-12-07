package mix.cuemymusic.mixins.client;

//? if >= 1.21.8 {
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import mix.cuemymusic.client.player.Scheduling;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MusicManager.MusicFrequency.class)
abstract class Mixin_MusicFrequency_Custom {
    @ModifyReturnValue(method = "getNextSongDelay", at = @At("RETURN"))
    private int cuemymusic$customDelay(int ticks) {
        return Scheduling.INSTANCE.delay(ticks);
    }
}
//?} else {
/*import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Minecraft.class)
abstract class Mixin_MusicFrequency_Custom {}*/
//?}
