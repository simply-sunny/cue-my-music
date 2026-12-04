package mix.cuemymusic;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import javax.sound.sampled.AudioFormat;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;
import it.unimi.dsi.fastutil.floats.FloatConsumer;

import mix.cuemymusic.compat.FloatSampleSource;

/**
 * An Ogg Vorbis file decoded with JOrbis, which 1.8.9 ships for its own sounds. The whole file is
 * read first, so a resource reload that closes its pack can't cut the song off.
 */
final class OggSource implements FloatSampleSource {
    private static final int READ = 8192;

    private final InputStream in;
    private final SyncState sync = new SyncState();
    private final StreamState stream = new StreamState();
    private final Page page = new Page();
    private final Packet packet = new Packet();
    private final Info info = new Info();
    private final Comment comment = new Comment();
    private final DspState dsp = new DspState();
    private final Block block = new Block(dsp);
    private final AudioFormat format;
    private final float[][][] pcm = new float[1][][];
    private int[] index;
    private boolean eof;

    OggSource(byte[] data) throws IOException {
        this.in = new ByteArrayInputStream(data);
        sync.init();
        if (!nextPage()) throw new IOException("Not an Ogg file");
        stream.init(page.serialno());
        info.init();
        comment.init();
        if (stream.pagein(page) < 0 || stream.packetout(packet) != 1 || info.synthesis_headerin(comment, packet) < 0) {
            throw new IOException("Not Vorbis audio");
        }
        // The comment and codebook headers.
        for (int headers = 0; headers < 2; ) {
            int r = stream.packetout(packet);
            if (r == 1) {
                if (info.synthesis_headerin(comment, packet) < 0) throw new IOException("Broken Vorbis header");
                headers++;
            } else if (r == 0) {
                if (!nextPage()) throw new IOException("Vorbis headers cut short");
                stream.pagein(page);
            } else {
                throw new IOException("Broken Vorbis header");
            }
        }
        dsp.synthesis_init(info);
        block.init(dsp);
        index = new int[info.channels];
        format = new AudioFormat(info.rate, 16, info.channels, true, false);
    }

    static OggSource read(InputStream in) throws IOException {
        try (InputStream i = in) {
            return new OggSource(i.readAllBytes());
        }
    }

    /** The next page of the file, reading more of it as needed. False at the end. */
    private boolean nextPage() throws IOException {
        while (true) {
            int r = sync.pageout(page);
            if (r == 1) return true;
            if (r < 0) continue;
            if (eof) return false;
            int at = sync.buffer(READ);
            int n = in.read(sync.data, at, READ);
            if (n <= 0) {
                eof = true;
                sync.wrote(0);
            } else {
                sync.wrote(n);
            }
        }
    }

    @Override
    public AudioFormat getFormat() {
        return format;
    }

    @Override
    public boolean readChunk(FloatConsumer consumer) throws IOException {
        while (true) {
            int samples = dsp.synthesis_pcmout(pcm, index);
            if (samples > 0) {
                float[][] channels = pcm[0];
                int n = info.channels;
                for (int i = 0; i < samples; i++) {
                    for (int c = 0; c < n; c++) consumer.accept(channels[c][index[c] + i]);
                }
                dsp.synthesis_read(samples);
                return true;
            }
            int r = stream.packetout(packet);
            if (r == 1) {
                if (block.synthesis(packet) == 0) dsp.synthesis_blockin(block);
            } else if (r == 0) {
                if (page.eos() != 0 || !nextPage()) return false;
                stream.pagein(page);
            }
            // A hole in the data (r < 0): carry on from the next packet.
        }
    }

    @Override
    public void close() {
        stream.clear();
        block.clear();
        dsp.clear();
        info.clear();
        sync.clear();
    }
}
