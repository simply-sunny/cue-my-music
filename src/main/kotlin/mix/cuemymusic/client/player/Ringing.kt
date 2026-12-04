package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.mixins.client.Accessor_SoundEngine
import mix.cuemymusic.mixins.client.Accessor_SoundManager
import net.minecraft.sounds.SoundSource
import net.minecraft.world.phys.Vec3
import org.lwjgl.BufferUtils
import org.lwjgl.openal.AL10
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** Ears ringing after a nearby explosion: a high tone that fades out, while the music is muffled. */
object Ringing {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private var level = 0f
    @Volatile private var source = 0
    private var buffer = 0
    @Volatile private var playing = false
    private var failed = false
    private var pending = false
    private var last = 0L

    fun onExplosion(x: Double, y: Double, z: Double) {
        if (!CueConfig.ringOnExplosion || !Focus.extrasAllowed()) return
        val player = mc.player ?: return
        val distance = player.eyePosition.distanceTo(Vec3(x, y, z)).toFloat()
        val strength = (1f - (distance - NEAR) / (FAR - NEAR)).coerceIn(0f, 1f)
        if (strength > MIN_TRIGGER) level = max(level, strength)
    }

    /** Called each tick by Focus. Returns how much the music is muffled, 0 to 1. */
    fun update(): Float {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / NANOS).toFloat().coerceIn(0f, MAX_STEP)
        last = now
        if (!CueConfig.ringOnExplosion) level = 0f
        level = max(0f, level - dt / SECONDS)
        tone()
        return level
    }

    /** The sound engine restarted, so the old source is gone with its context. */
    fun reset() {
        source = 0
        buffer = 0
        playing = false
    }

    fun status(): String = "level=$level source=$source playing=$playing failed=$failed"

    /** OpenAL only works on the sound thread, so the tone is set there. */
    private fun tone() {
        if (failed) return
        val want = level > SILENT
        if (!want && !playing && !pending) return
        val gain = level * level * TONE_GAIN * mc.options.getSoundSourceVolume(SoundSource.MASTER)
        val engine = runCatching { (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine }.getOrNull() ?: return
        pending = want
        engine.executor.execute { applyTone(want, gain) }
    }

    private fun applyTone(want: Boolean, gain: Float) {
        if (failed) return
        try {
            if (want) {
                if (source == 0 && !create()) return
                AL10.alSourcef(source, AL10.AL_GAIN, gain)
                if (!playing) {
                    AL10.alSourcePlay(source)
                    playing = true
                }
            } else if (playing) {
                AL10.alSourceStop(source)
                playing = false
            }
            if (AL10.alGetError() != AL10.AL_NO_ERROR) fail("OpenAL error")
        } catch (e: Throwable) {
            fail(e.toString())
        }
    }

    private fun create(): Boolean {
        buffer = AL10.alGenBuffers()
        val samples = BufferUtils.createShortBuffer(RATE)
        for (i in 0 until RATE) samples.put((sin(2 * PI * FREQUENCY * i / RATE) * Short.MAX_VALUE * 0.6).toInt().toShort())
        samples.flip()
        AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, samples, RATE)
        source = AL10.alGenSources()
        AL10.alSourcei(source, AL10.AL_BUFFER, buffer)
        AL10.alSourcei(source, AL10.AL_LOOPING, AL10.AL_TRUE)
        AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE)
        AL10.alSource3f(source, AL10.AL_POSITION, 0f, 0f, 0f)
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            fail("couldn't make the tone")
            return false
        }
        return true
    }

    private fun fail(reason: String) {
        failed = true
        LOGGER.info("Ears ringing is off: {}", reason)
    }

    private const val NEAR = 3f
    private const val FAR = 16f
    private const val MIN_TRIGGER = 0.05f
    private const val SECONDS = 8f
    private const val SILENT = 0.01f
    private const val TONE_GAIN = 0.12f
    private const val RATE = 44000
    private const val FREQUENCY = 6000
    private const val NANOS = 1e9
    private const val MAX_STEP = 0.1f
}
