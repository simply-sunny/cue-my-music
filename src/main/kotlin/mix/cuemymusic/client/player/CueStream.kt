package mix.cuemymusic.client.player

import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.dsp.Biquad
import mix.cuemymusic.client.dsp.Equalizer
import mix.cuemymusic.client.dsp.PitchTempoProcessor
import net.minecraft.client.sounds.AudioStream
import net.minecraft.client.sounds.FloatSampleSource
import org.slf4j.LoggerFactory
import java.io.IOException
import javax.sound.sampled.AudioFormat

class CueStream private constructor(source: AudioStream, private val sound: TrackSound) : FloatSampleSource {
    private val format: AudioFormat = source.format
    private val channels = format.channels
    private val rate = format.sampleRate
    private val processor = PitchTempoProcessor(channels, rate)
    private val eq = Equalizer(channels, rate.toDouble())
    private val muffle = Biquad(channels, rate.toDouble())
    private val out = FloatArray(CHUNK_FRAMES * channels)
    private var source = Reader(source, channels)
    private var sourceDone = false
    private var flushed = false

    @Volatile
    private var closed = false
    private var startNanos = 0L
    private var emittedFrames = 0L
    private var level = 1f
    private var levelSet = false

    init {
        val skip = (sound.startSeconds * rate).toLong()
        try {
            if (skip > 0 && this.source.skip(skip) < skip) sourceDone = true
        } catch (e: IOException) {
            LOGGER.warn("Couldn't seek {} to {}s", sound.track.location, sound.startSeconds, e)
        }
    }

    override fun getFormat(): AudioFormat = format

    override fun readChunk(consumer: FloatConsumer): Boolean {
        while (true) {
            val playing = sound.track
            processor.setParams(PitchTempoProcessor.semitonesToRatio(TrackSettings.pitch(playing).toDouble()), TrackSettings.speed(playing).toDouble())
            eq.setGains(TrackSettings.eq(playing))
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
        closed = true
        source.close()
    }

    private fun emit(consumer: FloatConsumer, samples: FloatArray, frames: Int) {
        val target = Loudness.gain(sound.track)
        if (!levelSet) {
            level = target
            levelSet = true
        }
        if (level != 1f || target != 1f) {
            level += (target - level) * LEVEL_EASE
            for (i in 0 until frames * channels) samples[i] *= level
        }
        eq.process(samples, 0, frames)
        muffle.lowPass(if (Efx.available) 0.0 else Focus.cutoffHz)
        muffle.process(samples, frames)
        for (i in 0 until frames * channels) consumer.accept(samples[i])
        if (startNanos == 0L) startNanos = System.nanoTime()
        emittedFrames += frames
        sound.bufferedUntilNanos = startNanos + (emittedFrames / rate.toDouble() * NANOS).toLong()
    }

    private fun pull(): FloatArray? = source.read(CHUNK_FRAMES)

    companion object {
        private val LOGGER = LoggerFactory.getLogger("cuemymusic")
        private const val NANOS = 1e9
        private const val SAMPLE_BITS = 16
        private const val LEVEL_EASE = 0.08f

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
