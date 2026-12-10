package mix.cuemymusic.client.player

import org.lwjgl.openal.AL10
import org.lwjgl.openal.ALC10
import org.lwjgl.openal.EXTEfx
import org.slf4j.LoggerFactory

/** A low-pass filter on the music source: it acts at once, unlike the software one that waits behind the queued audio. */
object Efx {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic")
    private var filter = 0
    private var failed = false
    private val attached = HashSet<Int>()

    @Volatile
    var available = false
        private set

    @JvmStatic
    fun apply(source: Int, highGain: Float) {
        if (failed) return
        val on = highGain < OFF_ABOVE
        try {
            AL10.alGetError() // so another caller's error isn't blamed on the filter
            // A reloaded sound engine takes the old filter with it.
            if ((filter == 0 || !EXTEfx.alIsFilter(filter)) && !create()) return
            if (!on && source !in attached) return
            if (on) {
                EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, 1f)
                EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, highGain.coerceIn(0f, 1f))
                AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, filter)
                attached.add(source)
            } else {
                AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL)
                attached.remove(source)
            }
            val error = AL10.alGetError()
            if (error == AL10.AL_INVALID_NAME) attached.remove(source) // the source was just deleted; the filter is fine
            else if (error != AL10.AL_NO_ERROR) disable("OpenAL rejected the filter")
        } catch (e: Throwable) {
            disable(e.toString())
        }
    }

    private fun create(): Boolean {
        val device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext())
        if (device == 0L || !ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) {
            disable("no ALC_EXT_EFX")
            return false
        }
        attached.clear()
        filter = EXTEfx.alGenFilters()
        EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS)
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            disable("no low-pass filter")
            return false
        }
        available = true
        return true
    }

    private fun disable(reason: String) {
        failed = true
        available = false
        LOGGER.info("Muffling in software: {}", reason)
    }

    private const val OFF_ABOVE = 0.999f
}
