package mix.cuemymusic.client.dsp

internal class FloatFifo(private val channels: Int) {
    var array = FloatArray(INITIAL_SIZE)
        private set

    var offset = 0
        private set

    private var end = 0

    val frames: Int get() = (end - offset) / channels

    fun put(src: FloatArray, srcOffset: Int, frames: Int) {
        val n = frames * channels
        ensureFree(n)
        System.arraycopy(src, srcOffset, array, end, n)
        end += n
    }

    fun putSilence(frames: Int) {
        val n = frames * channels
        ensureFree(n)
        array.fill(0f, end, end + n)
        end += n
    }

    fun append(frames: Int): Int {
        val n = frames * channels
        ensureFree(n)
        val at = end
        end += n
        return at
    }

    fun consume(frames: Int) {
        offset += minOf(frames * channels, end - offset)
        if (offset == end) clear()
    }

    fun take(dst: FloatArray, dstOffset: Int, maxFrames: Int): Int {
        val n = minOf(maxFrames, frames)
        System.arraycopy(array, offset, dst, dstOffset, n * channels)
        consume(n)
        return n
    }

    fun moveAllTo(other: FloatFifo) {
        other.put(array, offset, frames)
        clear()
    }

    fun clear() {
        offset = 0
        end = 0
    }

    private fun ensureFree(n: Int) {
        if (end + n <= array.size) return
        val used = end - offset
        if (used + n <= array.size / 2) {
            System.arraycopy(array, offset, array, 0, used)
        } else {
            val grown = FloatArray(maxOf(array.size * 2, used + n + GROW_SLACK))
            System.arraycopy(array, offset, grown, 0, used)
            array = grown
        }
        offset = 0
        end = used
    }

    private companion object {
        const val INITIAL_SIZE = 8192
        const val GROW_SLACK = 4096
    }
}
