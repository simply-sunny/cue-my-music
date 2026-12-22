package mix.cuemymusic.client.library

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import mix.cuemymusic.client.config.CueConfig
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

// Ignore Master Volume plays the music as if Master were at 100%
internal fun masterVolume(): Float =
    if (CueConfig.ignoreMaster) 1f else mc.options.getSoundSourceVolume(SoundSource.MASTER)

// Master for our own OpenAL sources, which older versions already scale through the listener gain
internal fun sourceMaster(): Float =
    //? if >= 1.21.10 {
    masterVolume()
    //?} else {
    /*1f*/
    //?}

// older versions hold Master in the listener gain, which only a Master update resets
internal fun refreshMasterVolume() {
    //? if < 1.21.10 {
    /*mc.soundManager.updateSourceVolume(SoundSource.MASTER, mc.options.getSoundSourceVolume(SoundSource.MASTER))*/
    //?}
}

internal fun setMusicVolume(volume: Double) {
    mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(volume.coerceIn(0.0, 1.0))
}

internal fun isSoundActive(sound: SoundInstance): Boolean =
    mc.soundManager.isActive(sound)

internal fun soundEngineLoaded(): Boolean =
    runCatching { ((mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine).isLoaded }.getOrDefault(false)

internal fun onSoundThread(block: () -> Unit) {
    val engine = runCatching { (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine }.getOrNull() ?: return
    if (!engine.isLoaded) return
    engine.executor.execute { if (engine.isLoaded) block() }
}
