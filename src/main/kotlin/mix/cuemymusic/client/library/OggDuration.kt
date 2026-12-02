package mix.cuemymusic.client.library

object OggDuration {
    fun seconds(ogg: ByteArray): Double {
        val rate = sampleRate(ogg)
        if (rate <= 0) return Double.NaN
        for (i in ogg.size - 27 downTo 0) {
            if (ogg[i] == 'O'.code.toByte() && ogg[i + 1] == 'g'.code.toByte() && ogg[i + 2] == 'g'.code.toByte() && ogg[i + 3] == 'S'.code.toByte()) {
                val granule = le64(ogg, i + 6)
                if (granule > 0) return granule / rate.toDouble()
            }
        }
        return Double.NaN
    }

    private fun sampleRate(ogg: ByteArray): Int {
        val tag = "vorbis".toByteArray()
        var i = 0
        while (i + 16 < ogg.size && i < 4096) {
            if (ogg[i] == 1.toByte() && tag.indices.all { ogg[i + 1 + it] == tag[it] }) return le32(ogg, i + 12).toInt()
            i++
        }
        return -1
    }

    private fun le32(b: ByteArray, at: Int): Long =
        (b[at].toLong() and 0xFF) or ((b[at + 1].toLong() and 0xFF) shl 8) or ((b[at + 2].toLong() and 0xFF) shl 16) or ((b[at + 3].toLong() and 0xFF) shl 24)

    private fun le64(b: ByteArray, at: Int): Long = le32(b, at) or (le32(b, at + 4) shl 32)
}
