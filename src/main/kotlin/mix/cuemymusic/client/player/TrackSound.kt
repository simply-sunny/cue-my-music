package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.library.*
import net.minecraft.client.resources.sounds.*
import net.minecraft.client.sounds.ChannelAccess
import net.minecraft.client.sounds.WeighedSoundEvents
//? if > 1.8.9 {
import net.minecraft.client.sounds.SoundManager
import net.minecraft.util.valueproviders.ConstantFloat
//?} else {
/*import net.minecraft.client.sound.SoundContainer*/
//?}
import net.minecraft.sounds.SoundSource
import com.mojang.blaze3d.audio.Channel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}

class TrackSound(track: Track, val startSeconds: Double, event: Identifier = MUSIC) :
    //? if > 1.8.9 {
    AbstractSoundInstance(event, SoundSource.MUSIC, SoundInstance.createUnseededRandom()) {
    //?} else {
    /*AbstractSoundInstance(event) {*/
    //?}
    @Volatile
    var track: Track = track
        internal set

    @Volatile
    internal var bufferedUntilNanos = 0L

    @Volatile
    @JvmField
    var stopped = false

    @Volatile
    @JvmField
    var engineVolume = 1f

    @Volatile
    private var fadeFrom = 0L

    @Volatile
    private var fadeNanos = 1f

    fun fadeGain(): Float =
        if (fadeFrom == 0L) 1f else (1f - (System.nanoTime() - fadeFrom) / fadeNanos).coerceAtLeast(0f)

    init {
        //? if > 1.8.9
        relative = true
        attenuation = SoundInstance.Attenuation.NONE
    }

    override fun getVolume(): Float = super.getVolume() * Focus.gain

    //? if > 1.8.9 {
    override fun canStartSilent(): Boolean = true

    //? if >= 26.4 {
    /*override fun resolveAndSelectSound(manager: SoundManager): Boolean {*/
    //?} elif >= 26.3 {
    override fun getOrResolve(manager: SoundManager): WeighedSoundEvents {
    //?} else {
    /*override fun resolve(manager: SoundManager): WeighedSoundEvents {*/
    //?}
        val entry = MusicLibrary.sound(track.location)
        //? if >= 26.4 {
        /*val events = WeighedSoundEvents(null)*/
        //?} elif >= 1.21.11 {
        val events = WeighedSoundEvents(identifier, null)
        //?} else {
        /*val events = WeighedSoundEvents(location, null)*/
        //?}
        //? if >= 26.3 {
        soundEvent = events
        //?}
        sound = Sound(
            track.location,
            entry?.volume ?: ConstantFloat.of(1f),
            entry?.pitch ?: ConstantFloat.of(1f),
            1,
            Sound.Type.FILE,
            true,
            false,
            entry?.attenuationDistance ?: 16,
        )
        //? if >= 26.4 {
        /*return true*/
        //?} else {
        return events
        //?}
    }
    //?} else {
    /*fun events(): WeighedSoundEvents {
        val entry = MusicLibrary.sound(track.location)
        val song = object : SoundContainer<Sound> {
            override fun getWeight() = 1

            override fun get() = Sound(MusicLibrary.file(track.location), entry?.pitch ?: 1.0, entry?.volume ?: 1.0, true)
        }
        return WeighedSoundEvents(location, 1.0, 1.0, SoundSource.MUSIC).apply { add(song) }
    }*/
    //?}

    companion object {
        val MUSIC: Identifier = mcId("music.game")
        private const val PUMP_MS = 100L
        // a pack reload cuts every sound once its files load, often well under a second
        const val RELOAD_FADE_NS = 0.5e9f
        const val TRAVEL_FADE_NS = 1.2e9f
        private val live = ConcurrentHashMap<TrackSound, ChannelAccess.ChannelHandle>()
        private val fading = ConcurrentHashMap<TrackSound, ChannelAccess.ChannelHandle>()
        private val pump = AtomicBoolean()

        // set on the main thread while a stop should fade instead of cut
        @JvmField
        var fadeStops = false

        @JvmField
        var keepThroughStopAll = false

        inline fun <T> fadingStops(block: () -> T): T {
            fadeStops = CueConfig.smoothCuts
            try {
                return block()
            } finally {
                fadeStops = false
            }
        }

        @JvmStatic
        fun fadeOut(sound: TrackSound, handle: ChannelAccess.ChannelHandle, nanos: Float) {
            if (sound.fadeFrom == 0L) {
                sound.fadeNanos = nanos
                sound.fadeFrom = System.nanoTime()
            }
            fading[sound] = handle
            keepFed(sound, handle)
        }

        //? if = 1.8.9 {
        /*// a pack reload is one blocking step here, and it would destroy the sound mid-fade
        @JvmStatic
        fun finishFades() {
            val end = System.nanoTime() + RELOAD_FADE_NS.toLong()
            while (fading.isNotEmpty() && System.nanoTime() < end) Thread.sleep(PUMP_MS)
        }*/
        //?}

        // vanilla refills streams once a main-thread tick, so a stall longer than our short buffers cuts the song
        @JvmStatic
        fun keepFed(sound: TrackSound, handle: ChannelAccess.ChannelHandle) {
            live[sound] = handle
            if (!pump.compareAndSet(false, true)) return
            Executors.newSingleThreadScheduledExecutor { Thread(it, "Cue My Music stream").apply { isDaemon = true } }
                .scheduleAtFixedRate({ runCatching { pumpOnce() } }, PUMP_MS, PUMP_MS, TimeUnit.MILLISECONDS)
        }

        private fun pumpOnce() {
            fading.entries.removeIf { (s, h) ->
                val gain = s.fadeGain()
                if (gain <= 0f) {
                    s.stopped = true
                    h.execute(Channel::stop)
                } else {
                    h.execute { it.setVolume(s.engineVolume * gain) }
                }
                gain <= 0f || h.isStopped
            }
            live.entries.removeIf { (s, h) -> s.stopped || h.isStopped }
            live.values.forEach { it.execute(Channel::updateStream) }
        }
    }
}
