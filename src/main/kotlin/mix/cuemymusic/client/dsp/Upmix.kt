package mix.cuemymusic.client.dsp

object Upmix {
    private const val SPREAD = 0.70710677f

    fun stereo(mono: FloatArray): FloatArray = FloatArray(mono.size * 2) { mono[it / 2] * SPREAD }
}
