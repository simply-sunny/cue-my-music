package mix.cuemymusic.client.config

import mix.cuemymusic.client.dsp.OrbitPattern
import mix.cuemymusic.client.dsp.OrbitSettings
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.player.CuePlayer
import org.polyfrost.oneconfig.api.config.v1.Config
import org.polyfrost.oneconfig.api.config.v1.annotations.Include
import org.polyfrost.oneconfig.api.config.v1.annotations.Keybind
import org.polyfrost.oneconfig.api.ui.v1.keybind.KeybindHelper
import org.polyfrost.oneconfig.api.ui.v1.keybind.OneConfigKeybind

const val FILE = "cue-my-music.json"
const val REPEAT_OFF = 0
const val REPEAT_ALL = 1
const val REPEAT_ONE = 2
const val MEDIA_AUTO = 0
const val MEDIA_IN_GAME = 1
const val MEDIA_OUTSIDE = 2
const val MEDIA_BOTH = 3
const val UNFOCUSED_PLAY = 0
const val UNFOCUSED_MUFFLE = 1
const val UNFOCUSED_MUTE = 2
const val UNFOCUSED_PAUSE = 3
const val AWAY_EITHER = 0
const val AWAY_TABBED = 1
const val AWAY_MENU = 2
const val STYLE_PILLOW = 0
const val STYLE_NEXT_ROOM = 1
const val STYLE_UNDERWATER = 2
const val STYLE_WALL = 3
const val MUFFLE_DEFAULT = 100

object CueConfig : Config(FILE, "assets/cuemymusic/icon.png", "Cue My Music", Category.OTHER) {
    const val PITCH_MIN = -12f
    const val PITCH_MAX = 12f
    const val SPEED_MIN = 0.5f
    const val SPEED_MAX = 2f
    const val DELAY_MAX = 1800f
    const val ORBIT_SECONDS = 10f

    var orbitSettings: OrbitSettings
        get() = OrbitSettings(orbit, orbitSeconds, orbitReverse, OrbitPattern.of(orbitPattern), orbitRoom)
        set(value) {
            orbit = value.on
            orbitSeconds = value.seconds
            orbitReverse = value.reverse
            orbitPattern = value.pattern.code
            orbitRoom = value.room
        }

    @Include
    var repeat = REPEAT_OFF

    @Include
    var welcomed = false

    @Include
    var pitch = 0f

    @Include
    var speed = 1f

    @Include
    var orbit = false

    @Include
    var orbitSeconds = ORBIT_SECONDS

    @Include
    var orbitReverse = false

    @Include
    var orbitPattern = 0

    @Include
    var orbitRoom = OrbitSettings.DEFAULT_ROOM


    @Include
    var eqEnabled = false

    @Include
    var eq60 = 0f

    @Include
    var eq230 = 0f

    @Include
    var eq910 = 0f

    @Include
    var eq3600 = 0f

    @Include
    var eq7000 = 0f

    @Include
    var eq14000 = 0f

    @Include
    var poolPreset = ""

    @Include
    var musicDiscs = false

    @Include
    var resumeMusic = false

    @Include
    var resumePerPool = false

    @Include
    var unfocused = UNFOCUSED_PLAY

    @Include
    var customFrequency = false

    @Include
    var customRandom = true

    @Include
    var delaySeconds = 60f

    @Include
    var minDelaySeconds = 30f

    @Include
    var maxDelaySeconds = 300f

    @Include
    var awayWhen = AWAY_EITHER

    @Include
    var muffleStyle = STYLE_PILLOW

    @Include
    var muffleAmount = MUFFLE_DEFAULT

    @Include
    var pauseWhileMedia = false

    @Include
    var extrasSurvivalOnly = true

    @Include
    var muffleSubmerged = false

    @Include
    var submergedAmount = 100

    @Include
    var warpInPortals = false

    @Include
    var muffleHit = false

    @Include
    var hitAmount = 100

    @Include
    var ringOnExplosion = false

    @Include
    var normalize = false

    @Include
    var automix = false

    @Include
    var mediaSource = MEDIA_AUTO

    @Include
    var dislikeExplained = false

    /** 1.8.9 only, which has no Device option of its own. Blank follows the system. */
    @Include
    var outputDevice = ""

    @Include
    var pauseOnDeviceLoss = false

    @Include
    var deviceProfiles = false


    @Keybind(title = "Open Player", category = "Keybinds", subcategory = "Player")
    var openKey: OneConfigKeybind = bind { MusicPage.toggle() }

    @Keybind(title = "Play / Pause", category = "Keybinds", subcategory = "Player")
    var toggleKey: OneConfigKeybind = bind { CuePlayer.toggle() }

    @Keybind(title = "Next Song", category = "Keybinds", subcategory = "Player")
    var nextKey: OneConfigKeybind = bind { CuePlayer.next() }

    @Keybind(title = "Previous Song", category = "Keybinds", subcategory = "Player")
    var previousKey: OneConfigKeybind = bind { CuePlayer.previous() }

    @Keybind(title = "Repeat", category = "Keybinds", subcategory = "Player")
    var repeatKey: OneConfigKeybind = bind { CuePlayer.cycleRepeat() }

    @Keybind(title = "Seek Forward", category = "Keybinds", subcategory = "Player")
    var seekForwardKey: OneConfigKeybind = bind { CuePlayer.seek(CuePlayer.position + SEEK_STEP) }

    @Keybind(title = "Seek Back", category = "Keybinds", subcategory = "Player")
    var seekBackKey: OneConfigKeybind = bind { CuePlayer.seek(CuePlayer.position - SEEK_STEP) }

    @Keybind(title = "Like Song", category = "Keybinds", subcategory = "Player")
    var likeKey: OneConfigKeybind = bind { CuePlayer.nowPlaying?.let(Likes::toggle) }

    @Keybind(title = "Back in Player", category = "Keybinds", subcategory = "Player")
    var backKey: OneConfigKeybind = bind { if (MusicPage.isShowing) MusicPage.goBack() }

    @Keybind(title = "Music Volume Up", category = "Keybinds", subcategory = "Volume")
    var volumeUpKey: OneConfigKeybind = bind { CuePlayer.nudgeVolume(VOLUME_STEP) }

    @Keybind(title = "Music Volume Down", category = "Keybinds", subcategory = "Volume")
    var volumeDownKey: OneConfigKeybind = bind { CuePlayer.nudgeVolume(-VOLUME_STEP) }

    @Keybind(title = "Mute Music", category = "Keybinds", subcategory = "Volume")
    var muteKey: OneConfigKeybind = bind { CuePlayer.toggleMute() }

    var eqGainsRaw: FloatArray
        get() = floatArrayOf(eq60, eq230, eq910, eq3600, eq7000, eq14000)
        set(value) {
            eq60 = value[0]
            eq230 = value[1]
            eq910 = value[2]
            eq3600 = value[3]
            eq7000 = value[4]
            eq14000 = value[5]
        }

    val eqGains: FloatArray get() = if (eqEnabled) eqGainsRaw else FloatArray(EqPresets.BANDS)

    fun resetMusic() {
        poolPreset = ""
        musicDiscs = false
        automix = false
        customFrequency = false
        customRandom = true
        delaySeconds = 60f
        minDelaySeconds = 30f
        maxDelaySeconds = 300f
        resumeMusic = false
        resumePerPool = false
        save()
    }

    fun resetSound() {
        pitch = 0f
        speed = 1f
        orbitSettings = OrbitSettings(false, ORBIT_SECONDS, false)
        eqEnabled = false
        eqGainsRaw = FloatArray(EqPresets.BANDS)
        normalize = false
        save()
    }

    fun resetReactions() {
        unfocused = UNFOCUSED_PLAY
        muffleAmount = MUFFLE_DEFAULT
        awayWhen = AWAY_EITHER
        muffleStyle = STYLE_PILLOW
        extrasSurvivalOnly = true
        muffleSubmerged = false
        submergedAmount = 100
        ringOnExplosion = false
        muffleHit = false
        hitAmount = 100
        warpInPortals = false
        save()
    }

    private const val VOLUME_STEP = 0.1f
    private const val SEEK_STEP = 5.0

    private fun bind(action: () -> Unit): OneConfigKeybind = KeybindHelper.builder().action(Runnable(action)).register()
}
