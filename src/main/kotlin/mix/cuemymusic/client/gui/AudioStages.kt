@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.dsp.NoiseColor
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.a11y.Motion
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import kotlin.math.*

private const val NOISE_BARS = 28

private val NOISE_SWATCHES = mapOf(
    NoiseColor.WHITE to Color(0xFFE5E7EB),
    NoiseColor.PINK to Color(0xFFF472B6),
    NoiseColor.BROWN to Color(0xFFD97706),
    NoiseColor.BLACK to Color(0xFF8B95A5),
    NoiseColor.GREEN to Color(0xFF34D399),
    NoiseColor.BLUE to Color(0xFF60A5FA),
    NoiseColor.VIOLET to Color(0xFFA78BFA),
)

private fun noiseHeight(color: NoiseColor?, norm: Float): Float = when (color) {
    null -> 0.05f
    NoiseColor.WHITE -> 0.72f
    NoiseColor.PINK -> (0.94f - 0.58f * norm).coerceIn(0.1f, 1f)
    NoiseColor.BROWN -> (0.96f * (1f - norm).pow(1.45f) + 0.08f).coerceIn(0.08f, 1f)
    NoiseColor.BLACK -> (0.96f * (1f - norm).pow(3.4f) + 0.04f).coerceIn(0.04f, 1f)
    NoiseColor.GREEN -> (0.86f * exp(-((norm - 0.44f) / 0.22f).pow(2)) + 0.1f).coerceIn(0.1f, 1f)
    NoiseColor.BLUE -> (0.28f + 0.64f * norm).coerceIn(0.1f, 1f)
    NoiseColor.VIOLET -> (0.10f + 0.88f * norm.pow(1.6f)).coerceIn(0.08f, 1f)
}

@Composable
internal fun NoiseStage(
    selected: String,
    volume: Int,
    onSelect: (String) -> Unit,
) {
    val theme = OneConfigTheme.current
    val accent = OneConfigTheme.accent
    val color = NoiseColor.of(selected)
    val tint = color?.let { NOISE_SWATCHES[it] } ?: theme.textColorSecondary
    val level by animateFloatAsState(
        targetValue = if (color == null) 0f else volume / 100f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.88f),
        label = "Noise level",
    )
    val phase = if (color != null && volume > 0) {
        Motion.animateInfiniteFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2600, easing = LinearEasing)), "Noise shimmer").value
    } else 0f
    val heights = remember { FloatArray(NOISE_BARS) }
    val targets = remember(color) { FloatArray(NOISE_BARS) { i -> noiseHeight(color, i / (NOISE_BARS - 1f)) } }
    val barTick = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(color) {
        val start = heights.copyOf()
        val anim = Animatable(0f)
        anim.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.88f)) {
            for (i in 0 until NOISE_BARS) heights[i] = start[i] + (targets[i] - start[i]) * value
            barTick.floatValue = value
        }
        for (i in 0 until NOISE_BARS) heights[i] = targets[i]
        barTick.floatValue = 1f
    }

    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(theme.componentBackground)
                .horizontalScroll(rememberScrollState())
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            NoiseSegment("Off", null, selected.isEmpty(), theme.textColorSecondary) { onSelect("") }
            for (entry in NoiseColor.entries) {
                NoiseSegment(entry.label, NOISE_SWATCHES[entry], selected == entry.name, NOISE_SWATCHES[entry] ?: accent) {
                    onSelect(entry.name)
                }
            }
        }
        if (color != null) {
            Canvas(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(8.dp))
                    .background(theme.componentBackground)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                barTick.floatValue
                val gap = 3.5.dp.toPx()
                val bw = (size.width - gap * (NOISE_BARS - 1)) / NOISE_BARS
                val radius = CornerRadius(2.dp.toPx())
                val scale = 0.16f + 0.84f * level
                val brush = Brush.verticalGradient(
                    0f to tint.copy(alpha = 0.82f),
                    1f to tint.copy(alpha = 0.2f),
                )
                for (i in 0 until NOISE_BARS) {
                    val ripple = if (volume > 0) 0.93f + 0.07f * sin(phase + i * 0.58f) else 1f
                    val h = (size.height * heights[i] * scale * ripple).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(brush, Offset(i * (bw + gap), size.height - h), Size(bw, h), radius)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("20 Hz", color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
                Text("1 kHz", color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
                Text("20 kHz", color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
            }
        }
    }
}

@Composable
private fun NoiseSegment(label: String, swatch: Color?, active: Boolean, tint: Color, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.height(26.dp).clip(RoundedCornerShape(6.dp))
            .background(if (active) tint.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (swatch != null) Box(Modifier.size(6.dp).clip(CircleShape).background(swatch))
        Text(label, color = if (active) theme.textColor else theme.textColorSecondary, style = OneConfigTheme.typography.caption.copy(fontWeight = if (active) FontWeight.Medium else FontWeight.Normal), maxLines = 1)
    }
}

private data class VibePreset(val name: String, val pitch: Float, val speed: Float)

private val VIBE_PRESETS = listOf(
    VibePreset("Normal", 0f, 1f),
    VibePreset("Slowed", -2.5f, 0.85f),
    VibePreset("Deep", -5f, 1f),
    VibePreset("Nightcore", 3f, 1.25f),
)

@Composable
internal fun VibePresetRow(
    pitch: Float,
    speed: Float,
    onChange: (Float, Float) -> Unit,
    onFinish: () -> Unit,
) {
    val theme = OneConfigTheme.current
    val accent = OneConfigTheme.accent
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(8.dp)).background(theme.componentBackground).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (preset in VIBE_PRESETS) {
            val active = abs(preset.pitch - pitch) < 0.01f && abs(preset.speed - speed) < 0.01f
            Box(
                Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (active) accent.copy(alpha = 0.2f) else Color.Transparent)
                    .clickable { onChange(preset.pitch, preset.speed); onFinish() },
                contentAlignment = Alignment.Center,
            ) {
                Text(preset.name, color = if (active) theme.textColor else theme.textColorSecondary, style = OneConfigTheme.typography.caption.copy(fontWeight = if (active) FontWeight.Medium else FontWeight.Normal), maxLines = 1)
            }
        }
    }
}
