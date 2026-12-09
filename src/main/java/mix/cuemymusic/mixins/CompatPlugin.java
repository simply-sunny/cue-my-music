package mix.cuemymusic.mixins;

import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class CompatPlugin implements IMixinConfigPlugin {
    private static final Map<String, String> MODS = Map.of(
            "Mixin_MediaBackend_AddCue", "evergreenhud",
            "Mixin_ConfigRegistry_HideCard", "oneconfig",
            "Mixin_UiSounds_Ambience", "oneconfig",
            "Mixin_LobbyAmbience_Ambience", "polyplus",
            "Mixin_SoundFix_Stream", "soundfix",
            "Mixin_SoundFix_Buffers", "soundfix");

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String mod = MODS.get(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1));
        return mod == null || FabricLoader.getInstance().isModLoaded(mod);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
