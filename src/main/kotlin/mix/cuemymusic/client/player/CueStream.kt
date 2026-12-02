package mix.cuemymusic.client.player

import it.unimi.dsi.fastutil.floats.FloatConsumer
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.dsp.Biquad
import mix.cuemymusic.client.dsp.Equalizer
import mix.cuemymusic.client.dsp.PitchTempoProcessor
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Track
import net.minecraft.client.Minecraft
import net.minecraft.client.sounds.AudioStream
import net.minecraft.client.sounds.FloatSampleSource
import net.minecraft.client.sounds.JOrbisAudioStream
import org.slf4j.LoggerFactory
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import kotlin.math.roundToLong

class CueStream private constructor(source: AudioStream, private val sound: TrackSound) : FloatSampleSource {
    private val format: AudioFormat = source.format
    private val channels = format.channels
    private val rate = format.sampleRate
    private val processor = PitchTempoProcessor(channels, rate)
    private val eq = Equalizer(channels, rate.toDouble())
    private val muffle = Biquad(channels, rate.toDouble())
    private val out = FloatArray(CHUNK_FRAMES * channels)
    private var main = Feed(Reader(source, channels), channels, rate, 1.0, 0)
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
        val skip = (sound.startSeconds * rate).toLong()
        try {
            if (skip > 0 && main.reader.skip(skip) < skip) sourceDone = true
        } catch (e: IOException) {
            LOGGER.warn("Couldn't seek {} to {}s", sound.track.location, sound.startSeconds, e)
        }
    }

    override fun getFormat(): AudioFormat = format

    override fun readChunk(consumer: FloatConsumer): Boolean {
        while (true) {
            processor.setParams(PitchTempoProcessor.semitonesToRatio(TrackSettings.pitch(song).toDouble()), TrackSettings.speed(song).toDouble())
            eq.setGains(TrackSettings.eq(song))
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
        Minecraft.getInstance().execute {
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
        if (opened == null || opened.format.sampleRate != rate || opened.format.channels != channels) {
            opened?.close()
            skipBlend = p.to
            return false
        }
        val reader = Reader(opened, channels)
        val skip = (p.inStart * rate).toLong()
        try {
            if (skip > 0) reader.skip(skip)
        } catch (e: IOException) {
            LOGGER.warn("Couldn't seek {} to {}s", p.to.location, p.inStart, e)
        }
        val overlapFrames = (p.length * rate).roundToLong() + (p.tail * rate).roundToLong()
        val feed = Feed(reader, channels, rate, p.ratio, (Transitions.GLIDE * rate).roundToLong())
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
        val client = Minecraft.getInstance()
        CompletableFuture.runAsync({
            if (!closed && CuePlayer.current == from) CuePlayer.blendedInto(p.to, p.inStart, p.ratio, p.length + p.tail)
        }, CompletableFuture.delayedExecutor(delay, TimeUnit.NANOSECONDS, client))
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
        private const val MIN_GAIN = 0.05f

        @JvmStatic
        fun wrap(stream: AudioStream, sound: TrackSound): AudioStream {
            val f = stream.format
            if (f.sampleSizeInBits != SAMPLE_BITS || f.encoding != AudioFormat.Encoding.PCM_SIGNED || f.isBigEndian) {
                LOGGER.warn("Not processing {}: unsupported format {}", sound.track.location, f)
                return stream
            }
            return CueStream(stream, sound)
        }

        private fun open(track: Track): FloatSampleSource {
            val input = Minecraft.getInstance().resourceManager.open(MusicLibrary.file(track.location))
            return try {
                JOrbisAudioStream(input)
            } catch (e: IOException) {
                input.close()
                throw e
            }
        }
    }
}
