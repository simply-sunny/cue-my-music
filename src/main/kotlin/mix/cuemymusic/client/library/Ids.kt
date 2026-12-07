package mix.cuemymusic.client.library

//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?} else {
/*import net.minecraft.resource.Identifier*/
//?}
//? if > 1.8.9 {
import mix.cuemymusic.mixins.client.Accessor_SoundEngine
import mix.cuemymusic.mixins.client.Accessor_SoundManager
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundSource
//?} else {
/*import net.minecraft.client.sound.SoundCategory
import net.minecraft.client.sound.instance.SoundInstance
import org.lwjgl.openal.ALC10
import paulscode.sound.SoundSystemConfig*/
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.mc

internal fun parseId(raw: String): Identifier? =
    //? if > 1.8.9 {
    Identifier.tryParse(raw)
    //?} else {
    /*if (raw.isBlank()) null else runCatching { Identifier(raw) }.getOrNull()*/
    //?}

internal fun mcId(path: String): Identifier =
    //? if > 1.8.9 {
    Identifier.withDefaultNamespace(path)
    //?} else {
    /*Identifier("minecraft", path)*/
    //?}

internal fun namespacedId(namespace: String, path: String): Identifier =
    //? if > 1.8.9 {
    Identifier.fromNamespaceAndPath(namespace, path)
    //?} else {
    /*Identifier(namespace, path)*/
    //?}

internal fun musicVolume(): Float =
    //? if > 1.8.9 {
    mc.options.getSoundSourceVolume(SoundSource.MUSIC)
    //?} else {
    /*mc.options.getSoundCategoryVolume(SoundCategory.MUSIC)*/
    //?}

internal fun masterVolume(): Float =
    //? if > 1.8.9 {
    mc.options.getSoundSourceVolume(SoundSource.MASTER)
    //?} else {
    /*mc.options.getSoundCategoryVolume(SoundCategory.MASTER)*/
    //?}

internal fun setMusicVolume(volume: Double) {
    //? if > 1.8.9 {
    mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(volume.coerceIn(0.0, 1.0))
    //?} else {
    /*mc.options.setSoundCategoryVolume(SoundCategory.MUSIC, volume.coerceIn(0.0, 1.0).toFloat())*/
    //?}
}

internal fun isSoundActive(sound: SoundInstance): Boolean =
    //? if > 1.8.9 {
    mc.soundManager.isActive(sound)
    //?} else {
    /*mc.soundManager.isPlaying(sound)*/
    //?}

internal fun onSoundThread(block: () -> Unit) {
    //? if > 1.8.9 {
    val engine = runCatching { (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine }.getOrNull() ?: return
    engine.executor.execute(block)
    //?} else {
    /*if (ALC10.alcGetCurrentContext() == 0L) return
    synchronized(SoundSystemConfig.THREAD_SYNC) { block() }*/
    //?}
}
