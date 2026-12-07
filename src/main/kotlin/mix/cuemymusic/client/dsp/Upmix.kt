package mix.cuemymusic.client.dsp

/** Mono to two equal channels. */
object Upmix {
    // Equal power: two speakers at this level are as loud as the game's centred mono.
    private const val SPREAD = 0.70710677f

    fun stereo(mono: FloatArray): FloatArray = FloatArray(mono.size * 2) { mono[it / 2] * SPREAD }
}
