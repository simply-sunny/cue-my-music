package mix.cuemymusic.client.config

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
const val MUFFLE_DEFAULT = 100

object CueConfig : Config(FILE, "assets/cuemymusic/icon.png", "Cue My Music", Category.OTHER) {
    const val PITCH_MIN = -12f
    const val PITCH_MAX = 12f
    const val SPEED_MIN = 0.5f
    const val SPEED_MAX = 2f
    const val DELAY_MAX = 1800f

    @Include
    var repeat = REPEAT_OFF

    @Include
    var pitch = 0f

    @Include
    var speed = 1f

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
    var muffleAmount = MUFFLE_DEFAULT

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
    var raveInvitations = true

    @Include
    var raveAllowPlayback = true

    @Include
    var raveAllowReorder = true

    @Include
    var raveAllowDeleteOthers = true

    @Include
    var raveAllowRepeat = false

    @Include
    var raveAdoptHostEq = false

    @Include
    var raveRetainPacks = false

    @Include
    var ringOnExplosion = false

    @Include
    var normalize = false

    @Include
    var mediaSource = MEDIA_AUTO

    @Include
    var dislikeExplained = false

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

    fun resetPlayback() {
        pitch = 0f
        speed = 1f
        eqEnabled = false
        eqGainsRaw = FloatArray(EqPresets.BANDS)
        poolPreset = ""
        musicDiscs = false
        unfocused = UNFOCUSED_PLAY
        muffleAmount = MUFFLE_DEFAULT
        normalize = false
        customFrequency = false
        customRandom = true
        save()
    }

    private const val VOLUME_STEP = 0.1f

    private fun bind(action: () -> Unit): OneConfigKeybind = KeybindHelper.builder().action(Runnable(action)).register()
}
