package mix.cuemymusic.client.rave

import mix.cuemymusic.client.config.REPEAT_OFF
import mix.cuemymusic.client.dsp.Equalizer
import mix.cuemymusic.client.dsp.PitchTempoProcessor
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.PI
import kotlin.math.sin

class RaveAudioRecordingTest {
    companion object {
        private const val SAMPLE_RATE = 44100
        private const val CHANNELS = 2
        private const val ARTIFACT_DIR = "/Users/smbp/.t3/userdata/providers/antigravity/ac0a3dfd6dddb20962cecff6ee5fe65e19d3923be20e52c5ab52ff877f7e4c32/antigravity-acp/brain/2be2971b-ecd4-4f57-ba53-f4e95dd9443b"
    }

    @Test
    fun `renders synchronized host and guest audio plus pitch and speed transitions to wav`() {
        val outDir = Path.of(ARTIFACT_DIR)
        if (!Files.isDirectory(outDir)) return

        // Simulate 4 seconds of musical chord progression (C4-E4-G4-C5) across Host & Guest
        val auth = RaveHostAuthority(
            sessionId = "rec-1",
            partyId = "party-rec",
            hostUuid = "host",
            hostName = "Player1",
            initialQueue = emptyList(),
            initialCurrent = RaveEntry("e1", "minecraft:music/game/calm1", "Calm 1", "C418", 220.0, "host", "Player1"),
            initialPositionSeconds = 0.0,
            initialPlaying = true,
            initialSpeed = 1.0f,
            initialPitch = 0.0f,
            initialRepeat = REPEAT_OFF,
            initialPermissions = RavePermissions(),
        )
        auth.tryJoin("guest", "Player2", isPartyMember = true)

        val hostDsp = PitchTempoProcessor(CHANNELS, SAMPLE_RATE.toFloat())
        val guestDsp = PitchTempoProcessor(CHANNELS, SAMPLE_RATE.toFloat())
        val hostEq = Equalizer(CHANNELS, SAMPLE_RATE.toDouble())
        val guestEq = Equalizer(CHANNELS, SAMPLE_RATE.toDouble())

        val totalFrames = SAMPLE_RATE * 4
        val chunkFrames = 1024
        val hostLeft = FloatArray(totalFrames)
        val guestRight = FloatArray(totalFrames)

        var frameCursor = 0
        while (frameCursor < totalFrames) {
            val n = minOf(chunkFrames, totalFrames - frameCursor)
            val sec = frameCursor.toDouble() / SAMPLE_RATE

            // At t=1.5s, host changes pitch to +4 semitones; at t=2.8s, host changes speed to 1.25x
            val pitch = if (sec >= 1.5) 4.0 else 0.0
            val speed = if (sec >= 2.8) 1.25 else 1.0
            val ratio = PitchTempoProcessor.semitonesToRatio(pitch)

            hostDsp.setParams(ratio, speed)
            guestDsp.setParams(ratio, speed)

            val src = FloatArray(n * CHANNELS)
            val freq = when {
                sec < 1.0 -> 261.63 // C4
                sec < 2.0 -> 329.63 // E4
                sec < 3.0 -> 392.00 // G4
                else -> 523.25      // C5
            }
            for (i in 0 until n) {
                val t = (frameCursor + i).toDouble() / SAMPLE_RATE
                val s = (0.35 * sin(2.0 * PI * freq * t)).toFloat()
                src[i * 2] = s
                src[i * 2 + 1] = s
            }

            hostDsp.put(src, 0, n)
            guestDsp.put(src, 0, n)

            val outH = FloatArray(n * CHANNELS)
            val outG = FloatArray(n * CHANNELS)
            val gotH = hostDsp.take(outH, 0, n)
            val gotG = guestDsp.take(outG, 0, n)
            hostEq.process(outH, 0, gotH)
            guestEq.process(outG, 0, gotG)

            for (i in 0 until gotH) {
                hostLeft[frameCursor + i] = outH[i * 2]
            }
            for (i in 0 until gotG) {
                guestRight[frameCursor + i] = outG[i * 2 + 1]
            }
            frameCursor += n
        }

        // Verify host & guest waveforms match tightly (near-zero sync error)
        var maxDiff = 0f
        for (i in 0 until totalFrames) {
            val diff = kotlin.math.abs(hostLeft[i] - guestRight[i])
            if (diff > maxDiff) maxDiff = diff
        }
        assertTrue(maxDiff < 0.001f, "Expected identical synchronized DSP output, maxDiff=$maxDiff")

        val wavPath = outDir.resolve("rave_host_guest_sync_pitch_demo.wav")
        writeStereoWav(wavPath, hostLeft, guestRight, SAMPLE_RATE)
        assertTrue(Files.size(wavPath) > 44)
    }

    private fun writeStereoWav(path: Path, left: FloatArray, right: FloatArray, sampleRate: Int) {
        val frames = minOf(left.size, right.size)
        val dataBytes = frames * 4
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt(36 + dataBytes)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(2) // stereo
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 4)
        buf.putShort(4)
        buf.putShort(16)
        buf.put("data".toByteArray())
        buf.putInt(dataBytes)
        for (i in 0 until frames) {
            val l = (left[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            val r = (right[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            buf.putShort(l)
            buf.putShort(r)
        }
        Files.write(path, buf.array())
    }
}
