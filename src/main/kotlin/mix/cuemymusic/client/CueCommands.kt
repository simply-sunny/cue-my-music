package mix.cuemymusic.client

import com.google.gson.JsonParser
import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.*
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.gui.time
import mix.cuemymusic.client.library.*
import mix.cuemymusic.client.player.*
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
import kotlin.math.roundToInt

internal object CueCommands {
    private const val PREFIX = "cuemymusic.command."
    private const val VALUE = "value"
    private const val MAX_MATCHES = 5
    private const val FULL_VOLUME = 100
    private var openPage: (() -> Unit)? = null

    //? if = 1.8.9 {
    /*private fun literal(name: String): LiteralArgumentBuilder<FabricClientCommandSource> = LiteralArgumentBuilder.literal(name)

    private fun <T> argument(name: String, type: ArgumentType<T>): RequiredArgumentBuilder<FabricClientCommandSource, T> =
        RequiredArgumentBuilder.argument(name, type)*/
    //?}

    fun register() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            val root = literal("cmm")
                .executes { open { MusicPage.open() } }
                .then(literal("settings").executes { open { MusicPage.openSettings() } })
                .then(literal("play").executes { ctx ->
                    if (!CuePlayer.isPlaying) CuePlayer.toggle()
                    nowPlaying(ctx.source)
                }.then(songArgument { source, song ->
                    CuePlayer.play("command", listOf(song), 0)
                    nowPlaying(source)
                }))
                .then(literal("queue").then(songArgument { source, song ->
                    CuePlayer.enqueue(song)
                    feedback(source, "queued", song.title)
                }))
                .then(literal("pause").executes { ctx ->
                    if (!CuePlayer.isPlaying) error(ctx.source, "nothing")
                    else { CuePlayer.toggle(); feedback(ctx.source, "paused") }
                })
                .then(literal("next").executes { ctx -> CuePlayer.next(); nowPlaying(ctx.source) })
                .then(literal("prev").executes { ctx -> CuePlayer.previous(); nowPlaying(ctx.source) })
                .then(literal("seek").then(argument("seconds", FloatArgumentType.floatArg(0f)).executes { ctx ->
                    if (CuePlayer.nowPlaying == null) return@executes error(ctx.source, "nothing")
                    CuePlayer.seek(FloatArgumentType.getFloat(ctx, "seconds").toDouble())
                    feedback(ctx.source, "seek", time(CuePlayer.position))
                }))
                .then(literal("mute").executes { ctx ->
                    CuePlayer.toggleMute()
                    feedback(ctx.source, if (CuePlayer.muted) "muted" else "unmuted")
                })
                .then(repeat())
                .then(volume())
                .then(floatSetting("pitch", CueConfig.PITCH_MIN, CueConfig.PITCH_MAX, { "%+.1f semitones".format(it) }) { CueConfig.pitch = it })
                .then(floatSetting("speed", CueConfig.SPEED_MIN, CueConfig.SPEED_MAX) { CuePlayer.settleClock(); CueConfig.speed = it })
                .then(choiceSetting("away", "play" to UNFOCUSED_PLAY, "muffle" to UNFOCUSED_MUFFLE, "mute" to UNFOCUSED_MUTE, "pause" to UNFOCUSED_PAUSE) { CueConfig.unfocused = it })
                .then(choiceSetting("window-spot", "auto" to WINDOW_AUTO, "left" to WINDOW_LEFT, "right" to WINDOW_RIGHT, "above" to WINDOW_ABOVE, "off" to WINDOW_OFF) { CueConfig.windowPlacement = it })
                .then(frequency())
                .then(musicEra())
                .then(portalStyle())

            val booleans = mutableListOf<Pair<String, (Boolean) -> Unit>>(
                "equalizer" to { CueConfig.eqEnabled = it },
                "automix" to { CueConfig.automix = it },
                "8d-audio" to { CueConfig.orbit = it; Settling.mark(Effect.ORBIT) },
                "normalize-loudness" to { CueConfig.normalize = it; Loudness.warm() },
                "music-discs" to { CueConfig.musicDiscs = it; MusicLibrary.refresh() },
                "resume-music" to { CueConfig.resumeMusic = it; CuePlayer.clearRememberedPools() },
                "pause-while-media" to { CueConfig.pauseWhileMedia = it },
                "survival-only" to { CueConfig.extrasSurvivalOnly = it },
                "muffle-submerged" to { CueConfig.muffleSubmerged = it },
                "warp-in-portals" to { CueConfig.warpInPortals = it },
                "show-albums" to { CueConfig.showAlbums = it; MusicLibrary.relist() },
                "ears-ringing" to { CueConfig.ringOnExplosion = it },
            )
            val percents = mutableListOf<Pair<String, (Int) -> Unit>>(
                "muffle-amount" to { CueConfig.muffleAmount = it },
                "portal-volume" to { CueConfig.portalVolume = it },
                "submerged-amount" to { CueConfig.submergedAmount = it },
            )
            //? if > 1.8.9 {
            booleans += "muffle-on-hit" to { CueConfig.muffleHit = it }
            percents += "hit-amount" to { CueConfig.hitAmount = it }
            //?}
            if (Devices.supported) {
                root.then(device())
                booleans += "pause-on-disconnect" to { CueConfig.pauseOnDeviceLoss = it }
                booleans += "device-profiles" to { CueConfig.deviceProfiles = it }
            }
            booleans.forEach { (n, set) -> root.then(booleanSetting(n, set)) }
            percents.forEach { (n, set) -> root.then(percentSetting(n, set)) }
            dispatcher.register(root)
        }
        eventHandler { _: TickEvent.End ->
            openPage?.let { openPage = null; it() }
        }
    }

    private fun open(action: () -> Unit): Int {
        // Wait until chat has closed before opening OneConfig.
        openPage = action
        return 1
    }

    private fun deviceNames() = Devices.all().map { Devices.display(it) }.distinct().filter { it != "(None)" }

    private fun device(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("device")
            .executes { ctx ->
                val now = Devices.selected() ?: return@executes error(ctx.source, "device.none")
                feedback(ctx.source, "device.current", now)
            }
            .then(literal("list").executes { ctx ->
                val now = Devices.selected()
                val names = deviceNames()
                if (names.isEmpty()) return@executes error(ctx.source, "device.none")
                names.forEach { ctx.source.sendFeedback(Component.literal((if (it == now) "> " else "  ") + it + (Devices.batteries[it]?.let { b -> " ($b%)" } ?: ""))) }
                1
            })
            .then(literal("system").executes { ctx -> Devices.followSystem(); feedback(ctx.source, "device.system") })
            .then(literal("panel").executes { open { MusicPage.openDevices() } })
            .then(literal("forget").executes { ctx ->
                val name = Devices.selected() ?: return@executes error(ctx.source, "device.none")
                DeviceProfiles.forget(name)
                feedback(ctx.source, "device.forgot", name)
            })
            .then(literal("use").then(argument("name", StringArgumentType.greedyString()).suggests { _, b ->
                deviceNames().forEach { b.suggest(StringArgumentType.escapeIfRequired(it)) }
                b.buildFuture()
            }.executes { ctx ->
                val query = StringArgumentType.getString(ctx, "name").trim().trim('"')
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
            val current = (musicVolume() * FULL_VOLUME).roundToInt()
            val percent = (if (text.startsWith("+") || text.startsWith("-")) current + number else number).coerceIn(0, FULL_VOLUME)
            setMusicVolume(percent.toDouble() / FULL_VOLUME)
            mc.options.save()
            settingFeedback(ctx.source, "volume", "$percent%")
        })

    private fun repeat(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("repeat").apply {
            val modes = mapOf(REPEAT_OFF to "off", REPEAT_ALL to "all", REPEAT_ONE to "one")
            fun select(ctx: CommandContext<FabricClientCommandSource>, mode: Int): Int {
                while (CueConfig.repeat != mode) CuePlayer.cycleRepeat()
                return saved(ctx, "repeat", text("repeat.${modes.getValue(mode)}"))
            }
            executes { ctx -> select(ctx, (CueConfig.repeat + 1) % modes.size) }
            modes.forEach { (mode, name) -> then(literal(name).executes { ctx -> select(ctx, mode) }) }
        }

    private fun setCustomFrequency(ctx: CommandContext<FabricClientCommandSource>, random: Boolean, label: String): Int {
        CueConfig.customFrequency = true
        CueConfig.customRandom = random
        Scheduling.apply()
        return saved(ctx, "frequency", label)
    }

    private fun frequency(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("frequency").apply {
            then(literal("fixed").then(argument("seconds", FloatArgumentType.floatArg(0f, CueConfig.DELAY_MAX)).executes { ctx ->
                CueConfig.delaySeconds = FloatArgumentType.getFloat(ctx, "seconds")
                setCustomFrequency(ctx, false, text("frequency.fixed", CueConfig.delaySeconds))
            }))
            then(literal("random").then(argument("minimum", FloatArgumentType.floatArg(0f, CueConfig.DELAY_MAX))
                .then(argument("maximum", FloatArgumentType.floatArg(0f, CueConfig.DELAY_MAX)).executes { ctx ->
                    val min = FloatArgumentType.getFloat(ctx, "minimum")
                    val max = FloatArgumentType.getFloat(ctx, "maximum")
                    if (max < min) return@executes error(ctx.source, "frequency.invalid-range")
                    CueConfig.minDelaySeconds = min
                    CueConfig.maxDelaySeconds = max
                    setCustomFrequency(ctx, true, text("frequency.random", min, max))
                })))
            //? if >= 1.21.8 {
            for (frequency in MusicFrequency.entries) {
                then(literal(frequency.serializedName.lowercase()).executes { ctx ->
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

    private fun portalStyle(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("portal-style").then(argument(VALUE, StringArgumentType.greedyString()).suggests { _, b ->
            PortalStyles.names.filter { it.startsWith(b.remaining, ignoreCase = true) }.forEach(b::suggest)
            b.buildFuture()
        }.executes { ctx ->
            val input = StringArgumentType.getString(ctx, VALUE)
            val style = PortalStyles.ALL.firstOrNull { it.name.equals(input, ignoreCase = true) }
                ?: return@executes error(ctx.source, "invalid-portal-style")
            PortalStyles.apply(style.name)
            saved(ctx, "portal-style", style.name)
        })

    private fun musicEra(): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal("music-era").then(argument(VALUE, StringArgumentType.word()).suggests { _, b ->
            (listOf("current") + Presets.choices.filter { it != Presets.CURRENT }).filter { it.startsWith(b.remaining) }.forEach(b::suggest)
            b.buildFuture()
        }.executes { ctx ->
            val input = StringArgumentType.getString(ctx, VALUE)
            val era = if (input == "current") Presets.CURRENT else Presets.choices.firstOrNull { it == input }
                ?: return@executes error(ctx.source, "invalid-era", input)
            CueConfig.poolPreset = era
            SongStore.offer(era)
            CuePlayer.refreshGame()
            saved(ctx, "music-era", Presets.label(era))
        })

    private fun choiceSetting(name: String, vararg options: Pair<String, Int>, set: (Int) -> Unit) =
        literal(name).apply {
            options.forEach { (label, value) -> then(literal(label).executes { ctx -> set(value); saved(ctx, name, label) }) }
        }

    private fun percentSetting(name: String, set: (Int) -> Unit) =
        literal(name).then(argument(VALUE, IntegerArgumentType.integer(0, FULL_VOLUME)).executes { ctx ->
            val percent = IntegerArgumentType.getInteger(ctx, VALUE)
            set(percent)
            saved(ctx, name, "$percent%")
        })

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
        feedback(source, "setting", text("setting.$name"), value)

    private fun songArgument(action: (FabricClientCommandSource, Track) -> Int) =
        argument("song", StringArgumentType.greedyString()).suggests { _, builder ->
            val query = builder.remaining.trim('"')
            val songs = MusicLibrary.all.filter { it.title.contains(query, ignoreCase = true) || it.id.contains(query, ignoreCase = true) }
            val titleCounts = songs.groupingBy { it.title.lowercase() }.eachCount()
            songs.map { if (titleCounts[it.title.lowercase()] == 1 && it.title.contains(query, ignoreCase = true)) it.title else it.id }
                .distinct().sorted().forEach { builder.suggest(StringArgumentType.escapeIfRequired(it)) }
            builder.buildFuture()
        }.executes { ctx ->
            val input = StringArgumentType.getString(ctx, "song").trim()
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
            val matches = songs.filter { it.title.equals(query, ignoreCase = true) }.ifEmpty {
                if (query.isBlank()) emptyList() else songs.filter { it.title.contains(query, ignoreCase = true) }
            }
            when (matches.size) {
                0 -> error(ctx.source, "no-song", query)
                1 -> action(ctx.source, matches.single())
                else -> error(ctx.source, "ambiguous-song", query, matches.take(MAX_MATCHES).joinToString { it.id })
            }
        }

    private fun nowPlaying(source: FabricClientCommandSource): Int =
        CuePlayer.nowPlaying?.let { feedback(source, "playing", it.title, it.artist) } ?: error(source, "nothing")

    private val strings: Map<String, String> by lazy {
        CueCommands::class.java.getResourceAsStream("/assets/cuemymusic/lang/en_us.json")?.reader()?.use { reader ->
            JsonParser.parseReader(reader).asJsonObject.entrySet().associate { it.key to it.value.asString }
        }.orEmpty()
    }

    private fun text(key: String, vararg args: Any): String = (strings[PREFIX + key] ?: (PREFIX + key)).format(*args)

    private fun feedback(source: FabricClientCommandSource, key: String, vararg args: Any): Int {
        source.sendFeedback(Component.literal(text(key, *args)))
        return 1
    }

    private fun error(source: FabricClientCommandSource, key: String, vararg args: Any): Int {
        source.sendError(Component.literal(text(key, *args)))
        return 0
    }
}
