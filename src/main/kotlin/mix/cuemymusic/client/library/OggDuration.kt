package mix.cuemymusic.client.library

import java.io.InputStream

object OggDuration {
    private const val HEADER_BYTES = 27
    private const val MAX_HEADER_SEARCH = 4096
    private const val SCAN_BUFFER = 8192
    private val VORBIS_TAG = "vorbis".toByteArray()

    fun seconds(ogg: ByteArray): Double {
        val rate = sampleRate(ogg, ogg.size)
        if (rate <= 0) return Double.NaN
        for (i in ogg.size - HEADER_BYTES downTo 0) {
            if (isOggPage(ogg, i)) {
                val granule = le64(ogg, i + 6)
                if (granule > 0) return granule / rate.toDouble()
            }
        }
        return Double.NaN
    }

    /** Measures an Ogg Vorbis stream without buffering the whole file in memory. */
    fun seconds(input: InputStream): Double {
        val header = ByteArray(HEADER_BYTES)
        val lacing = ByteArray(255)
        val head = ByteArray(MAX_HEADER_SEARCH)
        var headLen = 0
        var rate = -1
        var lastGranule = -1L

        val scratch = ByteArray(SCAN_BUFFER)
        var carried = 0

        fun fillFromInput(dst: ByteArray, offset: Int, len: Int): Int {
            var read = 0
            while (read < len) {
                val n = input.read(dst, offset + read, len - read)
                if (n < 0) break
                read += n
            }
            return read
        }

        // Fast page-walking path: jumps directly from page header to page header.
        val first = fillFromInput(header, 0, HEADER_BYTES)
        if (first < HEADER_BYTES) return Double.NaN
        if (isOggPage(header, 0)) {
            var haveHeader = true
            while (haveHeader) {
                val granule = le64(header, 6)
                if (granule > 0) lastGranule = granule
                val segments = header[26].toInt() and 0xFF
                if (segments > 0 && fillFromInput(lacing, 0, segments) < segments) break
                var bodySize = 0
                for (i in 0 until segments) bodySize += lacing[i].toInt() and 0xFF
                if (rate <= 0) {
                    val toRead = minOf(bodySize, MAX_HEADER_SEARCH - headLen)
                    if (toRead > 0) {
                        val got = fillFromInput(head, headLen, toRead)
                        headLen += got
                        rate = sampleRate(head, headLen)
                        val remaining = bodySize - got
                        if (remaining > 0 && !skipFully(input, remaining.toLong(), scratch)) break
                    } else if (bodySize > 0 && !skipFully(input, bodySize.toLong(), scratch)) {
                        break
                    }
                } else if (bodySize > 0 && !skipFully(input, bodySize.toLong(), scratch)) {
                    break
                }
                val next = fillFromInput(header, 0, HEADER_BYTES)
                if (next == 0) return if (rate > 0 && lastGranule > 0) lastGranule / rate.toDouble() else Double.NaN
                if (next < HEADER_BYTES) {
                    // Partial trailing bytes; nothing more to parse.
                    return if (rate > 0 && lastGranule > 0) lastGranule / rate.toDouble() else Double.NaN
                }
                if (!isOggPage(header, 0)) {
                    // Lost page sync (e.g. padded/chained stream): seed the sliding byte scanner with these bytes.
                    System.arraycopy(header, 0, scratch, 0, HEADER_BYTES)
                    carried = HEADER_BYTES
                    haveHeader = false
                }
            }
        } else {
            System.arraycopy(header, 0, scratch, 0, first)
            carried = first
        }

        // Fallback sliding-window scanner for streams with leading tags or non-standard framing.
        if (rate <= 0 && carried > 0) {
            val copy = minOf(carried, MAX_HEADER_SEARCH - headLen)
            System.arraycopy(scratch, 0, head, headLen, copy)
            headLen += copy
            rate = sampleRate(head, headLen)
        }
        while (true) {
            val n = input.read(scratch, carried, scratch.size - carried)
            val total = if (n < 0) carried else carried + n
            if (rate <= 0 && n > 0 && headLen < MAX_HEADER_SEARCH) {
                val copy = minOf(n, MAX_HEADER_SEARCH - headLen)
                System.arraycopy(scratch, carried, head, headLen, copy)
                headLen += copy
                rate = sampleRate(head, headLen)
            }
            val limit = total - HEADER_BYTES
            for (i in 0..limit) {
                if (isOggPage(scratch, i)) {
                    val granule = le64(scratch, i + 6)
                    if (granule > 0) lastGranule = granule
                }
            }
            if (n < 0) break
            val keep = minOf(total, HEADER_BYTES - 1)
            System.arraycopy(scratch, total - keep, scratch, 0, keep)
            carried = keep
        }
        return if (rate > 0 && lastGranule > 0) lastGranule / rate.toDouble() else Double.NaN
    }

    private fun skipFully(input: InputStream, bytes: Long, scratch: ByteArray): Boolean {
        var remaining = bytes
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                val n = input.read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
                if (n < 0) return false
                remaining -= n
            }
        }
        return true
    }

    private fun isOggPage(b: ByteArray, at: Int): Boolean =
        b[at] == 'O'.code.toByte() &&
            b[at + 1] == 'g'.code.toByte() &&
            b[at + 2] == 'g'.code.toByte() &&
            b[at + 3] == 'S'.code.toByte() &&
            b[at + 4] == 0.toByte()

    private fun sampleRate(ogg: ByteArray, length: Int): Int {
        var i = 0
        val limit = minOf(length, MAX_HEADER_SEARCH) - 16
        while (i < limit) {
            if (ogg[i] == 1.toByte() && VORBIS_TAG.indices.all { ogg[i + 1 + it] == VORBIS_TAG[it] }) return le32(ogg, i + 12).toInt()
            i++
        }
        return -1
    }

    private fun le32(b: ByteArray, at: Int): Long =
        (b[at].toLong() and 0xFF) or ((b[at + 1].toLong() and 0xFF) shl 8) or ((b[at + 2].toLong() and 0xFF) shl 16) or ((b[at + 3].toLong() and 0xFF) shl 24)

    private fun le64(b: ByteArray, at: Int): Long = le32(b, at) or (le32(b, at + 4) shl 32)
}
