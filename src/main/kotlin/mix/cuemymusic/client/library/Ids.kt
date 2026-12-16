package mix.cuemymusic.client.library

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import mix.cuemymusic.mixins.client.*
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundSource
import org.polyfrost.oneconfig.utils.v1.dsl.mc

internal fun parseId(raw: String): Identifier? =
    Identifier.tryParse(raw)

internal fun mcId(path: String): Identifier =
    Identifier.withDefaultNamespace(path)

internal fun namespacedId(namespace: String, path: String): Identifier =
    Identifier.fromNamespaceAndPath(namespace, path)

internal fun musicVolume(): Float =
    mc.options.getSoundSourceVolume(SoundSource.MUSIC)

internal fun masterVolume(): Float =
    mc.options.getSoundSourceVolume(SoundSource.MASTER)

internal fun setMusicVolume(volume: Double) {
    mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(volume.coerceIn(0.0, 1.0))
}

internal fun isSoundActive(sound: SoundInstance): Boolean =
    mc.soundManager.isActive(sound)

internal fun onSoundThread(block: () -> Unit) {
    val engine = runCatching { (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine }.getOrNull() ?: return
    engine.executor.execute(block)
}
