package mix.cuemymusic.client.rave

import mix.cuemymusic.client.config.REPEAT_ALL
import mix.cuemymusic.client.config.REPEAT_OFF
import mix.cuemymusic.client.config.REPEAT_ONE
import java.util.UUID

/**
 * Pure-Kotlin authoritative state machine for a Rave host.
 * Validates membership, role, permissions, session identity, duplicate requests, and rate limits
 * before mutating the shared queue or playback state.
 */
class RaveHostAuthority(
    val sessionId: String,
    val partyId: String,
    val hostUuid: String,
    val hostName: String,
    initialQueue: List<RaveEntry>,
    initialCurrent: RaveEntry?,
    initialPositionSeconds: Double,
    initialPlaying: Boolean,
    initialSpeed: Float,
    initialPitch: Float,
    initialRepeat: Int,
    initialPermissions: RavePermissions,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        const val RATE_WINDOW_MS = 4000L
        const val RATE_MAX_ACTIONS = 12
        const val MAX_SEEN_REQUESTS = 512
    }

    var revision: Long = 1L
        private set

    var manifestRevision: Long = 1L
        private set

    var permissions: RavePermissions = initialPermissions
        private set

    var speed: Float = initialSpeed
        private set

    var pitch: Float = initialPitch
        private set

    var repeat: Int = initialRepeat
        private set

    var playing: Boolean = initialPlaying && initialCurrent != null
        private set

    var currentEntry: RaveEntry? = initialCurrent
        private set

    var resolvedAssetHash: String? = null
        private set

    private var positionAtRef: Double = initialPositionSeconds
    private var referenceTimeMs: Long = clockMs()

    private val queue = ArrayList<RaveEntry>(initialQueue)
    private val participants = LinkedHashMap<String, RaveParticipant>()
    private val kickedUuids = HashSet<String>()
    private val pendingRejoins = LinkedHashMap<String, String>()
    private val approvedPacks = LinkedHashMap<String, RavePackOffer>()
    private val seenRequestIds = ArrayDeque<String>()
    private val actionWindows = HashMap<String, ArrayDeque<Long>>()

    init {
        participants[hostUuid] = RaveParticipant(
            uuid = hostUuid,
            name = hostName,
            role = RaveRole.HOST,
            status = RaveParticipantStatus.TUNED_IN,
        )
    }

    fun currentPositionSeconds(nowMs: Long = clockMs()): Double {
        val cur = currentEntry ?: return 0.0
        if (!playing) return positionAtRef
        val elapsed = ((nowMs - referenceTimeMs).coerceAtLeast(0L)) / 1000.0
        val raw = positionAtRef + elapsed * speed.toDouble()
        return if (!cur.durationSeconds.isNaN() && cur.durationSeconds > 0.0) {
            raw.coerceIn(0.0, cur.durationSeconds)
        } else {
            raw.coerceAtLeast(0.0)
        }
    }

    fun isParticipant(uuid: String): Boolean = participants.containsKey(uuid)
    fun isKicked(uuid: String): Boolean = uuid in kickedUuids
    fun pendingRejoinRequests(): Map<String, String> = pendingRejoins.toMap()

    fun tryJoin(uuid: String, name: String, isPartyMember: Boolean): JoinResult {
        if (!isPartyMember) return JoinResult.Rejected("Not a member of this party")
        if (uuid in kickedUuids) return JoinResult.RequiresApproval
        val existing = participants[uuid]
        if (existing != null) {
            participants[uuid] = existing.copy(name = name, status = RaveParticipantStatus.TUNED_IN)
            return JoinResult.Joined(snapshot())
        }
        participants[uuid] = RaveParticipant(
            uuid = uuid,
            name = name,
            role = if (uuid == hostUuid) RaveRole.HOST else RaveRole.GUEST,
            status = RaveParticipantStatus.TUNED_IN,
        )
        revision++
        return JoinResult.Joined(snapshot())
    }

    fun requestRejoin(uuid: String, name: String, isPartyMember: Boolean): Boolean {
        if (!isPartyMember || uuid !in kickedUuids) return false
        pendingRejoins[uuid] = name
        return true
    }

    fun resolveRejoin(uuid: String, approved: Boolean): RaveSnapshot? {
        val name = pendingRejoins.remove(uuid) ?: return null
        if (!approved) return null
        kickedUuids.remove(uuid)
        participants[uuid] = RaveParticipant(uuid, name, RaveRole.GUEST, RaveParticipantStatus.TUNED_IN)
        revision++
        return snapshot()
    }

    fun leave(uuid: String): Boolean {
        if (uuid == hostUuid) return false
        val removed = participants.remove(uuid) != null
        if (removed) revision++
        return removed
    }

    fun kick(uuid: String): Boolean {
        if (uuid == hostUuid) return false
        kickedUuids.add(uuid)
        pendingRejoins.remove(uuid)
        val removed = participants.remove(uuid) != null
        if (removed) revision++
        return removed
    }

    fun updateParticipantStatus(
        uuid: String,
        status: RaveParticipantStatus,
        volumePercent: Int? = null,
        downloadProgress: Float? = null,
        muted: Boolean = false,
    ): Boolean {
        val current = participants[uuid] ?: return false
        participants[uuid] = current.copy(
            status = status,
            volumePercent = volumePercent ?: current.volumePercent,
            downloadProgress = downloadProgress,
            muted = muted,
        )
        return true
    }

    fun updatePermissions(next: RavePermissions) {
        if (permissions == next) return
        permissions = next
        revision++
    }

    fun updateResolvedAssetHash(hash: String?) {
        resolvedAssetHash = hash
    }

    fun syncLivePosition(positionSeconds: Double, isPlaying: Boolean) {
        positionAtRef = positionSeconds
        referenceTimeMs = clockMs()
        if (playing != isPlaying) {
            playing = isPlaying
            revision++
        }
    }

    fun updateHostPlayback(
        entry: RaveEntry?,
        positionSeconds: Double,
        isPlaying: Boolean,
        hostSpeed: Float,
        hostPitch: Float,
        hostRepeat: Int,
        assetHash: String? = resolvedAssetHash,
    ) {
        positionAtRef = positionSeconds
        referenceTimeMs = clockMs()
        currentEntry = entry
        playing = isPlaying
        speed = hostSpeed
        pitch = hostPitch
        repeat = hostRepeat
        resolvedAssetHash = assetHash
        revision++
    }

    fun addApprovedPack(offer: RavePackOffer) {
        approvedPacks[offer.sha256Hex.lowercase()] = offer.copy(approved = true)
        manifestRevision++
        revision++
    }

    fun removePackAndUnavailableEntries(sha256Hex: String): Int {
        val key = sha256Hex.lowercase()
        val removedPack = approvedPacks.remove(key) != null
        val before = queue.size
        queue.removeAll { it.packSha256?.equals(key, ignoreCase = true) == true }
        val removedEntries = before - queue.size
        if (removedPack || removedEntries > 0) {
            if (removedPack) manifestRevision++
            revision++
        }
        return removedEntries
    }

    fun applyAction(senderUuid: String, action: RaveProtocol.Packet.Action): ActionResult {
        if (action.sessionId != sessionId || action.partyId != partyId) {
            return ActionResult.Rejected("Session mismatch")
        }
        if (senderUuid !in participants) {
            return ActionResult.Rejected("Not a Rave participant")
        }
        val isHost = senderUuid == hostUuid
        if (!isHost && !allowRate(senderUuid)) {
            return ActionResult.Rejected("Rate limit exceeded")
        }
        if (action.requestId in seenRequestIds) {
            return ActionResult.Duplicate
        }

        val accepted = when (action.kind) {
            RaveProtocol.ActionKind.ENQUEUE,
            RaveProtocol.ActionKind.PLAY_NEXT -> {
                if (action.tracks.isEmpty()) return ActionResult.Rejected("No tracks provided")
                val senderName = participants[senderUuid]?.name ?: senderUuid
                val stamped = action.tracks.map { t ->
                    t.copy(
                        entryId = UUID.randomUUID().toString(),
                        contributorUuid = senderUuid,
                        contributorName = senderName,
                    )
                }
                if (action.kind == RaveProtocol.ActionKind.PLAY_NEXT) {
                    queue.addAll(0, stamped)
                } else {
                    queue.addAll(stamped)
                }
                if (currentEntry == null && queue.isNotEmpty()) {
                    currentEntry = queue.removeAt(0)
                    positionAtRef = 0.0
                    referenceTimeMs = clockMs()
                    playing = true
                }
                true
            }

            RaveProtocol.ActionKind.REMOVE -> {
                val ids = action.entryIds.toSet()
                if (ids.isEmpty()) return ActionResult.Rejected("No entries specified")
                var removedCount = 0
                val iter = queue.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next()
                    if (entry.entryId in ids) {
                        val canDelete = isHost || permissions.allowDeleteOthers || entry.contributorUuid == senderUuid
                        if (canDelete) {
                            iter.remove()
                            removedCount++
                        }
                    }
                }
                if (removedCount == 0) return ActionResult.Rejected("No permitted entries to remove")
                true
            }

            RaveProtocol.ActionKind.REORDER -> {
                if (!isHost && !permissions.allowReorder) {
                    return ActionResult.Rejected("Queue reordering is disabled")
                }
                val from = action.fromIndex
                val to = action.toIndex
                if (from !in queue.indices || to !in queue.indices || from == to) {
                    return ActionResult.Rejected("Invalid reorder indices")
                }
                queue.add(to, queue.removeAt(from))
                true
            }

            RaveProtocol.ActionKind.PLAY_PAUSE -> {
                if (!isHost && !permissions.allowPlayback) {
                    return ActionResult.Rejected("Playback controls are disabled")
                }
                positionAtRef = currentPositionSeconds()
                referenceTimeMs = clockMs()
                playing = action.playing
                true
            }

            RaveProtocol.ActionKind.SEEK -> {
                if (!isHost && !permissions.allowPlayback) {
                    return ActionResult.Rejected("Playback controls are disabled")
                }
                val cur = currentEntry ?: return ActionResult.Rejected("No active track")
                val maxEnd = if (!cur.durationSeconds.isNaN() && cur.durationSeconds > 1.0) cur.durationSeconds - 1.0 else Double.MAX_VALUE
                positionAtRef = action.seekSeconds.coerceIn(0.0, maxEnd)
                referenceTimeMs = clockMs()
                true
            }

            RaveProtocol.ActionKind.NEXT -> {
                if (!isHost && !permissions.allowPlayback) {
                    return ActionResult.Rejected("Playback controls are disabled")
                }
                advanceInternal()
                true
            }

            RaveProtocol.ActionKind.PREVIOUS -> {
                if (!isHost && !permissions.allowPlayback) {
                    return ActionResult.Rejected("Playback controls are disabled")
                }
                positionAtRef = 0.0
                referenceTimeMs = clockMs()
                true
            }

            RaveProtocol.ActionKind.PLAY_ENTRY -> {
                if (!isHost && !permissions.allowPlayback) {
                    return ActionResult.Rejected("Playback controls are disabled")
                }
                val targetId = action.entryIds.firstOrNull() ?: return ActionResult.Rejected("Missing entryId")
                val idx = queue.indexOfFirst { it.entryId == targetId }
                if (idx < 0) return ActionResult.Rejected("Entry not found")
                currentEntry = queue.removeAt(idx)
                positionAtRef = 0.0
                referenceTimeMs = clockMs()
                playing = true
                true
            }

            RaveProtocol.ActionKind.SET_REPEAT -> {
                if (!isHost && !permissions.allowRepeat) {
                    return ActionResult.Rejected("Repeat control is disabled")
                }
                repeat = when (action.repeat) {
                    REPEAT_ONE -> REPEAT_ONE
                    REPEAT_ALL -> REPEAT_ALL
                    else -> REPEAT_OFF
                }
                true
            }
        }

        if (accepted) {
            recordRequestId(action.requestId)
            revision++
        }
        return ActionResult.Accepted(snapshot())
    }

    fun onCurrentTrackEnded(): RaveSnapshot {
        if (repeat == REPEAT_ONE && currentEntry != null) {
            positionAtRef = 0.0
            referenceTimeMs = clockMs()
            playing = true
        } else {
            advanceInternal()
        }
        revision++
        return snapshot()
    }

    private fun advanceInternal() {
        val finished = currentEntry
        if (queue.isNotEmpty()) {
            val next = queue.removeAt(0)
            if (repeat == REPEAT_ALL && finished != null) {
                queue.add(finished)
            }
            currentEntry = next
            positionAtRef = 0.0
            referenceTimeMs = clockMs()
            playing = true
        } else if (repeat == REPEAT_ALL && finished != null) {
            currentEntry = finished
            positionAtRef = 0.0
            referenceTimeMs = clockMs()
            playing = true
        } else {
            // Queue exhausted: become idle with no music (never fall back to vanilla scheduler)
            currentEntry = null
            positionAtRef = 0.0
            referenceTimeMs = clockMs()
            playing = false
        }
    }

    fun snapshot(): RaveSnapshot {
        val now = clockMs()
        return RaveSnapshot(
            sessionId = sessionId,
            partyId = partyId,
            hostUuid = hostUuid,
            revision = revision,
            queue = queue.toList(),
            currentEntryId = currentEntry?.entryId,
            currentTrackId = currentEntry?.trackId,
            resolvedAssetHash = resolvedAssetHash,
            positionSeconds = currentPositionSeconds(now),
            referenceTimeMs = now,
            playing = playing,
            speed = speed,
            pitch = pitch,
            repeat = repeat,
            permissions = permissions,
            manifestRevision = manifestRevision,
            approvedPacks = approvedPacks.values.toList(),
            participants = participants.values.toList(),
        )
    }

    private fun recordRequestId(id: String) {
        seenRequestIds.addLast(id)
        while (seenRequestIds.size > MAX_SEEN_REQUESTS) {
            seenRequestIds.removeFirst()
        }
    }

    private fun allowRate(uuid: String): Boolean {
        val now = clockMs()
        val deque = actionWindows.getOrPut(uuid) { ArrayDeque() }
        while (deque.isNotEmpty() && now - deque.first() > RATE_WINDOW_MS) {
            deque.removeFirst()
        }
        if (deque.size >= RATE_MAX_ACTIONS) return false
        deque.addLast(now)
        return true
    }

    sealed class JoinResult {
        data class Joined(val snapshot: RaveSnapshot) : JoinResult()
        data object RequiresApproval : JoinResult()
        data class Rejected(val reason: String) : JoinResult()
    }

    sealed class ActionResult {
        data class Accepted(val snapshot: RaveSnapshot) : ActionResult()
        data object Duplicate : ActionResult()
        data class Rejected(val reason: String) : ActionResult()
    }
}
