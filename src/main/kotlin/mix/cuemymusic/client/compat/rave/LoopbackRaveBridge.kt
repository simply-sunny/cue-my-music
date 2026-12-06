package mix.cuemymusic.client.compat.rave

import mix.cuemymusic.client.rave.PartyInfo
import mix.cuemymusic.client.rave.PartyMemberInfo
import mix.cuemymusic.client.rave.RaveBridge
import org.polyfrost.oneconfig.api.notifications.v1.Notification
import org.polyfrost.oneconfig.api.notifications.v1.NotificationAction
import org.polyfrost.oneconfig.api.notifications.v1.Notifications
import org.polyfrost.oneconfig.api.notifications.v1.NotificationsManager
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Localhost TCP loopback bridge for testing Rave across two offline dev clients on the same machine.
 * Activated only when `-Dcmm.rave.loopback=true` is set.
 */
internal class LoopbackRaveBridge : RaveBridge {
    companion object {
        private val LOGGER = LoggerFactory.getLogger("cuemymusic-rave-loopback")
        private const val PORT = 25991
        private const val FRAME_HELLO: Byte = 1
        private const val FRAME_ROSTER: Byte = 2
        private const val FRAME_MSG: Byte = 3
        private const val FRAME_PACK_REQ: Byte = 4
        private const val FRAME_PACK_DATA: Byte = 5
        private const val FRAME_PACK_ERR: Byte = 6

        fun isEnabled(): Boolean = java.lang.Boolean.getBoolean("cmm.rave.loopback")
    }

    override val available: Boolean = true

    private val selfUuid: String = mc.user.profileId.toString()
    private val selfName: String = mc.user.name

    private val partyListeners = CopyOnWriteArrayList<(PartyInfo?) -> Unit>()
    private val leftListeners = CopyOnWriteArrayList<(String) -> Unit>()
    @Volatile private var messageHandler: ((String, ByteArray) -> Unit)? = null
    @Volatile private var current: PartyInfo? = null

    private val sharedPacks = ConcurrentHashMap<String, ByteArray>()
    private val pendingPackRequests = ConcurrentHashMap<String, Triple<Path, (Long, Long) -> Unit, (Result<Path>) -> Unit>>()

    @Volatile private var clientOut: DataOutputStream? = null
    private val hubClients = ConcurrentHashMap<String, Pair<String, DataOutputStream>>()

    init {
        startHubIfFree()
        connectToHub()
    }

    private fun startHubIfFree() {
        val server = runCatching { ServerSocket(PORT, 8, InetAddress.getLoopbackAddress()) }.getOrNull() ?: return
        thread(isDaemon = true, name = "cmm-rave-loopback-hub") {
            LOGGER.info("Started Rave loopback hub on 127.0.0.1:{}", PORT)
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "cmm-rave-hub-peer") { handleHubPeer(sock) }
            }
        }
    }

    private fun handleHubPeer(sock: Socket) {
        var peerUuid: String? = null
        try {
            val input = DataInputStream(sock.getInputStream().buffered())
            val output = DataOutputStream(sock.getOutputStream().buffered())
            while (true) {
                val type = input.readByte()
                when (type) {
                    FRAME_HELLO -> {
                        val uuid = input.readUTF()
                        val name = input.readUTF()
                        peerUuid = uuid
                        hubClients[uuid] = name to output
                        broadcastRoster()
                    }
                    FRAME_MSG, FRAME_PACK_REQ, FRAME_PACK_DATA, FRAME_PACK_ERR -> {
                        val target = input.readUTF()
                        val sender = input.readUTF()
                        val key = if (type != FRAME_MSG) input.readUTF() else ""
                        val len = input.readInt()
                        val data = ByteArray(len).also { input.readFully(it) }
                        if (target.isEmpty()) {
                            for ((u, pair) in hubClients) {
                                if (u != sender) sendHubFrame(pair.second, type, target, sender, key, data)
                            }
                        } else {
                            hubClients[target]?.let { sendHubFrame(it.second, type, target, sender, key, data) }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Peer disconnected
        } finally {
            if (peerUuid != null) {
                hubClients.remove(peerUuid)
                broadcastRoster()
            }
            runCatching { sock.close() }
        }
    }

    private fun broadcastRoster() {
        val members = hubClients.entries.toList()
        for ((_, pair) in members) {
            synchronized(pair.second) {
                runCatching {
                    pair.second.writeByte(FRAME_ROSTER.toInt())
                    pair.second.writeInt(members.size)
                    for ((u, m) in members) {
                        pair.second.writeUTF(u)
                        pair.second.writeUTF(m.first)
                    }
                    pair.second.flush()
                }
            }
        }
    }

    private fun sendHubFrame(out: DataOutputStream, type: Byte, target: String, sender: String, key: String, data: ByteArray) {
        synchronized(out) {
            runCatching {
                out.writeByte(type.toInt())
                out.writeUTF(target)
                out.writeUTF(sender)
                if (type != FRAME_MSG) out.writeUTF(key)
                out.writeInt(data.size)
                out.write(data)
                out.flush()
            }
        }
    }

    private fun connectToHub() {
        thread(isDaemon = true, name = "cmm-rave-loopback-client") {
            while (true) {
                try {
                    Socket(InetAddress.getLoopbackAddress(), PORT).use { sock ->
                        val input = DataInputStream(sock.getInputStream().buffered())
                        val out = DataOutputStream(sock.getOutputStream().buffered())
                        clientOut = out
                        synchronized(out) {
                            out.writeByte(FRAME_HELLO.toInt())
                            out.writeUTF(selfUuid)
                            out.writeUTF(selfName)
                            out.flush()
                        }
                        while (true) {
                            when (val type = input.readByte()) {
                                FRAME_ROSTER -> {
                                    val n = input.readInt()
                                    val list = ArrayList<PartyMemberInfo>(n)
                                    for (i in 0 until n) {
                                        list.add(PartyMemberInfo(input.readUTF(), input.readUTF(), online = true))
                                    }
                                    val info = PartyInfo("local-dev-party", list.firstOrNull()?.uuid ?: selfUuid, selfUuid, list)
                                    current = info
                                    for (l in partyListeners) l(info)
                                }
                                FRAME_MSG -> {
                                    input.readUTF() // target
                                    val sender = input.readUTF()
                                    val len = input.readInt()
                                    val payload = ByteArray(len).also { input.readFully(it) }
                                    messageHandler?.invoke(sender, payload)
                                }
                                FRAME_PACK_REQ -> {
                                    input.readUTF()
                                    val sender = input.readUTF()
                                    val sha = input.readUTF()
                                    val len = input.readInt()
                                    if (len > 0) input.readFully(ByteArray(len))
                                    val bytes = sharedPacks[sha.lowercase()]
                                    if (bytes != null) {
                                        sendClientFrame(FRAME_PACK_DATA, sender, sha, bytes)
                                    } else {
                                        sendClientFrame(FRAME_PACK_ERR, sender, sha, ByteArray(0))
                                    }
                                }
                                FRAME_PACK_DATA -> {
                                    input.readUTF()
                                    input.readUTF()
                                    val sha = input.readUTF().lowercase()
                                    val len = input.readInt()
                                    val bytes = ByteArray(len).also { input.readFully(it) }
                                    pendingPackRequests.remove(sha)?.let { (dest, onProgress, onComplete) ->
                                        runCatching {
                                            dest.parent?.let { Files.createDirectories(it) }
                                            Files.write(dest, bytes)
                                            onProgress(bytes.size.toLong(), bytes.size.toLong())
                                            dest
                                        }.let(onComplete)
                                    }
                                }
                                FRAME_PACK_ERR -> {
                                    input.readUTF()
                                    input.readUTF()
                                    val sha = input.readUTF().lowercase()
                                    val len = input.readInt()
                                    if (len > 0) input.readFully(ByteArray(len))
                                    pendingPackRequests.remove(sha)?.third?.invoke(
                                        Result.failure(IllegalStateException("Owner no longer shares pack $sha")),
                                    )
                                }
                            }
                        }
                    }
                } catch (_: Throwable) {
                    clientOut = null
                    Thread.sleep(1000)
                }
            }
        }
    }

    private fun sendClientFrame(type: Byte, target: String, key: String, data: ByteArray): Boolean {
        val out = clientOut ?: return false
        return runCatching {
            synchronized(out) {
                out.writeByte(type.toInt())
                out.writeUTF(target)
                out.writeUTF(selfUuid)
                if (type != FRAME_MSG) out.writeUTF(key)
                out.writeInt(data.size)
                out.write(data)
                out.flush()
            }
            true
        }.getOrDefault(false)
    }

    override fun currentParty(): PartyInfo? = current
    override fun isTransportReady(): Boolean = clientOut != null

    override fun addPartyListener(listener: (PartyInfo?) -> Unit): AutoCloseable {
        partyListeners.add(listener)
        return AutoCloseable { partyListeners.remove(listener) }
    }

    override fun addPartyLeftListener(listener: (String) -> Unit): AutoCloseable {
        leftListeners.add(listener)
        return AutoCloseable { leftListeners.remove(listener) }
    }

    override fun setMessageHandler(handler: ((String, ByteArray) -> Unit)?) {
        messageHandler = handler
    }

    override fun sendToMember(targetUuid: String, payload: ByteArray): Boolean =
        sendClientFrame(FRAME_MSG, targetUuid, "", payload)

    override fun broadcast(payload: ByteArray): Int {
        val members = current?.members?.filter { it.uuid != selfUuid } ?: return 0
        return if (sendClientFrame(FRAME_MSG, "", "", payload)) members.size else 0
    }

    override fun registerSharedPack(sha256Hex: String, bytes: ByteArray) {
        sharedPacks[sha256Hex.lowercase()] = bytes
    }

    override fun unregisterSharedPack(sha256Hex: String) {
        sharedPacks.remove(sha256Hex.lowercase())
    }

    override fun clearSharedPacks() {
        sharedPacks.clear()
    }

    override fun requestPack(
        ownerUuid: String,
        sha256Hex: String,
        destination: Path,
        onProgress: (Long, Long) -> Unit,
        onComplete: (Result<Path>) -> Unit,
    ): AutoCloseable {
        val sha = sha256Hex.lowercase()
        pendingPackRequests[sha] = Triple(destination, onProgress, onComplete)
        if (!sendClientFrame(FRAME_PACK_REQ, ownerUuid, sha, ByteArray(0))) {
            pendingPackRequests.remove(sha)
            onComplete(Result.failure(IllegalStateException("Loopback transport not connected")))
        }
        return AutoCloseable { pendingPackRequests.remove(sha) }
    }

    override fun sendNotification(
        message: String,
        durationMs: Float,
        primaryLabel: String?,
        onPrimary: (() -> Unit)?,
        dismissLabel: String?,
        onDismiss: (() -> Unit)?,
    ): Any? {
        val builder = Notifications.builder("Rave (Local)", message).duration(durationMs)
        if (primaryLabel != null && onPrimary != null) {
            builder.action(NotificationAction(primaryLabel, primary = true, onClick = { mc.execute(onPrimary) }))
        }
        if (dismissLabel != null) {
            builder.action(NotificationAction(dismissLabel, onClick = { if (onDismiss != null) mc.execute(onDismiss) }))
        }
        return builder.send()
    }

    override fun retireNotification(handle: Any?) {
        val n = handle as? Notification ?: return
        NotificationsManager.remove(n)
    }
}
