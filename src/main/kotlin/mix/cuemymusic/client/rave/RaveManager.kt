package mix.cuemymusic.client.rave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.REPEAT_OFF
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.library.parseId
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Devices
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Coordinates the client-side Rave listening session on top of [CuePlayer] and [RaveBridge].
 * When [RaveBridge.available] is false or no Rave is active, ordinary solo operation is untouched.
 */
object RaveManager {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic-rave")
    private const val INVITE_DURATION_MS = 30_000f
    private const val NOTICE_DURATION_MS = 8_000f
    private const val SYNC_HEARTBEAT_MS = 1_000L
    private const val PING_INTERVAL_MS = 2_500L

    data class PendingInvite(
        val sessionId: String,
        val partyId: String,
        val hostUuid: String,
        val hostName: String,
        val dismissed: Boolean = false,
    )

    private var bridge: RaveBridge = NullRaveBridge
    private var initialized = false

    var party by mutableStateOf<PartyInfo?>(null)
        private set

    var active by mutableStateOf(false)
        private set

    var role by mutableStateOf<RaveRole?>(null)
        private set

    var sessionId by mutableStateOf<String?>(null)
        private set

    var hostUuid by mutableStateOf<String?>(null)
        private set

    var hostName by mutableStateOf("")
        private set

    var permissions by mutableStateOf(RavePermissions())
        private set

    val sharedQueue = mutableStateListOf<RaveEntry>()
    val participants = mutableStateListOf<RaveParticipant>()

    var currentEntry by mutableStateOf<RaveEntry?>(null)
        private set

    var pendingInvite by mutableStateOf<PendingInvite?>(null)
        private set

    var kickedFromCurrent by mutableStateOf(false)
        private set

    var rejoinPending by mutableStateOf(false)
        private set

    var localMissingAudio by mutableStateOf(false)
        private set

    var statusBanner by mutableStateOf<String?>(null)
        private set

    var sharedSpeed by mutableFloatStateOf(1f)
        private set

    var sharedPitch by mutableFloatStateOf(0f)
        private set

    var sharedRepeat by mutableIntStateOf(REPEAT_OFF)
        private set

    var hostEqEnabled by mutableStateOf(false)
        private set

    var hostEqBands by mutableStateOf(FloatArray(6))
        private set

    var tempoNudgeFactor by mutableFloatStateOf(1f)
        private set

    private var hostAuthority: RaveHostAuthority? = null
    private var soloSnapshot: SoloSnapshot? = null
    private var lastAppliedRevision = 0L
    private var hostClockOffsetMs: Long? = null
    private var lastHeartbeatMs = 0L
    private var lastPingMs = 0L
    private var lastSyncTrackId: String? = null
    private var lastSyncPlaying = false
    private var lastHardResyncMs = 0L
    private var lastInviteHandle: Any? = null
    private var joinRequestedSessionId: String? = null
    private val knownMemberUuids = HashSet<String>()
    private var applyingAuthoritative = false

    val isHost: Boolean get() = active && role == RaveRole.HOST
    val isGuest: Boolean get() = active && role == RaveRole.GUEST
    val polyPlusAvailable: Boolean get() = bridge.available

    val canControlPlayback: Boolean get() = !active || isHost || permissions.allowPlayback
    val canReorderQueue: Boolean get() = !active || isHost || permissions.allowReorder
    val canChangeRepeat: Boolean get() = !active || isHost || permissions.allowRepeat

    fun canDeleteEntry(entry: RaveEntry): Boolean {
        if (!active || isHost) return true
        if (permissions.allowDeleteOthers) return true
        val self = party?.selfUuid ?: return false
        return entry.contributorUuid == self
    }

    fun effectiveSpeed(track: Track?, soloSpeed: Float): Float =
        if (active) sharedSpeed else soloSpeed

    fun effectivePitch(track: Track?, soloPitch: Float): Float =
        if (active) sharedPitch else soloPitch

    fun effectiveEqEnabled(soloEnabled: Boolean): Boolean =
        if (isGuest && CueConfig.raveAdoptHostEq) hostEqEnabled else soloEnabled

    fun effectiveEqBands(soloBands: FloatArray): FloatArray =
        if (isGuest && CueConfig.raveAdoptHostEq) hostEqBands else soloBands

    fun initialize(raveBridge: RaveBridge) {
        if (initialized) return
        initialized = true
        bridge = raveBridge
        if (!bridge.available) return

        party = bridge.currentParty()
        party?.members?.forEach { knownMemberUuids.add(it.uuid) }

        bridge.addPartyListener { next ->
            mc.execute { onPartyChanged(next) }
        }
        bridge.addPartyLeftListener { _ ->
            mc.execute { onPartyLeft() }
        }
        bridge.setMessageHandler { senderUuid, payload ->
            val pkt = RaveProtocol.decode(payload) ?: return@setMessageHandler
            mc.execute { handlePacket(senderUuid, pkt) }
        }
    }

    fun startRave(): Boolean {
        val currentParty = party ?: return false
        if (!bridge.available || active) return false
        if (pendingInvite != null && pendingInvite?.partyId == currentParty.partyId) {
            statusBanner = "Your party already has an active Rave."
            return false
        }

        val selfUuid = currentParty.selfUuid
        val selfName = currentParty.members.firstOrNull { it.uuid == selfUuid }?.name
            ?: mc.user?.name
            ?: selfUuid

        val sid = UUID.randomUUID().toString()
        val initialCur = CuePlayer.nowPlaying?.let { track ->
            RaveEntry(
                entryId = UUID.randomUUID().toString(),
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                durationSeconds = track.seconds,
                contributorUuid = selfUuid,
                contributorName = selfName,
            )
        }
        val initialQ = CuePlayer.queue.map { item ->
            RaveEntry(
                entryId = UUID.randomUUID().toString(),
                trackId = item.track.id,
                title = item.track.title,
                artist = item.track.artist,
                durationSeconds = item.track.seconds,
                contributorUuid = selfUuid,
                contributorName = selfName,
            )
        }
        val perms = RavePermissions(
            allowPlayback = CueConfig.raveAllowPlayback,
            allowReorder = CueConfig.raveAllowReorder,
            allowDeleteOthers = CueConfig.raveAllowDeleteOthers,
            allowRepeat = CueConfig.raveAllowRepeat,
        )

        val auth = RaveHostAuthority(
            sessionId = sid,
            partyId = currentParty.partyId,
            hostUuid = selfUuid,
            hostName = selfName,
            initialQueue = initialQ,
            initialCurrent = initialCur,
            initialPositionSeconds = CuePlayer.position,
            initialPlaying = CuePlayer.isPlaying,
            initialSpeed = CueConfig.speed,
            initialPitch = CueConfig.pitch,
            initialRepeat = CueConfig.repeat,
            initialPermissions = perms,
        )
        hostAuthority = auth
        sessionId = sid
        hostUuid = selfUuid
        hostName = selfName
        role = RaveRole.HOST
        active = true
        pendingInvite = null
        kickedFromCurrent = false
        rejoinPending = false
        localMissingAudio = false
        statusBanner = "Your party is in a Rave."

        // Prepare & register host's music-altering packs
        RavePackManager.snapshotUserPacksIfNeeded()
        val preparedPacks = RavePackManager.prepareEnabledMusicPacks(selfUuid, selfName)
        bridge.clearSharedPacks()
        for (p in preparedPacks) {
            bridge.registerSharedPack(p.offer.sha256Hex, p.bytes)
            auth.addApprovedPack(p.offer)
        }
        CuePlayer.nowPlaying?.let { track ->
            auth.updateHostPlayback(
                entry = initialCur,
                positionSeconds = CuePlayer.position,
                isPlaying = CuePlayer.isPlaying,
                hostSpeed = CueConfig.speed,
                hostPitch = CueConfig.pitch,
                hostRepeat = CueConfig.repeat,
                assetHash = MusicLibrary.audioHash(track.location),
            )
        }

        applySnapshotState(auth.snapshot())
        bridge.broadcast(RaveProtocol.encode(RaveProtocol.Packet.Invite(sid, currentParty.partyId, selfUuid, selfName)))
        bridge.sendNotification("Your party is in a Rave.", NOTICE_DURATION_MS)
        return true
    }

    fun joinRave() {
        val inv = pendingInvite ?: return
        val currentParty = party ?: return
        if (inv.partyId != currentParty.partyId) return
        val selfUuid = currentParty.selfUuid
        val selfName = currentParty.members.firstOrNull { it.uuid == selfUuid }?.name
            ?: mc.user?.name
            ?: selfUuid

        if (kickedFromCurrent) {
            rejoinPending = true
            joinRequestedSessionId = inv.sessionId
            bridge.sendToMember(
                inv.hostUuid,
                RaveProtocol.encode(RaveProtocol.Packet.RejoinRequest(inv.sessionId, inv.partyId, selfUuid, selfName)),
            )
            statusBanner = "Requested permission to rejoin ${inv.hostName}'s Rave."
            return
        }

        bridge.retireNotification(lastInviteHandle)
        lastInviteHandle = null
        joinRequestedSessionId = inv.sessionId
        bridge.sendToMember(
            inv.hostUuid,
            RaveProtocol.encode(RaveProtocol.Packet.JoinRequest(inv.sessionId, inv.partyId, selfUuid, selfName)),
        )
    }

    fun dismissInvite() {
        val inv = pendingInvite ?: return
        pendingInvite = inv.copy(dismissed = true)
        joinRequestedSessionId = null
        bridge.retireNotification(lastInviteHandle)
        lastInviteHandle = null
    }

    fun leaveRave() {
        if (!active) return
        val sid = sessionId
        val pid = party?.partyId
        val self = party?.selfUuid
        val host = hostUuid
        if (isHost) {
            endRave("Host ended the Rave.")
            return
        }
        if (sid != null && pid != null && self != null && host != null) {
            bridge.sendToMember(host, RaveProtocol.encode(RaveProtocol.Packet.Leave(sid, pid, self)))
        }
        exitGuestSession()
    }

    fun endRave(reason: String = "Rave ended.") {
        if (!isHost) return
        val sid = sessionId
        val pid = party?.partyId
        if (sid != null && pid != null) {
            bridge.broadcast(RaveProtocol.encode(RaveProtocol.Packet.End(sid, pid, reason)))
        }
        val finalSnapshot = hostAuthority?.snapshot()
        hostAuthority = null
        bridge.clearSharedPacks()
        RavePackManager.cleanupOnExit()
        resetSessionState()
        statusBanner = reason
        if (finalSnapshot != null) {
            // Host keeps the final shared queue as their personal queue
            val retained = finalSnapshot.queue.mapNotNull { entry ->
                parseId(entry.trackId)?.let(MusicLibrary::get)?.let { CuePlayer.QueueItem(it, null) }
            }
            CuePlayer.replaceQueue(retained)
        }
    }

    fun kickParticipant(targetUuid: String) {
        val auth = hostAuthority ?: return
        if (!isHost) return
        if (auth.kick(targetUuid)) {
            bridge.sendToMember(
                targetUuid,
                RaveProtocol.encode(RaveProtocol.Packet.Kicked(auth.sessionId, auth.partyId, "Removed by host.")),
            )
            broadcastSnapshot(auth)
        }
    }

    fun resolveRejoin(targetUuid: String, approved: Boolean) {
        val auth = hostAuthority ?: return
        if (!isHost) return
        val snap = auth.resolveRejoin(targetUuid, approved)
        bridge.sendToMember(
            targetUuid,
            RaveProtocol.encode(RaveProtocol.Packet.RejoinDecision(auth.sessionId, auth.partyId, approved)),
        )
        if (snap != null) {
            bridge.sendToMember(targetUuid, RaveProtocol.encode(RaveProtocol.Packet.Snapshot(snap)))
            broadcastSnapshot(auth)
        }
    }

    fun updatePermissions(next: RavePermissions) {
        CueConfig.raveAllowPlayback = next.allowPlayback
        CueConfig.raveAllowReorder = next.allowReorder
        CueConfig.raveAllowDeleteOthers = next.allowDeleteOthers
        CueConfig.raveAllowRepeat = next.allowRepeat
        CueConfig.save()
        val auth = hostAuthority ?: return
        if (!isHost) return
        auth.updatePermissions(next)
        broadcastSnapshot(auth)
    }

    fun submitEnqueue(tracks: List<Track>, playNext: Boolean = false): Boolean {
        if (!active) return false
        val self = party?.selfUuid
        val selfName = party?.members?.firstOrNull { it.uuid == self }?.name ?: mc.user?.name
        val entries = tracks.map { t ->
            RaveEntry(
                entryId = "",
                trackId = t.id,
                title = t.title,
                artist = t.artist,
                durationSeconds = t.seconds,
                contributorUuid = self,
                contributorName = selfName,
            )
        }
        val kind = if (playNext) RaveProtocol.ActionKind.PLAY_NEXT else RaveProtocol.ActionKind.ENQUEUE
        sendOrApplyAction(RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), kind, tracks = entries, playNext = playNext))
        return true
    }

    fun submitRemove(entryIds: List<String>): Boolean {
        if (!active || entryIds.isEmpty()) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.REMOVE, entryIds = entryIds),
        )
        return true
    }

    fun submitReorder(fromIndex: Int, toIndex: Int): Boolean {
        if (!active || !canReorderQueue) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.REORDER, fromIndex = fromIndex, toIndex = toIndex),
        )
        return true
    }

    fun submitPlayPause(playing: Boolean): Boolean {
        if (!active || !canControlPlayback) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.PLAY_PAUSE, playing = playing),
        )
        return true
    }

    fun submitSeek(seconds: Double): Boolean {
        if (!active || !canControlPlayback) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.SEEK, seekSeconds = seconds),
        )
        return true
    }

    fun submitNext(): Boolean {
        if (!active || !canControlPlayback) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.NEXT),
        )
        return true
    }

    fun submitPrevious(): Boolean {
        if (!active || !canControlPlayback) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.PREVIOUS),
        )
        return true
    }

    fun submitPlayEntry(entryId: String): Boolean {
        if (!active || !canControlPlayback) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.PLAY_ENTRY, entryIds = listOf(entryId)),
        )
        return true
    }

    fun submitRepeat(repeat: Int): Boolean {
        if (!active || !canChangeRepeat) return false
        sendOrApplyAction(
            RaveProtocol.Packet.Action(sessionId!!, party!!.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.SET_REPEAT, repeat = repeat),
        )
        return true
    }

    fun onHostSettingsChanged() {
        val auth = hostAuthority ?: return
        if (!isHost) return
        val curTrack = CuePlayer.nowPlaying
        val hash = curTrack?.let { MusicLibrary.audioHash(it.location) }
        auth.updateHostPlayback(
            entry = auth.currentEntry,
            positionSeconds = CuePlayer.position,
            isPlaying = CuePlayer.isPlaying,
            hostSpeed = CueConfig.speed,
            hostPitch = CueConfig.pitch,
            hostRepeat = CueConfig.repeat,
            assetHash = hash,
        )
        sharedSpeed = CueConfig.speed
        sharedPitch = CueConfig.pitch
        sharedRepeat = CueConfig.repeat
        broadcastSnapshot(auth)
        broadcastEq()
    }

    fun onHostTrackEnded() {
        val auth = hostAuthority ?: return
        if (!isHost) return
        auth.onCurrentTrackEnded()
        syncHostAssetHash(auth)
        val snap = auth.snapshot()
        applySnapshotState(snap)
        broadcastSnapshot(auth)
    }

    fun onResourceReloadCompleted() {
        if (!active) return
        if (isHost) {
            val auth = hostAuthority ?: return
            val curTrack = CuePlayer.nowPlaying
            val hash = curTrack?.let { MusicLibrary.audioHash(it.location) }
            auth.updateHostPlayback(
                entry = auth.currentEntry,
                positionSeconds = CuePlayer.position,
                isPlaying = CuePlayer.isPlaying,
                hostSpeed = CueConfig.speed,
                hostPitch = CueConfig.pitch,
                hostRepeat = CueConfig.repeat,
                assetHash = hash,
            )
            broadcastSnapshot(auth)
        } else {
            val sid = sessionId ?: return
            val pid = party?.partyId ?: return
            val host = hostUuid ?: return
            bridge.sendToMember(host, RaveProtocol.encode(RaveProtocol.Packet.SnapshotRequest(sid, pid, lastAppliedRevision)))
        }
    }

    fun tick() {
        if (!active) return
        val now = System.currentTimeMillis()
        if (isHost) {
            val auth = hostAuthority ?: return
            if (now - lastHeartbeatMs >= SYNC_HEARTBEAT_MS) {
                lastHeartbeatMs = now
                if (CuePlayer.isSoundHeard) {
                    auth.syncLivePosition(CuePlayer.position, CuePlayer.isPlaying)
                }
                broadcastSnapshot(auth)
            }
        } else {
            val sid = sessionId ?: return
            val pid = party?.partyId ?: return
            val host = hostUuid ?: return
            if (now - lastPingMs >= PING_INTERVAL_MS) {
                lastPingMs = now
                bridge.sendToMember(host, RaveProtocol.encode(RaveProtocol.Packet.Ping(sid, pid, now)))
            }
            syncGuestPlayback(now)
        }
    }

    private fun syncHostAssetHash(auth: RaveHostAuthority) {
        val hash = auth.currentEntry?.trackId?.let(::parseId)?.let(MusicLibrary::get)?.let { MusicLibrary.audioHash(it.location) }
        auth.updateResolvedAssetHash(hash)
    }

    private fun sendOrApplyAction(action: RaveProtocol.Packet.Action) {
        if (isHost) {
            val auth = hostAuthority ?: return
            val self = party?.selfUuid ?: return
            when (auth.applyAction(self, action)) {
                is RaveHostAuthority.ActionResult.Accepted -> {
                    syncHostAssetHash(auth)
                    val forceSeek = action.kind == RaveProtocol.ActionKind.SEEK ||
                        action.kind == RaveProtocol.ActionKind.PREVIOUS ||
                        action.kind == RaveProtocol.ActionKind.PLAY_ENTRY
                    applySnapshotState(auth.snapshot(), forceSeek = forceSeek)
                    broadcastSnapshot(auth)
                }
                else -> {}
            }
        } else {
            val host = hostUuid ?: return
            bridge.sendToMember(host, RaveProtocol.encode(action))
        }
    }

    private fun handlePacket(senderUuid: String, packet: RaveProtocol.Packet) {
        val currentParty = party ?: return
        if (packet.partyId != currentParty.partyId) return

        when (packet) {
            is RaveProtocol.Packet.Invite -> {
                if (active || senderUuid == currentParty.selfUuid) return
                val alreadyShown = pendingInvite?.sessionId == packet.sessionId
                if (!alreadyShown) {
                    pendingInvite = PendingInvite(packet.sessionId, packet.partyId, packet.hostUuid, packet.hostName)
                    if (CueConfig.raveInvitations) {
                        lastInviteHandle = bridge.sendNotification(
                            message = "Join ${packet.hostName}'s Rave?",
                            durationMs = INVITE_DURATION_MS,
                            primaryLabel = "Join",
                            onPrimary = { joinRave() },
                            dismissLabel = "Dismiss",
                            onDismiss = { dismissInvite() },
                        )
                    }
                }
            }

            is RaveProtocol.Packet.JoinRequest -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                val isMember = currentParty.members.any { it.uuid == senderUuid }
                when (val res = auth.tryJoin(senderUuid, packet.playerName, isMember)) {
                    is RaveHostAuthority.JoinResult.Joined -> {
                        bridge.sendNotification("${packet.playerName} joined your Rave.", NOTICE_DURATION_MS)
                        bridge.sendToMember(senderUuid, RaveProtocol.encode(RaveProtocol.Packet.Snapshot(res.snapshot)))
                        broadcastSnapshot(auth)
                        broadcastEq()
                    }
                    is RaveHostAuthority.JoinResult.RequiresApproval -> {
                        auth.requestRejoin(senderUuid, packet.playerName, isMember)
                        bridge.sendNotification(
                            message = "${packet.playerName} wants to rejoin your Rave.",
                            durationMs = INVITE_DURATION_MS,
                            primaryLabel = "Approve",
                            onPrimary = { resolveRejoin(senderUuid, true) },
                            dismissLabel = "Decline",
                            onDismiss = { resolveRejoin(senderUuid, false) },
                        )
                    }
                    is RaveHostAuthority.JoinResult.Rejected -> {}
                }
            }

            is RaveProtocol.Packet.RejoinRequest -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                val isMember = currentParty.members.any { it.uuid == senderUuid }
                if (auth.requestRejoin(senderUuid, packet.playerName, isMember)) {
                    bridge.sendNotification(
                        message = "${packet.playerName} wants to rejoin your Rave.",
                        durationMs = INVITE_DURATION_MS,
                        primaryLabel = "Approve",
                        onPrimary = { resolveRejoin(senderUuid, true) },
                        dismissLabel = "Decline",
                        onDismiss = { resolveRejoin(senderUuid, false) },
                    )
                }
            }

            is RaveProtocol.Packet.RejoinDecision -> {
                val inv = pendingInvite ?: return
                if (packet.sessionId != inv.sessionId || senderUuid != inv.hostUuid) return
                rejoinPending = false
                if (packet.approved) {
                    kickedFromCurrent = false
                    statusBanner = "Approved! Joining ${inv.hostName}'s Rave..."
                } else {
                    statusBanner = "Rejoin request declined."
                }
            }

            is RaveProtocol.Packet.Leave -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                val name = participants.firstOrNull { it.uuid == senderUuid }?.name ?: senderUuid
                if (auth.leave(senderUuid)) {
                    bridge.sendNotification("$name left your Rave.", NOTICE_DURATION_MS)
                    broadcastSnapshot(auth)
                }
            }

            is RaveProtocol.Packet.Kicked -> {
                if (!active || packet.sessionId != sessionId || senderUuid != hostUuid) return
                kickedFromCurrent = true
                exitGuestSession()
                statusBanner = packet.reason
                bridge.sendNotification(packet.reason, NOTICE_DURATION_MS)
            }

            is RaveProtocol.Packet.End -> {
                if (pendingInvite?.sessionId == packet.sessionId && senderUuid == pendingInvite?.hostUuid) {
                    pendingInvite = null
                    bridge.retireNotification(lastInviteHandle)
                    lastInviteHandle = null
                }
                if (!active || packet.sessionId != sessionId || senderUuid != hostUuid) return
                exitGuestSession()
                statusBanner = packet.reason
                bridge.sendNotification(packet.reason, NOTICE_DURATION_MS)
            }

            is RaveProtocol.Packet.Action -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                when (auth.applyAction(senderUuid, packet)) {
                    is RaveHostAuthority.ActionResult.Accepted -> {
                        syncHostAssetHash(auth)
                        val forceSeek = packet.kind == RaveProtocol.ActionKind.SEEK ||
                            packet.kind == RaveProtocol.ActionKind.PREVIOUS ||
                            packet.kind == RaveProtocol.ActionKind.PLAY_ENTRY
                        applySnapshotState(auth.snapshot(), forceSeek = forceSeek)
                        broadcastSnapshot(auth)
                    }
                    else -> {}
                }
            }

            is RaveProtocol.Packet.Snapshot -> {
                val snap = packet.snapshot
                if (isHost) return
                if (!active) {
                    val inv = pendingInvite ?: return
                    if (joinRequestedSessionId != snap.sessionId) return
                    if (snap.sessionId != inv.sessionId || senderUuid != inv.hostUuid) return
                    enterGuestSession(snap)
                } else if (snap.sessionId == sessionId && senderUuid == hostUuid) {
                    if (snap.revision < lastAppliedRevision) return
                    applySnapshotState(snap)
                }
            }

            is RaveProtocol.Packet.SnapshotRequest -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                if (auth.isParticipant(senderUuid)) {
                    bridge.sendToMember(senderUuid, RaveProtocol.encode(RaveProtocol.Packet.Snapshot(auth.snapshot())))
                }
            }

            is RaveProtocol.Packet.Ping -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                val now = System.currentTimeMillis()
                bridge.sendToMember(
                    senderUuid,
                    RaveProtocol.encode(RaveProtocol.Packet.Pong(auth.sessionId, auth.partyId, packet.clientSendMs, now, now)),
                )
            }

            is RaveProtocol.Packet.Pong -> {
                if (!isGuest || packet.sessionId != sessionId || senderUuid != hostUuid) return
                val now = System.currentTimeMillis()
                hostClockOffsetMs = RaveSyncMath.updateClockOffset(
                    hostClockOffsetMs,
                    packet.clientSendMs,
                    packet.hostRecvMs,
                    packet.hostSendMs,
                    now,
                )
            }

            is RaveProtocol.Packet.StatusUpdate -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                if (auth.updateParticipantStatus(senderUuid, packet.status, packet.volumePercent, packet.downloadProgress, packet.muted)) {
                    applyParticipants(auth.snapshot().participants)
                }
            }

            is RaveProtocol.Packet.EqSync -> {
                if (!isGuest || packet.sessionId != sessionId || senderUuid != hostUuid) return
                hostEqEnabled = packet.enabled
                hostEqBands = packet.bands
            }

            is RaveProtocol.Packet.PackPropose -> {
                val auth = hostAuthority ?: return
                if (!isHost || packet.sessionId != auth.sessionId) return
                RavePackManager.addPendingApproval(packet.offer, packet.track)
                bridge.sendNotification(
                    message = "${packet.offer.ownerName} wants to share pack '${packet.offer.name}'.",
                    durationMs = INVITE_DURATION_MS,
                    primaryLabel = "Approve",
                    onPrimary = { resolvePackProposal(packet.offer.sha256Hex, true) },
                    dismissLabel = "Veto",
                    onDismiss = { resolvePackProposal(packet.offer.sha256Hex, false) },
                )
            }

            is RaveProtocol.Packet.PackDecision -> {
                if (!isGuest || packet.sessionId != sessionId || senderUuid != hostUuid) return
                if (!packet.approved) {
                    statusBanner = "Host vetoed the proposed resource pack."
                }
            }
        }
    }

    fun resolvePackProposal(sha256Hex: String, approved: Boolean) {
        val auth = hostAuthority ?: return
        if (!isHost) return
        val removed = RavePackManager.removePendingApproval(sha256Hex) ?: return
        val (offer, entry) = removed
        bridge.sendToMember(
            offer.ownerUuid,
            RaveProtocol.encode(RaveProtocol.Packet.PackDecision(auth.sessionId, auth.partyId, offer.sha256Hex, approved)),
        )
        if (approved) {
            auth.addApprovedPack(offer)
            auth.applyAction(
                offer.ownerUuid,
                RaveProtocol.Packet.Action(auth.sessionId, auth.partyId, UUID.randomUUID().toString(), RaveProtocol.ActionKind.ENQUEUE, tracks = listOf(entry)),
            )
            broadcastSnapshot(auth)
        }
    }

    private fun enterGuestSession(snap: RaveSnapshot) {
        soloSnapshot = CuePlayer.captureSoloSnapshot()
        RavePackManager.snapshotUserPacksIfNeeded()
        sessionId = snap.sessionId
        hostUuid = snap.hostUuid
        hostName = snap.participants.firstOrNull { it.role == RaveRole.HOST }?.name ?: snap.hostUuid
        role = RaveRole.GUEST
        active = true
        pendingInvite = pendingInvite?.copy(dismissed = true)
        lastAppliedRevision = 0L
        hostClockOffsetMs = null
        statusBanner = "Joined ${hostName}'s Rave."
        applySnapshotState(snap)
        bridge.sendToMember(snap.hostUuid, RaveProtocol.encode(RaveProtocol.Packet.Ping(snap.sessionId, snap.partyId, System.currentTimeMillis())))
    }

    private fun exitGuestSession() {
        val snap = soloSnapshot
        soloSnapshot = null
        RavePackManager.cleanupOnExit()
        resetSessionState()
        if (snap != null) {
            CuePlayer.restoreSoloSnapshot(snap)
        }
    }

    private fun resetSessionState() {
        active = false
        role = null
        sessionId = null
        hostUuid = null
        hostName = ""
        joinRequestedSessionId = null
        permissions = RavePermissions()
        sharedQueue.clear()
        participants.clear()
        currentEntry = null
        localMissingAudio = false
        tempoNudgeFactor = 1f
        lastAppliedRevision = 0L
        hostClockOffsetMs = null
        lastSyncTrackId = null
        lastSyncPlaying = false
    }

    private fun applySnapshotState(snap: RaveSnapshot, forceSeek: Boolean = false) {
        lastAppliedRevision = snap.revision
        permissions = snap.permissions
        sharedSpeed = snap.speed
        sharedPitch = snap.pitch
        sharedRepeat = snap.repeat
        currentEntry = snap.currentEntryId?.let { id ->
            RaveEntry(
                entryId = id,
                trackId = snap.currentTrackId ?: "",
                title = parseId(snap.currentTrackId ?: "")?.let(MusicLibrary::get)?.title ?: snap.currentTrackId.orEmpty(),
                artist = parseId(snap.currentTrackId ?: "")?.let(MusicLibrary::get)?.artist ?: "",
                durationSeconds = parseId(snap.currentTrackId ?: "")?.let(MusicLibrary::get)?.seconds ?: Double.NaN,
                contributorUuid = null,
                contributorName = null,
            )
        }
        sharedQueue.clear()
        sharedQueue.addAll(snap.queue)
        applyParticipants(snap.participants)

        val self = party?.selfUuid ?: ""
        RavePackManager.onApprovedPacksUpdated(snap.approvedPacks, self, snap.hostUuid, bridge)

        // Apply playback state to CuePlayer
        applyingAuthoritative = true
        try {
            val targetPos = RaveSyncMath.computeTargetPosition(
                positionAtRef = snap.positionSeconds,
                refHostTimeMs = snap.referenceTimeMs,
                localTimeMs = System.currentTimeMillis(),
                hostClockOffsetMs = hostClockOffsetMs ?: 0L,
                playing = snap.playing,
                speed = snap.speed,
                durationSeconds = currentEntry?.durationSeconds ?: Double.NaN,
            )
            val track = snap.currentTrackId?.let(::parseId)?.let(MusicLibrary::get)
            val hashMatches = isHost || track == null || snap.resolvedAssetHash == null ||
                MusicLibrary.audioHash(track.location).equals(snap.resolvedAssetHash, ignoreCase = true)

            if (snap.currentTrackId == null || track == null || !hashMatches) {
                localMissingAudio = snap.currentTrackId != null && (!hashMatches || track == null)
                CuePlayer.applyRavePlayback(null, 0.0, false)
                lastSyncTrackId = null
                lastSyncPlaying = false
            } else {
                localMissingAudio = false
                val trackChanged = lastSyncTrackId != track.id
                val playChanged = lastSyncPlaying != snap.playing
                if (trackChanged || playChanged || forceSeek) {
                    val compensated = if (isGuest && snap.playing) {
                        (targetPos + CuePlayer.estimatedStartupLatencySec * snap.speed).coerceAtLeast(0.0)
                    } else {
                        targetPos
                    }
                    CuePlayer.applyRavePlayback(track, compensated, snap.playing)
                    lastSyncTrackId = track.id
                    lastSyncPlaying = snap.playing
                    lastHardResyncMs = System.currentTimeMillis()
                } else if (isGuest && CuePlayer.isSoundHeard) {
                    val plan = RaveSyncMath.planCorrection(CuePlayer.position, targetPos, snap.playing)
                    when (plan.action) {
                        RaveSyncMath.CorrectionAction.NONE -> tempoNudgeFactor = 1f
                        RaveSyncMath.CorrectionAction.NUDGE -> tempoNudgeFactor = plan.tempoFactor
                        RaveSyncMath.CorrectionAction.HARD_RESYNC -> {
                            val now = System.currentTimeMillis()
                            if (now - lastHardResyncMs >= 2000L) {
                                tempoNudgeFactor = 1f
                                lastHardResyncMs = now
                                val compensated = (plan.targetSeconds + CuePlayer.estimatedStartupLatencySec * snap.speed).coerceAtLeast(0.0)
                                CuePlayer.applyRavePlayback(track, compensated, snap.playing)
                            }
                        }
                    }
                }
            }
        } finally {
            applyingAuthoritative = false
        }
    }

    private fun syncGuestPlayback(nowMs: Long) {
        val entry = currentEntry ?: return
        val track = parseId(entry.trackId)?.let(MusicLibrary::get) ?: return
        if (localMissingAudio || !lastSyncPlaying) return
        val target = RaveSyncMath.computeTargetPosition(
            positionAtRef = CuePlayer.position,
            refHostTimeMs = nowMs,
            localTimeMs = nowMs,
            hostClockOffsetMs = 0L,
            playing = true,
            speed = sharedSpeed,
            durationSeconds = track.seconds,
        )
        // Periodic drift check is driven by incoming heartbeats; keep nudge bounded
        if (kotlin.math.abs(CuePlayer.position - target) > RaveSyncMath.HARD_RESYNC_SECONDS) {
            tempoNudgeFactor = 1f
        }
    }

    private fun applyParticipants(list: List<RaveParticipant>) {
        participants.clear()
        participants.addAll(list)
    }

    private fun broadcastSnapshot(auth: RaveHostAuthority) {
        val snap = auth.snapshot()
        val encoded = RaveProtocol.encode(RaveProtocol.Packet.Snapshot(snap))
        for (p in snap.participants) {
            if (p.uuid != auth.hostUuid) {
                bridge.sendToMember(p.uuid, encoded)
            }
        }
    }

    private fun broadcastEq() {
        val auth = hostAuthority ?: return
        if (!isHost) return
        val bands = floatArrayOf(
            CueConfig.eq60, CueConfig.eq230, CueConfig.eq910,
            CueConfig.eq3600, CueConfig.eq7000, CueConfig.eq14000,
        )
        val encoded = RaveProtocol.encode(RaveProtocol.Packet.EqSync(auth.sessionId, auth.partyId, CueConfig.eqEnabled, bands))
        for (p in auth.snapshot().participants) {
            if (p.uuid != auth.hostUuid) {
                bridge.sendToMember(p.uuid, encoded)
            }
        }
    }

    private fun onPartyChanged(next: PartyInfo?) {
        val prev = party
        party = next
        if (next == null) {
            onPartyLeft()
            return
        }
        val nextUuids = next.members.map { it.uuid }.toSet()
        // If host is active, invite newly joined party members
        if (isHost) {
            val auth = hostAuthority
            if (auth != null) {
                for (m in next.members) {
                    if (m.uuid !in knownMemberUuids && m.uuid != next.selfUuid) {
                        bridge.sendToMember(
                            m.uuid,
                            RaveProtocol.encode(RaveProtocol.Packet.Invite(auth.sessionId, auth.partyId, auth.hostUuid, auth.hostName)),
                        )
                    }
                }
                // Remove any participant who left the party
                for (p in participants.toList()) {
                    if (p.uuid !in nextUuids && p.uuid != next.selfUuid) {
                        if (auth.leave(p.uuid)) {
                            bridge.sendNotification("${p.name} left the party.", NOTICE_DURATION_MS)
                            broadcastSnapshot(auth)
                        }
                    }
                }
            }
        } else if (isGuest) {
            // Host disconnected from party -> end Rave for everyone
            val hostStillInParty = next.members.any { it.uuid == hostUuid && it.online }
            if (!hostStillInParty && prev != null) {
                exitGuestSession()
                statusBanner = "Host disconnected. Rave ended."
                bridge.sendNotification("Host disconnected. Rave ended.", NOTICE_DURATION_MS)
            }
        }
        knownMemberUuids.clear()
        knownMemberUuids.addAll(nextUuids)
    }

    private fun onPartyLeft() {
        knownMemberUuids.clear()
        pendingInvite = null
        bridge.retireNotification(lastInviteHandle)
        lastInviteHandle = null
        if (isHost) {
            endRave("Party ended. Rave closed.")
        } else if (isGuest) {
            exitGuestSession()
            statusBanner = "Left the party. Rave closed."
        }
    }
}
