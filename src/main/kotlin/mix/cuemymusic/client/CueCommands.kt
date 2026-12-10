package mix.cuemymusic.client

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.FloatArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import kotlin.math.roundToInt
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.DeviceProfile
import mix.cuemymusic.client.config.DeviceProfiles
import mix.cuemymusic.client.player.Devices
import mix.cuemymusic.client.config.PortalStyles
import mix.cuemymusic.client.config.UNFOCUSED_MUFFLE
import mix.cuemymusic.client.config.UNFOCUSED_MUTE
import mix.cuemymusic.client.config.UNFOCUSED_PAUSE
import mix.cuemymusic.client.config.UNFOCUSED_PLAY
import mix.cuemymusic.client.config.WINDOW_ABOVE
import mix.cuemymusic.client.config.WINDOW_AUTO
import mix.cuemymusic.client.config.WINDOW_LEFT
import mix.cuemymusic.client.config.WINDOW_OFF
import mix.cuemymusic.client.config.WINDOW_RIGHT
import mix.cuemymusic.client.config.REPEAT_ALL
import mix.cuemymusic.client.config.REPEAT_OFF
import mix.cuemymusic.client.config.REPEAT_ONE
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.gui.time
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Presets
import mix.cuemymusic.client.library.SongStore
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.library.musicVolume
import mix.cuemymusic.client.library.setMusicVolume
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Loudness
import mix.cuemymusic.client.player.Scheduling
import mix.cuemymusic.client.player.Settling
import mix.cuemymusic.client.player.Settling.Effect
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
//? if >= 26.1 {
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
//?} else if > 1.8.9 {
/*import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal*/
//?} else {
/*import com.mojang.brigadier.arguments.ArgumentType
import com.mojang.brigadier.builder.RequiredArgumentBuilder*/
//?}
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
//? if >= 1.21.8 {
import net.minecraft.client.sounds.MusicManager.MusicFrequency
//?}
import net.minecraft.network.chat.Component
import org.polyfrost.oneconfig.api.event.v1.eventHandler
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent
import org.polyfrost.oneconfig.utils.v1.dsl.mc

internal object CueCommands {
    private const val PREFIX = "cuemymusic.command."
    private const val COMMAND_LIST = "command"
    private const val SONG = "song"
    private const val VALUE = "value"
    private const val NAME = "name"
    private const val SECONDS = "seconds"
    private const val MINIMUM = "minimum"
    private const val MAXIMUM = "maximum"
    private const val MAX_MATCHES = 5
    private const val FULL_VOLUME = 100
    private const val PORTAL_HZ_MIN = 0.2f
    private const val PORTAL_HZ_MAX = 5f
    private var openPage: (() -> Unit)? = null

    //? if = 1.8.9 {
    /*private fun literal(name: String): LiteralArgumentBuilder<FabricClientCommandSource> = LiteralArgumentBuilder.literal(name)

    private fun <T> argument(name: String, type: ArgumentType<T>): RequiredArgumentBuilder<FabricClientCommandSource, T> =
        RequiredArgumentBuilder.argument(name, type)*/
    //?}

    fun register() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                literal("cmm")
                    .executes { open { MusicPage.open() } }
                    .then(literal("play").executes { ctx ->
                        if (!CuePlayer.isPlaying) CuePlayer.toggle()
                        nowPlaying(ctx.source)
                    }.then(songArgument { source, song ->
                        CuePlayer.play(COMMAND_LIST, listOf(song), 0)
                        nowPlaying(source)
                    }))
                    .then(literal("queue").then(songArgument { source, song ->
                        CuePlayer.enqueue(song)
                        feedback(source, "queued", song.title)
                    }))
                    .then(literal("pause").executes { ctx ->
                        if (!CuePlayer.isPlaying) return@executes error(ctx.source, "nothing")
                        CuePlayer.toggle()
                        feedback(ctx.source, "paused")
                    })
                    .then(literal("next").executes { ctx ->
                        CuePlayer.next()
                        nowPlaying(ctx.source)
                    })
                    .then(literal("prev").executes { ctx ->
                        CuePlayer.previous()
                        nowPlaying(ctx.source)
                    })
                    .then(literal("seek").then(argument(SECONDS, FloatArgumentType.floatArg(0f)).executes { ctx ->
                        if (CuePlayer.nowPlaying == null) return@executes error(ctx.source, "nothing")
                        CuePlayer.seek(FloatArgumentType.getFloat(ctx, SECONDS).toDouble())
                        feedback(ctx.source, "seek", time(CuePlayer.position))
                    }))
                    .then(literal("mute").executes { ctx ->
                        CuePlayer.toggleMute()
                        feedback(ctx.source, if (CuePlayer.muted) "muted" else "unmuted")
                    })
                    .then(repeat())
                    .then(volume())
                    .then(literal("settings").executes { open { MusicPage.openSettings() } })
                    .then(floatSetting("pitch", CueConfig.PITCH_MIN, CueConfig.PITCH_MAX, { "%+.1f semitones".format(it) }) { CueConfig.pitch = it })
                    .then(floatSetting("speed", CueConfig.SPEED_MIN, CueConfig.SPEED_MAX) { CuePlayer.settleClock(); CueConfig.speed = it })
                    .then(booleanSetting("equalizer") { CueConfig.eqEnabled = it })
                    .then(booleanSetting("automix") { CueConfig.automix = it })
                    .then(booleanSetting("8d-audio") { CueConfig.orbit = it; Settling.mark(Effect.ORBIT) })
                    .then(booleanSetting("normalize-loudness") { CueConfig.normalize = it; Loudness.warm() })
                    .then(booleanSetting("music-discs") { CueConfig.musicDiscs = it; MusicLibrary.refresh() })
                    .then(booleanSetting("resume-music") { CueConfig.resumeMusic = it; CuePlayer.clearRememberedPools() })
                    .then(booleanSetting("pause-while-media") { CueConfig.pauseWhileMedia = it })
                    .then(musicEra())
                    .then(away())
                    .then(windowSpot())
                    .then(percentSetting("muffle-amount") { CueConfig.muffleAmount = it })
                    .then(frequency())
                    .then(booleanSetting("survival-only") { CueConfig.extrasSurvivalOnly = it })
                    .then(booleanSetting("muffle-submerged") { CueConfig.muffleSubmerged = it })
                    //? if > 1.8.9 {
                    .then(booleanSetting("muffle-on-hit") { CueConfig.muffleHit = it })
                    //?}
                    .then(booleanSetting("warp-in-portals") { CueConfig.warpInPortals = it })
                    .then(portalStyle())
                    .then(percentSetting("portal-pitch-drop") { CueConfig.portalDrop = it })
                    .then(percentSetting("portal-wobble") { CueConfig.portalWobble = it })
                    .then(floatSetting("portal-wobble-speed", PORTAL_HZ_MIN, PORTAL_HZ_MAX, { "%.1f Hz".format(it) }) { CueConfig.portalWobbleHz = it })
                    .then(percentSetting("portal-stutter") { CueConfig.portalStutter = it })
                    .then(percentSetting("portal-static") { CueConfig.portalStatic = it })
                    .then(percentSetting("portal-fade") { CueConfig.portalFade = it })
                    .then(percentSetting("portal-muffle") { CueConfig.portalMuffle = it })
                    .then(percentSetting("portal-volume") { CueConfig.portalVolume = it })
                    .then(booleanSetting("show-albums") { CueConfig.showAlbums = it; MusicLibrary.relist() })
                    .then(booleanSetting("ears-ringing") { CueConfig.ringOnExplosion = it })
                    //? if > 1.8.9 {
                    .then(percentSetting("hit-amount") { CueConfig.hitAmount = it })
                    //?}
                    .then(literal("submerged-amount").then(argument(VALUE, IntegerArgumentType.integer(0, FULL_VOLUME)).executes { ctx ->
                        val percent = IntegerArgumentType.getInteger(ctx, VALUE)
                        CueConfig.submergedAmount = percent
                        saved(ctx, "submerged-amount", "$percent%")
                    }))
                    .apply {
                        if (Devices.supported) {
                            then(device())
                            then(booleanSetting("pause-on-disconnect") { CueConfig.pauseOnDeviceLoss = it })
                            then(booleanSetting("device-profiles") { CueConfig.deviceProfiles = it })
                        }
                    },
            )
        }
        eventHandler { _: TickEvent.End ->
            val action = openPage
            openPage = null
            action?.invoke()
        }
    }

    private fun open(action: () -> Unit): Int {
        // Wait until chat has closed before opening OneConfig.
        openPage = action
        return 1
    }

    // /cmm device: where the music plays, and what the current device does when it comes and goes.
    private fun device(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("device")
            .executes { ctx ->
                val now = Devices.selected() ?: return@executes error(ctx.source, "device.none")
                feedback(ctx.source, "device.current", now)
            }
            .then(literal("list").executes { ctx ->
                val now = Devices.selected()
                val names = Devices.all().map { Devices.display(it) }.distinct().filter { it != "(None)" }
                if (names.isEmpty()) return@executes error(ctx.source, "device.none")
                names.forEach { ctx.source.sendFeedback(Component.literal((if (it == now) "> " else "  ") + it + (Devices.batteries[it]?.let { b -> " ($b%)" } ?: ""))) }
                1
            })
            .then(literal("system").executes { ctx ->
                Devices.followSystem()
                feedback(ctx.source, "device.system")
            })
            .then(literal("panel").executes { open { MusicPage.openDevices() } })
            .then(literal("forget").executes { ctx ->
                val name = Devices.selected() ?: return@executes error(ctx.source, "device.none")
                DeviceProfiles.forget(name)
                feedback(ctx.source, "device.forgot", name)
            })
            .then(literal("use").then(argument(NAME, StringArgumentType.greedyString()).suggests { _, b ->
                Devices.all().map { Devices.display(it) }.distinct().filter { it != "(None)" }.forEach { b.suggest(StringArgumentType.escapeIfRequired(it)) }
                b.buildFuture()
            }.executes { ctx ->
                val query = StringArgumentType.getString(ctx, NAME).trim().trim('"')
                val devices = Devices.all()
                val match = devices.firstOrNull { Devices.display(it).equals(query, ignoreCase = true) }
                    ?: devices.filter { Devices.display(it).contains(query, ignoreCase = true) }.singleOrNull()
                    ?: return@executes error(ctx.source, "device.no-match", query)
                Devices.use(match)
                feedback(ctx.source, "device.switched", Devices.display(match))
            }))

    // A number sets the music volume, +10 or -10 changes it.
    private fun volume(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("volume").then(argument(VALUE, StringArgumentType.word()).executes { ctx ->
            val text = StringArgumentType.getString(ctx, VALUE)
            val number = text.toIntOrNull() ?: return@executes error(ctx.source, "invalid-volume")
            val relative = text.startsWith("+") || text.startsWith("-")
            val current = (musicVolume() * FULL_VOLUME).roundToInt()
            val percent = (if (relative) current + number else number).coerceIn(0, FULL_VOLUME)
            setMusicVolume(percent.toDouble() / FULL_VOLUME)
            mc.options.save()
            settingFeedback(ctx.source, "volume", "$percent%")
        })

    private fun repeat(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("repeat").apply {
            val modes = mapOf(REPEAT_OFF to "off", REPEAT_ALL to "all", REPEAT_ONE to "one")
            fun select(ctx: CommandContext<FabricClientCommandSource>, mode: Int): Int {
                while (CueConfig.repeat != mode) CuePlayer.cycleRepeat()
                return saved(ctx, "repeat", Component.translatable("${PREFIX}repeat.${modes.getValue(mode)}"))
            }
            executes { ctx -> select(ctx, (CueConfig.repeat + 1) % modes.size) }
            for ((mode, name) in modes) {
                then(literal(name).executes { ctx -> select(ctx, mode) })
            }
        }

    private fun setCustomFrequency(ctx: CommandContext<FabricClientCommandSource>, random: Boolean, label: Component): Int {
        CueConfig.customFrequency = true
        CueConfig.customRandom = random
        Scheduling.apply()
        return saved(ctx, "frequency", label)
    }

    private fun frequency(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("frequency").apply {
            then(literal("fixed").then(argument(SECONDS, FloatArgumentType.floatArg(0f, CueConfig.DELAY_MAX)).executes { ctx ->
                val seconds = FloatArgumentType.getFloat(ctx, SECONDS)
                CueConfig.delaySeconds = seconds
                setCustomFrequency(ctx, false, Component.translatable("${PREFIX}frequency.fixed", seconds))
            }))
            then(literal("random").then(argument(MINIMUM, FloatArgumentType.floatArg(0f, CueConfig.DELAY_MAX))
                .then(argument(MAXIMUM, FloatArgumentType.floatArg(0f, CueConfig.DELAY_MAX)).executes { ctx ->
                    val min = FloatArgumentType.getFloat(ctx, MINIMUM)
                    val max = FloatArgumentType.getFloat(ctx, MAXIMUM)
                    if (max < min) return@executes error(ctx.source, "frequency.invalid-range")
                    CueConfig.minDelaySeconds = min
                    CueConfig.maxDelaySeconds = max
                    setCustomFrequency(ctx, true, Component.translatable("${PREFIX}frequency.random", min, max))
                })))
            //? if >= 1.21.8 {
            for (frequency in MusicFrequency.entries) {
                then(literal(frequency.serializedName).executes { ctx ->
                    CueConfig.customFrequency = false
                    mc.options.musicFrequency().set(frequency)
                    mc.options.save()
                    Scheduling.apply()
                    //? if >= 1.21.11 {
                    saved(ctx, "frequency", frequency.caption())
                    //?} else {
                    /*saved(ctx, "frequency", frequency.caption)*/
                    //?}
                })
            }
            //?} else {
            /*then(literal("default").executes { ctx ->
                CueConfig.customFrequency = false
                Scheduling.apply()
                saved(ctx, "frequency", "Default")
            })*/
            //?}
        }

    private fun percentSetting(name: String, set: (Int) -> Unit) =
        literal(name).then(argument(VALUE, IntegerArgumentType.integer(0, FULL_VOLUME)).executes { ctx ->
            val percent = IntegerArgumentType.getInteger(ctx, VALUE)
            set(percent)
            saved(ctx, name, "$percent%")
        })

    private fun portalStyle(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("portal-style").then(argument(VALUE, StringArgumentType.greedyString()).suggests { _, builder ->
            PortalStyles.names.filter { it.startsWith(builder.remaining, ignoreCase = true) }.forEach(builder::suggest)
            builder.buildFuture()
        }.executes { ctx ->
            val input = StringArgumentType.getString(ctx, VALUE)
            val style = (PortalStyles.ALL + PortalStyles.mine()).firstOrNull { it.name.equals(input, ignoreCase = true) }
            if (style == null) {
                error(ctx.source, "invalid-portal-style")
            } else {
                PortalStyles.apply(style.name)
                saved(ctx, "portal-style", style.name)
            }
        })

    private fun musicEra(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("music-era").then(argument(VALUE, StringArgumentType.word()).suggests { _, builder ->
            (listOf("current") + Presets.choices.filter { it != Presets.CURRENT }).filter { it.startsWith(builder.remaining) }.forEach(builder::suggest)
            builder.buildFuture()
        }.executes { ctx ->
            val input = StringArgumentType.getString(ctx, VALUE)
            val era = if (input == "current") Presets.CURRENT else Presets.choices.firstOrNull { it == input }
                ?: return@executes error(ctx.source, "invalid-era", input)
            CueConfig.poolPreset = era
            SongStore.offer(era)
            CuePlayer.refreshGame()
            saved(ctx, "music-era", Presets.label(era))
        })

    private fun away(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("away").apply {
            for ((name, mode) in listOf("play" to UNFOCUSED_PLAY, "muffle" to UNFOCUSED_MUFFLE, "mute" to UNFOCUSED_MUTE, "pause" to UNFOCUSED_PAUSE)) {
                then(literal(name).executes { ctx ->
                    CueConfig.unfocused = mode
                    saved(ctx, "away", name)
                })
            }
        }

    private fun windowSpot(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("window-spot").apply {
            for ((name, mode) in listOf("auto" to WINDOW_AUTO, "left" to WINDOW_LEFT, "right" to WINDOW_RIGHT, "above" to WINDOW_ABOVE, "off" to WINDOW_OFF)) {
                then(literal(name).executes { ctx ->
                    CueConfig.windowPlacement = mode
                    saved(ctx, "window-spot", name)
                })
            }
        }

    private fun floatSetting(name: String, min: Float, max: Float, shown: (Float) -> Any = { it }, set: (Float) -> Unit) =
        literal(name).then(argument(VALUE, FloatArgumentType.floatArg(min, max)).executes { ctx ->
            val value = FloatArgumentType.getFloat(ctx, VALUE)
            set(value)
            saved(ctx, name, shown(value))
        })

    private fun booleanSetting(name: String, set: (Boolean) -> Unit) =
        literal(name).then(argument(VALUE, BoolArgumentType.bool()).executes { ctx ->
            val value = BoolArgumentType.getBool(ctx, VALUE)
            set(value)
            saved(ctx, name, value)
        })

    private fun saved(ctx: CommandContext<FabricClientCommandSource>, name: String, value: Any): Int {
        CueConfig.save()
        return settingFeedback(ctx.source, name, value)
    }

    private fun settingFeedback(source: FabricClientCommandSource, name: String, value: Any): Int =
        feedback(source, "setting", Component.translatable("${PREFIX}setting.$name"), value)

    private fun songArgument(action: (FabricClientCommandSource, Track) -> Int) =
        argument(SONG, StringArgumentType.greedyString()).suggests { _, builder ->
            val query = builder.remaining.trim('"')
            val songs = MusicLibrary.all.filter { it.title.contains(query, ignoreCase = true) || it.id.contains(query, ignoreCase = true) }
            val titleCounts = songs.groupingBy { it.title.lowercase() }.eachCount()
            songs.map { if (titleCounts[it.title.lowercase()] == 1 && it.title.contains(query, ignoreCase = true)) it.title else it.id }
                .distinct().sorted().forEach { builder.suggest(StringArgumentType.escapeIfRequired(it)) }
            builder.buildFuture()
        }.executes { ctx ->
            val input = StringArgumentType.getString(ctx, SONG).trim()
            val query = if (input.startsWith('"')) {
                val reader = StringReader(input)
                val quoted = try {
                    reader.readQuotedString()
                } catch (_: CommandSyntaxException) {
                    return@executes error(ctx.source, "invalid-song")
                }
                if (reader.canRead()) return@executes error(ctx.source, "invalid-song")
                quoted
            } else input
            val songs = MusicLibrary.all
            songs.firstOrNull { it.id.equals(query, ignoreCase = true) }?.let { return@executes action(ctx.source, it) }
            val exact = songs.filter { it.title.equals(query, ignoreCase = true) }
            val matches = exact.ifEmpty {
                if (query.isBlank()) emptyList() else songs.filter { it.title.contains(query, ignoreCase = true) }
            }
            when (matches.size) {
                0 -> error(ctx.source, "no-song", query)
                1 -> action(ctx.source, matches.single())
                else -> error(ctx.source, "ambiguous-song", query, matches.take(MAX_MATCHES).joinToString { it.id })
            }
        }

    private fun nowPlaying(source: FabricClientCommandSource): Int {
        val song = CuePlayer.nowPlaying ?: return error(source, "nothing")
        return feedback(source, "playing", song.title, song.artist)
    }

    private fun feedback(source: FabricClientCommandSource, key: String, vararg args: Any): Int {
        source.sendFeedback(Component.translatable(PREFIX + key, *args))
        return 1
    }

    private fun error(source: FabricClientCommandSource, key: String, vararg args: Any): Int {
        source.sendError(Component.translatable(PREFIX + key, *args))
        return 0
    }
}
