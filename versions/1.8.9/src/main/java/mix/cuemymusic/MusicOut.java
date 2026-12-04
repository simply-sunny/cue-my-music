package mix.cuemymusic;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.SoundCategory;

import mix.cuemymusic.compat.AudioStream;
import mix.cuemymusic.compat.FloatSampleSource;
import mix.cuemymusic.library.MusicLibrary;

/**
 * Plays the player's songs in 1.8.9, in place of the game's sound system, which can't run their
 * effects: each song is decoded, run through {@link CueStream} and written to its own audio line,
 * on its own thread, at the music and master volume. Closing the stream, at the end of the song
 * or when it's stopped, tells the player, just as the newer game's sound engine does.
 */
final class MusicOut {
    private static final Logger LOG = LoggerFactory.getLogger("cuemymusic");
    /** How far ahead audio is written: short, so changes and seeks are heard soon. */
    private static final double BUFFER_SECONDS = 0.25;

    private static final Map<TrackSoundInstance, Playing> PLAYING = new ConcurrentHashMap<>();

    private MusicOut() {
    }

    private static final class Playing extends Thread {
        final TrackSoundInstance instance;
        volatile boolean stopped;
        volatile SourceDataLine line;

        Playing(TrackSoundInstance instance) {
            super("Cue My Music audio");
            setDaemon(true);
            this.instance = instance;
        }

        @Override
        public void run() {
            AudioStream stream = null;
            try {
                byte[] data;
                try (var in = Minecraft.getInstance().getResourceManager().getResource(MusicLibrary.file(instance.track()).mc()).asStream()) {
                    data = in.readAllBytes();
                }
                if (stopped) return;
                stream = CueStream.wrap(new OggSource(data), MusicLibrary.file(instance.track()), instance.startSeconds(), instance);
                AudioFormat f = stream.getFormat();
                int frame = f.getChannels() * 2;
                SourceDataLine out = Devices.line(f);
                out.open(f, Math.max(4096, (int) (f.getSampleRate() * BUFFER_SECONDS) * frame));
                line = out;
                if (stopped) return;
                out.start();
                FloatSampleSource floats = (FloatSampleSource) stream;
                Pcm pcm = new Pcm();
                while (!stopped) {
                    pcm.size = 0;
                    if (!floats.readChunk(pcm)) break;
                    pcm.write(out, gain(instance));
                }
                if (!stopped) out.drain();
            } catch (IOException | LineUnavailableException | RuntimeException e) {
                if (!stopped) LOG.warn("Couldn't play {}", instance.track(), e);
            } finally {
                SourceDataLine out = line;
                if (out != null) {
                    out.stop();
                    out.flush();
                    out.close();
                }
                if (stream != null) {
                    try {
                        stream.close();
                    } catch (IOException ignored) {
                    }
                }
                PLAYING.remove(instance, this);
            }
        }
    }

    /** Samples converted to 16-bit, scaled as they go. */
    private static final class Pcm implements it.unimi.dsi.fastutil.floats.FloatConsumer {
        float[] samples = new float[8192];
        int size;
        byte[] bytes = new byte[16384];

        @Override
        public void accept(float v) {
            if (size == samples.length) samples = java.util.Arrays.copyOf(samples, size * 2);
            samples[size++] = v;
        }

        void write(SourceDataLine out, float gain) {
            if (bytes.length < size * 2) bytes = new byte[size * 2];
            for (int i = 0; i < size; i++) {
                int v = Math.round(Math.clamp(samples[i] * gain, -1f, 1f) * 32767);
                bytes[i * 2] = (byte) v;
                bytes[i * 2 + 1] = (byte) (v >> 8);
            }
            out.write(bytes, 0, size * 2);
        }
    }

    /** The volume the song plays at now: its own, faded, under the music and master sliders. */
    private static float gain(TrackSoundInstance instance) {
        return instance.getVolume() * musicVolume();
    }

    /** The music slider times the master slider, as the game sets music's volume. */
    static float musicVolume() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return 1;
        return mc.options.getSoundCategoryVolume(SoundCategory.MUSIC) * mc.options.getSoundCategoryVolume(SoundCategory.MASTER);
    }

    /** Starts {@code instance}. Its stream reports to the player when it starts and when it closes. */
    static void play(TrackSoundInstance instance) {
        Playing p = new Playing(instance);
        PLAYING.put(instance, p);
        p.start();
    }

    /** True while {@code instance} is starting or playing. */
    static boolean isActive(TrackSoundInstance instance) {
        return instance != null && PLAYING.containsKey(instance);
    }

    static void stop(TrackSoundInstance instance) {
        if (instance == null) return;
        Playing p = PLAYING.get(instance);
        if (p == null) return;
        p.stopped = true;
        SourceDataLine out = p.line;
        // Drops what's waiting to play, so it goes quiet at once.
        if (out != null) out.flush();
    }

    static void stopAll() {
        for (TrackSoundInstance i : PLAYING.keySet()) stop(i);
    }
}
