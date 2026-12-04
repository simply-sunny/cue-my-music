package mix.cuemymusic.client.player

import mix.cuemymusic.mixins.client.Accessor_SoundEngine
import mix.cuemymusic.mixins.client.Accessor_SoundManager
import net.minecraft.sounds.SoundSource
import org.lwjgl.BufferUtils
import org.lwjgl.openal.AL10
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.util.Random

/** Radio static for the portal warp: hiss that cuts in and out with crackles, played on its own source over the music. */
object Static {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    @Volatile private var source = 0
    private var buffer = 0
    @Volatile private var playing = false
    private var failed = false
    private var pending = false

    /** Sets how loud the static is, 0 to 1. Called each tick by Focus. */
    fun update(level: Float) {
        if (failed) return
        val want = level > SILENT
        if (!want && !playing && !pending) return
        val gain = level * level * MAX_GAIN * mc.options.getSoundSourceVolume(SoundSource.MASTER)
        val engine = runCatching { (mc.soundManager as Accessor_SoundManager).soundEngine as Accessor_SoundEngine }.getOrNull() ?: return
        pending = want
        engine.executor.execute { apply(want, gain) }
    }

    /** The sound engine restarted, so the old source is gone with its context. */
    fun reset() {
        source = 0
        buffer = 0
        playing = false
    }

    private fun apply(want: Boolean, gain: Float) {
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
        val random = Random(SEED)
        val samples = BufferUtils.createShortBuffer(RATE * SECONDS)
        var gate = 1f
        var left = 0
        for (i in 0 until RATE * SECONDS) {
            if (left-- <= 0) {
                // Bursts of 3 to 60 ms, some of them dropouts, like a station being lost.
                left = RATE * (3 + random.nextInt(57)) / MS
                gate = if (random.nextFloat() < DROPOUT) 0.08f else 0.35f + 0.65f * random.nextFloat()
            }
            var s = (random.nextFloat() * 2 - 1) * gate
            if (random.nextFloat() < POP) s = if (random.nextBoolean()) 1f else -1f
            samples.put((s * Short.MAX_VALUE * 0.7f).toInt().toShort())
        }
        samples.flip()
        AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, samples, RATE)
        source = AL10.alGenSources()
        AL10.alSourcei(source, AL10.AL_BUFFER, buffer)
        AL10.alSourcei(source, AL10.AL_LOOPING, AL10.AL_TRUE)
        AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE)
        AL10.alSource3f(source, AL10.AL_POSITION, 0f, 0f, 0f)
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            fail("couldn't make the static")
            return false
        }
        return true
    }

    private fun fail(reason: String) {
        failed = true
        LOGGER.info("Portal static is off: {}", reason)
    }

    private const val RATE = 44000
    private const val SECONDS = 3
    private const val MS = 1000
    private const val SEED = 7L
    private const val DROPOUT = 0.3f
    private const val POP = 0.0008f
    private const val SILENT = 0.01f
    private const val MAX_GAIN = 0.22f
}
