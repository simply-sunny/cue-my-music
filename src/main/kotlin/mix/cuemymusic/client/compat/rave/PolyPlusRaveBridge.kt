package mix.cuemymusic.client.compat.rave

import mix.cuemymusic.client.player.Integrations
import mix.cuemymusic.client.rave.NullRaveBridge
import mix.cuemymusic.client.rave.PartyInfo
import mix.cuemymusic.client.rave.PartyMemberInfo
import mix.cuemymusic.client.rave.RaveBridge
import org.polyfrost.polyplus.api.party.PartyRaveApi
import org.polyfrost.polyplus.api.party.RavePartySnapshot
import java.nio.file.Path

/**
 * Loads [PolyPlusRaveBridge] only when PolyPlus is present at runtime and exposes [PartyRaveApi].
 * Falls back to [NullRaveBridge] otherwise so solo operation never requires PolyPlus.
 */
object RaveBridgeLoader {
    fun load(): RaveBridge {
        if (LoopbackRaveBridge.isEnabled()) return LoopbackRaveBridge()
        if (!Integrations.polyPlusLoaded) return NullRaveBridge
        return runCatching {
            Class.forName("org.polyfrost.polyplus.api.party.PartyRaveApi")
            PolyPlusRaveBridge()
        }.getOrElse { NullRaveBridge }
    }
}

private class PolyPlusRaveBridge : RaveBridge {
    override val available: Boolean = true

    override fun currentParty(): PartyInfo? = PartyRaveApi.currentParty()?.toInfo()

    override fun isTransportReady(): Boolean = PartyRaveApi.isTransportReady()

    override fun addPartyListener(listener: (PartyInfo?) -> Unit): AutoCloseable =
        PartyRaveApi.addPartyListener { snap -> listener(snap?.toInfo()) }

    override fun addPartyLeftListener(listener: (String) -> Unit): AutoCloseable =
        PartyRaveApi.addPartyLeftListener(listener)

    override fun setMessageHandler(handler: ((senderUuid: String, payload: ByteArray) -> Unit)?) {
        PartyRaveApi.setMessageHandler(handler)
    }

    override fun sendToMember(targetUuid: String, payload: ByteArray): Boolean =
        PartyRaveApi.sendToMember(targetUuid, payload)

    override fun broadcast(payload: ByteArray): Int =
        PartyRaveApi.broadcast(payload)

    override fun registerSharedPack(sha256Hex: String, bytes: ByteArray) {
        PartyRaveApi.registerSharedPack(sha256Hex, bytes)
    }

    override fun unregisterSharedPack(sha256Hex: String) {
        PartyRaveApi.unregisterSharedPack(sha256Hex)
    }

    override fun clearSharedPacks() {
        PartyRaveApi.clearSharedPacks()
    }

    override fun requestPack(
        ownerUuid: String,
        sha256Hex: String,
        destination: Path,
        onProgress: (Long, Long) -> Unit,
        onComplete: (Result<Path>) -> Unit,
    ): AutoCloseable = PartyRaveApi.requestPack(ownerUuid, sha256Hex, destination, onProgress, onComplete)

    override fun sendNotification(
        message: String,
        durationMs: Float,
        primaryLabel: String?,
        onPrimary: (() -> Unit)?,
        dismissLabel: String?,
        onDismiss: (() -> Unit)?,
    ): Any? = PartyRaveApi.sendNotification(message, durationMs, primaryLabel, onPrimary, dismissLabel, onDismiss)

    override fun retireNotification(handle: Any?) {
        PartyRaveApi.retireNotification(handle)
    }

    private fun RavePartySnapshot.toInfo(): PartyInfo = PartyInfo(
        partyId = partyId,
        leaderUuid = leaderUuid,
        selfUuid = selfUuid,
        members = members.map { m -> PartyMemberInfo(m.uuid, m.name, m.online) },
    )
}
