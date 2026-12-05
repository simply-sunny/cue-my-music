package mix.cuemymusic.mixins.client;

//? if > 1.8.9 {
import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Channel.class)
public interface Accessor_Channel {
    @Accessor("source")
    int cuemymusic$source();
}
//?}
