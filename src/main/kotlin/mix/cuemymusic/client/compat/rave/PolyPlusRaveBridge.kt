package mix.cuemymusic.client.compat.rave

import mix.cuemymusic.client.player.Integrations
import mix.cuemymusic.client.rave.NullRaveBridge
import mix.cuemymusic.client.rave.PartyInfo
import mix.cuemymusic.client.rave.PartyMemberInfo
import mix.cuemymusic.client.rave.RaveBridge
import java.lang.reflect.InvocationTargetException
import java.nio.file.Path

object RaveBridgeLoader {
    fun load(): RaveBridge {
        if (LoopbackRaveBridge.isEnabled()) return LoopbackRaveBridge()
        if (!Integrations.polyPlusLoaded) return NullRaveBridge
        return runCatching { PolyPlusRaveBridge() }.getOrDefault(NullRaveBridge)
    }
}

/** Reflective because the PolyPlus releases on most versions don't ship the party API yet. */
private class PolyPlusRaveBridge : RaveBridge {
    private val api = Class.forName("org.polyfrost.polyplus.api.party.PartyRaveApi")
    private val instance = api.getField("INSTANCE").get(null)
    private val methods = api.methods.associateBy { it.name }

    override val available: Boolean = true

    init {
        checkNotNull(methods["currentParty"])
    }

    override fun currentParty(): PartyInfo? = call("currentParty")?.toInfo()

    override fun isTransportReady(): Boolean = call("isTransportReady") as Boolean

    override fun addPartyListener(listener: (PartyInfo?) -> Unit): AutoCloseable {
        val forward: (Any?) -> Unit = { listener(it?.toInfo()) }
        return call("addPartyListener", forward) as AutoCloseable
    }

    override fun addPartyLeftListener(listener: (String) -> Unit): AutoCloseable =
        call("addPartyLeftListener", listener) as AutoCloseable

    override fun setMessageHandler(handler: ((senderUuid: String, payload: ByteArray) -> Unit)?) {
        call("setMessageHandler", handler)
    }

    override fun sendToMember(targetUuid: String, payload: ByteArray): Boolean =
        call("sendToMember", targetUuid, payload) as Boolean

    override fun broadcast(payload: ByteArray): Int = call("broadcast", payload) as Int

    override fun registerSharedPack(sha256Hex: String, bytes: ByteArray) {
        call("registerSharedPack", sha256Hex, bytes)
    }

    override fun unregisterSharedPack(sha256Hex: String) {
        call("unregisterSharedPack", sha256Hex)
    }

    override fun clearSharedPacks() {
        call("clearSharedPacks")
    }

    override fun requestPack(
        ownerUuid: String,
        sha256Hex: String,
        destination: Path,
        onProgress: (Long, Long) -> Unit,
        onComplete: (Result<Path>) -> Unit,
    ): AutoCloseable = call("requestPack", ownerUuid, sha256Hex, destination, onProgress, onComplete) as AutoCloseable

    override fun sendNotification(
        message: String,
        durationMs: Float,
        primaryLabel: String?,
        onPrimary: (() -> Unit)?,
        dismissLabel: String?,
        onDismiss: (() -> Unit)?,
    ): Any? = call("sendNotification", message, durationMs, primaryLabel, onPrimary, dismissLabel, onDismiss)

    override fun retireNotification(handle: Any?) {
        call("retireNotification", handle)
    }

    private fun call(name: String, vararg args: Any?): Any? = try {
        methods.getValue(name).invoke(instance, *args)
    } catch (e: InvocationTargetException) {
        throw e.targetException
    }

    private fun Any.toInfo() = PartyInfo(
        partyId = get("getPartyId") as String,
        leaderUuid = get("getLeaderUuid") as String,
        selfUuid = get("getSelfUuid") as String,
        members = (get("getMembers") as List<*>).filterNotNull().map {
            PartyMemberInfo(it.get("getUuid") as String, it.get("getName") as String?, it.get("getOnline") as Boolean)
        },
    )

    private fun Any.get(getter: String): Any? = javaClass.getMethod(getter).invoke(this)
}
