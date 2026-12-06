package mix.cuemymusic.client.rave

import mix.cuemymusic.client.config.REPEAT_ALL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaveProtocolAndSyncTest {
    @Test
    fun `protocol roundtrips packets cleanly`() {
        val snap = RaveSnapshot(
            sessionId = "s1",
            partyId = "p1",
            hostUuid = "host",
            revision = 42L,
            queue = listOf(RaveEntry("e1", "minecraft:music/game/calm1", "Calm 1", "C418", 220.0, "g1", "Guest1")),
            currentEntryId = "e0",
            currentTrackId = "minecraft:music/game/calm2",
            resolvedAssetHash = "abcd".repeat(16),
            positionSeconds = 34.5,
            referenceTimeMs = 123456L,
            playing = true,
            speed = 1.25f,
            pitch = -2.0f,
            repeat = REPEAT_ALL,
            permissions = RavePermissions(allowPlayback = true, allowReorder = false, allowDeleteOthers = true, allowRepeat = false),
        )
        val encoded = RaveProtocol.encode(RaveProtocol.Packet.Snapshot(snap))
        val decoded = RaveProtocol.decode(encoded) as? RaveProtocol.Packet.Snapshot
        assertNotNull(decoded)
        assertEquals(snap.revision, decoded!!.snapshot.revision)
        assertEquals(snap.speed, decoded.snapshot.speed)
        assertEquals(snap.queue.first().contributorUuid, decoded.snapshot.queue.first().contributorUuid)

        val eq = RaveProtocol.Packet.EqSync("s1", "p1", true, floatArrayOf(1f, 2f, -3f, 0f, 4f, -1f))
        val decodedEq = RaveProtocol.decode(RaveProtocol.encode(eq)) as? RaveProtocol.Packet.EqSync
        assertEquals(eq, decodedEq)
    }

    @Test
    fun `sync math computes elapsed position and bounded drift correction`() {
        val target = RaveSyncMath.computeTargetPosition(
            positionAtRef = 10.0,
            refHostTimeMs = 1000L,
            localTimeMs = 5000L,
            hostClockOffsetMs = 0L,
            playing = true,
            speed = 1.5f,
            durationSeconds = 200.0,
        )
        // 4 seconds * 1.5x = 6.0s -> 10.0 + 6.0 = 16.0
        assertEquals(16.0, target, 0.001)

        // Within 25ms -> NONE
        assertEquals(
            RaveSyncMath.CorrectionAction.NONE,
            RaveSyncMath.planCorrection(15.99, 16.0, playing = true).action,
        )
        // Within 350ms -> NUDGE
        val nudge = RaveSyncMath.planCorrection(15.75, 16.0, playing = true)
        assertEquals(RaveSyncMath.CorrectionAction.NUDGE, nudge.action)
        assertTrue(nudge.tempoFactor > 1.0f)

        // Over 350ms -> HARD_RESYNC
        assertEquals(
            RaveSyncMath.CorrectionAction.HARD_RESYNC,
            RaveSyncMath.planCorrection(14.0, 16.0, playing = true).action,
        )

        // Paused Rave stays paused at reference position
        assertEquals(
            10.0,
            RaveSyncMath.computeTargetPosition(10.0, 1000L, 9000L, 0L, playing = false, speed = 1.5f, durationSeconds = 200.0),
            0.001,
        )
    }
}
