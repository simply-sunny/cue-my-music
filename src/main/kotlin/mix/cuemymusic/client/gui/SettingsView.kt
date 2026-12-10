@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import mix.cuemymusic.client.dsp.OrbitSettings
import mix.cuemymusic.client.config.AWAY_EITHER
import mix.cuemymusic.client.config.AWAY_MENU
import mix.cuemymusic.client.config.AWAY_TABBED
import mix.cuemymusic.client.config.WINDOW_ABOVE
import mix.cuemymusic.client.config.WINDOW_AUTO
import mix.cuemymusic.client.config.WINDOW_LEFT
import mix.cuemymusic.client.config.WINDOW_OFF
import mix.cuemymusic.client.config.WINDOW_RIGHT
import mix.cuemymusic.client.config.MEDIA_AUTO
import mix.cuemymusic.client.config.MEDIA_BOTH
import mix.cuemymusic.client.config.MEDIA_IN_GAME
import mix.cuemymusic.client.config.MEDIA_OUTSIDE
import net.fabricmc.loader.api.FabricLoader
import mix.cuemymusic.client.config.UNFOCUSED_MUFFLE
import mix.cuemymusic.client.config.UNFOCUSED_MUTE
import mix.cuemymusic.client.config.UNFOCUSED_PAUSE
import mix.cuemymusic.client.config.UNFOCUSED_PLAY
import mix.cuemymusic.client.player.Integrations
import mix.cuemymusic.client.player.Loudness
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.library.Presets
import mix.cuemymusic.client.library.SongStore
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.player.Settling
import mix.cuemymusic.client.player.Settling.Effect
import org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlin.math.log2
import kotlin.math.pow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.PortalStyles
import mix.cuemymusic.client.config.EqPresets
import mix.cuemymusic.client.config.DeviceProfiles
import mix.cuemymusic.client.config.FILE
import mix.cuemymusic.client.player.Devices
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.player.Scheduling
//? if >= 1.21.8 {
import net.minecraft.client.sounds.MusicManager
//?}
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.NumberField
import org.polyfrost.oneconfig.api.ui.v1.components.RangeSlider
import org.polyfrost.oneconfig.api.ui.v1.components.DropdownMenu
import org.polyfrost.oneconfig.api.ui.v1.components.MenuAction
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.components.Slider
import org.polyfrost.oneconfig.api.ui.v1.components.Switch
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.cardSurface
import org.polyfrost.oneconfig.api.ui.v1.page.PageText
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.internal.ui.screens.ModConfig
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val GUTTER = 25
internal const val SECTION_GAP = 14
internal const val CONTROL_WIDTH = 220
private const val TAB_MUSIC = "music"
private const val TAB_SOUND = "sound"
private const val TAB_REACTIONS = "reactions"
private const val TAB_CONTROLS = "controls"
private const val TAB_DEVICES = "devices"
private const val FREQ_CUSTOM = "custom"
private const val EQ_HEIGHT = 170
private const val EQ_SNAP = 0.5f
private val FIXED_RANDOM = listOf(false, true)

private var settingsTab by mutableStateOf(TAB_MUSIC)
// A row's control reads this itself, or Compose skips it and shows the old value.
private var revision by mutableIntStateOf(0)

/** Redraws the open tab after something outside it changed a setting. */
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
        add(TabItem(TAB_MUSIC, PageText.literal("Music")))
        add(TabItem(TAB_SOUND, PageText.literal("Sound")))
        add(TabItem(TAB_REACTIONS, PageText.literal("Reactions")))
        add(TabItem(TAB_CONTROLS, PageText.literal("Controls")))
        if (Devices.supported) add(TabItem(TAB_DEVICES, PageText.literal("Devices")))
    }
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        TabRow(
            tabs,
            if (!Devices.supported && settingsTab == TAB_DEVICES) TAB_MUSIC else settingsTab,
            { settingsTab = it },
            Modifier.padding(horizontal = GUTTER.dp),
            fill = false,
        )
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = SECTION_GAP.dp)) {
            when {
                settingsTab == TAB_SOUND -> SoundSettings()
                settingsTab == TAB_REACTIONS -> ReactionSettings()
                settingsTab == TAB_CONTROLS -> ControlSettings()
                Devices.supported && settingsTab == TAB_DEVICES -> DeviceSettings()
                else -> MusicSettings()
            }
        }
    }
}

@Composable
private fun SettingsList(content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    revision
    ScrollContainer(list, Modifier.kinetic(list).fillMaxSize(), scrollbar = false) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = GUTTER.dp)) {
            content()
            item { Spacer(Modifier.height(SECTION_GAP.dp)) }
        }
    }
}

@Composable
private fun MusicSettings() {
    val options = mc.options
    SettingsList {
        item { Heading("Game music", first = true) }
        item {
            revision
            Card {
                // Read here too: Card is skipped otherwise, and rows that come and go would not.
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
                /*OptionRow("Custom Music Frequency", "Use your own wait time between songs.") {
                    revision
                    Switch(CueConfig.customFrequency, {
                        CueConfig.customFrequency = it
                        Scheduling.apply()
                        changed()
                    }, label = "Custom Music Frequency")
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
                            ) {
                                Scheduling.apply()
                                changed()
                            }
                        }
                    } else {
                        OptionRow("Wait", null, divider = true) {
                            revision
                            SliderField(CueConfig.delaySeconds, {
                                CueConfig.delaySeconds = it
                                revision++
                            }, 0f..CueConfig.DELAY_MAX, 5f, digits = 0, unit = "s", onDone = {
                                Scheduling.apply()
                                changed()
                            })
                        }
                    }
                }
                OptionRow("Music Era", "Plays the music of another Minecraft version. Songs this version doesn't have are downloaded.", divider = true) {
                    revision
                    PresetPicker { revision++ }
                }
                if (SongStore.phase != SongStore.Phase.IDLE && !SongStore.popup) {
                    OptionRow("Song Download", songStatus(), divider = true) {
                        val done = SongStore.phase == SongStore.Phase.DONE
                        TextButton(if (done) "Dismiss" else "Show", {
                            if (done) SongStore.dismiss() else SongStore.popup = true
                        })
                    }
                }
                OptionRow("Show Albums", "Lists each game album in the library next to the track pools.", divider = true) {
                    revision
                    Switch(CueConfig.showAlbums, {
                        CueConfig.showAlbums = it
                        CueConfig.save()
                        MusicLibrary.relist()
                        revision++
                    }, label = "Show Albums")
                }
                OptionRow("Music Discs", "Adds a Music Discs pool from this version and loaded resource packs so you can queue discs or add them to other pools.", divider = true) {
                    revision
                    Switch(CueConfig.musicDiscs, {
                        CueConfig.musicDiscs = it
                        CueConfig.save()
                        MusicLibrary.refresh()
                        revision++
                    }, label = "Music Discs")
                }
            }
        }
        item { Heading("Resume") }
        item {
            revision
            Card {
                OptionRow("Resume Music", "Picks up where the music left off when you come back.") {
                    revision
                    Switch(CueConfig.resumeMusic, {
                        CueConfig.resumeMusic = it
                        CuePlayer.clearRememberedPools()
                        changed()
                    }, label = "Resume Music")
                }
                OptionRow("Set Resume per Track Pool", "Adds a Resume switch to each track pool's page.", divider = true) {
                    revision
                    Switch(CueConfig.resumePerPool, {
                        CueConfig.resumePerPool = it
                        CuePlayer.clearRememberedPools()
                        changed()
                    }, enabled = CueConfig.resumeMusic, label = "Set Resume per Track Pool")
                }
            }
        }
        item { Heading("Reset") }
        item {
            revision
            Card {
                OptionRow("Reset Music Settings", "Playlists and track pool edits are unaffected.") {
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
        item { Heading("Every song", first = true) }
        item {
            revision
            Card {
                // Read here too: Card is skipped otherwise, and rows that come and go would not.
                revision
                OptionRow("Pitch", null) {
                    revision
                    SettlingBar(Effect.PITCH)
                    SliderField(CueConfig.pitch, {
                        if (CueConfig.pitch != it) {
                            CueConfig.pitch = it
                            Settling.mark(Effect.PITCH)
                            revision++
                        }
                    }, CueConfig.PITCH_MIN..CueConfig.PITCH_MAX, 0.5f, digits = 1, format = PITCH_FORMAT, onDone = { CueConfig.save() }, deferred = true)
                }
                OptionRow("Speed", null, divider = true) {
                    revision
                    SettlingBar(Effect.SPEED)
                    SpeedField(CueConfig.speed, {
                        if (CueConfig.speed != it) {
                            CuePlayer.settleClock()
                            CueConfig.speed = it
                            Settling.mark(Effect.SPEED)
                            revision++
                        }
                    }, { CueConfig.save() })
                }
                OptionRow("8D Audio", "Moves the music around your head in a small room. Use headphones.", divider = true) {
                    revision
                    SettlingBar(Effect.ORBIT)
                    Switch(CueConfig.orbit, {
                        CueConfig.orbit = it
                        Settling.mark(Effect.ORBIT)
                        changed()
                    })
                }
                if (CueConfig.orbit) {
                    OrbitStage(CueConfig.orbitSettings, {
                        CueConfig.orbitSettings = it
                        Settling.mark(Effect.ORBIT)
                        revision++
                    }, { CueConfig.save() })
                }
                OptionRow("Normalize Loudness", "Brings loud and quiet songs to one level.", divider = true) {
                    revision
                    Switch(CueConfig.normalize, {
                        CueConfig.normalize = it
                        Loudness.warm()
                        changed()
                    })
                }
                OptionRow("Automix", "Blends each song into the next from your queue and lists.", divider = true) {
                    revision
                    Switch(CueConfig.automix, {
                        CueConfig.automix = it
                        changed()
                    }, label = "Automix")
                }
                OptionRow("Equalizer", null, divider = true) {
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
                        PresetSelect(CueConfig.eqGainsRaw) {
                            updateEqualizer(it)
                            CueConfig.save()
                        }
                    }
                    Divider()
                    Box(Modifier.padding(16.dp)) {
                        EqGraph(CueConfig.eqGainsRaw, ::updateEqualizer, { CueConfig.save() })
                    }
                }
                TrackSettings.revision
                val edited = MusicLibrary.all.count { TrackSettings.hasOverrides(it) }
                OptionRow("Edited Songs", if (edited == 1) "1 song has its own settings." else "$edited songs have their own settings.", divider = true) {
                    TextButton("View", { MusicPage.go(Detail.EditedSongs) })
                }
                val looped = MusicLibrary.all.count { TrackSettings.loop(it) != null }
                OptionRow("Song Loops", (if (looped == 1) "1 song loops part of itself." else "$looped songs loop part of themselves.") + " Open a song's menu, choose Song settings, and turn on Loop.", divider = true) {
                    TextButton("View", { MusicPage.go(Detail.EditedSongs) })
                }
            }
        }
        item { Heading("Reset") }
        item {
            revision
            Card {
                OptionRow("Reset Sound Settings", "Edited songs keep their own settings.") {
                    TextButton("Reset", { MusicPage.dialog = Dialog.ResetSettings(ResetScope.SOUND) })
                }
            }
        }
    }
}

@Composable
private fun ReactionSettings() {
    SettingsList {
        item { Heading("In the background", first = true) }
        item {
            revision
            Card {
                // Read here too: Card is skipped otherwise, and rows that come and go would not.
                revision
                OptionRow("When Away", "What the music does while you're away.") {
                    revision
                    Select(CueConfig.unfocused, UNFOCUSED_CHOICES, {
                        CueConfig.unfocused = it
                        changed()
                    }, Modifier.width(CONTROL_WIDTH.dp), label = { UNFOCUSED_LABELS.getValue(it) })
                }
                if (CueConfig.unfocused == UNFOCUSED_MUFFLE) {
                    OptionRow("Muffle Amount", "How much quieter and duller the music gets.", divider = true) {
                        revision
                        SliderField(CueConfig.muffleAmount.toFloat(), {
                            CueConfig.muffleAmount = it.roundToInt()
                            revision++
                        }, 0f..100f, 5f, digits = 0, unit = "%", onDone = { CueConfig.save() })
                    }
                }
                if (CueConfig.unfocused == UNFOCUSED_MUFFLE && CueConfig.orbit) {
                    OptionRow("Game Window Is", "With 8D Audio on, the muffled music comes from where the game window is. Auto reads your displays.", divider = true) {
                        revision
                        Select(CueConfig.windowPlacement, WINDOW_CHOICES, {
                            CueConfig.windowPlacement = it
                            changed()
                        }, Modifier.width(CONTROL_WIDTH.dp), label = { WINDOW_LABELS.getValue(it) })
                    }
                }
                if (CueConfig.unfocused != UNFOCUSED_PLAY) {
                    OptionRow("Away Means", "With F3+P pause on, tabbing out also opens the game menu.", divider = true) {
                        revision
                        Select(CueConfig.awayWhen, AWAY_CHOICES, {
                            CueConfig.awayWhen = it
                            changed()
                        }, Modifier.width(CONTROL_WIDTH.dp), label = { AWAY_LABELS.getValue(it) })
                    }
                }
            }
        }
        item { Heading("In the world") }
        item {
            revision
            Card {
                // Read here too: Card is skipped otherwise, and rows that come and go would not.
                revision
                OptionRow("Only in Survival", "Turns the effects below off in Creative and Spectator.") {
                    revision
                    Switch(CueConfig.extrasSurvivalOnly, {
                        CueConfig.extrasSurvivalOnly = it
                        CueConfig.save()
                        revision++
                    }, label = "Only in Survival")
                }
                OptionRow("Muffle When Submerged", "Muffles the music in water, lava, powder snow and blocks.", divider = true) {
                    revision
                    Switch(CueConfig.muffleSubmerged, {
                        CueConfig.muffleSubmerged = it
                        CueConfig.save()
                        revision++
                    }, label = "Muffle When Submerged")
                }
                if (CueConfig.muffleSubmerged) {
                    OptionRow("Submerged Muffle Amount", "How strongly each medium muffles the music.", divider = true) {
                        revision
                        SliderField(CueConfig.submergedAmount.toFloat(), {
                            CueConfig.submergedAmount = it.roundToInt()
                            revision++
                        }, 0f..100f, 5f, digits = 0, unit = "%", onDone = { CueConfig.save() })
                    }
                }
                OptionRow("Explosion Ringing", "Rings and muffles the music after a nearby explosion.", divider = true) {
                    revision
                    Switch(CueConfig.ringOnExplosion, {
                        CueConfig.ringOnExplosion = it
                        CueConfig.save()
                        revision++
                    }, label = "Explosion Ringing")
                }
                //? if > 1.8.9 {
                OptionRow("Muffle on Heavy Hit", "Muffles the music briefly when a falling anvil or block hits you.", divider = true) {
                    revision
                    Switch(CueConfig.muffleHit, {
                        CueConfig.muffleHit = it
                        CueConfig.save()
                        revision++
                    }, label = "Muffle on Heavy Hit")
                }
                if (CueConfig.muffleHit) {
                    OptionRow("Heavy Hit Muffle Amount", "How strongly a hit muffles the music.", divider = true) {
                        revision
                        SliderField(CueConfig.hitAmount.toFloat(), {
                            CueConfig.hitAmount = it.roundToInt()
                            revision++
                        }, 0f..100f, 5f, digits = 0, unit = "%", onDone = { CueConfig.save() })
                    }
                }
                //?}
                OptionRow("Warp in Portals", "Warps the music with static and fades it out while a Nether portal swirls, then brings it back.", divider = true) {
                    revision
                    Switch(CueConfig.warpInPortals, {
                        CueConfig.warpInPortals = it
                        CueConfig.save()
                        revision++
                    }, label = "Warp in Portals")
                }
                if (CueConfig.warpInPortals) {
                    OptionRow("Portal Style", "A starting point for the amounts below. Your own styles sit after the built-in ones.", divider = true) {
                        revision
                        Select(PortalStyles.current(), PortalStyles.names, {
                            PortalStyles.apply(it)
                            CueConfig.save()
                            revision++
                        }, Modifier.width(CONTROL_WIDTH.dp))
                    }
                    OptionRow("Your Styles", "Save the amounts below as a style of your own. It updates as you change them.", divider = true) {
                        revision
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton("Save New", {
                                PortalStyles.add()
                                CueConfig.save()
                                revision++
                            })
                            if (PortalStyles.isMine(CueConfig.portalSelected)) {
                                TextButton("Delete", {
                                    PortalStyles.remove(CueConfig.portalSelected)
                                    CueConfig.save()
                                    revision++
                                })
                            }
                        }
                    }
                    PortalSlider("Pitch Drop", "How far the pitch sinks as the swirl fills the screen.", CueConfig.portalDrop) { CueConfig.portalDrop = it }
                    PortalSlider("Wobble", "How much the pitch wavers.", CueConfig.portalWobble) { CueConfig.portalWobble = it }
                    OptionRow("Wobble Speed", "How fast the pitch wavers.", divider = true) {
                        revision
                        SliderField(CueConfig.portalWobbleHz, {
                            CueConfig.portalWobbleHz = (it * 10).roundToInt() / 10f
                            PortalStyles.sync()
                            revision++
                        }, 0.2f..5f, 0.1f, digits = 1, unit = " Hz", onDone = { CueConfig.save() })
                    }
                    PortalSlider("Stutter", "How often the music cuts out as the signal breaks up.", CueConfig.portalStutter) { CueConfig.portalStutter = it }
                    PortalSlider("Static", "How loud the radio static is.", CueConfig.portalStatic) { CueConfig.portalStatic = it }
                    PortalSlider("Fade", "How far the music fades out at the peak of the swirl.", CueConfig.portalFade) { CueConfig.portalFade = it }
                    PortalSlider("Muffle", "How much the highs smear and sweep.", CueConfig.portalMuffle) { CueConfig.portalMuffle = it }
                    PortalSlider("Volume", "How loud the music stays through the swirl.", CueConfig.portalVolume) { CueConfig.portalVolume = it }
                }
            }
        }
        item { Heading("Reset") }
        item {
            revision
            Card {
                OptionRow("Reset Reaction Settings", "Restores every setting on this tab.") {
                    TextButton("Reset", { MusicPage.dialog = Dialog.ResetSettings(ResetScope.REACTIONS) })
                }
            }
        }
    }
}

@Composable
private fun ControlSettings() {
    revision
    Column(Modifier.fillMaxSize()) {
        if (FabricLoader.getInstance().isModLoaded("evergreenhud")) {
            Box(Modifier.padding(start = GUTTER.dp, end = GUTTER.dp, bottom = SECTION_GAP.dp)) {
                Card {
                    OptionRow("Pause While Media Plays", "Pauses the music while YouTube, Spotify or another app is playing audio.") {
                        revision
                        Switch(CueConfig.pauseWhileMedia, {
                            CueConfig.pauseWhileMedia = it
                            changed()
                        }, label = "Pause While Media Plays")
                    }
                    OptionRow("Media Controls", "Which music the media widget and HUD control.", divider = true) {
                        revision
                        Select(CueConfig.mediaSource, MEDIA_CHOICES, {
                            CueConfig.mediaSource = it
                            changed()
                        }, Modifier.width(CONTROL_WIDTH.dp), label = { MEDIA_LABELS.getValue(it) })
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) { ModConfig(FILE) }
    }
}

internal fun openDeviceSettings() {
    if (!Devices.supported) return
    settingsTab = TAB_DEVICES
    MusicPage.openSettings()
}

@Composable
private fun DeviceSettings() {
    val list = rememberLazyListState()
    val mac = System.getProperty("os.name").lowercase().contains("mac")
    revision
    ScrollContainer(list, Modifier.kinetic(list).fillMaxSize(), scrollbar = false) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = GUTTER.dp)) {
            item { revision; Heading("Output", first = true) }
            item {
                revision
                Card {
                    OptionRow("Follow System Default", "Plays on the output the system uses.") {
                        revision
                        Switch(Devices.followsSystem(), {
                            if (it) Devices.followSystem() else Devices.selected()?.let { name -> Devices.all().firstOrNull { d -> Devices.display(d) == name }?.let { d -> Devices.use(d) } }
                            revision++
                        })
                    }
                    OptionRow("Pause on Disconnect", "Pauses when the device disconnects and resumes when it is back.", divider = true) {
                        revision
                        Switch(CueConfig.pauseOnDeviceLoss, {
                            CueConfig.pauseOnDeviceLoss = it
                            CueConfig.save()
                            revision++
                        })
                    }
                    OptionRow("Device Profiles", "Remembers each output device's equalizer and music volume.", divider = true) {
                        revision
                        Switch(CueConfig.deviceProfiles, {
                            CueConfig.deviceProfiles = it
                            CueConfig.save()
                            revision++
                        })
                    }
                }
            }
            item { revision; Heading("Saved profiles") }
            item {
                revision
                Card {
                    revision
                    val names = DeviceProfiles.profiles.keys.sorted()
                    if (names.isEmpty()) OptionRow("None yet", "A device gets a profile once it has played with Device Profiles on.") {}
                    names.forEachIndexed { i, name ->
                        OptionRow(name, null, divider = i > 0) {
                            TextButton("Forget", { DeviceProfiles.forget(name) })
                        }
                    }
                }
            }
            if (mac) {
                item { revision; Heading("System") }
                item {
                revision
                    Card {
                        OptionRow("Bluetooth", "Opens the system's Bluetooth settings.") {
                            TextButton("Open", { Devices.openSystemSettings("com.apple.Bluetooth-Settings.extension") })
                        }
                        OptionRow("Sound", "Opens the system's sound settings.", divider = true) {
                            TextButton("Open", { Devices.openSystemSettings("com.apple.Sound-Settings.extension") })
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(SECTION_GAP.dp)) }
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
    // Evenly spaced, each point over the middle of its label's column.
    fun xOf(band: Int, width: Float): Float = (band + 0.5f) / bands * width
    val density = LocalDensity.current
    val inset = with(density) { 8.dp.toPx() }
    val dot = with(density) { 5.dp.toPx() }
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
                for (db in listOf(-12f, -6f, 6f, 12f)) {
                    drawLine(theme.borderColor.copy(alpha = 0.4f), Offset(0f, yOf(db, h)), Offset(w, yOf(db, h)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                }
                drawLine(theme.textColorSecondary.copy(alpha = 0.6f), Offset(0f, h / 2), Offset(w, h / 2), 1.5f)
                for (b in 0 until bands) drawLine(theme.borderColor.copy(alpha = 0.3f), Offset(xOf(b, w), 0f), Offset(xOf(b, w), h), 1f)
                val points = (0 until bands).map { Offset(xOf(it, w), yOf(gains[it], h)) }
                val path = Path().apply {
                    moveTo(0f, points.first().y)
                    lineTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        val a = points[i - 1]
                        val b = points[i]
                        val mid = (a.x + b.x) / 2
                        cubicTo(mid, a.y, mid, b.y, b.x, b.y)
                    }
                    lineTo(w, points.last().y)
                }
                val fill = Path().apply {
                    addPath(path)
                    lineTo(w, h / 2)
                    lineTo(0f, h / 2)
                    close()
                }
                drawPath(fill, accent.copy(alpha = 0.15f))
                drawPath(path, accent, style = Stroke(width = 2.5f))
                for ((i, p) in points.withIndex()) {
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

/** The digits and unit are what gets centred; the sign hangs to their left so it doesn't push them off the dot. */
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
    ScrollContainer(list, Modifier.kinetic(list).fillMaxSize(), scrollbar = false) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = GUTTER.dp)) {
            item {
                TrackSettings.revision
                Row(Modifier.padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Cover(track.art, 56.dp, Glyphs.NOTE)
                    Column(Modifier.weight(1f)) {
                        Text("Song Settings", style = OneConfigTheme.typography.titleLarge)
                        Text("${track.title} · ${track.artist}", color = theme.textColorSecondary)
                        Text("Overrides global pitch, speed, equalizer and 8D for this song, and can loop part of it.", color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
                    }
                    TextButton("Use global settings", { TrackSettings.resetAll(track) }, enabled = TrackSettings.hasOverrides(track))
                }
            }
            item {
                TrackSettings.revision
                Card {
                    // Read again here: Card skips unless its content reads the revision itself.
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
                        OptionRow("Move This Song", null, divider = true) {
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

private val PITCH_FORMAT: (Float) -> String = { "%+.1f".format(it) }

/** A slider with a number field beside it, as OneConfig's own sliders have, so a value can be typed or stepped. */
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
    // A deferred slider moves on screen while it is dragged and changes the sound once, where it is let go.
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = (draft ?: value).coerceIn(range.start, range.endInclusive)
    val slide: (Float) -> Unit = if (deferred) ({ draft = it }) else onChange
    val finish: (() -> Unit)? = if (deferred) ({ draft?.let(onChange); draft = null; onDone?.invoke() }) else onDone
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FIELD_GAP.dp)) {
        // No width means the slider takes whatever the number leaves.
        Slider(shown, slide, if (width == null) Modifier.weight(1f) else Modifier.width(width.dp), range = range, step = step, onValueChangeFinished = finish, sound = null)
        NumberField(
            shown, onChange, range = range, step = step, roundToDecimals = false, fractionDigits = digits, format = format, unit = unit,
            onEditEnd = onDone, fontSize = 13.sp,
        )
    }
}

/** Speed moves in steps of one octave on the slider, so 0.5x to 1x takes as much room as 1x to 2x. */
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

/** The shortest and longest wait, on one range slider with a field for each end. */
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

private val AWAY_CHOICES = listOf(AWAY_EITHER, AWAY_TABBED, AWAY_MENU)
private val AWAY_LABELS = mapOf(AWAY_EITHER to "Tabbed Out or Menu", AWAY_TABBED to "Tabbed Out", AWAY_MENU to "Game Menu")
private val UNFOCUSED_CHOICES = listOf(UNFOCUSED_PLAY, UNFOCUSED_PAUSE, UNFOCUSED_MUFFLE, UNFOCUSED_MUTE)
private val UNFOCUSED_LABELS = mapOf(UNFOCUSED_PLAY to "Play", UNFOCUSED_PAUSE to "Pause", UNFOCUSED_MUFFLE to "Muffle", UNFOCUSED_MUTE to "Mute")

@Composable
private fun PortalSlider(title: String, hint: String, value: Int, set: (Int) -> Unit) {
    OptionRow(title, hint, divider = true) {
        revision
        SliderField(value.toFloat(), {
            set(it.roundToInt())
            PortalStyles.sync()
            revision++
        }, 0f..100f, 5f, digits = 0, unit = "%", onDone = { CueConfig.save() })
    }
}

private val WINDOW_CHOICES = listOf(WINDOW_AUTO, WINDOW_LEFT, WINDOW_RIGHT, WINDOW_ABOVE, WINDOW_OFF)
private val WINDOW_LABELS = mapOf(WINDOW_AUTO to "Auto", WINDOW_LEFT to "Left", WINDOW_RIGHT to "Right", WINDOW_ABOVE to "Above", WINDOW_OFF to "Keep Orbiting")
