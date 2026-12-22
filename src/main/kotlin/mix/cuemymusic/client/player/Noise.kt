package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.dsp.NoiseColor
import mix.cuemymusic.client.library.*
import org.lwjgl.openal.AL10
import org.slf4j.LoggerFactory
import java.util.concurrent.CompletableFuture

object Noise {
    private class Loop(val color: NoiseColor) {
        val samples: CompletableFuture<ShortArray> = CompletableFuture.supplyAsync { color.loop(RATE * SECONDS, RATE) }
    }

    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private var loop: Loop? = null
    private var loaded: NoiseColor? = null
    private var fade = 0f
    private var last = 0L
    @Volatile private var source = 0
    @Volatile private var buffer = 0
    @Volatile private var failed = false

    fun update() {
        if (!soundEngineLoaded()) return
        val now = System.nanoTime()
        val step = if (last == 0L) 0f else ((now - last) / FADE_NANOS).coerceIn(0f, MAX_STEP)
        last = now
        if (failed) return
        val color = NoiseColor.of(CueConfig.noise)?.takeIf { CueConfig.noiseAlways || (CuePlayer.sounding && !CuePlayer.muted) }
        if (color != null && color != loaded && fade == 0f) load(color)
        val before = fade
        fade = if (color != null && color == loaded) (fade + step).coerceAtMost(1f) else (fade - step).coerceAtLeast(0f)
        if (before == 0f && fade == 0f) return
        val volume = CueConfig.noiseVolume / 100f
        val gain = fade * fade * volume * volume * sourceMaster() * if (CueConfig.noiseAlways) 1f else Focus.gain
        val stop = fade == 0f
        if (stop) loaded = null
        onSoundThread { guarded { apply(gain, stop) } }
    }

    fun reset() {
        source = 0
        buffer = 0
        loaded = null
        fade = 0f
        last = 0L
        failed = false
    }

    private fun load(color: NoiseColor) {
        val wanted = loop?.takeIf { it.color == color } ?: Loop(color).also { loop = it }
        if (!wanted.samples.isDone) return
        val samples = wanted.samples.join()
        loaded = color
        onSoundThread { guarded { install(samples) } }
    }

    private fun install(samples: ShortArray) {
        if (source == 0) {
            source = AL10.alGenSources()
            buffer = AL10.alGenBuffers()
            AL10.alSourcei(source, AL10.AL_LOOPING, AL10.AL_TRUE)
            AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE)
            AL10.alSource3f(source, AL10.AL_POSITION, 0f, 0f, 0f)
            if (AL10.alIsExtensionPresent("AL_SOFT_direct_channels")) {
                val mode = if (AL10.alIsExtensionPresent("AL_SOFT_direct_channels_remix")) AL_REMIX_UNMATCHED_SOFT else AL10.AL_TRUE
                AL10.alSourcei(source, AL_DIRECT_CHANNELS_SOFT, mode)
            }
        }
        AL10.alSourceStop(source)
        AL10.alSourcei(source, AL10.AL_BUFFER, 0)
        AL10.alBufferData(buffer, AL10.AL_FORMAT_STEREO16, samples, RATE)
        AL10.alSourcei(source, AL10.AL_BUFFER, buffer)
    }

    private fun apply(gain: Float, stop: Boolean) {
        if (source == 0) return
        if (stop) {
            AL10.alSourcef(source, AL10.AL_GAIN, 0f)
            AL10.alSourceStop(source)
            AL10.alSourcei(source, AL10.AL_BUFFER, 0)
            AL10.alDeleteSources(source)
            AL10.alDeleteBuffers(buffer)
            source = 0
            buffer = 0
            return
        }
        AL10.alSourcef(source, AL10.AL_GAIN, gain)
        if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) AL10.alSourcePlay(source)
    }

    private fun guarded(block: () -> Unit) {
        if (failed) return
        val error = runCatching {
            AL10.alGetError()
            block()
            AL10.alGetError().takeIf { it != AL10.AL_NO_ERROR }?.let { "OpenAL error $it" }
        }.getOrElse { it.toString() } ?: return
        failed = true
        LOGGER.info("Background noise is off: {}", error)
    }

    private const val AL_DIRECT_CHANNELS_SOFT = 0x1033
    private const val AL_REMIX_UNMATCHED_SOFT = 0x0002
    private const val RATE = 44100
    private const val SECONDS = 20
    private const val FADE_NANOS = 0.6e9f
    private const val MAX_STEP = 0.2f
}
