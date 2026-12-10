@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp
import kotlin.math.abs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.library.Art
import org.polyfrost.compose.backend.asComposeImageBitmap
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.IconButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.api.ui.v1.theme.ThemeStyle
import kotlin.math.roundToInt
import kotlin.math.sqrt

class GlyphPainter(private val glyph: Glyph, private val color: Color) : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val pixels = if (pixelTheme()) PIXEL_GLYPHS[glyph] else null
        if (pixels != null) drawPixels(pixels) else drawShapes()
    }

    private fun DrawScope.drawShapes() {
        val unit = size.minDimension / 24f
        for (shape in glyph.shapes) {
            val path = Path()
            path.moveTo(shape.points[0] * unit, shape.points[1] * unit)
            for (i in 2 until shape.points.size step 2) path.lineTo(shape.points[i] * unit, shape.points[i + 1] * unit)
            if (shape.closed) path.close()
            if (shape.fill) {
                drawPath(path, color)
            } else {
                drawPath(path, color, style = Stroke(width = 2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    // Cells are whole screen pixels so the edges stay sharp, and the grid sits a little inside its box.
    private fun DrawScope.drawPixels(rows: List<String>) {
        val cell = glyphCell(size.minDimension)
        val left = ((size.width - cell * PIXEL_GRID) / 2f).roundToInt()
        val top = ((size.height - cell * PIXEL_GRID) / 2f).roundToInt()
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, pixel ->
                if (pixel == '#') drawRect(color, Offset((left + x * cell).toFloat(), (top + y * cell).toFloat()), Size(cell.toFloat(), cell.toFloat()))
            }
        }
    }
}

private fun pixelTheme(): Boolean = OneConfigTheme.active?.style == ThemeStyle.Pixel

private fun glyphCell(box: Float): Int = (box * 0.85f / PIXEL_GRID).roundToInt().coerceAtLeast(1)

// A circle in the same pixels as the icon on it. An odd count lines its cells up with the icon's.
private fun DrawScope.pixelCircle(color: Color) {
    val cell = glyphCell(size.minDimension / 2f)
    val across = ((size.minDimension / cell).toInt() - 1) or 1
    val left = ((size.width - cell * across) / 2f).roundToInt()
    val top = ((size.height - cell * across) / 2f).roundToInt()
    val radius = across / 2f
    for (row in 0 until across) {
        val dy = row + 0.5f - radius
        val skip = (radius - sqrt(radius * radius - dy * dy)).roundToInt()
        drawRect(color, Offset((left + skip * cell).toFloat(), (top + row * cell).toFloat()), Size(((across - 2 * skip) * cell).toFloat(), cell.toFloat()))
    }
}

@Composable
fun PlayButton(playing: Boolean, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).drawBehind { if (pixelTheme()) pixelCircle(Color.White) else drawCircle(Color.White) }.clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(GlyphPainter(if (playing) Glyphs.PAUSE else Glyphs.PLAY, Color(0xFF121212)), if (playing) "Pause" else "Play", Modifier.size(size * 0.5f))
    }
}

@Composable
fun GlyphButton(glyph: Glyph, label: String, on: Boolean, frame: Dp = Dp.Unspecified, onClick: () -> Unit) {
    IconButton(painter = GlyphPainter(glyph, Color.White), contentDescription = label, onClick = onClick, tint = if (on) OneConfigTheme.accent else Color.Unspecified, frameSize = frame)
}

@Composable
fun Cover(art: Art, size: Dp?, fallback: Glyph, modifier: Modifier = Modifier, round: Boolean = true, circle: Boolean = false) {
    val sized = if (size != null) modifier.sizeIn(maxWidth = size, maxHeight = size).aspectRatio(1f) else modifier.aspectRatio(1f)
    val shaped = when {
        circle -> sized.clip(CircleShape)
        round -> sized.clip(RoundedCornerShape((size ?: Dp(96f)) * 0.1f))
        else -> sized
    }
    val bitmap = art.bitmap
    if (bitmap == null) {
        Box(shaped.background(OneConfigTheme.current.componentBackground), contentAlignment = Alignment.Center) {
            Image(GlyphPainter(fallback, OneConfigTheme.current.textColorSecondary), null, Modifier.size((size ?: Dp(96f)) * 0.4f))
        }
        return
    }
    val painter = remember(art) {
        val side = minOf(bitmap.width, bitmap.height)
        BitmapPainter(bitmap.asComposeImageBitmap(), IntOffset((bitmap.width - side) / 2, 0), IntSize(side, side), if (art.pixelated) FilterQuality.None else FilterQuality.Low)
    }
    Image(painter, null, shaped, contentScale = ContentScale.Crop)
}

fun time(seconds: Double): String {
    if (seconds.isNaN()) return "-:--"
    val s = seconds.toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

internal fun Modifier.horizontalFade(state: ScrollState, length: Dp = 24.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val edge = length.toPx().coerceAtMost(size.width / 2f)
        if (state.canScrollBackward) {
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, edge), size = Size(edge, size.height), blendMode = BlendMode.DstIn)
        }
        if (state.canScrollForward) {
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - edge, size.width), Offset(size.width - edge, 0f), Size(edge, size.height), blendMode = BlendMode.DstIn)
        }
    }

private const val KINETIC_IMPULSE = 700f
private const val KINETIC_FRICTION = 6f
private const val KINETIC_REST = 8f

/** Mouse wheel and trackpad scrolling that coasts to a stop instead of jumping. */
@Composable
internal fun Modifier.kinetic(state: LazyListState): Modifier {
    val speed = remember { floatArrayOf(0f) }
    var kick by remember { mutableIntStateOf(0) }
    LaunchedEffect(kick) {
        var last = withFrameNanos { it }
        while (abs(speed[0]) > KINETIC_REST) {
            val now = withFrameNanos { it }
            val dt = (now - last) / 1e9f
            last = now
            state.scrollBy(speed[0] * dt)
            speed[0] *= exp(-KINETIC_FRICTION * dt)
        }
        speed[0] = 0f
    }
    return pointerInput(state) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val by = event.changes.first().scrollDelta
                if (abs(by.y) <= abs(by.x)) continue
                event.changes.forEach { it.consume() }
                speed[0] += by.y * KINETIC_IMPULSE
                kick++
            }
        }
    }
}
