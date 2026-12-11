package mix.cuemymusic.client.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonObject
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.client.dsp.BeatAnalyzer
import mix.cuemymusic.client.library.Analysis
import mix.cuemymusic.client.library.Track
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Preset(val label: String) { AUTO("Auto"), FADE("Fade"), RISE("Rise"), BLEND("Blend"), ECHO("Echo"), CUT("Cut"), CUSTOM("Custom") }

enum class VolumeMode(val label: String) {
    OVERLAP("Overlap"),
    CROSSFADE("Crossfade"),
    FADE_OUT_IN("Fade out, then in"),
    CUT("Cut"),
}

enum class EqMode(val label: String) {
    NONE("None"),
    CENTER_BASS_SWAP("Center bass swap"),
    EARLY_BASS_SWAP("Early bass swap"),
    CUT_OUT_BASS("Cut outgoing bass"),
}

enum class FilterMode(val label: String) {
    NONE("None"),
    LOW_PASS_IN_OUT("Low pass filter in, low pass filter out"),
    LOW_PASS_OUT("Low pass filter out"),
    LOW_PASS_IN("Low pass filter in"),
    HIGH_PASS_OUT("High pass filter out"),
}

enum class EffectMode(val label: String) { NONE("None"), ECHO_OUT("Echo out") }

enum class LoopMode(val label: String, val beats: Int) {
    NONE("None", 0),
    BEAT("Loop 1 beat", 1),
    HALF_BAR("Loop 2 beats", 2),
    BAR("Loop 1 bar", 4),
}

/** How one song hands over to the next. Every lane is a mode, drawn and heard from the same curves. */
data class Transition(
    val preset: Preset,
    val bars: Int,
    val volume: VolumeMode,
    val eq: EqMode,
    val filter: FilterMode,
    val effect: EffectMode,
    val loop: LoopMode,
    val beatmatch: Boolean,
) {
    private fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    fun outGain(p: Float): Float = when (volume) {
        VolumeMode.OVERLAP -> if (p >= OVERLAP_STOP) (1f - p) / (1f - OVERLAP_STOP) else 1f
        VolumeMode.CROSSFADE -> cos(p.coerceIn(0f, 1f) * PI.toFloat() / 2)
        VolumeMode.FADE_OUT_IN -> if (p < 0.5f) cos(p * PI.toFloat()).let { (it + 1) / 2 } else 0f
        VolumeMode.CUT -> if (p < 0.5f) 1f else 0f
    }

    fun inGain(p: Float): Float = when (volume) {
        VolumeMode.OVERLAP -> 1f
        VolumeMode.CROSSFADE -> sin(p.coerceIn(0f, 1f) * PI.toFloat() / 2)
        VolumeMode.FADE_OUT_IN -> if (p < 0.5f) 0f else (1f - cos((p - 0.5f) * 2 * PI.toFloat())) / 2
        VolumeMode.CUT -> if (p < 0.5f) 0f else 1f
    }

    /** 0 leaves the bass alone, 1 removes it. */
    fun outBass(p: Float): Float = when (eq) {
        EqMode.NONE -> 0f
        EqMode.CENTER_BASS_SWAP -> smooth((p - 0.42f) / 0.16f)
        EqMode.EARLY_BASS_SWAP -> smooth((p - 0.17f) / 0.16f)
        EqMode.CUT_OUT_BASS -> smooth(p / 0.2f)
    }

    fun inBass(p: Float): Float = when (eq) {
        EqMode.NONE, EqMode.CUT_OUT_BASS -> 0f
        EqMode.CENTER_BASS_SWAP -> 1f - smooth((p - 0.42f) / 0.16f)
        EqMode.EARLY_BASS_SWAP -> 1f - smooth((p - 0.17f) / 0.16f)
    }

    /** 0 leaves the song open, 1 closes the low pass all the way. */
    fun outLowPass(p: Float): Float = when (filter) {
        FilterMode.LOW_PASS_IN_OUT, FilterMode.LOW_PASS_OUT -> smooth((p - 0.5f) / 0.5f)
        else -> 0f
    }

    fun inLowPass(p: Float): Float = when (filter) {
        FilterMode.LOW_PASS_IN_OUT, FilterMode.LOW_PASS_IN -> 1f - smooth(p / 0.5f)
        else -> 0f
    }

    fun outHighPass(p: Float): Float = if (filter == FilterMode.HIGH_PASS_OUT) smooth(p) else 0f

    fun echoSend(p: Float): Float = if (effect == EffectMode.ECHO_OUT) smooth(p / 0.6f) else 0f

    fun withBars(next: Int) = copy(bars = next, preset = custom())
    fun withVolume(next: VolumeMode) = copy(volume = next, preset = custom())
    fun withEq(next: EqMode) = copy(eq = next, preset = custom())
    fun withFilter(next: FilterMode) = copy(filter = next, preset = custom())
    fun withEffect(next: EffectMode) = copy(effect = next, preset = custom())
    fun withLoop(next: LoopMode) = copy(loop = next, preset = custom())
    fun withBeatmatch(next: Boolean) = copy(beatmatch = next, preset = custom())

    /** Editing a lane leaves the preset, unless the lanes happen to match another one. */
    private fun custom(): Preset = Preset.entries.firstOrNull { it != Preset.AUTO && it != Preset.CUSTOM && Transitions.preset(it).sameLanes(this) } ?: Preset.CUSTOM

    fun sameLanes(o: Transition) = volume == o.volume && eq == o.eq && filter == o.filter && effect == o.effect && loop == o.loop && beatmatch == o.beatmatch

    companion object {
        private const val OVERLAP_STOP = 0.96f
    }
}

/** A transition placed on two songs: where it starts on each, how long it lasts, and how fast the next one plays. */
class Plan(
    val to: Track,
    val transition: Transition,
    val outStart: Double,
    val length: Double,
    val inStart: Double,
    val ratio: Double,
    val tail: Double,
    val beat: Double,
)

object Transitions {
    const val CONTEXT_QUEUE = "queue"
    const val GLIDE = 8.0
    private const val MIN_LENGTH = 1.0
    private const val MAX_SHARE = 0.45
    private const val NO_BEAT_BEAT = 0.5
    private const val TEMPO_RANGE = 0.10
    private const val AUTO_MATCH = 0.06
    private const val AUTO_SHARE = 0.25
    private val FILE = Store.file("transitions.json")
    private val saved = HashMap<String, Transition>()
    val BARS = listOf(1, 2, 4, 8, 16)

    /** Unsaved edits made while the editor is open, so the preview can hear them. */
    var revision by mutableIntStateOf(0)
        private set

    val enabled: Boolean get() = CueConfig.automix

    fun key(context: String, from: Track, to: Track): String = "$context|${from.id}|${to.id}"

    fun custom(context: String, from: Track, to: Track): Transition? = saved[key(context, from, to)]

    fun resolve(context: String, from: Track, to: Track): Transition = custom(context, from, to) ?: auto(from, to)

    fun preset(p: Preset, bars: Int = 4): Transition = when (p) {
        Preset.AUTO, Preset.FADE, Preset.CUSTOM -> Transition(p, bars, VolumeMode.CROSSFADE, EqMode.NONE, FilterMode.NONE, EffectMode.NONE, LoopMode.NONE, false)
        Preset.RISE -> Transition(p, bars, VolumeMode.CROSSFADE, EqMode.NONE, FilterMode.LOW_PASS_IN, EffectMode.NONE, LoopMode.NONE, true)
        Preset.BLEND -> Transition(p, if (bars < 4) 4 else bars, VolumeMode.OVERLAP, EqMode.CENTER_BASS_SWAP, FilterMode.LOW_PASS_IN_OUT, EffectMode.NONE, LoopMode.NONE, true)
        Preset.ECHO -> Transition(p, min(bars, 2), VolumeMode.CROSSFADE, EqMode.NONE, FilterMode.NONE, EffectMode.ECHO_OUT, LoopMode.NONE, true)
        Preset.CUT -> Transition(p, 1, VolumeMode.CUT, EqMode.NONE, FilterMode.NONE, EffectMode.NONE, LoopMode.NONE, false)
    }

    /** The mix Auto picks, favouring long ones: tempos and keys that fit get a long bass swap blend, a near miss a long beat-matched fade, anything else a plain fade. */
    fun auto(from: Track, to: Track): Transition {
        val a = Analysis.peek(from)
        val b = Analysis.peek(to)
        val both = a != null && b != null && a.hasBeat && b.hasBeat
        val beat = if (a != null && a.hasBeat) a.beat else NO_BEAT_BEAT
        val room = min(seconds(from, a), seconds(to, b)) * AUTO_SHARE
        // The longest mix that still leaves most of the shorter song to itself.
        fun fit(bars: Int): Int = BARS.lastOrNull { it <= bars && it * Analysis.BEATS_PER_BAR * beat <= room } ?: BARS.first()
        return when {
            both && Analysis.bpmWithin(a!!.bpm, b!!.bpm, AUTO_MATCH) && BeatAnalyzer.compatible(a.key, b.key) -> preset(Preset.BLEND, fit(16)).copy(preset = Preset.AUTO)
            both && Analysis.bpmWithin(a!!.bpm, b!!.bpm, TEMPO_RANGE) -> preset(Preset.FADE, fit(8)).copy(preset = Preset.AUTO, beatmatch = true)
            both -> preset(Preset.FADE, fit(8)).copy(preset = Preset.AUTO)
            else -> preset(Preset.FADE, fit(4)).copy(preset = Preset.AUTO)
        }
    }

    private fun seconds(track: Track, info: Analysis.Info?): Double = if (track.seconds.isNaN()) info?.seconds ?: 0.0 else track.seconds

    /** Places a transition on the two songs. Songs not analysed yet get a plain timing from their lengths. */
    fun plan(context: String, from: Track, to: Track, override: Transition? = null): Plan {
        val t = override ?: resolve(context, from, to)
        val a = Analysis.peek(from)
        val b = Analysis.peek(to)
        val outSeconds = if (from.seconds.isNaN()) a?.seconds ?: 0.0 else from.seconds
        val beat = if (a != null && a.hasBeat) a.beat else NO_BEAT_BEAT
        val ratio = if (t.beatmatch && a != null && b != null && a.hasBeat && b.hasBeat && Analysis.bpmWithin(a.bpm, b.bpm, TEMPO_RANGE)) a.bpm / b.bpm else 1.0
        val end = min(a?.musicalEnd() ?: outSeconds, outSeconds).let { if (a != null && a.hasBeat) a.beatAtOrBefore(it) else it }
        val wanted = t.bars * Analysis.BEATS_PER_BAR * beat
        val length = min(wanted, max(MIN_LENGTH, end * MAX_SHARE))
        val start = max(0.0, (end - length).let { if (a != null && a.hasBeat) a.beatAtOrBefore(it) else it })
        val inStart = b?.let { if (it.hasBeat) it.beatAtOrAfter(it.musicalStart()) else it.musicalStart() } ?: 0.0
        val tail = if (t.effect == EffectMode.ECHO_OUT) beat * ECHO_TAIL_BEATS else 0.0
        return Plan(to, t, start, max(MIN_LENGTH.coerceAtMost(end), end - start), inStart, ratio, tail, beat)
    }

    fun save(context: String, from: Track, to: Track, transition: Transition) {
        saved[key(context, from, to)] = transition
        changed()
    }

    fun seconds(bars: Int, from: Track): Int =
        (bars * Analysis.BEATS_PER_BAR * (Analysis.get(from)?.takeIf { it.hasBeat }?.beat ?: NO_BEAT_BEAT)).roundToInt()

    fun reset(context: String, from: Track, to: Track) {
        if (saved.remove(key(context, from, to)) != null) changed()
    }

    private fun changed() {
        revision++
        val all = JsonObject()
        for ((key, t) in saved) all.add(key, JsonObject().apply {
            addProperty("preset", t.preset.name)
            addProperty("bars", t.bars)
            addProperty("volume", t.volume.name)
            addProperty("eq", t.eq.name)
            addProperty("filter", t.filter.name)
            addProperty("effect", t.effect.name)
            addProperty("loop", t.loop.name)
            addProperty("beatmatch", t.beatmatch)
        })
        Store.write(FILE, JsonObject().apply { add("transitions", all) })
    }

    private inline fun <reified E : Enum<E>> JsonObject.enum(name: String, fallback: E): E =
        this[name]?.asString?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: fallback

    fun load() {
        val root = Store.read(FILE) ?: return
        saved.clear()
        root.getAsJsonObject("transitions")?.entrySet()?.forEach { (key, value) ->
            val o = value.asJsonObject
            saved[key] = Transition(
                o.enum("preset", Preset.AUTO), o["bars"]?.asInt ?: 4, o.enum("volume", VolumeMode.CROSSFADE), o.enum("eq", EqMode.NONE),
                o.enum("filter", FilterMode.NONE), o.enum("effect", EffectMode.NONE), o.enum("loop", LoopMode.NONE), o["beatmatch"]?.asBoolean ?: false,
            )
        }
        revision++
    }

    private const val ECHO_TAIL_BEATS = 4
}
