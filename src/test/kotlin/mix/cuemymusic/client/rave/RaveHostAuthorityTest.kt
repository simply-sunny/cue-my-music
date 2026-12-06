package mix.cuemymusic.client.rave

import mix.cuemymusic.client.config.REPEAT_ALL
import mix.cuemymusic.client.config.REPEAT_OFF
import mix.cuemymusic.client.config.REPEAT_ONE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaveHostAuthorityTest {
    private var nowMs = 1_000_000L

    private fun newAuthority(
        perms: RavePermissions = RavePermissions(
            allowPlayback = true,
            allowReorder = true,
            allowDeleteOthers = true,
            allowRepeat = false,
        ),
        initialCurrent: RaveEntry? = entry("e0", "minecraft:music/game/calm1", "host"),
        initialQueue: List<RaveEntry> = emptyList(),
    ) = RaveHostAuthority(
        sessionId = "sess-1",
        partyId = "party-1",
        hostUuid = "host",
        hostName = "HostPlayer",
        initialQueue = initialQueue,
        initialCurrent = initialCurrent,
        initialPositionSeconds = 12.0,
        initialPlaying = true,
        initialSpeed = 1.0f,
        initialPitch = 0.0f,
        initialRepeat = REPEAT_OFF,
        initialPermissions = perms,
        clockMs = { nowMs },
    )

    private fun entry(id: String, trackId: String, owner: String) = RaveEntry(
        entryId = id,
        trackId = trackId,
        title = trackId,
        artist = "C418",
        durationSeconds = 180.0,
        contributorUuid = owner,
        contributorName = owner,
    )

    @Test
    fun `kick preserves restriction until host approves rejoin`() {
        val auth = newAuthority()
        assertTrue(auth.tryJoin("guest1", "Guest1", isPartyMember = true) is RaveHostAuthority.JoinResult.Joined)
        assertTrue(auth.kick("guest1"))
        assertTrue(auth.isKicked("guest1"))
        assertFalse(auth.isParticipant("guest1"))

        // Even if guest leaves and rejoins the party, kick restriction remains
        assertEquals(RaveHostAuthority.JoinResult.RequiresApproval, auth.tryJoin("guest1", "Guest1", isPartyMember = true))
        assertTrue(auth.requestRejoin("guest1", "Guest1", isPartyMember = true))
        assertTrue(auth.pendingRejoinRequests().containsKey("guest1"))

        // Host approves rejoin
        val snap = auth.resolveRejoin("guest1", approved = true)
        assertTrue(snap != null)
        assertFalse(auth.isKicked("guest1"))
        assertTrue(auth.isParticipant("guest1"))
    }

    @Test
    fun `duplicate tracks keep distinct entryIds and mixed-ownership bulk delete respects permissions`() {
        val auth = newAuthority(
            perms = RavePermissions(allowPlayback = true, allowReorder = true, allowDeleteOthers = false, allowRepeat = false),
        )
        auth.tryJoin("guest1", "Guest1", isPartyMember = true)
        auth.tryJoin("guest2", "Guest2", isPartyMember = true)

        // Guest1 and Guest2 both enqueue the same track
        val r1 = auth.applyAction(
            "guest1",
            RaveProtocol.Packet.Action("sess-1", "party-1", "req-1", RaveProtocol.ActionKind.ENQUEUE, tracks = listOf(entry("", "minecraft:music/game/calm2", "guest1"))),
        )
        val r2 = auth.applyAction(
            "guest2",
            RaveProtocol.Packet.Action("sess-1", "party-1", "req-2", RaveProtocol.ActionKind.ENQUEUE, tracks = listOf(entry("", "minecraft:music/game/calm2", "guest2"))),
        )
        assertTrue(r1 is RaveHostAuthority.ActionResult.Accepted)
        val snap = (r2 as RaveHostAuthority.ActionResult.Accepted).snapshot
        assertEquals(2, snap.queue.size)
        assertTrue(snap.queue[0].entryId != snap.queue[1].entryId)
        assertEquals("guest1", snap.queue[0].contributorUuid)
        assertEquals("guest2", snap.queue[1].contributorUuid)

        // Guest1 tries bulk delete of BOTH entries when allowDeleteOthers = false
        val bulk = auth.applyAction(
            "guest1",
            RaveProtocol.Packet.Action(
                "sess-1",
                "party-1",
                "req-3",
                RaveProtocol.ActionKind.REMOVE,
                entryIds = listOf(snap.queue[0].entryId, snap.queue[1].entryId),
            ),
        )
        assertTrue(bulk is RaveHostAuthority.ActionResult.Accepted)
        val after = (bulk as RaveHostAuthority.ActionResult.Accepted).snapshot
        // Only Guest1's own entry was removed; Guest2's entry remains!
        assertEquals(1, after.queue.size)
        assertEquals("guest2", after.queue[0].contributorUuid)
    }

    @Test
    fun `idle queue resumes on enqueue and exhausts to silent idle`() {
        val auth = newAuthority(initialCurrent = null, initialQueue = emptyList())
        auth.tryJoin("guest1", "Guest1", isPartyMember = true)

        assertNull(auth.currentEntry)
        assertFalse(auth.playing)

        // Enqueue into idle Rave starts playback automatically
        val res = auth.applyAction(
            "guest1",
            RaveProtocol.Packet.Action("sess-1", "party-1", "req-1", RaveProtocol.ActionKind.ENQUEUE, tracks = listOf(entry("", "minecraft:music/game/calm3", "guest1"))),
        )
        val snap = (res as RaveHostAuthority.ActionResult.Accepted).snapshot
        assertEquals("minecraft:music/game/calm3", snap.currentTrackId)
        assertTrue(snap.playing)
        assertTrue(snap.queue.isEmpty())

        // Exhausting queue becomes idle with no music
        val ended = auth.onCurrentTrackEnded()
        assertNull(ended.currentTrackId)
        assertFalse(ended.playing)
    }

    @Test
    fun `permissions, repeat modes, duplicate requests, and rate limits are enforced`() {
        val auth = newAuthority(
            perms = RavePermissions(allowPlayback = false, allowReorder = false, allowDeleteOthers = false, allowRepeat = false),
        )
        auth.tryJoin("guest1", "Guest1", isPartyMember = true)

        // Guest cannot seek, reorder, or change repeat when disabled
        assertTrue(
            auth.applyAction("guest1", RaveProtocol.Packet.Action("sess-1", "party-1", "r1", RaveProtocol.ActionKind.SEEK, seekSeconds = 30.0))
                is RaveHostAuthority.ActionResult.Rejected,
        )
        assertTrue(
            auth.applyAction("guest1", RaveProtocol.Packet.Action("sess-1", "party-1", "r2", RaveProtocol.ActionKind.SET_REPEAT, repeat = REPEAT_ONE))
                is RaveHostAuthority.ActionResult.Rejected,
        )

        // Host enables repeat for guest and tests REPEAT_ALL
        auth.updatePermissions(RavePermissions(allowPlayback = true, allowReorder = true, allowDeleteOthers = true, allowRepeat = true))
        val rep = auth.applyAction("guest1", RaveProtocol.Packet.Action("sess-1", "party-1", "r3", RaveProtocol.ActionKind.SET_REPEAT, repeat = REPEAT_ALL))
        assertTrue(rep is RaveHostAuthority.ActionResult.Accepted)
        assertEquals(REPEAT_ALL, (rep as RaveHostAuthority.ActionResult.Accepted).snapshot.repeat)

        // Duplicate requestId is ignored
        assertEquals(
            RaveHostAuthority.ActionResult.Duplicate,
            auth.applyAction("guest1", RaveProtocol.Packet.Action("sess-1", "party-1", "r3", RaveProtocol.ActionKind.SET_REPEAT, repeat = REPEAT_OFF)),
        )

        // Rate limit triggers after RATE_MAX_ACTIONS
        for (i in 1..RaveHostAuthority.RATE_MAX_ACTIONS) {
            auth.applyAction(
                "guest1",
                RaveProtocol.Packet.Action("sess-1", "party-1", "rl-$i", RaveProtocol.ActionKind.ENQUEUE, tracks = listOf(entry("", "minecraft:music/game/calm1", "guest1"))),
            )
        }
        val limited = auth.applyAction(
            "guest1",
            RaveProtocol.Packet.Action("sess-1", "party-1", "rl-over", RaveProtocol.ActionKind.ENQUEUE, tracks = listOf(entry("", "minecraft:music/game/calm1", "guest1"))),
        )
        assertTrue(limited is RaveHostAuthority.ActionResult.Rejected)
    }
}
