package mix.cuemymusic.client.library

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.mixins.client.*
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.server.packs.resources.Resource
import net.minecraft.sounds.SoundSource
import org.polyfrost.oneconfig.utils.v1.dsl.mc
//? if = 1.8.9 {
/*import io.github.moehreag.soundfix.SoundFix*/
//?}

internal fun parseId(raw: String): Identifier? =
    //? if > 1.8.9 {
    Identifier.tryParse(raw)
    //?} else {
    /*if (raw.isBlank()) null else Identifier(raw)*/
    //?}

internal fun mcId(path: String): Identifier =
    namespacedId("minecraft", path)

internal fun namespacedId(namespace: String, path: String): Identifier =
    //? if > 1.8.9 {
    Identifier.fromNamespaceAndPath(namespace, path)
    //?} else {
    /*Identifier(namespace, path)*/
    //?}

internal fun resource(id: Identifier): Resource? =
    //? if > 1.8.9 {
    mc.resourceManager.getResource(id).orElse(null)
    //?} else {
    /*runCatching { mc.resourceManager.getResource(id) }.getOrNull()*/
    //?}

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
    //? if > 1.8.9 {
    mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(volume.coerceIn(0.0, 1.0))
    //?} else {
    /*mc.options.setSoundSourceVolume(SoundSource.MUSIC, volume.coerceIn(0.0, 1.0).toFloat())*/
    //?}
}

internal fun isSoundActive(sound: SoundInstance): Boolean =
    mc.soundManager.isActive(sound)

internal fun soundEngineLoaded(): Boolean =
    soundEngine()?.isLoaded == true

private fun soundEngine(): Accessor_SoundEngine? = runCatching {
    //? if > 1.8.9 {
    (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine
    //?} else {
    /*SoundFix.engine as Accessor_SoundEngine*/
    //?}
}.getOrNull()

internal fun onSoundThread(block: () -> Unit) {
    val engine = soundEngine() ?: return
    if (!engine.isLoaded) return
    engine.executor.execute { if (engine.isLoaded) block() }
}
