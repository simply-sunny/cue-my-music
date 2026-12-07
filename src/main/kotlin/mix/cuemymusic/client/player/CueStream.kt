package mix.cuemymusic.client.player

import mix.cuemymusic.client.dsp.Orbit
import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.dsp.Biquad
import mix.cuemymusic.client.dsp.Equalizer
import mix.cuemymusic.client.dsp.PitchTempoProcessor
import mix.cuemymusic.client.dsp.Upmix
//? if > 1.8.9 {
import net.minecraft.client.sounds.AudioStream
import net.minecraft.client.sounds.FloatSampleSource
//?} else {
/*import net.minecraft.resource.Identifier
import paulscode.sound.ICodec
import paulscode.sound.SoundBuffer
import paulscode.sound.codecs.CodecJOrbis
import java.io.IOException
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap*/
//?}
import org.slf4j.LoggerFactory
//? if > 1.8.9 {
import java.io.IOException
//?}
import javax.sound.sampled.AudioFormat

//? if > 1.8.9 {
class CueStream private constructor(source: AudioStream, private val sound: TrackSound) : FloatSampleSource {
    private val input: AudioFormat = source.format
//?} else {
/*class CueStream private constructor(source: ICodec, private val input: AudioFormat, private val sound: TrackSound) {*/
//?}
    // Mono songs (every music disc) play as stereo, or 8D has no two ears to move them between.
    private val channels = maxOf(input.channels, 2)
    private val rate = input.sampleRate

    /** What [readChunk] hands out. */
    internal val output = if (channels == input.channels) input else AudioFormat(rate, SAMPLE_BITS, channels, true, input.isBigEndian)
    private val processor = PitchTempoProcessor(channels, rate)
    private val eq = Equalizer(channels, rate.toDouble())
    private val muffle = Biquad(channels, rate.toDouble())
    private val orbit = Orbit(channels, rate.toDouble())
    private val out = FloatArray(CHUNK_FRAMES * channels)
    private var source = Reader(source, input.channels)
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

    //? if > 1.8.9 {
    override fun getFormat(): AudioFormat = output

    override fun readChunk(consumer: FloatConsumer): Boolean {
    //?} else {
    /*fun readChunk(consumer: FloatConsumer): Boolean {*/
    //?}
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

    //? if > 1.8.9 {
    override fun close() {
    //?} else {
    /*fun close() {*/
    //?}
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
        orbit.process(samples, frames, TrackSettings.orbit(sound.track), sound.startSeconds + emittedFrames / rate.toDouble())
        muffle.lowPass(if (Efx.available) 0.0 else Focus.cutoffHz)
        muffle.process(samples, frames)
        for (i in 0 until frames * channels) consumer.accept(samples[i])
        if (startNanos == 0L) startNanos = System.nanoTime()
        emittedFrames += frames
        sound.bufferedUntilNanos = startNanos + (emittedFrames / rate.toDouble() * NANOS).toLong()
    }

    private fun pull(): FloatArray? {
        val chunk = source.read(CHUNK_FRAMES) ?: return null
        return if (channels == input.channels) chunk else Upmix.stereo(chunk)
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger("cuemymusic")
        private const val NANOS = 1e9
        private const val SAMPLE_BITS = 16
        private const val LEVEL_EASE = 0.08f

        //? if > 1.8.9 {
        @JvmStatic
        fun wrap(stream: AudioStream, sound: TrackSound): AudioStream {
            val f = stream.format
            if (f.sampleSizeInBits != SAMPLE_BITS || f.encoding != AudioFormat.Encoding.PCM_SIGNED || f.isBigEndian) {
                LOGGER.warn("Not processing {}: unsupported format {}", sound.track.location, f)
                return stream
            }
            return CueStream(stream, sound)
        }
        //?} else {
        /*@JvmStatic
        internal fun wrapCodec(codec: ICodec, sound: TrackSound): CueStream? {
            val f = codec.audioFormat ?: return null
            if (f.sampleSizeInBits != SAMPLE_BITS || f.encoding != AudioFormat.Encoding.PCM_SIGNED) {
                LOGGER.warn("Not processing {}: unsupported format {}", sound.track.location, f)
                return null
            }
            return CueStream(codec, f, sound)
        }*/
        //?}
    }
}

//? if = 1.8.9 {
/*/** Paulscode ICodec for CuePlayer tracks on 1.8.9: runs decoding through CueStream. */
class CueCodec : ICodec {
    private val jorbis = CodecJOrbis()
    private var cue: CueStream? = null
    private var sound: TrackSound? = null
    private var eos = false

    override fun reverseByteOrder(b: Boolean) {
        jorbis.reverseByteOrder(b)
    }

    override fun initialize(url: URL): Boolean {
        eos = false
        cue = null
        // Paulscode initializes a streaming codec again when it starts to play.
        sound = take(url.toExternalForm()) ?: sound
        if (!jorbis.initialize(url)) return false
        cue = sound?.let { CueStream.wrapCodec(jorbis, it) }
        return true
    }

    override fun initialized(): Boolean = jorbis.initialized()

    override fun read(): SoundBuffer? {
        val stream = cue ?: return jorbis.read().also { if (it == null && jorbis.endOfStream()) eos = true }
        val fmt = stream.output
        val samples = FloatArray(CHUNK_FRAMES * fmt.channels * 2)
        var count = 0
        val collector = FloatConsumer { v ->
            if (count < samples.size) samples[count++] = v
        }
        while (count == 0) {
            if (!stream.readChunk(collector)) {
                eos = true
                return null
            }
        }
        val bytes = ByteArray(count * 2)
        val order = if (fmt.isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        val bb = ByteBuffer.wrap(bytes).order(order)
        for (i in 0 until count) {
            val s = (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
            bb.putShort(s)
        }
        return SoundBuffer(bytes, fmt)
    }

    override fun readAll(): SoundBuffer? = null

    override fun endOfStream(): Boolean = eos || (cue == null && jorbis.endOfStream())

    override fun cleanup() {
        cue?.close() ?: jorbis.cleanup()
        cue = null
    }

    override fun getAudioFormat(): AudioFormat? = cue?.output ?: jorbis.audioFormat

    companion object {
        const val EXTENSION = "cue"
        private val pending = ConcurrentHashMap<String, ArrayDeque<TrackSound>>()

        @JvmStatic
        fun registerPending(sound: TrackSound, file: Identifier) {
            val key = "mcsounddomain:${file.namespace}:${file.path}"
            synchronized(pending) {
                pending.getOrPut(key) { ArrayDeque() }.addLast(sound)
            }
        }

        private fun take(key: String): TrackSound? = synchronized(pending) {
            val q = pending[key] ?: return null
            val hit = q.pollFirst()
            if (q.isEmpty()) pending.remove(key)
            hit
        }
    }
}*/
//?}
