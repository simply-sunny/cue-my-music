package mix.cuemymusic.client.rave

import mix.cuemymusic.client.config.REPEAT_OFF

enum class RaveRole { HOST, GUEST }

enum class RaveParticipantStatus {
    TUNED_IN,
    DOWNLOADING,
    RELOADING,
    RECONNECTING,
    MISSING_AUDIO,
    MUTED,
}

data class RavePermissions(
    val allowPlayback: Boolean = true,
    val allowReorder: Boolean = true,
    val allowDeleteOthers: Boolean = true,
    val allowRepeat: Boolean = false,
)

data class RaveEntry(
    val entryId: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val durationSeconds: Double,
    val contributorUuid: String?,
    val contributorName: String?,
    val packSha256: String? = null,
    val pending: Boolean = false,
)

data class RaveParticipant(
    val uuid: String,
    val name: String,
    val role: RaveRole,
    val status: RaveParticipantStatus = RaveParticipantStatus.TUNED_IN,
    val volumePercent: Int? = null,
    val downloadProgress: Float? = null,
    val muted: Boolean = false,
)

data class RavePackOffer(
    val sha256Hex: String,
    val name: String,
    val ownerUuid: String,
    val ownerName: String,
    val sizeBytes: Long,
    val sourceKind: String,
    val approved: Boolean,
    val conflictsWith: List<String> = emptyList(),
)

data class RaveSnapshot(
    val sessionId: String,
    val partyId: String,
    val hostUuid: String,
    val revision: Long,
    val queue: List<RaveEntry>,
    val currentEntryId: String?,
    val currentTrackId: String?,
    val resolvedAssetHash: String?,
    val positionSeconds: Double,
    val referenceTimeMs: Long,
    val playing: Boolean,
    val speed: Float,
    val pitch: Float,
    val repeat: Int = REPEAT_OFF,
    val permissions: RavePermissions = RavePermissions(),
    val manifestRevision: Long = 0L,
    val approvedPacks: List<RavePackOffer> = emptyList(),
    val participants: List<RaveParticipant> = emptyList(),
)

data class SoloSnapshot(
    val currentTrackId: String?,
    val positionSeconds: Double,
    val wasPlaying: Boolean,
    val idle: Boolean,
    val listKey: String?,
    val listTrackIds: List<String>,
    val listIndex: Int,
    val queue: List<Pair<String, String?>>,
)
