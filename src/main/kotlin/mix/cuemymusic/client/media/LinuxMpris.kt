package mix.cuemymusic.client.media

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.lang.ref.Reference
import kotlin.concurrent.thread

class LinuxMpris(private val act: (MediaAction) -> Unit) : MediaSession {
    fun interface Handler : Callback {
        fun invoke(connection: Pointer?, message: Pointer?, data: Pointer?): Int
    }

    private class Path(val value: String)

    private val dbus = NativeLibrary.getInstance("dbus-1")
    private val handler = Handler { _, message, _ -> if (message != null && handle(message)) HANDLED else NOT_HANDLED }
    private val vtable = Memory(Native.POINTER_SIZE * VTABLE_SLOTS.toLong()).apply {
        clear()
        setPointer(Native.POINTER_SIZE.toLong(), CallbackReference.getFunctionPointer(handler))
    }
    private val connection: Pointer

    @Volatile
    private var state: NowPlaying? = null

    @Volatile
    private var stateAt = System.nanoTime()

    @Volatile
    private var pending: NowPlaying? = null

    @Volatile
    private var dirty = false

    @Volatile
    private var running = true

    private val worker: Thread

    init {
        val error = Memory(ERROR_SIZE).apply { clear() }
        call("dbus_error_init", error)
        connection = pointer("dbus_bus_get_private", SESSION_BUS, error) ?: error("no session bus")
        call("dbus_connection_set_exit_on_disconnect", connection, 0)
        if (int("dbus_bus_request_name", connection, "$NAME.instance${ProcessHandle.current().pid()}", DO_NOT_QUEUE, error) != PRIMARY_OWNER) {
            call("dbus_connection_close", connection)
            error("name taken")
        }
        call("dbus_connection_register_object_path", connection, OBJECT, vtable, Pointer.NULL)
        worker = thread(name = "CueMyMusic MPRIS", isDaemon = true) { loop() }
    }

    override fun show(playing: NowPlaying?) {
        pending = playing
        dirty = true
    }

    override fun close() {
        running = false
        worker.join(JOIN_MS)
    }

    private fun loop() {
        while (running && int("dbus_connection_read_write_dispatch", connection, POLL_MS) != 0) {
            if (dirty) publish()
        }
        call("dbus_connection_unregister_object_path", connection, OBJECT)
        call("dbus_connection_close", connection)
        call("dbus_connection_unref", connection)
    }

    private fun publish() {
        dirty = false
        val last = state
        val next = pending
        state = next
        stateAt = System.nanoTime()
        signal(OBJECT, PROPERTIES, "PropertiesChanged") { iter ->
            basic(iter, 's', PLAYER)
            dict(iter, playerProperties().filterKeys { it in CHANGING })
            array(iter, "s") {}
        }
        if (next != null && last != null && next.title == last.title && next.artist == last.artist) {
            signal(OBJECT, PLAYER, "Seeked") { basic(it, 'x', micros(next.position)) }
        }
    }

    private fun handle(message: Pointer): Boolean {
        val iface = string("dbus_message_get_interface", message)
        val member = string("dbus_message_get_member", message) ?: return false
        val args = arguments(message)
        when (iface) {
            INTROSPECTABLE -> reply(message) { basic(it, 's', INTROSPECTION) }
            PROPERTIES -> when (member) {
                "Get" -> reply(message) { variant(it, properties(args.getOrNull(0) as? String)[args.getOrNull(1)] ?: "") }
                "GetAll" -> reply(message) { dict(it, properties(args.getOrNull(0) as? String)) }
                else -> reply(message) {}
            }
            PLAYER -> {
                val position = position()
                when (member) {
                    "Play" -> act(MediaAction.Play)
                    "Pause", "Stop" -> act(MediaAction.Pause)
                    "PlayPause" -> act(MediaAction.Toggle)
                    "Next" -> act(MediaAction.Next)
                    "Previous" -> act(MediaAction.Previous)
                    "Seek" -> (args.getOrNull(0) as? Long)?.let { act(MediaAction.Seek(position + it / MICROS)) }
                    "SetPosition" -> (args.getOrNull(1) as? Long)?.let { act(MediaAction.Seek(it / MICROS)) }
                }
                reply(message) {}
            }
            ROOT -> reply(message) {}
            else -> return false
        }
        return true
    }

    private fun properties(iface: String?): Map<String, Any> = when (iface) {
        ROOT -> mapOf(
            "CanQuit" to false,
            "CanRaise" to false,
            "HasTrackList" to false,
            "Identity" to IDENTITY,
            "SupportedUriSchemes" to emptyList<String>(),
            "SupportedMimeTypes" to emptyList<String>(),
        )
        PLAYER -> playerProperties()
        else -> emptyMap()
    }

    private fun playerProperties(): Map<String, Any> {
        val now = state
        val metadata = mutableMapOf<String, Any>("mpris:trackid" to Path(TRACK_NONE))
        if (now != null) {
            metadata["mpris:trackid"] = Path("$TRACK/${(now.title + now.artist).hashCode().toUInt()}")
            metadata["xesam:title"] = now.title
            metadata["xesam:artist"] = listOf(now.artist)
            metadata["xesam:album"] = now.album
            now.art?.let { metadata["mpris:artUrl"] = it.toUri().toString() }
            if (!now.seconds.isNaN()) metadata["mpris:length"] = micros(now.seconds)
        }
        return mapOf(
            "PlaybackStatus" to when {
                now == null -> "Stopped"
                now.playing -> "Playing"
                else -> "Paused"
            },
            "Rate" to (now?.rate ?: 1.0),
            "Metadata" to metadata,
            "Position" to micros(position()),
            "Volume" to 1.0,
            "MinimumRate" to 1.0,
            "MaximumRate" to 1.0,
            "CanGoNext" to true,
            "CanGoPrevious" to true,
            "CanPlay" to true,
            "CanPause" to true,
            "CanSeek" to (now?.seconds?.isNaN() == false),
            "CanControl" to true,
        )
    }

    private fun position(): Double {
        val now = state ?: return 0.0
        return now.position + if (now.playing) (System.nanoTime() - stateAt) / NANOS * now.rate else 0.0
    }

    private fun arguments(message: Pointer): List<Any?> {
        val iter = Memory(ITER_SIZE)
        if (int("dbus_message_iter_init", message, iter) == 0) return emptyList()
        val out = mutableListOf<Any?>()
        val box = Memory(Long.SIZE_BYTES.toLong())
        do {
            box.clear()
            out += when (int("dbus_message_iter_get_arg_type", iter).toChar()) {
                's', 'o' -> box.also { call("dbus_message_iter_get_basic", iter, it) }.getPointer(0)?.getString(0)
                'x' -> box.also { call("dbus_message_iter_get_basic", iter, it) }.getLong(0)
                else -> null
            }
        } while (int("dbus_message_iter_next", iter) != 0)
        return out
    }

    private fun reply(message: Pointer, body: (Pointer) -> Unit) {
        val reply = pointer("dbus_message_new_method_return", message) ?: return
        append(reply, body)
        call("dbus_connection_send", connection, reply, Pointer.NULL)
        call("dbus_message_unref", reply)
    }

    private fun signal(path: String, iface: String, name: String, body: (Pointer) -> Unit) {
        val signal = pointer("dbus_message_new_signal", path, iface, name) ?: return
        append(signal, body)
        call("dbus_connection_send", connection, signal, Pointer.NULL)
        call("dbus_message_unref", signal)
    }

    private fun append(message: Pointer, body: (Pointer) -> Unit) {
        val iter = Memory(ITER_SIZE)
        call("dbus_message_iter_init_append", message, iter)
        body(iter)
    }

    private fun basic(iter: Pointer, type: Char, value: Any) {
        val box = Memory(Long.SIZE_BYTES.toLong())
        var text: Memory? = null
        when (value) {
            is String -> text = Memory(value.toByteArray().size + 1L).apply { setString(0, value, "UTF-8") }.also { box.setPointer(0, it) }
            is Long -> box.setLong(0, value)
            is Double -> box.setDouble(0, value)
            is Boolean -> box.setInt(0, if (value) 1 else 0)
        }
        call("dbus_message_iter_append_basic", iter, type.code, box)
        Reference.reachabilityFence(text)
    }

    private fun container(iter: Pointer, type: Char, signature: String?, body: (Pointer) -> Unit) {
        val sub = Memory(ITER_SIZE)
        call("dbus_message_iter_open_container", iter, type.code, signature, sub)
        body(sub)
        call("dbus_message_iter_close_container", iter, sub)
    }

    private fun array(iter: Pointer, signature: String, body: (Pointer) -> Unit) = container(iter, 'a', signature, body)

    private fun dict(iter: Pointer, values: Map<String, Any>) = array(iter, "{sv}") { items ->
        values.forEach { (key, value) ->
            container(items, 'e', null) { entry ->
                basic(entry, 's', key)
                variant(entry, value)
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun variant(iter: Pointer, value: Any) {
        val signature = when (value) {
            is Path -> "o"
            is String -> "s"
            is Long -> "x"
            is Double -> "d"
            is Boolean -> "b"
            is List<*> -> "as"
            else -> "a{sv}"
        }
        container(iter, 'v', signature) { inner ->
            when (value) {
                is Path -> basic(inner, 'o', value.value)
                is String -> basic(inner, 's', value)
                is Long -> basic(inner, 'x', value)
                is Double -> basic(inner, 'd', value)
                is Boolean -> basic(inner, 'b', value)
                is List<*> -> array(inner, "s") { list -> value.forEach { basic(list, 's', it.toString()) } }
                else -> dict(inner, value as Map<String, Any>)
            }
        }
    }

    private fun call(name: String, vararg args: Any?) = dbus.getFunction(name).invokeVoid(args)

    private fun int(name: String, vararg args: Any?): Int = dbus.getFunction(name).invokeInt(args)

    private fun pointer(name: String, vararg args: Any?): Pointer? = dbus.getFunction(name).invokePointer(args)

    private fun string(name: String, vararg args: Any?): String? = pointer(name, *args)?.getString(0)

    private fun micros(seconds: Double): Long = (seconds * MICROS).toLong()

    private companion object {
        const val NAME = "org.mpris.MediaPlayer2.cuemymusic"
        const val OBJECT = "/org/mpris/MediaPlayer2"
        const val ROOT = "org.mpris.MediaPlayer2"
        const val PLAYER = "org.mpris.MediaPlayer2.Player"
        const val PROPERTIES = "org.freedesktop.DBus.Properties"
        const val INTROSPECTABLE = "org.freedesktop.DBus.Introspectable"
        const val IDENTITY = "Cue My Music"
        const val TRACK = "/org/cuemymusic/track"
        const val TRACK_NONE = "/org/mpris/MediaPlayer2/TrackList/NoTrack"
        const val SESSION_BUS = 0
        const val DO_NOT_QUEUE = 4
        const val PRIMARY_OWNER = 1
        const val HANDLED = 0
        const val NOT_HANDLED = 1
        const val VTABLE_SLOTS = 6
        const val ERROR_SIZE = 64L
        const val ITER_SIZE = 128L
        const val POLL_MS = 100
        const val JOIN_MS = 1000L
        const val MICROS = 1e6
        const val NANOS = 1e9
        val CHANGING = setOf("PlaybackStatus", "Metadata", "Rate", "CanSeek")
        val INTROSPECTION = """
            <node>
              <interface name="org.mpris.MediaPlayer2">
                <method name="Raise"/><method name="Quit"/>
                <property name="CanQuit" type="b" access="read"/><property name="CanRaise" type="b" access="read"/>
                <property name="HasTrackList" type="b" access="read"/><property name="Identity" type="s" access="read"/>
                <property name="SupportedUriSchemes" type="as" access="read"/><property name="SupportedMimeTypes" type="as" access="read"/>
              </interface>
              <interface name="org.mpris.MediaPlayer2.Player">
                <method name="Next"/><method name="Previous"/><method name="Pause"/><method name="PlayPause"/><method name="Stop"/><method name="Play"/>
                <method name="Seek"><arg name="Offset" type="x" direction="in"/></method>
                <method name="SetPosition"><arg name="TrackId" type="o" direction="in"/><arg name="Position" type="x" direction="in"/></method>
                <method name="OpenUri"><arg name="Uri" type="s" direction="in"/></method>
                <signal name="Seeked"><arg name="Position" type="x"/></signal>
                <property name="PlaybackStatus" type="s" access="read"/><property name="Rate" type="d" access="read"/>
                <property name="Metadata" type="a{sv}" access="read"/><property name="Volume" type="d" access="read"/>
                <property name="Position" type="x" access="read"/><property name="MinimumRate" type="d" access="read"/>
                <property name="MaximumRate" type="d" access="read"/><property name="CanGoNext" type="b" access="read"/>
                <property name="CanGoPrevious" type="b" access="read"/><property name="CanPlay" type="b" access="read"/>
                <property name="CanPause" type="b" access="read"/><property name="CanSeek" type="b" access="read"/>
                <property name="CanControl" type="b" access="read"/>
              </interface>
            </node>
        """.trimIndent()
    }
}
