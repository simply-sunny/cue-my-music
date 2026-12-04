package mix.cuemymusic;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.concurrent.LinkedBlockingQueue;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;

/**
 * Plays the audio it's sent on stdin, in a process of its own. A recording of
 * the game's window takes only the game process's audio, so songs played from
 * here are heard but not recorded.
 *
 * <p>stdin, big-endian:
 * <ul>
 * <li>{@code 'S'} rate (int), channels (int): the format of the audio after it.
 * <li>{@code 'D'} length (int), bytes: 16-bit little-endian PCM.
 * <li>{@code 'X'}: drop everything not yet played.
 * <li>{@code 'V'} volume (float): applied to audio as it's played.
 * <li>{@code 'O'} device (UTF): the output to play on, as the game names it without its prefix; empty for the system's default.
 * </ul>
 * It exits when stdin closes, which happens however the game exits.
 */
public final class OutsidePlayer {
    public static final int FORMAT = 'S';
    public static final int DATA = 'D';
    public static final int FLUSH = 'X';
    public static final int VOLUME = 'V';
    public static final int DEVICE = 'O';

    private record Chunk(long generation, AudioFormat format, byte[] data) {
    }

    private static final LinkedBlockingQueue<Chunk> QUEUE = new LinkedBlockingQueue<>();
    /** Goes up on every flush; audio from before it isn't played. */
    private static volatile long generation;
    private static volatile float volume = 1;
    private static volatile SourceDataLine line;
    private static volatile String device = "";
    /** Set when the device changes, so the line opens again on the new one. */
    private static volatile boolean reopen;

    private OutsidePlayer() {
    }

    public static void main(String[] args) throws IOException {
        Thread player = new Thread(OutsidePlayer::play, "outside-player");
        player.setDaemon(true);
        player.start();
        DataInputStream in = new DataInputStream(new BufferedInputStream(System.in, 1 << 16));
        AudioFormat format = null;
        try {
            while (true) {
                int op = in.read();
                if (op < 0) break;
                switch (op) {
                    case FORMAT -> format = new AudioFormat(in.readInt(), 16, in.readInt(), true, false);
                    case DATA -> {
                        byte[] data = new byte[in.readInt()];
                        in.readFully(data);
                        if (format != null) QUEUE.add(new Chunk(generation, format, data));
                    }
                    case FLUSH -> {
                        generation++;
                        QUEUE.clear();
                        SourceDataLine l = line;
                        if (l != null) l.flush();
                    }
                    case VOLUME -> volume = in.readFloat();
                    case DEVICE -> {
                        String d = in.readUTF();
                        if (!d.equals(device)) {
                            device = d;
                            reopen = true;
                        }
                    }
                    default -> throw new IOException("unknown command " + op);
                }
            }
        } catch (EOFException ignored) {
            // The game is gone.
        }
        System.exit(0);
    }

    private static void play() {
        AudioFormat open = null;
        try {
            while (true) {
                Chunk c = QUEUE.take();
                if (c.generation() != generation) continue;
                byte[] data = c.data();
                scale(data, volume);
                int step = c.format().getFrameSize() * 512;
                for (int i = 0; i < data.length && c.generation() == generation; i += step) {
                    // A new device takes over mid-chunk, so the switch is heard at once.
                    if (open == null || reopen || !c.format().matches(open)) {
                        reopen = false;
                        if (line != null) line.close();
                        line = open(c.format());
                        open = c.format();
                    }
                    line.write(data, i, Math.min(step, data.length - i));
                }
            }
        } catch (InterruptedException | LineUnavailableException | IllegalArgumentException e) {
            System.err.println("outside player stopped: " + e);
            System.exit(1);
        }
    }

    /** A line on the device asked for, or the system's default where it isn't there. */
    private static SourceDataLine open(AudioFormat format) throws LineUnavailableException {
        SourceDataLine l = null;
        String d = device;
        if (!d.isEmpty()) {
            for (Mixer.Info info : AudioSystem.getMixerInfo()) {
                if (!info.getName().equals(d)) continue;
                try {
                    l = AudioSystem.getSourceDataLine(format, info);
                    break;
                } catch (IllegalArgumentException e) {
                    // The device's input or its port, which share its name.
                }
            }
        }
        if (l == null) l = AudioSystem.getSourceDataLine(format);
        // A tenth of a second: short enough that a flush or a volume change is heard at once.
        l.open(format, (int) (format.getFrameRate() / 10) * format.getFrameSize());
        l.start();
        return l;
    }

    private static void scale(byte[] pcm, float gain) {
        if (gain >= 0.999f) return;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int v = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            v = Math.round(v * gain);
            pcm[i] = (byte) v;
            pcm[i + 1] = (byte) (v >> 8);
        }
    }
}
