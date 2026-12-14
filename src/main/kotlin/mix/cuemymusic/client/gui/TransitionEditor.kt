@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.library.Analysis
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.EffectMode
import mix.cuemymusic.client.player.EqMode
import mix.cuemymusic.client.player.FilterMode
import mix.cuemymusic.client.player.LoopMode
import mix.cuemymusic.client.player.Plan
import mix.cuemymusic.client.player.Preset
import mix.cuemymusic.client.player.Transition
import mix.cuemymusic.client.player.Transitions
import mix.cuemymusic.client.player.VolumeMode
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.components.Switch
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import kotlin.math.max
import kotlin.math.min

private val VOLUME_COLOR = Color(0xFF6BB5E8)
private val EQ_COLOR = Color(0xFFF5D547)
private val FILTER_COLOR = Color(0xFFE29BF2)
private val EFFECT_COLOR = Color(0xFFFFFFFF)
private val LOOP_COLOR = Color(0xFFF0A030)
private const val WAVE_HEIGHT = 112
private const val GAP = 8
private const val PRE_ROLL = 6.0
private const val CURVE_STEPS = 48
private const val CURVE_INSET = 0.82f

private enum class Lane(val label: String, val color: Color) {
    VOLUME("Volume", VOLUME_COLOR),
    EQ("EQ", EQ_COLOR),
    FILTER("Filter", FILTER_COLOR),
    EFFECTS("Effects", EFFECT_COLOR),
    LOOPING("Looping", LOOP_COLOR),
}

@Composable
internal fun TransitionEditor(context: String, from: Track, to: Track) {
    Analysis.revision
    Transitions.revision
    val theme = OneConfigTheme.current
    val saved = Transitions.custom(context, from, to)
    val start = remember(context, from, to) { saved ?: Transitions.auto(from, to) }
    var draft by remember(context, from, to) { mutableStateOf(start) }
    var dirty by remember(context, from, to) { mutableStateOf(false) }
    val a = Analysis.get(from)
    val b = Analysis.get(to)
    val plan = Transitions.plan(context, from, to, draft)
    DisposableEffect(context, from, to) { onDispose { CuePlayer.stopPreview() } }
    fun edit(next: Transition) {
        draft = next
        dirty = true
        CuePlayer.updatePreview(next)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(MIX_GAP.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Transition", Modifier.weight(1f), style = OneConfigTheme.typography.display)
            if (saved != null || draft.preset != Preset.AUTO) {
                TextButton("Reset to Auto", {
                    Transitions.reset(context, from, to)
                    draft = Transitions.auto(from, to)
                    dirty = false
                    CuePlayer.updatePreview(draft)
                })
            }
            TextButton("Save", {
                if (draft.preset == Preset.AUTO && draft == Transitions.auto(from, to)) Transitions.reset(context, from, to) else Transitions.save(context, from, to, draft)
                dirty = false
            }, style = ControlStyle.Primary, enabled = dirty)
        }
        TrackCard(from, a)
        Box(Modifier.fillMaxWidth()) {
            Waveforms(from, to, a, b, plan, draft)
            PreviewButton(Modifier.align(Alignment.Center)) {
                if (CuePlayer.previewing) CuePlayer.stopPreview() else CuePlayer.preview(context, from, to, draft, max(0.0, plan.outStart - PRE_ROLL))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Select(draft.bars, Transitions.BARS, { edit(draft.withBars(it)) }, Modifier.width(132.dp), label = { transitionLength(it, from) })
        }
        TrackCard(to, b)
        Divider()
        Text("Presets", color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in Preset.entries) {
                if (p == Preset.CUSTOM) continue
                TextButton(p.label, {
                    edit(if (p == Preset.AUTO) Transitions.auto(from, to) else Transitions.preset(p, draft.bars).copy(preset = p))
                }, Modifier.weight(1f), active = draft.preset == p, fillWidth = true)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(MIX_GAP.dp)) {
        LaneRow(Lane.VOLUME) { Select(draft.volume, VolumeMode.entries, { edit(draft.withVolume(it)) }, Modifier.width(LANE_WIDTH.dp), label = { it.label }) }
        LaneRow(Lane.EQ) { Select(draft.eq, EqMode.entries, { edit(draft.withEq(it)) }, Modifier.width(LANE_WIDTH.dp), label = { it.label }) }
        LaneRow(Lane.FILTER) { Select(draft.filter, FilterMode.entries, { edit(draft.withFilter(it)) }, Modifier.width(LANE_WIDTH.dp), label = { it.label }) }
        LaneRow(Lane.EFFECTS) { Select(draft.effect, EffectMode.entries, { edit(draft.withEffect(it)) }, Modifier.width(LANE_WIDTH.dp), label = { it.label }) }
        LaneRow(Lane.LOOPING) { Select(draft.loop, LoopMode.entries, { edit(draft.withLoop(it)) }, Modifier.width(LANE_WIDTH.dp), label = { it.label }) }
        }
        val canMatch = a != null && b != null && a.hasBeat && b.hasBeat && Analysis.bpmWithin(a.bpm, b.bpm, MATCH_RANGE)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Beatmatching")
                Text(
                    when {
                        a == null || b == null -> "Analysing the songs…"
                        !a.hasBeat || !b.hasBeat -> "No steady beat found in one of the songs."
                        !canMatch -> "The tempos are too far apart to match."
                        else -> "Matches the next song's tempo to this one, then eases it back."
                    },
                    color = theme.textColorSecondary, style = OneConfigTheme.typography.small,
                )
            }
            Switch(draft.beatmatch && canMatch, { edit(draft.withBeatmatch(it)) }, enabled = canMatch, label = "Beatmatching")
        }
    }
}

private const val LANE_WIDTH = 260
private const val MIX_GAP = 12
private const val MATCH_RANGE = 0.10

@Composable
private fun LaneRow(lane: Lane, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(lane.color))
        Text(lane.label, Modifier.weight(1f))
        control()
    }
}

@Composable
private fun TrackCard(track: Track, info: Analysis.Info?) {
    val theme = OneConfigTheme.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cover(track.art, 44.dp, Glyphs.NOTE)
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 1)
            Text(track.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(if (info != null && info.hasBeat) "${Math.round(info.bpm)} bpm" else if (info == null) "…" else "no beat", color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                info?.key?.let { key ->
                    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(OneConfigTheme.accent).padding(horizontal = 5.dp, vertical = 1.dp)) {
                        Text(key, color = Color.White, style = OneConfigTheme.typography.small)
                    }
                }
                Text(time(if (track.seconds.isNaN()) info?.seconds ?: 0.0 else track.seconds), color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
            }
        }
    }
}

@Composable
private fun PreviewButton(modifier: Modifier, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    CuePlayer.previewing
    Box(
        modifier.size(44.dp).clip(CircleShape).background(theme.componentBackground).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(GlyphPainter(if (CuePlayer.previewing && CuePlayer.isPlaying) Glyphs.PAUSE else Glyphs.PLAY, theme.textColor), if (CuePlayer.previewing) "Stop preview" else "Preview the transition", Modifier.size(20.dp))
    }
}

/** The two songs laid on one timeline: the song going out above, the song coming in below, with the overlap boxed and each lane's curve drawn on it. */
@Composable
private fun Waveforms(from: Track, to: Track, a: Analysis.Info?, b: Analysis.Info?, plan: Plan, t: Transition) {
    val theme = OneConfigTheme.current
    var frame by remember { mutableLongStateOf(0L) }
    val playing = CuePlayer.previewing && CuePlayer.isPlaying
    LaunchedEffect(playing) {
        // The playhead follows the screen's frames, not the page's slower clock.
        while (playing) withFrameNanos { frame = it }
    }
    val accent = OneConfigTheme.accent
    val now = CuePlayer.current
    val lanePath = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height((WAVE_HEIGHT * 2 + GAP).dp).clip(RoundedCornerShape(12.dp)).background(theme.componentBackground)) {
        val position = frame.let { CuePlayer.position }
        val margin = plan.length * 0.4 + 2.0
        val viewStart = plan.outStart - margin
        val viewLength = plan.length + plan.tail + 2 * margin
        val pps = size.width / viewLength.toFloat()
        val half = WAVE_HEIGHT.dp.toPx()
        val gap = GAP.dp.toPx()
        fun x(outTime: Double) = ((outTime - viewStart) * pps).toFloat()
        val x0 = x(plan.outStart)
        val x1 = x(plan.outStart + plan.length)
        beats(a, viewStart, viewLength, pps, half, gap, theme.borderColor)
        waveform(a, 0f, half, pps, viewStart, 1.0, 0.0, (a?.seconds ?: from.seconds), x0, x1, accent, theme.textColorSecondary, theme.textColor, false)
        waveform(b, half + gap, half, pps, viewStart, plan.ratio, plan.inStart - plan.outStart * plan.ratio, (b?.seconds ?: to.seconds), x0, x1, accent, theme.textColorSecondary, theme.textColor, true)
        lanes(t, x0, x1, half, gap, lanePath)
        if (playing && now != null) {
            val outTime = if (now == from) position else plan.outStart + (position - plan.inStart) / plan.ratio
            val px = x(outTime)
            if (px in 0f..size.width) drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), strokeWidth = 2f)
        }
    }
}

private fun DrawScope.beats(a: Analysis.Info?, viewStart: Double, viewLength: Double, pps: Float, half: Float, gap: Float, color: Color) {
    if (a == null || !a.hasBeat) return
    var n = Math.ceil((viewStart - a.firstBeat) / a.beat).toInt().coerceAtLeast(0)
    while (true) {
        val time = a.firstBeat + n * a.beat
        if (time > viewStart + viewLength) break
        val px = ((time - viewStart) * pps).toFloat()
        val bar = n % Analysis.BEATS_PER_BAR == 0
        drawLine(color.copy(alpha = if (bar) 0.55f else 0.25f), Offset(px, 0f), Offset(px, half * 2 + gap), strokeWidth = if (bar) 1.5f else 1f)
        n++
    }
}

private fun DrawScope.waveform(
    info: Analysis.Info?, top: Float, height: Float, pps: Float, viewStart: Double, rate: Double, offset: Double, seconds: Double,
    boxStart: Float, boxEnd: Float, low: Color, mid: Color, high: Color, incoming: Boolean,
) {
    if (info == null) return
    val center = top + height / 2
    var px = 0f
    while (px < size.width) {
        val outTime = viewStart + px / pps
        val songTime = if (incoming) outTime * rate + offset else outTime
        val i = (songTime * Analysis.RATE).toInt()
        if (songTime >= 0 && i in info.low.indices && songTime <= seconds) {
            val l = (info.low[i].toInt() and 255) / 255f
            val m = (info.mid[i].toInt() and 255) / 255f
            val h = (info.high[i].toInt() and 255) / 255f
            val inBox = px in boxStart..boxEnd
            val active = if (incoming) px >= boxStart else px <= boxEnd
            val alpha = if (active) 1f else if (inBox) 1f else 0.28f
            val scale = height * 0.46f
            drawLine(mid.copy(alpha = alpha * 0.9f), Offset(px, center - maxOf(l, m, h) * scale), Offset(px, center + maxOf(l, m, h) * scale), strokeWidth = 2f)
            drawLine(low.copy(alpha = alpha), Offset(px, center - l * scale * 0.9f), Offset(px, center + l * scale * 0.9f), strokeWidth = 2f)
            drawLine(high.copy(alpha = alpha), Offset(px, center - h * scale * 0.45f), Offset(px, center + h * scale * 0.45f), strokeWidth = 2f)
        }
        px += 2f
    }
}

private fun DrawScope.lanes(t: Transition, x0: Float, x1: Float, half: Float, gap: Float, path: Path) {
    val w = x1 - x0
    val stroke = Stroke(width = 3f)
    fun curve(color: Color, top: Float, f: (Float) -> Float) {
        path.reset()
        for (s in 0..CURVE_STEPS) {
            val p = s / CURVE_STEPS.toFloat()
            val y = top + half * (1f - f(p).coerceIn(0f, 1f) * CURVE_INSET) - half * (1f - CURVE_INSET) / 2
            if (s == 0) path.moveTo(x0 + p * w, y) else path.lineTo(x0 + p * w, y)
        }
        drawPath(path, color, style = stroke)
    }
    val outTop = 0f
    val inTop = half + gap
    // The volume lane is the box itself: its top edge is the gain.
    curve(VOLUME_COLOR, outTop) { t.outGain(it) }
    curve(VOLUME_COLOR, inTop) { t.inGain(it) }
    drawRect(VOLUME_COLOR, Offset(x0, outTop), Size(w, half), style = Stroke(width = 2f), alpha = 0.55f)
    drawRect(VOLUME_COLOR, Offset(x0, inTop), Size(w, half), style = Stroke(width = 2f), alpha = 0.55f)
    if (t.eq != EqMode.NONE) {
        curve(EQ_COLOR, outTop) { 0.5f - 0.5f * t.outBass(it) }
        curve(EQ_COLOR, inTop) { 0.5f - 0.5f * t.inBass(it) }
    }
    if (t.filter != FilterMode.NONE) {
        curve(FILTER_COLOR, outTop) { 0.5f - 0.5f * maxOf(t.outLowPass(it), t.outHighPass(it)) }
        curve(FILTER_COLOR, inTop) { 0.5f - 0.5f * t.inLowPass(it) }
    }
    if (t.effect != EffectMode.NONE) {
        curve(EFFECT_COLOR, outTop) { 0.85f - 0.2f * t.echoSend(it) }
    }
    if (t.loop != LoopMode.NONE) {
        drawRect(LOOP_COLOR, Offset(x0 + w * 0.5f, outTop), Size(w * 0.5f, half), style = Stroke(width = 3f))
    }
}

/** A transition's length in seconds at the outgoing song's tempo. */
internal fun transitionLength(bars: Int, from: Track): String {
    val seconds = Transitions.seconds(bars, from)
    return if (seconds == 1) "1 second" else "$seconds seconds"
}
