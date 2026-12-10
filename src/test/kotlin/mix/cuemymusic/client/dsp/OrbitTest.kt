package mix.cuemymusic.client.dsp

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class OrbitTest {
    private val rate = 44100

    private fun tone(seconds: Int, channels: Int) = FloatArray(seconds * rate * channels) {
        (0.5 * sin(2 * PI * 440 * (it / channels) / rate)).toFloat()
    }

    /** The same noise in both ears: unlike one tone, it hits no single resonance of the room, as music doesn't. */
    private fun noise(seconds: Int): FloatArray {
        val random = Random(1)
        val mono = FloatArray(seconds * rate) { random.nextFloat() - 0.5f }
        return FloatArray(mono.size * 2) { mono[it / 2] }
    }

    private fun loudness(samples: FloatArray, ear: Int, from: Double): Double {
        val start = (from * rate).toInt()
        val frames = rate / 10
        return sqrt((start until start + frames).sumOf { samples[it * 2 + ear].toDouble().let { v -> v * v } } / frames)
    }

    @Test
    fun offLeavesTheSongUntouched() {
        val samples = tone(1, 2)
        Orbit(2, rate.toDouble()).process(samples, rate, OrbitSettings(false, 8f, false))
        assertArrayEquals(tone(1, 2), samples)
    }

    @Test
    fun monoPassesThrough() {
        val samples = tone(1, 1)
        Orbit(1, rate.toDouble()).process(samples, rate, OrbitSettings(true, 8f, false))
        assertArrayEquals(tone(1, 1), samples)
    }

    @Test
    fun anUpmixedMonoSongMovesToo() {
        val random = Random(1)
        val samples = Upmix.stereo(FloatArray(8 * rate) { random.nextFloat() - 0.5f })
        Orbit(2, rate.toDouble()).process(samples, 8 * rate, OrbitSettings(true, 8f, false))
        assertTrue(loudness(samples, 1, 1.95) > 2 * loudness(samples, 0, 1.95))
        assertTrue(loudness(samples, 0, 5.95) > 2 * loudness(samples, 1, 5.95))
    }

    @Test
    fun theSoundMovesFromEarToEarOnceALap() {
        val samples = noise(8)
        Orbit(2, rate.toDouble()).process(samples, 8 * rate, OrbitSettings(true, 8f, false))
        // A quarter lap in, it is on the right; three quarters in, on the left.
        assertTrue(loudness(samples, 1, 1.95) > 2 * loudness(samples, 0, 1.95))
        assertTrue(loudness(samples, 0, 5.95) > 2 * loudness(samples, 1, 5.95))
    }

    @Test
    fun heldNotesStillComeFromTheRightSide() {
        for (hz in listOf(55, 110, 220, 440, 880, 1760)) {
            val samples = FloatArray(8 * rate * 2) { (0.5 * sin(2 * PI * hz * (it / 2) / rate)).toFloat() }
            Orbit(2, rate.toDouble()).process(samples, 8 * rate, OrbitSettings(true, 8f, false))
            assertTrue(loudness(samples, 1, 1.95) > loudness(samples, 0, 1.95), "$hz Hz on the right")
            assertTrue(loudness(samples, 0, 5.95) > loudness(samples, 1, 5.95), "$hz Hz on the left")
            assertTrue(samples.all { it > -1f && it < 1f }, "$hz Hz clips")
        }
    }

    @Test
    fun eachPatternPutsTheSoundWhereItSays() {
        for (pattern in OrbitPattern.entries) {
            // One moment held for a second, by making the lap very long.
            val settings = OrbitSettings(true, 1e9f, false, pattern, 0f)
            val angle = 1.0
            val samples = noise(1)
            Orbit(2, rate.toDouble()).process(samples, rate, settings, angle / (2 * PI) * 1e9)
            val louder = loudness(samples, 1, 0.5) - loudness(samples, 0, 0.5)
            assertTrue(louder * pattern.x(angle) > 0, "$pattern")
        }
    }

    @Test
    fun theRoomRingsOnAfterTheSongGoesQuiet() {
        val samples = tone(2, 2)
        samples.fill(0f, rate * 2)
        Orbit(2, rate.toDouble()).process(samples, 2 * rate, OrbitSettings(true, 8f, false))
        assertTrue(loudness(samples, 0, 1.05) > 0.002)
        assertTrue(loudness(samples, 0, 1.85) < loudness(samples, 0, 1.05) / 4)
    }

    @Test
    fun reverseStartsOnTheLeft() {
        val samples = noise(3)
        Orbit(2, rate.toDouble()).process(samples, 3 * rate, OrbitSettings(true, 8f, true))
        assertTrue(loudness(samples, 0, 1.95) > 2 * loudness(samples, 1, 1.95))
    }

    @Test
    fun aHeldWindowIsHeardFromItsSideWith8dOff() {
        for ((x, near) in listOf(-1f to 0, 1f to 1)) {
            val samples = noise(1)
            Orbit(2, rate.toDouble()).process(samples, rate, OrbitSettings(false, 8f, false), hold = Hold(x, 0f, 1f))
            val ratio = loudness(samples, near, 0.5) / loudness(samples, 1 - near, 0.5)
            // 3 times is about 10 dB: unmistakably to one side.
            assertTrue(ratio > 3, "held at $x: near ear only $ratio times the far one")
        }
    }

    @Test
    fun lettingGoOfTheWindowLeavesTheSongUntouchedAgain() {
        val orbit = Orbit(2, rate.toDouble())
        val off = OrbitSettings(false, 8f, false)
        orbit.process(noise(1), rate, off, hold = Hold(-1f, 0f, 1f))
        orbit.process(noise(1), rate, off)
        val samples = noise(1)
        orbit.process(samples, rate, off)
        assertArrayEquals(noise(1), samples)
    }
}
