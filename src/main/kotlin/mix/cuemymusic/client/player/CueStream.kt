package mix.cuemymusic.client.player

import mix.cuemymusic.client.dsp.Hold
import mix.cuemymusic.client.dsp.Orbit
import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.EqPresets
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.dsp.Biquad
import mix.cuemymusic.client.dsp.Equalizer
import mix.cuemymusic.client.dsp.PitchTempoProcessor
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.SongStore
//? if > 1.8.9 {
import net.minecraft.client.sounds.AudioStream
import net.minecraft.client.sounds.FloatSampleSource
import net.minecraft.client.sounds.JOrbisAudioStream
//?} else {
/*import net.minecraft.resource.Identifier
import paulscode.sound.ICodec
import paulscode.sound.SoundBuffer
import paulscode.sound.codecs.CodecJOrbis
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap*/
//?}
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.slf4j.LoggerFactory
import javax.sound.sampled.AudioFormat
import kotlin.math.roundToLong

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
    private val eqScratch = FloatArray(EqPresets.BANDS)
    private val muffle = Biquad(channels, rate.toDouble())
    private val orbit = Orbit(channels, rate.toDouble())
    private val out = FloatArray(CHUNK_FRAMES * channels)
    private var main = Feed(Reader(source, input.channels), input.channels, channels, rate, 1.0, 0)
    private var song: Track = sound.track
    private var sourceDone = false
    private var flushed = false

    @Volatile
    private var closed = false
    private var startNanos = 0L
    private var emittedFrames = 0L
    private var level = 1f
    private var levelSet = false

    @Volatile
    private var plan: Plan? = null
    private var planAskedAt = 0L
    private val asking = AtomicBoolean()
    private var skipBlend: Track? = null
    private var blend: Blend? = null

    init {
        TrackSettings.loop(sound.track)?.let { loop ->
            val start = (loop.start * rate).toLong()
            val end = (loop.end * rate).toLong()
            val fade = (LOOP_FADE_SECONDS * rate).toInt()
            // Seeking past the end leaves the loop; a loop too long to hold in memory plays through.
            if (end > start + 2 * fade && sound.startSeconds < loop.end && (end - start + fade) * input.channels <= MAX_LOOP_SAMPLES) main.reader.loop(start, end, fade)
        }
        val skip = (sound.startSeconds * rate).toLong()
        try {
            if (skip > 0 && main.reader.skip(skip) < skip) sourceDone = true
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
            processor.setParams(PitchTempoProcessor.semitonesToRatio(TrackSettings.pitch(song).toDouble()), TrackSettings.speed(song).toDouble())
            val songEq = TrackSettings.of(song)?.eq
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

    //? if > 1.8.9 {
    override fun close() {
    //?} else {
    /*fun close() {*/
    //?}
        closed = true
        main.close()
        blend?.close()
        blend = null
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
        orbit.process(samples, frames, TrackSettings.orbit(sound.track), sound.startSeconds + emittedFrames / rate.toDouble(), Hold(Focus.placeX, Focus.placeZ, Focus.placeWeight))
        muffle.lowPass(if (Efx.available) 0.0 else Focus.cutoffHz)
        muffle.process(samples, frames)
        for (i in 0 until frames * channels) consumer.accept(samples[i])
        if (startNanos == 0L) startNanos = System.nanoTime()
        emittedFrames += frames
        sound.bufferedUntilNanos = startNanos + (emittedFrames / rate.toDouble() * NANOS).toLong()
    }

    private fun pull(): FloatArray? {
        val b = blend
        if (b != null) return pullBlend(b)
        val until = framesUntilBlend()
        if (until <= 0 && begin()) return pull()
        return main.read(if (until in 1 until CHUNK_FRAMES) until.toInt() else CHUNK_FRAMES)
    }

    private fun pullBlend(b: Blend): FloatArray? {
        val want = minOf(CHUNK_FRAMES.toLong(), b.outgoingFrames).toInt()
        val outgoing = if (want > 0) main.read(want) else null
        val mixed = b.mix(outgoing, CHUNK_FRAMES)
        if (mixed == null || b.done) {
            end(b)
            return mixed
        }
        return mixed
    }

    private fun framesUntilBlend(): Long {
        if (song.seconds.isNaN()) return Long.MAX_VALUE
        val total = (song.seconds * rate).toLong()
        if (total - main.position < (ASK_AHEAD_SECONDS * rate).toLong()) ask()
        val p = plan ?: return Long.MAX_VALUE
        if (p.to == song || p.to == skipBlend) return Long.MAX_VALUE
        return (p.outStart * rate).roundToLong() - main.position
    }

    private fun ask() {
        val now = System.nanoTime()
        if (now - planAskedAt < ASK_EVERY_NS || !asking.compareAndSet(false, true)) return
        planAskedAt = now
        val playing = song
        mc.execute {
            plan = CuePlayer.mixPlan(playing)
            asking.set(false)
        }
    }

    private fun begin(): Boolean {
        val p = plan ?: return false
        if (p.to == song || p.to == skipBlend) return false
        val opened = try {
            open(p.to)
        } catch (e: IOException) {
            LOGGER.warn("Couldn't open {} to blend into", p.to.location, e)
            null
        }
        if (opened == null || maxOf(opened.format.channels, 2) != channels) {
            opened?.reader?.close()
            skipBlend = p.to
            return false
        }
        val reader = opened.reader
        reader.resample(opened.format.sampleRate / rate.toDouble())
        val skip = (p.inStart * rate).toLong()
        try {
            if (skip > 0) reader.skip(skip)
        } catch (e: IOException) {
            LOGGER.warn("Couldn't seek {} to {}s", p.to.location, p.inStart, e)
        }
        val overlapFrames = (p.length * rate).roundToLong() + (p.tail * rate).roundToLong()
        val feed = Feed(reader, opened.format.channels, channels, rate, p.ratio, (Transitions.GLIDE * rate).roundToLong())
        feed.hold(overlapFrames)
        val relative = Loudness.gain(p.to) / Loudness.gain(song).coerceAtLeast(MIN_GAIN)
        blend = Blend(p, channels, rate, feed, relative)
        handOverWhenHeard(song, p)
        return true
    }

    private fun handOverWhenHeard(from: Track, p: Plan) {
        val frames = emittedFrames + processor.available
        val heardAt = if (startNanos == 0L) System.nanoTime() else startNanos + (frames / rate * NANOS).toLong()
        val delay = maxOf(0L, heardAt - System.nanoTime())
        val gen = CuePlayer.playbackGen
        CompletableFuture.runAsync({
            mc.execute {
                if (!closed && CuePlayer.current == from && CuePlayer.playbackGen == gen) CuePlayer.blendedInto(p.to, p.inStart, p.ratio, p.length + p.tail)
            }
        }, CompletableFuture.delayedExecutor(delay, TimeUnit.NANOSECONDS))
    }

    private fun end(b: Blend) {
        val p = plan
        main.close()
        main = b.incoming
        blend = null
        if (p != null) {
            song = p.to
            sound.track = p.to
            level = Loudness.gain(p.to)
        }
        plan = null
        skipBlend = null
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger("cuemymusic")
        private const val ASK_AHEAD_SECONDS = 90
        private const val ASK_EVERY_NS = 500_000_000L
        private const val NANOS = 1e9
        private const val SAMPLE_BITS = 16
        private const val LEVEL_EASE = 0.08f
        private const val LOOP_FADE_SECONDS = 0.03
        private const val MAX_LOOP_SAMPLES = 44_100L * 2 * 360
        private const val MIN_GAIN = 0.05f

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

        /** The next song, ready to read, with the format it decodes to. */
        private class Opened(val reader: Reader, val format: AudioFormat)

        //? if > 1.8.9 {
        private fun open(track: Track): Opened {
            val downloaded = SongStore.file(track.location)
            val input = if (downloaded != null) FileInputStream(downloaded) else mc.resourceManager.open(MusicLibrary.file(track.location))
            val stream = try {
                JOrbisAudioStream(input)
            } catch (e: IOException) {
                input.close()
                throw e
            }
            return Opened(Reader(stream, stream.format.channels), stream.format)
        }
        //?} else {
        /*private fun open(track: Track): Opened? {
            val downloaded = SongStore.file(track.location)
            val codec = CodecJOrbis()
            val ready = if (downloaded != null) {
                codec.initialize(downloaded.toURI().toURL())
            } else {
                val input = runCatching { mc.resourceManager.getResource(MusicLibrary.file(track.location)) }.getOrNull()?.asStream() ?: return null
                codec.initialize(URL(null, "cuemymusic://blend", object : URLStreamHandler() {
                    override fun openConnection(u: URL): URLConnection = object : URLConnection(u) {
                        override fun connect() {}
                        override fun getInputStream() = input
                    }
                }))
            }
            val format = codec.audioFormat
            if (!ready || format == null || format.sampleSizeInBits != SAMPLE_BITS) {
                codec.cleanup()
                return null
            }
            return Opened(Reader(codec, format.channels), format)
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
        val file = sound?.let { SongStore.file(it.track.location) }
        if (!jorbis.initialize(if (file != null) file.toURI().toURL() else url)) return false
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
