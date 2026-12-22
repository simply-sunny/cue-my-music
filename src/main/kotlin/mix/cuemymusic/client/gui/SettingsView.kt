@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import mix.cuemymusic.client.dsp.*
import mix.cuemymusic.client.config.*
import net.fabricmc.loader.api.FabricLoader
import mix.cuemymusic.client.player.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import mix.cuemymusic.client.library.*
import mix.cuemymusic.client.player.Settling.Effect
import mix.cuemymusic.client.rave.RaveManager
import org.polyfrost.oneconfig.api.ui.v1.components.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlin.math.log2
import kotlin.math.pow
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
//? if >= 1.21.8 {
import net.minecraft.client.sounds.MusicManager
//?}
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI
import org.polyfrost.oneconfig.api.ui.v1.page.PageText
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val GUTTER = 25
internal const val SECTION_GAP = 14
internal const val CONTROL_WIDTH = 220
private const val TAB_MUSIC = "music"
private const val TAB_SOUND = "sound"
private const val TAB_CONTROLS = "controls"
private const val FREQ_CUSTOM = "custom"
private const val EQ_HEIGHT = 170
private const val EQ_SNAP = 0.5f
private val FIXED_RANDOM = listOf(false, true)

private var settingsTab by mutableStateOf(TAB_MUSIC)
private var revision by mutableIntStateOf(0)

internal fun refreshSettings() {
    revision++
}

private fun changed() {
    CueConfig.save()
    revision++
}

@Composable
internal fun SettingsView() {
    val tabs = buildList {
        add(TabItem(TAB_MUSIC, PageText.literal("Playback")))
        add(TabItem(TAB_SOUND, PageText.literal("Sound")))
        add(TabItem(TAB_CONTROLS, PageText.literal("Controls")))
    }
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(
            Modifier.padding(horizontal = GUTTER.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MusicPage.BackButton()
            TabRow(tabs, settingsTab, { settingsTab = it }, fill = false)
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = SECTION_GAP.dp)) {
            when {
                settingsTab == TAB_SOUND -> SoundSettings()
                settingsTab == TAB_CONTROLS -> ControlSettings()
                else -> MusicSettings()
            }
        }
    }
}

@Composable
private fun SettingsList(content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    revision
    ScrollContainer(list, Modifier.fillMaxSize(), scrollbar = false) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = GUTTER.dp)) {
            content()
            item { Spacer(Modifier.height(SECTION_GAP.dp)) }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    revision
    Card {
        revision
        content()
    }
}

@Composable
private fun SwitchRow(title: String, description: String?, value: Boolean, divider: Boolean = true, enabled: Boolean = true, label: String? = title, onChange: (Boolean) -> Unit) {
    OptionRow(title, description, divider = divider) {
        revision
        Switch(value, onChange, enabled = enabled, label = label)
    }
}

@Composable
private fun PercentRow(title: String, description: String?, value: Int, set: (Int) -> Unit) {
    OptionRow(title, description, divider = true) {
        revision
        SliderField(value.toFloat(), { set(it.roundToInt()); revision++ }, 0f..100f, 5f, digits = 0, unit = "%", onDone = { CueConfig.save() })
    }
}

@Composable
private fun <T> ChoiceRow(title: String, description: String?, value: T, choices: List<T>, labels: Map<T, String>, divider: Boolean = true, set: (T) -> Unit) {
    OptionRow(title, description, divider = divider) {
        revision
        Select(value, choices, { set(it); changed() }, Modifier.width(CONTROL_WIDTH.dp), label = { labels.getValue(it) })
    }
}

@Composable
private fun MusicSettings() {
    val options = mc.options
    SettingsList {
        item { Heading("Game music", first = true) }
        item {
            SettingsCard {
                revision
                //? if >= 1.21.8 {
                val vanilla = options.musicFrequency()
                val choices = MusicManager.MusicFrequency.entries.map { it.serializedName } + FREQ_CUSTOM
                val selected = if (CueConfig.customFrequency) FREQ_CUSTOM else vanilla.get().serializedName
                OptionRow("Music Frequency", "How long to wait between songs.") {
                    revision
                    Select(selected, choices, { choice ->
                        if (choice == FREQ_CUSTOM) {
                            CueConfig.customFrequency = true
                        } else {
                            CueConfig.customFrequency = false
                            vanilla.set(MusicManager.MusicFrequency.entries.first { it.serializedName == choice })
                            options.save()
                        }
                        Scheduling.apply()
                        changed()
                    }, Modifier.width(CONTROL_WIDTH.dp), label = { c ->
                        //? if >= 1.21.11 {
                        if (c == FREQ_CUSTOM) "Custom" else MusicManager.MusicFrequency.entries.first { it.serializedName == c }.caption().string
                        //?} else {
                        /*if (c == FREQ_CUSTOM) "Custom" else MusicManager.MusicFrequency.entries.first { it.serializedName == c }.caption.string*/
                        //?}
                    })
                }
                //?} else {
                /*SwitchRow("Custom Music Frequency", "Use your own wait time between songs.", CueConfig.customFrequency, divider = false) {
                    CueConfig.customFrequency = it
                    Scheduling.apply()
                    changed()
                }*/
                //?}
                if (CueConfig.customFrequency) {
                    OptionRow("Delay", null, divider = true) {
                        revision
                        Select(CueConfig.customRandom, FIXED_RANDOM, {
                            CueConfig.customRandom = it
                            Scheduling.apply()
                            changed()
                        }, Modifier.width(CONTROL_WIDTH.dp), label = { if (it) "Random between" else "Fixed" })
                    }
                    if (CueConfig.customRandom) {
                        OptionRow("Between", null, divider = true) {
                            revision
                            DelayRange(
                                CueConfig.minDelaySeconds, CueConfig.maxDelaySeconds,
                                { a, b ->
                                    CueConfig.minDelaySeconds = minOf(a, b)
                                    CueConfig.maxDelaySeconds = maxOf(a, b)
                                    revision++
                                },
                            ) { Scheduling.apply(); changed() }
                        }
                    } else {
                        OptionRow("Wait", null, divider = true) {
                            revision
                            SliderField(CueConfig.delaySeconds, { CueConfig.delaySeconds = it; revision++ }, 0f..CueConfig.DELAY_MAX, 5f, digits = 0, unit = "s", onDone = { Scheduling.apply(); changed() })
                        }
                    }
                }
                OptionRow("Soundtrack Version", "Play the soundtrack from another Minecraft version. Missing songs can be downloaded.", divider = true) {
                    revision
                    PresetPicker { revision++ }
                }
                if (SongStore.phase != SongStore.Phase.IDLE && !SongStore.popup) {
                    OptionRow("Song Download", songStatus(), divider = true) {
                        val done = SongStore.phase == SongStore.Phase.DONE
                        TextButton(if (done) "Dismiss" else "Show", { if (done) SongStore.dismiss() else SongStore.popup = true })
                    }
                }
                SwitchRow("Show Albums", "Show game albums alongside game playlists in your library.", CueConfig.showAlbums) {
                    CueConfig.showAlbums = it; CueConfig.save(); MusicLibrary.relist(); revision++
                }
                SwitchRow("Music Discs", "Include music discs in your library.", CueConfig.musicDiscs) {
                    CueConfig.musicDiscs = it; CueConfig.save(); MusicLibrary.refresh(); revision++
                }
            }
        }
        item { Heading("Resume") }
        item {
            SettingsCard {
                revision
                SwitchRow("Resume Music", "Pick up where playback left off when you return.", CueConfig.resumeMusic, divider = false) {
                    CueConfig.resumeMusic = it; CuePlayer.clearRememberedPools(); changed()
                }
                SwitchRow("Per-Playlist Resume", "Show a Resume toggle on each game playlist.", CueConfig.resumePerPool, enabled = CueConfig.resumeMusic) {
                    CueConfig.resumePerPool = it; CuePlayer.clearRememberedPools(); changed()
                }
                SwitchRow("Fade Out on Travel & Reload", "Fade music out instead of cutting off when reloading packs or switching worlds.", CueConfig.smoothCuts) {
                    CueConfig.smoothCuts = it; changed()
                }
            }
        }
        item { Heading("In the background") }
        item {
            SettingsCard {
                revision
                val away = CueConfig.unfocused.takeIf { it in UNFOCUSED_CHOICES } ?: UNFOCUSED_PLAY
                ChoiceRow("When Away", "What happens when you leave the game.", away, UNFOCUSED_CHOICES, UNFOCUSED_LABELS, divider = false) { CueConfig.unfocused = it }
                if (away != UNFOCUSED_PLAY) {
                    ChoiceRow("Trigger", null, CueConfig.awayWhen, AWAY_CHOICES, AWAY_LABELS) { CueConfig.awayWhen = it }
                }
            }
        }
        item { Heading("Reset") }
        item {
            SettingsCard {
                revision
                OptionRow("Reset Playback Settings", "Keeps your playlists and game playlist edits.") {
                    TextButton("Reset", { MusicPage.dialog = Dialog.ResetSettings(ResetScope.MUSIC) })
                }
            }
        }
    }
}

@Composable
private fun SoundSettings() {
    fun updateEqualizer(gains: FloatArray) {
        if (CueConfig.eqGainsRaw.contentEquals(gains)) return
        CueConfig.eqGainsRaw = gains
        Settling.mark(Effect.EQ)
        revision++
    }
    SettingsList {
        item { Heading("Pitch & speed", first = true) }
        item {
            SettingsCard {
                revision
                if (RaveManager.isGuest) {
                    OptionRow("Pitch & speed", "${RaveManager.hostName} sets these during the Rave.") {}
                    return@SettingsCard
                }
                OptionRow("Pitch", null) {
                    revision
                    SettlingBar(Effect.PITCH)
                    SliderField(CueConfig.pitch, {
                        if (CueConfig.pitch != it) { CueConfig.pitch = it; Settling.mark(Effect.PITCH); revision++ }
                    }, CueConfig.PITCH_MIN..CueConfig.PITCH_MAX, 0.5f, digits = 1, format = PITCH_FORMAT, onDone = { CueConfig.save() }, deferred = true)
                }
                OptionRow("Speed", null, divider = true) {
                    revision
                    SettlingBar(Effect.SPEED)
                    SpeedField(CueConfig.speed, {
                        if (CueConfig.speed != it) { CuePlayer.settleClock(); CueConfig.speed = it; Settling.mark(Effect.SPEED); revision++ }
                    }, { CueConfig.save() })
                }
                Divider()
                VibePresetRow(
                    CueConfig.pitch,
                    CueConfig.speed,
                    onChange = { p, s ->
                        if (CueConfig.pitch != p) { CueConfig.pitch = p; Settling.mark(Effect.PITCH); revision++ }
                        if (CueConfig.speed != s) { CuePlayer.settleClock(); CueConfig.speed = s; Settling.mark(Effect.SPEED); revision++ }
                    },
                    onFinish = { CueConfig.save() },
                )
            }
        }
        item { Heading("Spatial & playback") }
        item {
            SettingsCard {
                revision
                OptionRow("8D Audio", "Circles the music around you. Best with headphones.") {
                    revision
                    SettlingBar(Effect.ORBIT)
                    Switch(CueConfig.orbit, { CueConfig.orbit = it; Settling.mark(Effect.ORBIT); changed() })
                }
                if (CueConfig.orbit) {
                    OrbitStage(CueConfig.orbitSettings, { CueConfig.orbitSettings = it; Settling.mark(Effect.ORBIT); revision++ }, { CueConfig.save() })
                }
                SwitchRow("Normalize Loudness", "Evens out volume between songs.", CueConfig.normalize, label = null) {
                    CueConfig.normalize = it; Loudness.warm(); changed()
                }
                SwitchRow("Ignore Master Volume", "Separate from Minecraft's Master Volume.", CueConfig.ignoreMaster) {
                    CueConfig.ignoreMaster = it; refreshMasterVolume(); changed()
                }
                TrackSettings.revision
                val edited = MusicLibrary.all.count { TrackSettings.hasOverrides(it) }
                OptionRow("Edited Songs", if (edited == 1) "1 song has custom settings." else "$edited songs have custom settings.", divider = true) {
                    TextButton("View", { MusicPage.go(Detail.EditedSongs) })
                }
            }
        }
        item { Heading("Equalizer") }
        item {
            SettingsCard {
                revision
                OptionRow("Equalizer", null) {
                    revision
                    SettlingBar(Effect.EQ)
                    Switch(CueConfig.eqEnabled, {
                        CueConfig.eqEnabled = it
                        if (CueConfig.eqGainsRaw.any { gain -> gain != 0f }) Settling.mark(Effect.EQ)
                        changed()
                    })
                }
                if (CueConfig.eqEnabled) {
                    OptionRow("Preset", null, divider = true) {
                        revision
                        PresetSelect(CueConfig.eqGainsRaw) { updateEqualizer(it); CueConfig.save() }
                    }
                    Divider()
                    Box(Modifier.padding(16.dp)) { EqGraph(CueConfig.eqGainsRaw, ::updateEqualizer, { CueConfig.save() }) }
                }
            }
        }
        item { Heading("Background noise") }
        item {
            SettingsCard {
                revision
                NoiseStage(CueConfig.noise, CueConfig.noiseVolume) { CueConfig.noise = it; changed() }
                if (CueConfig.noise.isNotEmpty()) {
                    PercentRow("Noise Volume", null, CueConfig.noiseVolume) { CueConfig.noiseVolume = it }
                    ChoiceRow("Play Noise", null, CueConfig.noiseAlways, NOISE_WHEN, NOISE_WHEN_LABELS) { CueConfig.noiseAlways = it }
                }
            }
        }
        item { Heading("Reset") }
        item {
            SettingsCard {
                revision
                OptionRow("Reset Sound Settings", "Keeps custom settings on individual songs.") {
                    TextButton("Reset", { MusicPage.dialog = Dialog.ResetSettings(ResetScope.SOUND) })
                }
            }
        }
    }
}

@Composable
private fun ControlSettings() {
    SettingsList {
        item { Heading("Media", first = true) }
        item {
            SettingsCard {
                revision
                SwitchRow("System Media Controls", "Use media keys, headphones, and system controls.", CueConfig.systemMedia, divider = false) {
                    CueConfig.systemMedia = it; changed()
                }
            }
        }
        if (FabricLoader.getInstance().isModLoaded("evergreenhud")) {
            item { Heading("EvergreenHUD") }
            item {
                SettingsCard {
                    revision
                    SwitchRow("Pause While Media Plays", "Pauses music while Spotify, YouTube, or another app plays audio.", CueConfig.pauseWhileMedia, divider = false) {
                        CueConfig.pauseWhileMedia = it; changed()
                    }
                    ChoiceRow("Media Controls", "Choose what media widgets and the HUD control.", CueConfig.mediaSource, MEDIA_CHOICES, MEDIA_LABELS) { CueConfig.mediaSource = it }
                }
            }
        }
        item { Heading("Shortcuts") }
        item {
            SettingsCard {
                OptionRow("Keybinds", "Change Cue My Music shortcuts.") {
                    TextButton("Configure", { OneConfigUI.open("keybinds") })
                }
            }
        }
    }
}

@Composable
internal fun SettlingBar(effect: Effect, track: Track? = null) {
    var frame by remember { mutableLongStateOf(0L) }
    frame
    val fraction = Settling.progress(effect, track) ?: return
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame = it }
    }
    val theme = OneConfigTheme.current
    TooltipBox("Applying…") {
        Box(Modifier.width(40.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(theme.componentBackground)) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(OneConfigTheme.accent))
        }
    }
}

@Composable
internal fun PresetSelect(gains: FloatArray, onSelect: (FloatArray) -> Unit) {
    val names = EqPresets.ALL.map { it.first }
    val current = EqPresets.name(gains) ?: "Custom"
    PresetMenu(current, names, { name ->
        EqPresets.ALL.firstOrNull { it.first == name }?.let { onSelect(it.second.copyOf()) }
    }, Modifier.width(CONTROL_WIDTH.dp))
}

@Composable
internal fun EqGraph(gains: FloatArray, onChange: (FloatArray) -> Unit, onFinish: () -> Unit) {
    val theme = OneConfigTheme.current
    val accent = OneConfigTheme.accent
    val latest by rememberUpdatedState(gains)
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    var dragging by remember { mutableIntStateOf(-1) }
    val bands = EqPresets.BANDS
    fun xOf(band: Int, width: Float): Float = (band + 0.5f) / bands * width
    val density = LocalDensity.current
    val inset = with(density) { 8.dp.toPx() }
    val dot = with(density) { 5.dp.toPx() }
    val curve = remember { Path() }
    val fill = remember { Path() }
    val ptsX = remember { FloatArray(bands) }
    val ptsY = remember { FloatArray(bands) }
    fun yOf(db: Float, height: Float): Float = height / 2 - db / EqPresets.MAX_DB * (height / 2 - inset)
    fun dbOf(y: Float, height: Float): Float {
        val db = (height / 2 - y) / (height / 2 - inset) * EqPresets.MAX_DB
        return ((db / EQ_SNAP).roundToInt() * EQ_SNAP).coerceIn(-EqPresets.MAX_DB, EqPresets.MAX_DB)
    }
    fun nearest(x: Float, width: Float): Int = (0 until bands).minBy { abs(xOf(it, width) - x) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Column(Modifier.width(36.dp).height(EQ_HEIGHT.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text("+12", color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
                Text("0 dB", color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
                Text("−12", color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
            }
            Canvas(
                Modifier.weight(1f).height(EQ_HEIGHT.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { offset ->
                            val band = nearest(offset.x, size.width.toFloat())
                            change(latest.copyOf().also { it[band] = 0f })
                            finish()
                        })
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                dragging = nearest(offset.x, size.width.toFloat())
                                change(latest.copyOf().also { it[dragging] = dbOf(offset.y, size.height.toFloat()) })
                            },
                            onDragEnd = {
                                dragging = -1
                                finish()
                            },
                            onDragCancel = { dragging = -1 },
                        ) { change2, _ ->
                            change2.consume()
                            if (dragging >= 0) change(latest.copyOf().also { it[dragging] = dbOf(change2.position.y, size.height.toFloat()) })
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val gridLine = theme.borderColor.copy(alpha = 0.22f)
                for (db in listOf(-12f, 12f)) {
                    drawLine(gridLine, Offset(0f, yOf(db, h)), Offset(w, yOf(db, h)), 1f)
                }
                drawLine(theme.textColorSecondary.copy(alpha = 0.35f), Offset(0f, h / 2), Offset(w, h / 2), 1f)
                for (b in 0 until bands) {
                    val x = xOf(b, w)
                    ptsX[b] = x
                    ptsY[b] = yOf(gains[b], h)
                    drawLine(theme.borderColor.copy(alpha = 0.14f), Offset(x, 0f), Offset(x, h), 1f)
                }
                curve.reset()
                curve.moveTo(0f, ptsY[0])
                curve.lineTo(ptsX[0], ptsY[0])
                for (i in 1 until bands) {
                    val mid = (ptsX[i - 1] + ptsX[i]) / 2
                    curve.cubicTo(mid, ptsY[i - 1], mid, ptsY[i], ptsX[i], ptsY[i])
                }
                curve.lineTo(w, ptsY[bands - 1])
                fill.reset()
                fill.addPath(curve)
                fill.lineTo(w, h / 2)
                fill.lineTo(0f, h / 2)
                fill.close()
                drawPath(fill, accent.copy(alpha = 0.15f))
                drawPath(curve, accent, style = Stroke(width = 2.5f))
                for (i in 0 until bands) {
                    val p = Offset(ptsX[i], ptsY[i])
                    drawCircle(if (i == dragging) theme.textColor else accent, if (i == dragging) dot * 1.3f else dot, p)
                    drawCircle(theme.componentBackground, dot * 0.4f, p)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 36.dp)) {
            for (b in 0 until bands) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text((EqPresets.LABELS[b] + " Hz").replace("k Hz", " kHz"), color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
                    Gain(gains[b])
                }
            }
        }
        Text("Drag a point to adjust. Double-click to reset it.", Modifier.padding(start = 36.dp), color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
    }
}

@Composable
private fun Gain(db: Float) {
    val tenths = (db * 10).roundToInt()
    val style = OneConfigTheme.typography.caption.copy(fontFeatureSettings = "tnum")
    val color = OneConfigTheme.current.textColor
    Row {
        Text(
            if (tenths > 0) "+" else if (tenths < 0) "\u2212" else "",
            Modifier.width(0.dp).wrapContentWidth(Alignment.End, unbounded = true),
            color = color, style = style,
        )
        Text("%.1f dB".format(abs(tenths) / 10f), color = color, style = style)
    }
}

@Composable
internal fun TrackSoundView(track: Track) {
    TrackSettings.revision
    val theme = OneConfigTheme.current
    val list = rememberLazyListState()
    val o = TrackSettings.of(track)
    ScrollContainer(list, Modifier.fillMaxSize(), scrollbar = false) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = GUTTER.dp)) {
            item {
                TrackSettings.revision
                Row(Modifier.padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    MusicPage.BackButton()
                    Cover(track.art, 56.dp, Glyphs.NOTE)
                    Column(Modifier.weight(1f)) {
                        Text("Song Settings", style = OneConfigTheme.typography.titleLarge)
                        Text("${track.title} · ${track.artist}", color = theme.textColorSecondary)
                        Text("Customize audio for this song.", color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
                    }
                    TextButton("Use Global", { TrackSettings.resetAll(track) }, enabled = TrackSettings.hasOverrides(track))
                }
            }
            item {
                TrackSettings.revision
                Card {
                    TrackSettings.revision
                    val o = TrackSettings.of(track)
                    val pitch = o?.pitch
                    OptionRow("Pitch", if (pitch == null) "Global: %+.1f semitones".format(CueConfig.pitch) else "Custom: %+.1f semitones".format(pitch)) {
                        Switch(pitch != null, { TrackSettings.setPitch(track, if (it) CueConfig.pitch else null) })
                    }
                    if (pitch != null) {
                        OptionRow("Custom pitch", null, divider = true) {
                            SettlingBar(Effect.PITCH, track)
                            SliderField(pitch, { TrackSettings.setPitch(track, it) }, CueConfig.PITCH_MIN..CueConfig.PITCH_MAX, 0.5f, digits = 1, format = PITCH_FORMAT, deferred = true)
                            TextButton("Reset", { TrackSettings.setPitch(track, 0f) })
                        }
                    }
                    val speed = o?.speed
                    OptionRow("Speed", if (speed == null) "Global: %.2f×".format(CueConfig.speed) else "Custom: %.2f×".format(speed), divider = true) {
                        Switch(speed != null, { TrackSettings.setSpeed(track, if (it) CueConfig.speed else null) })
                    }
                    if (speed != null) {
                        OptionRow("Custom speed", null, divider = true) {
                            SettlingBar(Effect.SPEED, track)
                            SpeedField(speed, { TrackSettings.setSpeed(track, it) })
                            TextButton("Reset", { TrackSettings.setSpeed(track, 1f) })
                        }
                    }
                    val eq = o?.eq
                    OptionRow("Equalizer", if (eq == null) "Global: " + (if (CueConfig.eqEnabled) EqPresets.name(CueConfig.eqGainsRaw) ?: "Custom" else "Off") else "Custom: " + (EqPresets.name(eq) ?: "Custom"), divider = true) {
                        SettlingBar(Effect.EQ, track)
                        Switch(eq != null, { TrackSettings.setEq(track, if (it) CueConfig.eqGains.copyOf() else null) })
                    }
                    if (eq != null) {
                        OptionRow("Preset", null, divider = true) { PresetSelect(eq) { TrackSettings.setEq(track, it) } }
                        Divider()
                        Box(Modifier.padding(16.dp)) { EqGraph(eq, { TrackSettings.setEq(track, it) }, {}) }
                    }
                    val orbit = o?.orbit
                    OptionRow("8D Audio", if (orbit == null) "Global: " + CueConfig.orbitSettings.describe() else "Custom: " + orbit.describe(), divider = true) {
                        SettlingBar(Effect.ORBIT, track)
                        Switch(orbit != null, { TrackSettings.setOrbit(track, if (it) CueConfig.orbitSettings.copy(on = true) else null) })
                    }
                    if (orbit != null) {
                        OptionRow("Enable 8D Audio", null, divider = true) {
                            Switch(orbit.on, { TrackSettings.setOrbit(track, orbit.copy(on = it)) })
                        }
                        if (orbit.on) OrbitStage(orbit, { TrackSettings.setOrbit(track, it) }, {}, track)
                    }
                    LoopRows(track, o?.loop)
                }
            }
            item { Spacer(Modifier.height(SECTION_GAP.dp)) }
        }
    }
}

@Composable
private fun LoopRows(track: Track, loop: TrackSettings.Loop?) {
    val length = track.seconds.takeIf { !it.isNaN() && it > 0 } ?: 0.0
    OptionRow("Loop", if (loop == null) "Off" else "Custom: ${loopClock(loop.start)}\u2013${loopClock(loop.end)}", divider = true) {
        Switch(loop != null, { on ->
            TrackSettings.setLoop(track, if (on && length > 0) TrackSettings.Loop(0.0, length) else null)
        })
    }
    if (loop != null) {
        val max = length.toFloat()
        val position = if (CuePlayer.nowPlaying == track) CuePlayer.position else null
        OptionRow("Start", null, divider = true) {
            if (position != null) TextButton("Use current position", { TrackSettings.setLoop(track, loop.copy(start = position.coerceAtMost(loop.end - LOOP_MIN))) })
            NumberField(
                loop.start.toFloat(), { TrackSettings.setLoop(track, loop.copy(start = it.toDouble().coerceIn(0.0, loop.end - LOOP_MIN))) },
                range = 0f..max, step = 0.1f, roundToDecimals = false, fractionDigits = 1, unit = "s", fontSize = 13.sp,
            )
        }
        OptionRow("End", null, divider = true) {
            if (position != null) TextButton("Use current position", { TrackSettings.setLoop(track, loop.copy(end = position.coerceAtLeast(loop.start + LOOP_MIN))) })
            NumberField(
                loop.end.toFloat(), { TrackSettings.setLoop(track, loop.copy(end = it.toDouble().coerceIn(loop.start + LOOP_MIN, length))) },
                range = 0f..max, step = 0.1f, roundToDecimals = false, fractionDigits = 1, unit = "s", fontSize = 13.sp,
            )
        }
    }
}

private const val LOOP_MIN = 1.0

private fun loopClock(seconds: Double): String = "%d:%02d".format(seconds.toInt() / 60, seconds.toInt() % 60)

@Composable
internal fun Heading(text: String, first: Boolean = false) {
    Text(
        text,
        style = OneConfigTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(top = if (first) 0.dp else SECTION_GAP.dp, bottom = 8.dp),
    )
}

@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().cardSurface(OneConfigTheme.current.shapes.large), content = content)
}

@Composable
internal fun Divider() {
    val theme = OneConfigTheme.current
    Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).height(1.dp).background(theme.borderColor.copy(alpha = theme.borderColor.alpha * 0.7f)))
}

@Composable
internal fun OptionRow(title: String, description: String?, divider: Boolean = false, onClick: (() -> Unit)? = null, control: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    if (divider) Divider()
    val base = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    Row(
        (if (onClick != null) base.clickable(onClick = onClick) else base).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (description != null) Text(description, color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
        }
        control()
    }
}

private val PITCH_FORMAT: (Float) -> String = { "%+.1f st".format(it) }

@Composable
internal fun SliderField(
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    digits: Int,
    format: ((Float) -> String)? = null,
    unit: String? = null,
    width: Int? = CONTROL_WIDTH,
    onDone: (() -> Unit)? = null,
    deferred: Boolean = false,
) {
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = (draft ?: value).coerceIn(range.start, range.endInclusive)
    val slide: (Float) -> Unit = if (deferred) ({ draft = it }) else onChange
    val finish: (() -> Unit)? = if (deferred) ({ draft?.let(onChange); draft = null; onDone?.invoke() }) else onDone
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FIELD_GAP.dp)) {
        Slider(shown, slide, if (width == null) Modifier.weight(1f) else Modifier.width(width.dp), range = range, step = step, onValueChangeFinished = finish, sound = null)
        NumberField(
            shown, onChange, range = range, step = step, roundToDecimals = false, fractionDigits = digits, format = format, unit = unit,
            onEditEnd = onDone, fontSize = 13.sp,
        )
    }
}

@Composable
internal fun SpeedField(speed: Float, onChange: (Float) -> Unit, onDone: (() -> Unit)? = null) {
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = (draft ?: speed).coerceIn(CueConfig.SPEED_MIN, CueConfig.SPEED_MAX)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FIELD_GAP.dp)) {
        Slider(
            log2(shown),
            { draft = ((2f.pow(it) / SPEED_STEP).roundToInt() * SPEED_STEP).coerceIn(CueConfig.SPEED_MIN, CueConfig.SPEED_MAX) },
            Modifier.width(CONTROL_WIDTH.dp),
            range = log2(CueConfig.SPEED_MIN)..log2(CueConfig.SPEED_MAX),
            onValueChangeFinished = { draft?.let(onChange); draft = null; onDone?.invoke() },
            sound = null,
        )
        NumberField(
            shown, onChange, range = CueConfig.SPEED_MIN..CueConfig.SPEED_MAX, step = SPEED_STEP, roundToDecimals = false, fractionDigits = 2,
            unit = "×", onEditEnd = onDone, fontSize = 13.sp,
        )
    }
}

@Composable
private fun DelayRange(low: Float, high: Float, onChange: (Float, Float) -> Unit, onDone: () -> Unit) {
    val max = CueConfig.DELAY_MAX
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FIELD_GAP.dp)) {
        RangeSlider(low, high, onChange, Modifier.width(CONTROL_WIDTH.dp), range = 0f..max, step = DELAY_STEP, onValueChangeFinished = onDone, sound = null)
        NumberField(low, { onChange(it, high) }, range = 0f..max, step = DELAY_STEP, roundToDecimals = false, fractionDigits = 0, unit = "s", width = RANGE_FIELD.dp, onEditEnd = onDone, fontSize = 13.sp)
        NumberField(high, { onChange(low, it) }, range = 0f..max, step = DELAY_STEP, roundToDecimals = false, fractionDigits = 0, unit = "s", width = RANGE_FIELD.dp, onEditEnd = onDone, fontSize = 13.sp)
    }
}

private const val FIELD_GAP = 16
private const val RANGE_FIELD = 84
private const val DELAY_STEP = 5f
private const val SPEED_STEP = 0.05f

@Composable
private fun PresetPicker(onChange: () -> Unit) {
    presetRevision
    val selected = if (CueConfig.poolPreset in Presets.choices) CueConfig.poolPreset else Presets.CURRENT
    PresetMenu(selected, Presets.choices, {
        CueConfig.poolPreset = it
        CueConfig.save()
        SongStore.offer(it)
        presetRevision++
        CuePlayer.refreshGame()
        onChange()
    }, Modifier.width(CONTROL_WIDTH.dp), label = Presets::label)
}

@Composable
private fun PresetMenu(selected: String, choices: List<String>, onSelect: (String) -> Unit, modifier: Modifier, label: (String) -> String = { it }) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(
            "", { open = !open }, Modifier.fillMaxWidth(), pinSlots = true, contentDescription = label(selected),
            leading = { Text(label(selected), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailing = { Image(GlyphPainter(Glyphs.CHEVRON_DOWN, OneConfigTheme.current.textColorSecondary), null, Modifier.size(14.dp)) },
        )
        DropdownMenu(open, { open = false }, choices.map { option ->
            MenuAction(label(option), { if (option != selected) onSelect(option) }, checked = option == selected)
        }, matchAnchorWidth = true, maxHeight = 216.dp)
    }
}

internal var presetRevision by mutableIntStateOf(0)

private val MEDIA_CHOICES = listOf(MEDIA_AUTO, MEDIA_IN_GAME, MEDIA_OUTSIDE, MEDIA_BOTH)
private val MEDIA_LABELS = mapOf(MEDIA_AUTO to "Automatic", MEDIA_IN_GAME to "In game", MEDIA_OUTSIDE to "Outside", MEDIA_BOTH to "Both")

private val NOISE_WHEN = listOf(false, true)
private val NOISE_WHEN_LABELS = mapOf(false to "While Music Plays", true to "Always")

private val AWAY_CHOICES = listOf(AWAY_EITHER, AWAY_TABBED, AWAY_MENU)
private val AWAY_LABELS = mapOf(AWAY_EITHER to "Tab Out or Menu", AWAY_TABBED to "Tab Out", AWAY_MENU to "Pause Menu")
private val UNFOCUSED_CHOICES = listOf(UNFOCUSED_PLAY, UNFOCUSED_PAUSE, UNFOCUSED_MUTE)
private val UNFOCUSED_LABELS = mapOf(UNFOCUSED_PLAY to "Play", UNFOCUSED_PAUSE to "Pause", UNFOCUSED_MUTE to "Mute")
