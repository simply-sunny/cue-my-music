package mix.cuemymusic.client.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OggDurationTest {
    @Test
    fun streamMatchesArrayOnMultiPageOgg() {
        val ogg = buildOgg(sampleRate = 44100, pageBodies = listOf(vorbisIdHeader(44100) to 0L, ByteArray(1024) to 22050L, ByteArray(9000) to 441000L))
        val expected = 10.0
        assertEquals(expected, OggDuration.seconds(ogg), 1e-6)
        assertEquals(expected, OggDuration.seconds(ByteArrayInputStream(ogg)), 1e-6)
    }

    @Test
    fun streamIgnoresFakeOggSInsideAudioPayload() {
        val fakeHeader = ByteArray(256)
        "OggS".toByteArray().copyInto(fakeHeader, 10)
        fakeHeader[14] = 0
        putLe64(fakeHeader, 16, 99_999_999L)
        val ogg = buildOgg(sampleRate = 48000, pageBodies = listOf(vorbisIdHeader(48000) to 0L, fakeHeader to 240000L))
        assertEquals(5.0, OggDuration.seconds(ByteArrayInputStream(ogg)), 1e-6)
    }

    @Test
    fun streamHandlesTinyReadsAndLeadingTagFallback() {
        val ogg = buildOgg(sampleRate = 48000, pageBodies = listOf(vorbisIdHeader(48000) to 0L, ByteArray(4000) to 480000L))
        val withTag = ByteArray(16) { 0x49 } + ogg
        val slow = object : FilterInputStream(ByteArrayInputStream(withTag)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 3))
            override fun skip(n: Long): Long = super.skip(minOf(n, 2L))
        }
        assertEquals(10.0, OggDuration.seconds(slow), 1e-6)
    }

    @Test
    fun invalidStreamReturnsNaN() {
        assertTrue(OggDuration.seconds(ByteArrayInputStream(ByteArray(12))).isNaN())
        assertTrue(OggDuration.seconds(ByteArrayInputStream(ByteArray(100))).isNaN())
    }

    private fun vorbisIdHeader(sampleRate: Int): ByteArray {
        val b = ByteArray(30)
        b[0] = 1
        "vorbis".toByteArray().copyInto(b, 1)
        putLe32(b, 12, sampleRate)
        return b
    }

    private fun buildOgg(sampleRate: Int, pageBodies: List<Pair<ByteArray, Long>>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((body, granule) in pageBodies) {
            val segments = mutableListOf<Int>()
            var rem = body.size
            while (rem >= 255) {
                segments.add(255)
                rem -= 255
            }
            segments.add(rem)
            val header = ByteArray(27 + segments.size)
            "OggS".toByteArray().copyInto(header, 0)
            header[4] = 0
            putLe64(header, 6, granule)
            header[26] = segments.size.toByte()
            for (i in segments.indices) header[27 + i] = segments[i].toByte()
            out.write(header)
            out.write(body)
        }
        return out.toByteArray()
    }

    private fun putLe32(b: ByteArray, at: Int, v: Int) {
        ByteBuffer.wrap(b, at, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(v)
    }

    private fun putLe64(b: ByteArray, at: Int, v: Long) {
        ByteBuffer.wrap(b, at, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(v)
    }
}
