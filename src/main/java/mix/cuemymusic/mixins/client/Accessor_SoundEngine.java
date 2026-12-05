package mix.cuemymusic.mixins.client;

//? if > 1.8.9 {
import com.mojang.blaze3d.audio.Library;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SoundEngine.class)
public interface Accessor_SoundEngine {
    @Accessor("library")
    Library getLibrary();

    @Accessor("executor")
    SoundEngineExecutor getExecutor();

    @Invoker("reload")
    void reloadEngine();
}
//?} else {
/*import net.minecraft.client.sound.system.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SoundEngine.class)
public interface Accessor_SoundEngine {
    @Invoker("reload")
    void reloadEngine();
}*/
//?}
