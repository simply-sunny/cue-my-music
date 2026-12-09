package mix.cuemymusic.client.player

import mix.cuemymusic.client.config.AWAY_MENU
import mix.cuemymusic.client.config.AWAY_TABBED
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.STYLE_NEXT_ROOM
import mix.cuemymusic.client.config.STYLE_UNDERWATER
import mix.cuemymusic.client.config.STYLE_WALL
import mix.cuemymusic.client.config.UNFOCUSED_MUFFLE
import mix.cuemymusic.client.config.UNFOCUSED_MUTE
import mix.cuemymusic.client.config.UNFOCUSED_PAUSE
import mix.cuemymusic.client.config.UNFOCUSED_PLAY
import net.minecraft.core.BlockPos
//? if > 1.8.9 {
import net.minecraft.client.gui.screens.PauseScreen
import net.minecraft.tags.FluidTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.damagesource.DamageTypes
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
//? if >= 26.4 {
/*import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.block.sounds.BlockSoundSet
import net.minecraft.world.level.block.sounds.BlockSoundSets as SoundType*/
//?} else {
import net.minecraft.world.level.block.SoundType
//?}
//?} else {
/*import net.minecraft.block.material.Material
import net.minecraft.client.gui.screen.menu.GameMenuScreen
import net.minecraft.world.WorldSettings
import net.minecraft.world.level.block.Block*/
//?}
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Focus {
    /** Volume multiplier. */
    @Volatile
    var gain = 1f
        private set

    /** Gain of the high frequencies, 1 = untouched. Drives the OpenAL low-pass filter. */
    @Volatile
    var highGain = 1f
        private set

    /** Cutoff for the software low-pass used when OpenAL has no filters, 0 = off. */
    @Volatile
    var cutoffHz = 0.0
        private set

    /** Playback rate multiplier on the source, 1 = untouched. Only the portal warp moves it. */
    @Volatile
    var pitch = 1f
        private set

    /** Replaced in tests, where the window is never in the background. */
    @Volatile
    internal var windowActive: () -> Boolean = { mc.isWindowActive }

    private var level = 0f
    private var envLevel = 0f
    private var envProfile: Profile? = null
    private var stunLevel = 0f
    //? if > 1.8.9 {
    private var lastSource: DamageSource? = null
    //?}
    private var last = 0L

    /** What a medium does to sound: the volume that gets through, the share of the highs, the low-pass it behaves like, and a slow sway of that cutoff. */
    private class Profile(val gain: Float, val high: Float, val cutHz: Double, val sway: Float = 0f, val swayHz: Float = 0f)

    // Water: low-pass near 450 Hz, swaying 0.35 Hz by about 120 Hz. Lava is thicker and darker. The rest follow the mass law:
    // loose material soaks sound up, dense material passes only low frequencies.
    private val WATER = Profile(0.45f, 0.03f, 450.0, 0.27f, 0.35f)
    private val LAVA = Profile(0.35f, 0.02f, 320.0, 0.06f, 0.2f)
    private val POWDER_SNOW = Profile(0.55f, 0.06f, 700.0)
    private val LOOSE = Profile(0.3f, 0.015f, 220.0)
    private val DENSE = Profile(0.35f, 0.03f, 260.0)
    private val WOODEN = Profile(0.45f, 0.04f, 340.0)
    private val STUN = Profile(0.3f, 0.02f, 300.0)

    // Portal: the highs smear and sweep, quickly, so the sound seems to bend.
    private val WARPED = Profile(1f, 0.1f, 900.0, 0.6f, 1.7f)

    // Under a pillow: mass, not absorption. The highs stop near 380 Hz and the bass passes, so the music sounds far away rather than quiet.
    private val PILLOW = Profile(0.75f, 0.03f, 380.0)
    private val NEXT_ROOM = Profile(0.55f, 0.12f, 900.0)
    private val WALL = Profile(0.35f, 0.02f, 260.0)

    private fun awayProfile(style: Int): Profile = when (style) {
        STYLE_NEXT_ROOM -> NEXT_ROOM
        STYLE_UNDERWATER -> WATER
        STYLE_WALL -> WALL
        else -> PILLOW
    }

    /** The share of the volume and of the treble that a style lets through at full strength, in percent. */
    internal fun styleNumbers(style: Int): Pair<Int, Int> =
        awayProfile(style).let { (it.gain * PERCENT).roundToInt() to (it.high * PERCENT).roundToInt() }

    /** Tabbed out, on the game menu, or either, as the player chose. */
    @OptIn(ExperimentalOneConfigUiApi::class)
    private fun away(): Boolean {
        val chosen = CueConfig.awayWhen
        if (chosen != AWAY_MENU && !windowActive()) return true
        if (chosen == AWAY_TABBED) return false
        //? if > 1.8.9 {
        return OneConfigScreens.current() is PauseScreen
        //?} else {
        /*return OneConfigScreens.current() is GameMenuScreen*/
        //?}
    }

    //? if > 1.8.9 {
    private val LOOSE_SOUNDS = setOf(
        SoundType.SAND, SoundType.GRAVEL, SoundType.SNOW, SoundType.POWDER_SNOW, SoundType.SOUL_SAND, SoundType.SOUL_SOIL,
        SoundType.MUD, SoundType.PACKED_MUD, SoundType.WOOL, SoundType.MOSS, SoundType.GRASS, SoundType.ROOTED_DIRT,
    )
    private val WOOD_SOUNDS = setOf(SoundType.WOOD, SoundType.BAMBOO_WOOD, SoundType.CHERRY_WOOD, SoundType.NETHER_WOOD)

    //? if >= 26.4 {
    /*private fun material(sound: ResourceKey<BlockSoundSet>?): Profile = when (sound) {*/
    //?} else {
    private fun material(sound: SoundType): Profile = when (sound) {
    //?}
        in LOOSE_SOUNDS -> LOOSE
        in WOOD_SOUNDS -> WOODEN
        else -> DENSE
    }

    /** Whether the extras apply in the player's game mode. */
    internal fun extrasAllowed(): Boolean {
        if (!CueConfig.extrasSurvivalOnly) return true
        val mode = mc.gameMode?.playerMode ?: return false
        return mode == GameType.SURVIVAL || mode == GameType.ADVENTURE
    }

    /** What the player's head is in, wherever the camera is: water, lava, powder snow, or a block they suffocate in. */
    private fun surrounding(): Profile? {
        val world = mc.level ?: return null
        val player = mc.player ?: return null
        // The game's own checks, the ones drowning and suffocation use.
        if (player.isEyeInFluid(FluidTags.WATER)) return WATER
        if (player.isEyeInFluid(FluidTags.LAVA)) return LAVA
        val state = world.getBlockState(BlockPos.containing(player.eyePosition))
        // Entity has no powder snow check for the eyes alone.
        if (state.`is`(Blocks.POWDER_SNOW)) return POWDER_SNOW
        //? if >= 26.4 {
        /*return if (player.isInWall) material(state.getSounds().orElse(null)) else null*/
        //?} else {
        return if (player.isInWall) material(state.soundType) else null
        //?}
    }

    private fun struckHard(): Boolean {
        val player = mc.player ?: return false
        val source = player.lastDamageSource ?: return false
        if (source === lastSource) return false
        lastSource = source
        return source.`is`(DamageTypes.FALLING_ANVIL) || source.`is`(DamageTypes.FALLING_BLOCK)
    }
    //?} else {
    /*private val LOOSE_SOUNDS = setOf(
        Block.SAND_SOUNDS, Block.GRAVEL_SOUNDS, Block.SNOW_SOUNDS, Block.CLOTH_SOUNDS, Block.GRASS_SOUNDS,
    )

    private fun material(sound: Any?): Profile = when (sound) {
        in LOOSE_SOUNDS -> LOOSE
        Block.WOOD_SOUNDS -> WOODEN
        else -> DENSE
    }

    internal fun extrasAllowed(): Boolean {
        if (!CueConfig.extrasSurvivalOnly) return true
        val mode = mc.interactionManager?.gameMode ?: return false
        return mode == WorldSettings.GameMode.SURVIVAL || mode == WorldSettings.GameMode.ADVENTURE
    }

    private fun surrounding(): Profile? {
        val world = mc.level ?: return null
        val player = mc.player ?: return null
        if (player.isSubmergedIn(Material.WATER)) return WATER
        if (player.isSubmergedIn(Material.LAVA)) return LAVA
        if (!player.isInWall) return null
        val eye = player.getEyePosition(1f)
        val state = world.getBlockState(BlockPos(eye.x, eye.y, eye.z))
        return material(state.block.sounds)
    }

    private fun struckHard(): Boolean = false*/
    //?}

    /** The portal swirl: the music sinks in pitch, wobbles and fades out while the swirl fills the screen, then comes back on the other side. */
    private fun warp(): Float {
        val player = mc.player ?: return 0f
        //? if >= 1.21.5 {
        val intensity = player.portalEffectIntensity
        //?} else if > 1.8.9 {
        /*val intensity = player.spinningEffectIntensity*/
        //?} else {
        /*val intensity = player.portalTime*/
        //?}
        val swirl = smooth(intensity.coerceIn(0f, 1f))
        if (swirl <= 0f) return 0f
        val seconds = System.nanoTime() / NANOS
        pitch = (1 - WARP_DROP * swirl + WARP_WOBBLE * swirl * sin(2 * PI * WARP_HZ * seconds).toFloat()).coerceAtLeast(MIN_PITCH)
        // The music stutters in and out as the signal breaks up.
        val stutter = if (Math.random() < STUTTER * swirl) STUTTER_GAIN else 1f
        gain = min(gain, (1 - swirl * swirl) * stutter)
        return swirl
    }

    private fun smooth(x: Float) = x * x * (3 - 2 * x)

    private fun muffleWith(profile: Profile, weight: Float) {
        if (weight <= 0f) return
        val seconds = System.nanoTime() / NANOS
        val sway = 1 + profile.sway * sin(2 * PI * profile.swayHz * seconds).toFloat() * weight
        gain = min(gain, profile.gain.pow(weight))
        highGain = min(highGain, profile.high.pow(weight * sway))
        val cutoff = OPEN_HZ * (profile.cutHz / OPEN_HZ).pow(weight.toDouble()) * sway
        cutoffHz = if (cutoffHz == 0.0) cutoff else min(cutoffHz, cutoff)
    }

    fun tick() {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / NANOS).toFloat().coerceIn(0f, MAX_STEP)
        last = now
        val mode = CueConfig.unfocused
        val goal = if (mode != UNFOCUSED_PLAY && away()) 1f else 0f
        level = if (goal > level) min(goal, level + dt / FADE_IN) else max(goal, level - dt / FADE_OUT)
        val eased = level * level * (3 - 2 * level)
        val amount = CueConfig.muffleAmount / PERCENT
        pauseWhileAway(mode, goal > 0f, eased)
        when (mode) {
            UNFOCUSED_MUTE, UNFOCUSED_PAUSE -> {
                gain = 1 - eased
                highGain = 1f
                cutoffHz = 0.0
            }
            UNFOCUSED_MUFFLE -> {
                gain = 1f
                highGain = 1f
                cutoffHz = 0.0
                muffleWith(awayProfile(CueConfig.muffleStyle), eased * amount)
            }
            else -> {
                gain = 1f
                highGain = 1f
                cutoffHz = 0.0
            }
        }
        val allowed = extrasAllowed()
        pitch = 1f
        val swirl = if (CueConfig.warpInPortals && allowed) warp() else 0f
        muffleWith(WARPED, swirl)
        Static.update(swirl)
        val surroundings = if (CueConfig.muffleSubmerged && allowed) surrounding() else null
        if (surroundings != null) envProfile = surroundings
        val envGoal = if (surroundings != null) 1f else 0f
        envLevel = if (envGoal > envLevel) min(envGoal, envLevel + dt / FADE_IN) else max(envGoal, envLevel - dt / FADE_OUT)
        if (CueConfig.muffleHit && allowed && struckHard()) stunLevel = 1f
        stunLevel = max(0f, stunLevel - dt / STUN_SECONDS)
        val strength = CueConfig.submergedAmount / PERCENT
        envProfile?.let { muffleWith(it, smooth(envLevel) * strength) }
        muffleWith(STUN, smooth(stunLevel) * CueConfig.hitAmount / PERCENT)
        muffleWith(STUN, sqrt(Ringing.update()))
    }

    private var pausedByFocus = false

    /** Pause mode: fade out, pause, and pick up again on return unless the player paused or pressed play meanwhile. */
    private fun pauseWhileAway(mode: Int, away: Boolean, eased: Float) {
        if (mode == UNFOCUSED_PAUSE && away) {
            if (!pausedByFocus && eased >= PAUSE_AT && CuePlayer.holdFor(CuePlayer.Hold.FOCUS)) pausedByFocus = true
        } else if (pausedByFocus) {
            pausedByFocus = false
            CuePlayer.release(CuePlayer.Hold.FOCUS)
        }
    }

    private const val STUN_SECONDS = 2.5f
    private const val STUTTER = 0.35f
    private const val STUTTER_GAIN = 0.15f
    private const val WARP_DROP = 0.45f
    private const val WARP_WOBBLE = 0.07f
    private const val WARP_HZ = 1.3
    private const val MIN_PITCH = 0.3f
    private const val PAUSE_AT = 0.97f
    private const val NANOS = 1e9
    private const val MAX_STEP = 0.1f
    private const val FADE_IN = 0.1f
    private const val FADE_OUT = 0.35f
    private const val PERCENT = 100f
    private const val MIN_EFFECT = 0.002f
    private const val OPEN_HZ = 20_000.0
    private const val CLOSED_HZ = 600f
}
