package mix.cuemymusic.client.rave

import java.nio.file.Path

data class PartyMemberInfo(
    val uuid: String,
    val name: String?,
    val online: Boolean,
)

data class PartyInfo(
    val partyId: String,
    val leaderUuid: String,
    val selfUuid: String,
    val members: List<PartyMemberInfo>,
)

/**
 * Optional integration boundary between Cue My Music and PolyPlus.
 * When PolyPlus is absent, [NullRaveBridge] is used so ordinary solo operation has zero dependency on PolyPlus.
 */
interface RaveBridge {
    val available: Boolean

    fun currentParty(): PartyInfo?
    fun isTransportReady(): Boolean
    fun addPartyListener(listener: (PartyInfo?) -> Unit): AutoCloseable
    fun addPartyLeftListener(listener: (String) -> Unit): AutoCloseable
    fun setMessageHandler(handler: ((senderUuid: String, payload: ByteArray) -> Unit)?)
    fun sendToMember(targetUuid: String, payload: ByteArray): Boolean
    fun broadcast(payload: ByteArray): Int

    fun registerSharedPack(sha256Hex: String, bytes: ByteArray)
    fun unregisterSharedPack(sha256Hex: String)
    fun clearSharedPacks()
    fun requestPack(
        ownerUuid: String,
        sha256Hex: String,
        destination: Path,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit,
        onComplete: (Result<Path>) -> Unit,
    ): AutoCloseable

    fun sendNotification(
        message: String,
        durationMs: Float,
        primaryLabel: String? = null,
        onPrimary: (() -> Unit)? = null,
        dismissLabel: String? = null,
        onDismiss: (() -> Unit)? = null,
    ): Any?

    fun retireNotification(handle: Any?)
}

object NullRaveBridge : RaveBridge {
    override val available: Boolean = false
    override fun currentParty(): PartyInfo? = null
    override fun isTransportReady(): Boolean = false
    override fun addPartyListener(listener: (PartyInfo?) -> Unit): AutoCloseable = AutoCloseable {}
    override fun addPartyLeftListener(listener: (String) -> Unit): AutoCloseable = AutoCloseable {}
    override fun setMessageHandler(handler: ((senderUuid: String, payload: ByteArray) -> Unit)?) {}
    override fun sendToMember(targetUuid: String, payload: ByteArray): Boolean = false
    override fun broadcast(payload: ByteArray): Int = 0
    override fun registerSharedPack(sha256Hex: String, bytes: ByteArray) {}
    override fun unregisterSharedPack(sha256Hex: String) {}
    override fun clearSharedPacks() {}
    override fun requestPack(
        ownerUuid: String,
        sha256Hex: String,
        destination: Path,
        onProgress: (Long, Long) -> Unit,
        onComplete: (Result<Path>) -> Unit,
    ): AutoCloseable {
        onComplete(Result.failure(IllegalStateException("PolyPlus is not available")))
        return AutoCloseable {}
    }

    override fun sendNotification(
        message: String,
        durationMs: Float,
        primaryLabel: String?,
        onPrimary: (() -> Unit)?,
        dismissLabel: String?,
        onDismiss: (() -> Unit)?,
    ): Any? = null

    override fun retireNotification(handle: Any?) {}
}
