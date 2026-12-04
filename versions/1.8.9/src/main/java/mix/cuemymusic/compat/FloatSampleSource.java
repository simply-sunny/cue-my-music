package mix.cuemymusic.compat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.floats.FloatConsumer;

/** Audio handed out as interleaved samples from -1 to 1, a chunk at a time. */
public interface FloatSampleSource extends AudioStream {
    /** Hands the next chunk to {@code consumer}. False at the end. */
    boolean readChunk(FloatConsumer consumer) throws IOException;

    @Override
    default ByteBuffer read(int size) throws IOException {
        FloatArrayList samples = new FloatArrayList();
        while (samples.size() * 2 < size) {
            if (!readChunk(samples::add)) break;
        }
        if (samples.isEmpty()) return null;
        ByteBuffer out = ByteBuffer.allocate(samples.size() * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < samples.size(); i++) out.putShort((short) Math.round(Math.clamp(samples.getFloat(i), -1f, 1f) * 32767));
        out.flip();
        return out;
    }
}
