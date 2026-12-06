package mix.cuemymusic.client.rave

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Wire protocol for Rave session messages over PolyPlus EOS P2P.
 * Every message carries [PROTOCOL_VERSION], [sessionId], and [partyId] so stale or cross-session packets are rejected.
 */
object RaveProtocol {
    const val PROTOCOL_VERSION = 1
    private val gson = Gson()

    sealed class Packet {
        abstract val sessionId: String
        abstract val partyId: String

        data class Invite(
            override val sessionId: String,
            override val partyId: String,
            val hostUuid: String,
            val hostName: String,
        ) : Packet()

        data class JoinRequest(
            override val sessionId: String,
            override val partyId: String,
            val playerUuid: String,
            val playerName: String,
        ) : Packet()

        data class RejoinRequest(
            override val sessionId: String,
            override val partyId: String,
            val playerUuid: String,
            val playerName: String,
        ) : Packet()

        data class RejoinDecision(
            override val sessionId: String,
            override val partyId: String,
            val approved: Boolean,
        ) : Packet()

        data class Leave(
            override val sessionId: String,
            override val partyId: String,
            val playerUuid: String,
        ) : Packet()

        data class Kicked(
            override val sessionId: String,
            override val partyId: String,
            val reason: String,
        ) : Packet()

        data class End(
            override val sessionId: String,
            override val partyId: String,
            val reason: String,
        ) : Packet()

        data class Snapshot(
            val snapshot: RaveSnapshot,
        ) : Packet() {
            override val sessionId: String get() = snapshot.sessionId
            override val partyId: String get() = snapshot.partyId
        }

        data class Action(
            override val sessionId: String,
            override val partyId: String,
            val requestId: String,
            val kind: ActionKind,
            val entryIds: List<String> = emptyList(),
            val tracks: List<RaveEntry> = emptyList(),
            val fromIndex: Int = -1,
            val toIndex: Int = -1,
            val seekSeconds: Double = 0.0,
            val playing: Boolean = false,
            val repeat: Int = 0,
            val playNext: Boolean = false,
        ) : Packet()

        data class Ping(
            override val sessionId: String,
            override val partyId: String,
            val clientSendMs: Long,
        ) : Packet()

        data class Pong(
            override val sessionId: String,
            override val partyId: String,
            val clientSendMs: Long,
            val hostRecvMs: Long,
            val hostSendMs: Long,
        ) : Packet()

        data class StatusUpdate(
            override val sessionId: String,
            override val partyId: String,
            val status: RaveParticipantStatus,
            val volumePercent: Int? = null,
            val downloadProgress: Float? = null,
            val muted: Boolean = false,
        ) : Packet()

        data class EqSync(
            override val sessionId: String,
            override val partyId: String,
            val enabled: Boolean,
            val bands: FloatArray,
        ) : Packet() {
            override fun equals(other: Any?): Boolean =
                other is EqSync && sessionId == other.sessionId && partyId == other.partyId &&
                    enabled == other.enabled && bands.contentEquals(other.bands)

            override fun hashCode(): Int = bands.contentHashCode()
        }

        data class PackPropose(
            override val sessionId: String,
            override val partyId: String,
            val offer: RavePackOffer,
            val track: RaveEntry,
        ) : Packet()

        data class PackDecision(
            override val sessionId: String,
            override val partyId: String,
            val sha256Hex: String,
            val approved: Boolean,
        ) : Packet()

        data class SnapshotRequest(
            override val sessionId: String,
            override val partyId: String,
            val lastKnownRevision: Long,
        ) : Packet()
    }

    enum class ActionKind {
        ENQUEUE,
        PLAY_NEXT,
        REMOVE,
        REORDER,
        PLAY_PAUSE,
        NEXT,
        PREVIOUS,
        SEEK,
        SET_REPEAT,
        PLAY_ENTRY,
    }

    fun encode(packet: Packet): ByteArray {
        val obj = JsonObject()
        obj.addProperty("v", PROTOCOL_VERSION)
        obj.addProperty("sid", packet.sessionId)
        obj.addProperty("pid", packet.partyId)
        when (packet) {
            is Packet.Invite -> {
                obj.addProperty("t", "invite")
                obj.addProperty("hu", packet.hostUuid)
                obj.addProperty("hn", packet.hostName)
            }
            is Packet.JoinRequest -> {
                obj.addProperty("t", "join_req")
                obj.addProperty("pu", packet.playerUuid)
                obj.addProperty("pn", packet.playerName)
            }
            is Packet.RejoinRequest -> {
                obj.addProperty("t", "rejoin_req")
                obj.addProperty("pu", packet.playerUuid)
                obj.addProperty("pn", packet.playerName)
            }
            is Packet.RejoinDecision -> {
                obj.addProperty("t", "rejoin_dec")
                obj.addProperty("ok", packet.approved)
            }
            is Packet.Leave -> {
                obj.addProperty("t", "leave")
                obj.addProperty("pu", packet.playerUuid)
            }
            is Packet.Kicked -> {
                obj.addProperty("t", "kicked")
                obj.addProperty("r", packet.reason)
            }
            is Packet.End -> {
                obj.addProperty("t", "end")
                obj.addProperty("r", packet.reason)
            }
            is Packet.Snapshot -> {
                obj.addProperty("t", "snap")
                obj.add("s", gson.toJsonTree(packet.snapshot))
            }
            is Packet.Action -> {
                obj.addProperty("t", "act")
                obj.addProperty("rid", packet.requestId)
                obj.addProperty("k", packet.kind.name)
                if (packet.entryIds.isNotEmpty()) obj.add("eids", gson.toJsonTree(packet.entryIds))
                if (packet.tracks.isNotEmpty()) obj.add("tr", gson.toJsonTree(packet.tracks))
                if (packet.fromIndex >= 0) obj.addProperty("from", packet.fromIndex)
                if (packet.toIndex >= 0) obj.addProperty("to", packet.toIndex)
                obj.addProperty("seek", packet.seekSeconds)
                obj.addProperty("play", packet.playing)
                obj.addProperty("rep", packet.repeat)
                if (packet.playNext) obj.addProperty("pn", true)
            }
            is Packet.Ping -> {
                obj.addProperty("t", "ping")
                obj.addProperty("t1", packet.clientSendMs)
            }
            is Packet.Pong -> {
                obj.addProperty("t", "pong")
                obj.addProperty("t1", packet.clientSendMs)
                obj.addProperty("t2", packet.hostRecvMs)
                obj.addProperty("t3", packet.hostSendMs)
            }
            is Packet.StatusUpdate -> {
                obj.addProperty("t", "status")
                obj.addProperty("st", packet.status.name)
                packet.volumePercent?.let { obj.addProperty("vol", it) }
                packet.downloadProgress?.let { obj.addProperty("dl", it) }
                obj.addProperty("mut", packet.muted)
            }
            is Packet.EqSync -> {
                obj.addProperty("t", "eq")
                obj.addProperty("en", packet.enabled)
                val arr = JsonArray()
                packet.bands.forEach { arr.add(it) }
                obj.add("b", arr)
            }
            is Packet.PackPropose -> {
                obj.addProperty("t", "pack_prop")
                obj.add("off", gson.toJsonTree(packet.offer))
                obj.add("tr", gson.toJsonTree(packet.track))
            }
            is Packet.PackDecision -> {
                obj.addProperty("t", "pack_dec")
                obj.addProperty("sha", packet.sha256Hex)
                obj.addProperty("ok", packet.approved)
            }
            is Packet.SnapshotRequest -> {
                obj.addProperty("t", "snap_req")
                obj.addProperty("rev", packet.lastKnownRevision)
            }
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun decode(bytes: ByteArray): Packet? = runCatching {
        val obj = JsonParser.parseString(String(bytes, Charsets.UTF_8)).asJsonObject
        if (obj["v"]?.asInt != PROTOCOL_VERSION) return null
        val sid = obj["sid"]?.asString ?: return null
        val pid = obj["pid"]?.asString ?: return null
        when (obj["t"]?.asString) {
            "invite" -> Packet.Invite(sid, pid, obj["hu"].asString, obj["hn"].asString)
            "join_req" -> Packet.JoinRequest(sid, pid, obj["pu"].asString, obj["pn"].asString)
            "rejoin_req" -> Packet.RejoinRequest(sid, pid, obj["pu"].asString, obj["pn"].asString)
            "rejoin_dec" -> Packet.RejoinDecision(sid, pid, obj["ok"].asBoolean)
            "leave" -> Packet.Leave(sid, pid, obj["pu"].asString)
            "kicked" -> Packet.Kicked(sid, pid, obj["r"].asString)
            "end" -> Packet.End(sid, pid, obj["r"].asString)
            "snap" -> Packet.Snapshot(gson.fromJson(obj["s"], RaveSnapshot::class.java))
            "act" -> {
                val eids = obj.getAsJsonArray("eids")?.map { it.asString } ?: emptyList()
                val tracks = obj.getAsJsonArray("tr")?.map { gson.fromJson(it, RaveEntry::class.java) } ?: emptyList()
                Packet.Action(
                    sessionId = sid,
                    partyId = pid,
                    requestId = obj["rid"].asString,
                    kind = ActionKind.valueOf(obj["k"].asString),
                    entryIds = eids,
                    tracks = tracks,
                    fromIndex = obj["from"]?.asInt ?: -1,
                    toIndex = obj["to"]?.asInt ?: -1,
                    seekSeconds = obj["seek"]?.asDouble ?: 0.0,
                    playing = obj["play"]?.asBoolean ?: false,
                    repeat = obj["rep"]?.asInt ?: 0,
                    playNext = obj["pn"]?.asBoolean ?: false,
                )
            }
            "ping" -> Packet.Ping(sid, pid, obj["t1"].asLong)
            "pong" -> Packet.Pong(sid, pid, obj["t1"].asLong, obj["t2"].asLong, obj["t3"].asLong)
            "status" -> Packet.StatusUpdate(
                sessionId = sid,
                partyId = pid,
                status = RaveParticipantStatus.valueOf(obj["st"].asString),
                volumePercent = obj["vol"]?.asInt,
                downloadProgress = obj["dl"]?.asFloat,
                muted = obj["mut"]?.asBoolean ?: false,
            )
            "eq" -> {
                val arr = obj.getAsJsonArray("b")
                val bands = FloatArray(arr.size()) { i -> arr[i].asFloat }
                Packet.EqSync(sid, pid, obj["en"].asBoolean, bands)
            }
            "pack_prop" -> Packet.PackPropose(
                sessionId = sid,
                partyId = pid,
                offer = gson.fromJson(obj["off"], RavePackOffer::class.java),
                track = gson.fromJson(obj["tr"], RaveEntry::class.java),
            )
            "pack_dec" -> Packet.PackDecision(sid, pid, obj["sha"].asString, obj["ok"].asBoolean)
            "snap_req" -> Packet.SnapshotRequest(sid, pid, obj["rev"]?.asLong ?: 0L)
            else -> null
        }
    }.getOrNull()
}
