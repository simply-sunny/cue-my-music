package mix.cuemymusic;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Arrays;

import javax.sound.sampled.AudioFormat;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.FloatSampleSource;
import net.minecraft.resources.Identifier;

import mix.cuemymusic.dsp.Equalizer;
import mix.cuemymusic.dsp.PitchTempoProcessor;
import mix.cuemymusic.library.MusicLibrary;
import mix.cuemymusic.library.Track;

/**
 * Wraps a streamed music track: skips to its start offset, then runs it
 * through {@link PitchTempoProcessor} and {@link Equalizer}, reading the
 * settings on every chunk so changes apply to the playing track.
 *
 * <p>The game decodes a few seconds ahead, so a change is heard only once
 * the audio already handed over has played. Each stream notes the frame a
 * change starts at, so the player can show when it will be heard.
 *
 * <p>Songs on an add-on's page can be automixed: brought to the same
 * loudness, and blended into the next one with a transition, which this
 * stream then carries on playing. Any other song played through the player
 * crossfades into the next the same way, over a few seconds. Songs on an
 * add-on's page can also be played outside the game ({@link OutsideAudio}),
 * so the game itself plays silence in their place.
 */
public final class CueStream implements FloatSampleSource {
    private static final Logger LOG = LoggerFactory.getLogger("cuemymusic");
    private static final int CHUNK_FRAMES = 2048;
    /** The music stream that's playing, or null. */
    private static volatile CueStream active;

    /** The settings that shape the sound. Equal when they sound the same. */
    public record Params(double pitch, double tempo, double[] eq) {
        public static Params now() {
            CueConfig cfg = CueConfig.INSTANCE;
            return new Params(cfg.pitchRatio(), cfg.tempo(), cfg.activeEq());
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Params p && pitch == p.pitch && tempo == p.tempo && Arrays.equals(eq, p.eq);
        }

        @Override
        public int hashCode() {
            return Double.hashCode(pitch) * 31 + Double.hashCode(tempo) * 17 + Arrays.hashCode(eq);
        }
    }

    private record Change(long frame, Params params) {
    }

    private Reader source;
    private final AudioFormat format;
    private final int channels;
    private final long id = CuePlayer.nextStreamId();
    private final PitchTempoProcessor processor;
    private final Equalizer eq;
    private final float[] out = new float[CHUNK_FRAMES * 8];
    private boolean sourceDone;
    private boolean flushed;
    private boolean closed;
    private final float rate;
    /** When the first audio was handed over, which is about when it started playing; 0 before that. */
    private volatile long startNanos;
    private volatile long emittedFrames;
    private Params applied;
    /** The latest settings changes, oldest first, with the frame each starts at. */
    private final ArrayDeque<Change> changes = new ArrayDeque<>();
    /** Played by {@link OutsideAudio}; the game gets silence. */
    private final boolean outside;

    // Automix. The song playing, its profile (null if it isn't automixed), gain, and how far into it the source is.
    private Track song;
    private Automix.Profile profile;
    private double gain = 1;
    private long songFrame;
    // The song being blended in, while a transition runs.
    private Reader next;
    private Track nextSong;
    private Automix.Profile nextProfile;
    private long nextFrame;
    /** A next song that couldn't be opened or doesn't match this stream's format, so it isn't tried again. */
    private Track noBlend;
    private Automix.Blend blend;
    private boolean handedOver;
    /** Set from the client thread: jump to where the transition into the next song starts. */
    private volatile boolean skipAsked;
    /** A skip asked for here that couldn't blend: the player cuts to the next song instead. */
    private static volatile boolean skipFailed;

    /** Wraps a 16-bit PCM music stream; anything else is returned as is. */
    public static AudioStream wrap(AudioStream stream, Identifier sound, double startSeconds, SoundInstance instance) {
        AudioFormat f = stream.getFormat();
        if (f.getSampleSizeInBits() != 16 || f.getEncoding() != AudioFormat.Encoding.PCM_SIGNED || f.isBigEndian()) {
            LOG.warn("Not processing {}: unsupported format {}", sound, f);
            return stream;
        }
        return new CueStream(stream, sound, startSeconds, instance);
    }

    /** Seconds the next stream to start fades in over; 0 for none. */
    private static volatile double pendingFadeIn;
    private long fadeInFrames;
    private long fadedFrames;

    /**
     * Skips with a transition: the playing song jumps to where its transition
     * into the next starts, and blends into it just as it would have at its end.
     * False if there's nothing to blend into or a transition is already under
     * way; then skip as usual.
     */
    static boolean skipWithTransition() {
        CueStream s = active;
        if (s == null || s.next != null || s.skipAsked || s.nextPlan() == null) return false;
        s.skipAsked = true;
        return true;
    }

    /** The song a transition is blending into before it takes over as the one playing, or null. */
    static Track blendingInto() {
        CueStream s = active;
        return s != null && s.next != null && !s.handedOver ? s.nextSong : null;
    }

    /** True once, after a skip with a transition turned out not to be able to blend. */
    static boolean takeSkipFailed() {
        boolean failed = skipFailed;
        skipFailed = false;
        return failed;
    }

    /** Makes the next stream to start fade in over {@code seconds}, as after a dimension change. */
    static void fadeInNext(double seconds) {
        pendingFadeIn = seconds;
    }

    private CueStream(AudioStream source, Identifier sound, double startSeconds, SoundInstance instance) {
        this.source = new Reader(source);
        this.format = source.getFormat();
        this.channels = format.getChannels();
        this.rate = format.getSampleRate();
        fadeInFrames = (long) (pendingFadeIn * rate);
        pendingFadeIn = 0;
        this.processor = new PitchTempoProcessor(channels, format.getSampleRate());
        this.eq = new Equalizer(channels, format.getSampleRate());
        Identifier track = sound.withPath(p -> p.replaceFirst("^sounds/", "").replaceFirst("\\.ogg$", ""));
        song = MusicLibrary.get(track);
        if (AutomixProfiles.applies(song)) {
            profile = AutomixProfiles.get(song);
            if (profile != null) gain = profile.gain();
        }

        // Decode and drop everything before the start offset. Runs on the stream-loading thread.
        long skip = (long) (startSeconds * format.getSampleRate());
        try {
            long skipped = this.source.skip(skip);
            songFrame = skipped;
            if (skipped < skip) sourceDone = true;
        } catch (IOException e) {
            LOG.warn("Couldn't seek {} to {}s", sound, startSeconds, e);
        }
        outside = playsOutside(song) && OutsideAudio.begin(id, (int) rate, channels);
        if (CuePlayer.INSTANCE.streamStarted(id, track, startSeconds, instance)) active = this;
    }

    /** The settings being heard right now, or null with no music playing. */
    public static Params heard() {
        CueStream s = active;
        if (s == null || s.startNanos == 0) return null;
        long playing = (long) ((System.nanoTime() - s.startNanos) / 1e9 * s.rate);
        synchronized (s.changes) {
            Params heard = null;
            for (Change c : s.changes) {
                if (c.frame() > playing) break;
                heard = c.params();
            }
            return heard;
        }
    }

    /**
     * When {@code target} will be heard, as {@link System#nanoTime}: after the
     * audio decoded before it. 0 if it already is, or no music is playing.
     */
    public static long audibleAt(Params target) {
        CueStream s = active;
        if (s == null || s.startNanos == 0) return 0;
        long frame;
        synchronized (s.changes) {
            Change last = s.changes.peekLast();
            // Not read yet: it starts right after what's been handed over so far.
            frame = last != null && last.params().equals(target) ? last.frame() : s.emittedFrames;
        }
        long at = s.startNanos + (long) (frame / (double) s.rate * 1e9);
        return at > System.nanoTime() ? at : 0;
    }

    @Override
    public AudioFormat getFormat() {
        return format;
    }

    @Override
    public boolean readChunk(FloatConsumer consumer) throws IOException {
        while (true) {
            Params p = Params.now();
            if (!p.equals(applied)) {
                applied = p;
                synchronized (changes) {
                    changes.addLast(new Change(emittedFrames, p));
                    if (changes.size() > 16) changes.removeFirst();
                }
            }
            processor.setParams(p.pitch(), p.tempo());
            eq.setGains(p.eq());

            if (processor.available() > 0) {
                int frames = processor.take(out, 0, CHUNK_FRAMES);
                emit(consumer, out, frames);
                return true;
            }
            if (sourceDone) {
                if (flushed) return false;
                processor.finish();
                flushed = true;
                continue;
            }

            float[] chunk = pull();
            if (chunk == null) {
                sourceDone = true;
                continue;
            }
            int frames = chunk.length / channels;
            if (processor.isIdentity() && processor.isEmpty()) {
                emit(consumer, chunk, frames);
                return true;
            }
            processor.put(chunk, 0, frames);
        }
    }

    private void emit(FloatConsumer consumer, float[] samples, int frames) {
        eq.process(samples, 0, frames);
        for (int f = 0; f < frames && fadedFrames < fadeInFrames; f++, fadedFrames++) {
            double s = Math.sin(Math.PI / 2 * fadedFrames / fadeInFrames);
            for (int c = 0; c < channels; c++) samples[f * channels + c] *= (float) (s * s);
        }
        if (outside) {
            OutsideAudio.play(id, samples, frames * channels);
            for (int i = 0; i < frames * channels; i++) consumer.accept(0);
        } else {
            for (int i = 0; i < frames * channels; i++) consumer.accept(samples[i]);
        }
        if (startNanos == 0) startNanos = System.nanoTime();
        emittedFrames += frames;
    }

    /**
     * The next block of interleaved samples, or null at the end. Automixed
     * songs come out at their gain, and blend into the next song as its
     * transition says (see {@link Automix.Blend}).
     */
    private float[] pull() throws IOException {
        if (next == null) {
            boolean skipping = skipAsked;
            if (skipping) {
                skipAsked = false;
                Automix.Plan plan = nextPlan();
                if (plan == null) {
                    skipFailed = true;
                    skipping = false;
                } else if (plan.fadeStart() > songFrame) {
                    // Straight to where the transition starts, as if the song had played to there.
                    source.skip(plan.fadeStart() - songFrame);
                    songFrame = source.position();
                    long heardAt = startNanos == 0 ? System.nanoTime() : startNanos + (long) (emittedFrames / (double) rate * 1e9);
                    CuePlayer.INSTANCE.jumped(id, songFrame / (double) rate, heardAt);
                }
            }
            long start = startOfFade();
            if (songFrame >= start) {
                beginFade(nextPlan());
                if (skipping && next == null) skipFailed = true;
            }
            else if (start - songFrame < CHUNK_FRAMES) {
                // Stops exactly where the transition starts.
                return plain((int) (start - songFrame));
            }
        }
        if (next == null) return plain(CHUNK_FRAMES);
        // Both songs, frame for frame: exactly as many from each, so neither skips or stalls.
        float[] a = source.read(CHUNK_FRAMES);
        float[] b = next.read(CHUNK_FRAMES);
        float[] mixed = new float[CHUNK_FRAMES * channels];
        blend.process(a, b, mixed, CHUNK_FRAMES);
        songFrame = source.position();
        nextFrame = next.position();
        // The next song takes over as the one playing at the middle of the transition.
        if (blend.progress() >= 0.5) handOver();
        if (blend.done() || (a == null && b == null)) endFade();
        return mixed;
    }

    /** Up to {@code frames} of the playing song alone, at its gain. */
    private float[] plain(int frames) throws IOException {
        float[] chunk = source.read(frames);
        if (chunk == null) return null;
        songFrame = source.position();
        if (gain != 1) {
            for (int i = 0; i < chunk.length; i++) chunk[i] *= (float) gain;
        }
        return chunk;
    }

    /** True if {@code track} plays outside the game, when a stream starts with it. */
    private static boolean playsOutside(Track track) {
        return track != null && CueConfig.INSTANCE.keepOutOfRecordings && !MusicLibrary.isGameMusic(track);
    }

    /**
     * The plan for blending into the song after this one, or null if there's
     * nothing to blend into: its transition when both songs are automixed,
     * otherwise a plain crossfade. Songs that play in different places (in the
     * game, or outside it) don't blend, since the next one would play where
     * this one does.
     */
    private Automix.Plan nextPlan() {
        Track n = CuePlayer.INSTANCE.automixNext();
        if (song == null || n == null || n.equals(song) || n.equals(noBlend) || playsOutside(n) != playsOutside(song)) return null;
        Automix.Profile p = AutomixProfiles.applies(n) ? AutomixProfiles.get(n) : null;
        if (profile != null && profile.blendsWith(p)) {
            return Automix.plan(profile, p, CueConfig.INSTANCE.transition(song.location().toString(), n.location().toString()));
        }
        int seconds = CueConfig.INSTANCE.crossfadeSeconds;
        if (seconds <= 0) return null;
        long start = profile != null ? profile.start() : 0;
        long end = profile != null ? profile.end() : Double.isNaN(song.seconds()) ? -1 : Math.round(song.seconds() * rate);
        if (end <= start) return null;
        return Automix.crossfade(rate, start, end, p != null ? p.start() : 0, seconds);
    }

    /** The frame of the playing song where the transition into the next starts, or never. */
    private long startOfFade() {
        Automix.Plan plan = nextPlan();
        return plan == null ? Long.MAX_VALUE : plan.fadeStart();
    }

    private void beginFade(Automix.Plan plan) {
        if (plan == null) return;
        Track n = CuePlayer.INSTANCE.automixNext();
        Automix.Profile p = AutomixProfiles.applies(n) ? AutomixProfiles.get(n) : null;
        try {
            FloatSampleSource s = AutomixProfiles.open(n.location());
            AudioFormat f = s.getFormat();
            // Both songs are read frame for frame, so they must match.
            if (f.getSampleRate() != rate || f.getChannels() != channels) {
                s.close();
                noBlend = n;
                return;
            }
            next = new Reader(s);
            nextFrame = plan.enterAt() > 0 ? next.skip(plan.enterAt()) : 0;
            // Beatmatched: it plays at the first song's tempo until the transition is over.
            if (plan.stretch() != 1) next.stretch(plan.stretch(), rate);
            // Dropped in on a bar after its start (a scratch out): silent until then.
            if (plan.enterAt() < 0) next.silence(Math.round(-plan.enterAt() / plan.stretch()));
        } catch (IOException | RuntimeException e) {
            LOG.warn("Couldn't open {} to blend into", n.location(), e);
            next = null;
            noBlend = n;
            return;
        }
        nextSong = n;
        nextProfile = p;
        long loop = profile != null ? Automix.loopFrames(profile, plan.fadeFrames()) : 0;
        blend = new Automix.Blend(plan, channels, rate, gain, p != null ? p.gain() : 1, profile != null ? profile.bpm() : 0, loop);
        handedOver = false;
    }

    /** Tells the player the song blended in is the one playing now, as of when this audio is heard. */
    private void handOver() {
        if (handedOver) return;
        handedOver = true;
        long heardAt = startNanos == 0 ? System.nanoTime() : startNanos + (long) (emittedFrames / (double) rate * 1e9);
        CuePlayer.INSTANCE.automixed(id, nextSong, nextFrame / (double) rate, heardAt);
    }

    /** The fade is over: the song blended in is now the one playing. */
    private void endFade() throws IOException {
        handOver();
        source.close();
        source = next;
        // Back to its own speed, gently, now the first song is gone.
        source.glideHome((long) (Automix.GLIDE_SECONDS * rate));
        song = nextSong;
        profile = nextProfile;
        gain = profile != null ? profile.gain() : 1;
        songFrame = nextFrame;
        next = null;
        nextSong = null;
        nextProfile = null;
        blend = null;
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            if (active == this) active = null;
            if (outside) OutsideAudio.end(id);
            CuePlayer.INSTANCE.streamClosed(id);
        }
        source.close();
        if (next != null) next.close();
    }

    /**
     * A decoder that hands out exactly the number of frames asked for, at the
     * song's own speed, or sped up or slowed down without changing its pitch
     * while it's beatmatched.
     */
    private static final class Reader {
        private final AudioStream source;
        private final int channels;
        private final Automix.FrameReader frames;
        /** Set while the song is beatmatched, and dropped once it's back at its own speed and drained. */
        private PitchTempoProcessor stretcher;
        /** Back at speed 1: what's left in the stretcher plays out, then the song is read straight again. */
        private boolean draining;
        private double speed = 1;
        // Gliding back to speed 1: from what speed, over how many frames, and how many have gone.
        private double glideFrom = 1;
        private long glideFrames, glided;
        /** How far into the song, in its own frames. */
        private double position;
        /** Frames of silence still to play before the song starts. */
        private long silence;
        private boolean finished;

        Reader(AudioStream source) {
            this.source = source;
            this.channels = source.getFormat().getChannels();
            this.frames = new Automix.FrameReader(this::decode, channels);
        }

        /** Plays from here at {@code speed} (1.04 is 4% faster), until {@link #glideHome}. */
        void stretch(double speed, float rate) {
            if (stretcher == null) stretcher = new PitchTempoProcessor(channels, rate);
            this.speed = speed;
            glideFrames = 0;
            stretcher.setParams(1, speed);
        }

        /** Eases back to the song's own speed over {@code over} frames. */
        void glideHome(long over) {
            if (speed == 1) return;
            glideFrom = speed;
            glideFrames = Math.max(1, over);
            glided = 0;
        }

        long position() {
            return Math.round(position);
        }

        /** Plays {@code frames} frames of silence before the song. */
        void silence(long frames) {
            silence = Math.max(0, frames);
        }

        /** {@code count} frames, fewer only at the end, or null at the end. */
        float[] read(int count) throws IOException {
            if (silence > 0) {
                int k = (int) Math.min(count, silence);
                silence -= k;
                float[] rest = k < count ? read(count - k) : null;
                float[] out = new float[k * channels + (rest == null ? 0 : rest.length)];
                if (rest != null) System.arraycopy(rest, 0, out, k * channels, rest.length);
                return out;
            }
            if (stretcher == null) return direct(count);
            if (glideFrames > 0) {
                glided = Math.min(glideFrames, glided + count);
                double f = glided / (double) glideFrames;
                speed = glided >= glideFrames ? 1 : glideFrom + (1 - glideFrom) * (0.5 - 0.5 * Math.cos(Math.PI * f));
                stretcher.setParams(1, speed);
                if (speed == 1) {
                    glideFrames = 0;
                    // Nothing more goes in: what's buffered comes out, and the song carries on from the decoder.
                    if (!finished) {
                        stretcher.finish();
                        draining = true;
                    }
                }
            }
            if (draining) {
                int k = Math.min(count, stretcher.available());
                float[] head = new float[k * channels];
                stretcher.take(head, 0, k);
                position += k;
                if (stretcher.available() == 0) {
                    stretcher = null;
                    draining = false;
                }
                if (k == count) return head;
                float[] rest = direct(count - k);
                if (rest == null) return k == 0 ? null : head;
                float[] out = Arrays.copyOf(head, head.length + rest.length);
                System.arraycopy(rest, 0, out, head.length, rest.length);
                return out;
            }
            while (stretcher.available() < count && !finished) {
                float[] in = frames.read(CHUNK_FRAMES);
                if (in == null) {
                    stretcher.finish();
                    finished = true;
                } else {
                    stretcher.put(in, 0, in.length / channels);
                }
            }
            int n = Math.min(count, stretcher.available());
            if (n == 0) return null;
            float[] out = new float[n * channels];
            stretcher.take(out, 0, n);
            position += n * speed;
            return out;
        }

        private float[] direct(int count) throws IOException {
            float[] out = frames.read(count);
            if (out != null) position += out.length / channels;
            return out;
        }

        /** Drops {@code count} frames. Returns how many there were. */
        long skip(long count) throws IOException {
            long n = frames.skip(count);
            position += n;
            return n;
        }

        private float[] decode() throws IOException {
            if (source instanceof FloatSampleSource floats) {
                Collector c = new Collector();
                while (c.size == 0) {
                    if (!floats.readChunk(c)) break;
                }
                return c.size == 0 ? null : Arrays.copyOf(c.data, c.size - c.size % channels);
            }
            ByteBuffer bytes = source.read(CHUNK_FRAMES * channels * 2);
            if (bytes == null || bytes.remaining() < channels * 2) return null;
            bytes.order(ByteOrder.LITTLE_ENDIAN);
            float[] samples = new float[bytes.remaining() / 2 / channels * channels];
            for (int i = 0; i < samples.length; i++) samples[i] = bytes.getShort() / 32768f;
            return samples;
        }

        void close() throws IOException {
            source.close();
        }
    }

    private static final class Collector implements FloatConsumer {
        float[] data = new float[CHUNK_FRAMES * 2];
        int size;

        @Override
        public void accept(float v) {
            if (size == data.length) data = Arrays.copyOf(data, size * 2);
            data[size++] = v;
        }
    }
}
