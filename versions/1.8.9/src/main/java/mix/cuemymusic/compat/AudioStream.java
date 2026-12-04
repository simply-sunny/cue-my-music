package mix.cuemymusic.compat;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;

import javax.sound.sampled.AudioFormat;

/** Decoded audio, read a block at a time, as the newer game's sound streams. */
public interface AudioStream extends Closeable {
    AudioFormat getFormat();

    /** Up to {@code size} bytes of 16-bit little-endian samples, or null at the end. */
    ByteBuffer read(int size) throws IOException;

    @Override
    void close() throws IOException;
}
