package mix.cuemymusic.client.media

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import com.sun.jna.ptr.PointerByReference
//? if >= 26.3 || = 1.8.9 {
import org.lwjgl.sdl.SDLProperties
import org.lwjgl.sdl.SDLVideo
//?} else {
/*import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWNativeWin32
*///?}
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import java.util.UUID

// Vtable slots and IIDs follow Wine's windows.media.idl and systemmediatransportcontrolsinterop.idl.
class WindowsSmtc(private val act: (MediaAction) -> Unit) : MediaSession {
    fun interface Query : Callback {
        fun invoke(self: Pointer?, iid: Pointer?, out: Pointer?): Int
    }

    fun interface Count : Callback {
        fun invoke(self: Pointer?): Int
    }

    fun interface Pressed : Callback {
        fun invoke(self: Pointer?, sender: Pointer?, args: Pointer?): Int
    }

    private val combase = NativeLibrary.getInstance("combase")
    private val query = Query { self, iid, out ->
        val known = iid != null && iid.getByteArray(0, GUID_SIZE).let { id -> HANDLER_IIDS.any { it.contentEquals(id) } }
        out?.setPointer(0, if (known) self else Pointer.NULL)
        if (known) 0 else E_NOINTERFACE
    }
    private val count = Count { 1 }
    private val pressed = Pressed { _, _, args -> press(args); 0 }
    private val moved = Pressed { _, _, args -> seek(args); 0 }
    private val vtables = listOf(pressed, moved).map { invoke ->
        Memory(Native.POINTER_SIZE * 4L).apply {
            listOf(query, count, count, invoke).forEachIndexed { i, cb -> setPointer(i * Native.POINTER_SIZE.toLong(), CallbackReference.getFunctionPointer(cb)) }
        }
    }
    private val handlers = vtables.map { vtable -> Memory(Native.POINTER_SIZE.toLong()).apply { setPointer(0, vtable) } }
    private val controls: Pointer
    private val controls2: Pointer
    private val updater: Pointer
    private val music: Pointer
    private val music2: Pointer
    private val timeline: Pointer
    private val streams: Pointer
    private val token: Long
    private val seekToken: Long
    private var art: Path? = null

    init {
        combase.getFunction("RoInitialize").invokeInt(arrayOf(0))
        val factory = PointerByReference()
        withString(SMTC_CLASS) { check(combase.getFunction("RoGetActivationFactory").invokeInt(arrayOf(it, guid(INTEROP_IID), factory))) }
        //? if >= 26.3 || = 1.8.9 {
        val window = SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(SDLVideo.SDL_GL_GetCurrentWindow()), SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L)
        //?} else {
        /*val window = GLFWNativeWin32.glfwGetWin32Window(GLFW.glfwGetCurrentContext())
        *///?}
        val out = PointerByReference()
        check(call(factory.value, 6, Pointer(window), guid(SMTC_IID), out))
        call(factory.value, 2)
        controls = out.value
        updater = get(controls, 8)
        music = get(updater, 12)
        controls2 = cast(controls, CONTROLS2_IID)
        music2 = cast(music, MUSIC2_IID)
        val instance = PointerByReference()
        withString(TIMELINE_CLASS) { check(combase.getFunction("RoActivateInstance").invokeInt(arrayOf(it, instance))) }
        timeline = cast(instance.value, TIMELINE_IID)
        call(instance.value, 2)
        val statics = PointerByReference()
        withString(STREAM_REFERENCE_CLASS) { check(combase.getFunction("RoGetActivationFactory").invokeInt(arrayOf(it, guid(STREAM_STATICS_IID), statics))) }
        streams = statics.value
        listOf(11, 13, 17, 25, 27).forEach { check(call(controls, it, 1)) }
        check(call(updater, 7, MUSIC))
        val registration = LongByReference()
        check(call(controls, 32, handlers[0], registration))
        token = registration.value
        check(call(controls2, 13, handlers[1], registration))
        seekToken = registration.value
    }

    override fun show(playing: NowPlaying?) {
        if (playing == null) {
            call(updater, 16)
            check(call(updater, 7, MUSIC))
            art = null
            check(call(controls, 7, STOPPED))
            return
        }
        withString(playing.title) { check(call(music, 7, it)) }
        withString(playing.artist) { check(call(music, 11, it)) }
        withString(playing.album) { check(call(music2, 7, it)) }
        if (playing.art != art) {
            art = playing.art
            val cover = playing.art?.let { runCatching { thumbnail(it) }.getOrNull() }
            call(updater, 11, cover)
            if (cover != null) call(cover, 2)
        }
        check(call(updater, 17))
        val end = if (playing.seconds.isNaN()) 0L else ticks(playing.seconds)
        listOf(7 to 0L, 9 to end, 11 to 0L, 13 to end, 15 to ticks(playing.position)).forEach { (slot, value) -> check(call(timeline, slot, value)) }
        check(call(controls2, 12, timeline))
        check(call(controls2, 11, playing.rate))
        check(call(controls, 7, if (playing.playing) PLAYING else PAUSED))
    }

    private fun thumbnail(file: Path): Pointer {
        val stream = PointerByReference()
        check(NativeLibrary.getInstance("shlwapi").getFunction("SHCreateStreamOnFileEx").invokeInt(arrayOf(WString(file.toString()), 0, 0, 0, Pointer.NULL, stream)))
        val random = PointerByReference()
        check(NativeLibrary.getInstance("shcore").getFunction("CreateRandomAccessStreamOverStream").invokeInt(arrayOf(stream.value, 0, guid(RANDOM_STREAM_IID), random)))
        call(stream.value, 2)
        val reference = PointerByReference()
        check(call(streams, 8, random.value, reference))
        call(random.value, 2)
        return reference.value
    }

    override fun close() {
        call(controls, 33, token)
        call(controls2, 14, seekToken)
        show(null)
        call(updater, 11, Pointer.NULL)
        call(controls, 11, 0)
        listOf(streams, timeline, music2, music, updater, controls2, controls).forEach { call(it, 2) }
    }

    private fun seek(args: Pointer?) {
        val position = LongByReference()
        if (args != null && call(args, 6, position) >= 0) act(MediaAction.Seek(position.value / TICKS))
    }

    private fun cast(self: Pointer, iid: String): Pointer = PointerByReference().also { check(call(self, 0, guid(iid), it)) }.value

    private fun ticks(seconds: Double) = (seconds * TICKS).toLong()

    private fun press(args: Pointer?) {
        val button = IntByReference(-1)
        if (args != null) call(args, 6, button)
        act(
            when (button.value) {
                0 -> MediaAction.Play
                1 -> MediaAction.Pause
                6 -> MediaAction.Next
                7 -> MediaAction.Previous
                else -> return
            },
        )
    }

    private fun get(self: Pointer, slot: Int): Pointer = PointerByReference().also { check(call(self, slot, it)) }.value

    private fun call(self: Pointer, slot: Int, vararg args: Any?): Int =
        Function.getFunction(self.getPointer(0).getPointer(slot * Native.POINTER_SIZE.toLong())).invokeInt(arrayOf(self, *args))

    private fun <T> withString(text: String, use: (Pointer) -> T): T {
        val out = PointerByReference()
        check(combase.getFunction("WindowsCreateString").invokeInt(arrayOf(text.toCharArray(), text.length, out)))
        try {
            return use(out.value)
        } finally {
            combase.getFunction("WindowsDeleteString").invokeInt(arrayOf(out.value))
        }
    }

    private fun check(result: Int) = check(result >= 0) { "HRESULT 0x%08x".format(result) }

    private fun guid(id: String) = Memory(GUID_SIZE.toLong()).apply { write(0, bytes(id), 0, GUID_SIZE) }

    companion object {
        private const val GUID_SIZE = 16
        private const val E_NOINTERFACE = 0x80004002.toInt()
        private const val MUSIC = 1
        private const val STOPPED = 2
        private const val PLAYING = 3
        private const val PAUSED = 4
        private const val SMTC_CLASS = "Windows.Media.SystemMediaTransportControls"
        private const val INTEROP_IID = "ddb0472d-c911-4a1f-86d9-dc3d71a95f5a"
        private const val SMTC_IID = "99fa3ff4-1742-42a6-902e-087d41f965ec"
        private const val CONTROLS2_IID = "ea98d2f6-7f3c-4af2-a586-72889808efb1"
        private const val MUSIC2_IID = "00368462-97d3-44b9-b00f-008afcefaf18"
        private const val TIMELINE_CLASS = "Windows.Media.SystemMediaTransportControlsTimelineProperties"
        private const val TIMELINE_IID = "5125316a-c3a2-475b-8507-93534dc88f15"
        private const val STREAM_REFERENCE_CLASS = "Windows.Storage.Streams.RandomAccessStreamReference"
        private const val STREAM_STATICS_IID = "857309dc-3fbf-4e7d-986f-ef3b1a07a964"
        private const val RANDOM_STREAM_IID = "905a0fe1-bc53-11df-8c49-001e4fc686da"
        private const val TICKS = 1e7

        // IUnknown, IAgileObject, then TypedEventHandler<SystemMediaTransportControls, …> for ButtonPressed and PlaybackPositionChangeRequested.
        private val HANDLER_IIDS = listOf(
            "00000000-0000-0000-c000-000000000046",
            "94ea2b94-e9cc-49e0-c0ff-ee64ca8f5b90",
            "0557e996-7b23-5bae-aa81-ea0d671143a4",
            "44e34f15-bdc0-50a7-ace4-39e91fb753f1",
        ).map(::bytes)

        private fun bytes(id: String): ByteArray {
            val uuid = UUID.fromString(id)
            val high = uuid.mostSignificantBits
            return ByteBuffer.allocate(GUID_SIZE).order(ByteOrder.LITTLE_ENDIAN)
                .putInt((high ushr 32).toInt()).putShort((high ushr 16).toShort()).putShort(high.toShort())
                .order(ByteOrder.BIG_ENDIAN).putLong(uuid.leastSignificantBits).array()
        }
    }
}
