@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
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

class GlyphPainter(private val glyph: Glyph, private val color: Color) : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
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
}

@Composable
fun PlayButton(playing: Boolean, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color.White).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(GlyphPainter(if (playing) Glyphs.PAUSE else Glyphs.PLAY, Color(0xFF121212)), if (playing) "Pause" else "Play", Modifier.size(size * 0.5f))
    }
}

@Composable
fun GlyphButton(glyph: Glyph, label: String, on: Boolean, frame: Dp = Dp.Unspecified, onClick: () -> Unit) {
    val accent = OneConfigTheme.accent
    val marked = if (on) {
        Modifier.drawWithContent {
            drawContent()
            drawCircle(accent, 2.dp.toPx(), Offset(size.width / 2f, size.height - 3.dp.toPx()))
        }
    } else {
        Modifier
    }
    IconButton(painter = GlyphPainter(glyph, Color.White), contentDescription = label, onClick = onClick, modifier = marked, tint = if (on) accent else Color.Unspecified, frameSize = frame)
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
