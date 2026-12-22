package mix.cuemymusic.client.player

import mix.cuemymusic.client.dsp.*
import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.library.*
import mix.cuemymusic.client.rave.RaveManager
import net.minecraft.client.sounds.*
import java.io.IOException
import org.slf4j.LoggerFactory
import javax.sound.sampled.AudioFormat

class CueStream private constructor(source: AudioStream, private val sound: TrackSound) : FloatSampleSource {
    private val input: AudioFormat = source.format
    private val channels = maxOf(input.channels, 2)
    private val rate = input.sampleRate

    internal val output = if (channels == input.channels) input else AudioFormat(rate, SAMPLE_BITS, channels, true, input.isBigEndian)
    private val processor = PitchTempoProcessor(channels, rate)
    private val eq = Equalizer(channels, rate.toDouble())
    private val eqScratch = FloatArray(EqPresets.BANDS)
    private val orbit = Orbit(channels, rate.toDouble())
    private val out = FloatArray(CHUNK_FRAMES * channels)
    private val main = Reader(source, input.channels)
    private val song: Track = sound.track
    private var sourceDone = false
    private var flushed = false

    private var startNanos = 0L
    private var emittedFrames = 0L
    private var level = 1f
    private var levelSet = false

    init {
        TrackSettings.loop(sound.track)?.takeUnless { RaveManager.active }?.let { loop ->
            val start = (loop.start * rate).toLong()
            val end = (loop.end * rate).toLong()
            val fade = (LOOP_FADE_SECONDS * rate).toInt()
            if (end > start + 2 * fade && sound.startSeconds < loop.end && (end - start + fade) * input.channels <= MAX_LOOP_SAMPLES) main.loop(start, end, fade)
        }
        val skip = (sound.startSeconds * rate).toLong()
        try {
            if (skip > 0 && main.skip(skip) < skip) sourceDone = true
        } catch (e: IOException) {
            LOGGER.warn("Couldn't seek {} to {}s", sound.track.location, sound.startSeconds, e)
        }
    }

    override fun getFormat(): AudioFormat = output

    override fun readChunk(consumer: FloatConsumer): Boolean {
        if (sound.stopped) return false
        while (true) {
            val pitch = RaveManager.effectivePitch(TrackSettings.pitch(song))
            val speed = RaveManager.effectiveSpeed(TrackSettings.speed(song))
            processor.setParams(PitchTempoProcessor.semitonesToRatio(pitch.toDouble()), speed.toDouble())
            val songEq = RaveManager.hostEq ?: TrackSettings.of(song)?.eq
            if (songEq != null) eq.setGains(songEq) else { CueConfig.readEq(eqScratch); eq.setGains(eqScratch) }
            if (processor.available > 0) {
                emit(consumer, out, processor.take(out, 0, CHUNK_FRAMES))
                return true
            }
            if (sourceDone) {
                if (flushed) return false
                processor.finish()
                flushed = true
                continue
            }
            val chunk = pull()
            if (chunk == null) {
                sourceDone = true
                continue
            }
            val frames = chunk.size / channels
            if (processor.isIdentity && processor.isEmpty) {
                emit(consumer, chunk, frames)
                return true
            }
            processor.put(chunk, 0, frames)
        }
    }

    override fun close() {
        main.close()
    }

    private fun emit(consumer: FloatConsumer, samples: FloatArray, frames: Int) {
        val target = Loudness.gain(song)
        if (!levelSet) {
            level = target
            levelSet = true
        }
        if (level != 1f || target != 1f) {
            level += (target - level) * LEVEL_EASE
            for (i in 0 until frames * channels) samples[i] *= level
        }
        eq.process(samples, 0, frames)
        orbit.process(samples, frames, TrackSettings.orbit(sound.track), sound.startSeconds + emittedFrames / rate.toDouble())
        for (i in 0 until frames * channels) consumer.accept(samples[i])
        if (startNanos == 0L) startNanos = System.nanoTime()
        emittedFrames += frames
        sound.bufferedUntilNanos = startNanos + (emittedFrames / rate.toDouble() * NANOS).toLong()
    }

    private fun pull(): FloatArray? = main.read(CHUNK_FRAMES)?.let { if (input.channels == channels) it else Upmix.stereo(it) }

    companion object {
        private val LOGGER = LoggerFactory.getLogger("cuemymusic")
        private const val NANOS = 1e9
        private const val SAMPLE_BITS = 16
        private const val LEVEL_EASE = 0.08f
        private const val LOOP_FADE_SECONDS = 0.03
        private const val MAX_LOOP_SAMPLES = 44_100L * 2 * 360

        @JvmStatic
        fun wrap(stream: AudioStream, sound: TrackSound): AudioStream {
            val f = stream.format
            if (f.sampleSizeInBits != SAMPLE_BITS || f.encoding != AudioFormat.Encoding.PCM_SIGNED || f.isBigEndian) {
                LOGGER.warn("Not processing {}: unsupported format {}", sound.track.location, f)
                return stream
            }
            return CueStream(stream, sound)
        }
    }
}
