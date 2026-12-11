package mix.cuemymusic.client.gui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class GlyphShape(val points: FloatArray, val closed: Boolean, val fill: Boolean)

class Glyph(val shapes: List<GlyphShape>)

private fun fill(vararg points: Float) = GlyphShape(points, true, true)

private fun line(vararg points: Float) = GlyphShape(points, false, false)

private fun ring(cx: Float, cy: Float, rx: Float, ry: Float, segments: Int = 20): FloatArray =
    FloatArray(segments * 2) { i ->
        val angle = 2 * PI * (i / 2) / segments
        if (i % 2 == 0) cx + rx * cos(angle).toFloat() else cy + ry * sin(angle).toFloat()
    }

private fun heart(): FloatArray {
    val segments = 40
    return FloatArray(segments * 2) { i ->
        val t = 2 * PI * (i / 2) / segments
        val s = sin(t)
        if (i % 2 == 0) {
            12f + (16 * s * s * s).toFloat() * 0.56f
        } else {
            11.5f - (13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)).toFloat() * 0.56f
        }
    }
}

object Glyphs {
    val PLAY = Glyph(listOf(fill(8.8f, 5f, 19.6f, 12f, 8.8f, 19f)))
    val PAUSE = Glyph(listOf(fill(6.5f, 5f, 10f, 5f, 10f, 19f, 6.5f, 19f), fill(14f, 5f, 17.5f, 5f, 17.5f, 19f, 14f, 19f)))
    val NEXT = Glyph(listOf(fill(5f, 5f, 15f, 12f, 5f, 19f), fill(16f, 5f, 18.5f, 5f, 18.5f, 19f, 16f, 19f)))
    val PREVIOUS = Glyph(listOf(fill(19f, 5f, 9f, 12f, 19f, 19f), fill(5.5f, 5f, 8f, 5f, 8f, 19f, 5.5f, 19f)))
    val HEART = Glyph(listOf(GlyphShape(heart(), true, false)))
    val HEART_FILLED = Glyph(listOf(GlyphShape(heart(), true, true)))
    val PLUS = Glyph(listOf(line(12f, 5f, 12f, 19f), line(5f, 12f, 19f, 12f)))
    val ADD_TO_QUEUE = Glyph(listOf(line(4f, 7f, 20f, 7f), line(4f, 12f, 14f, 12f), line(4f, 17f, 11f, 17f), line(18f, 14f, 18f, 21f), line(14.5f, 17.5f, 21.5f, 17.5f)))
    val CLOSE = Glyph(listOf(line(6f, 6f, 18f, 18f), line(18f, 6f, 6f, 18f)))
    val SHUFFLE = Glyph(
        listOf(
            line(3f, 7f, 7f, 7f, 15f, 17f, 18f, 17f),
            line(3f, 17f, 7f, 17f, 15f, 7f, 18f, 7f),
            fill(17.5f, 13.5f, 21.5f, 17f, 17.5f, 20.5f),
            fill(17.5f, 3.5f, 21.5f, 7f, 17.5f, 10.5f),
        ),
    )
    val REPEAT = Glyph(
        listOf(
            line(4f, 13f, 4f, 7f, 17f, 7f),
            line(20f, 11f, 20f, 17f, 7f, 17f),
            fill(16.5f, 3.5f, 20.5f, 7f, 16.5f, 10.5f),
            fill(7.5f, 13.5f, 3.5f, 17f, 7.5f, 20.5f),
        ),
    )
    val REPEAT_ONE = Glyph(REPEAT.shapes + fill(11f, 10f, 13f, 9f, 13f, 15f, 11f, 15f))
    val NOTE = Glyph(
        listOf(
            GlyphShape(ring(8f, 17f, 3.2f, 2.6f), true, true),
            fill(9.6f, 4f, 11.4f, 4f, 11.4f, 17f, 9.6f, 17f),
            fill(11.4f, 4f, 18f, 6.5f, 18f, 9.5f, 11.4f, 7f),
        ),
    )

    val QUEUE = Glyph(
        listOf(
            line(4f, 6f, 20f, 6f),
            line(4f, 11f, 14f, 11f),
            line(4f, 16f, 11f, 16f),
            fill(15f, 13f, 21f, 16.5f, 15f, 20f),
        ),
    )
    val SPEAKER = Glyph(
        listOf(
            fill(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f),
            line(16f, 9f, 17.5f, 12f, 16f, 15f),
            line(18.5f, 6.5f, 21f, 12f, 18.5f, 17.5f),
        ),
    )
    val SPEAKER_MUTED = Glyph(
        listOf(
            fill(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f),
            line(16f, 9f, 21f, 15f),
            line(21f, 9f, 16f, 15f),
        ),
    )
    val GRIP = Glyph(
        listOf(
            GlyphShape(ring(9f, 7f, 1.3f, 1.3f, 8), true, true),
            GlyphShape(ring(15f, 7f, 1.3f, 1.3f, 8), true, true),
            GlyphShape(ring(9f, 12f, 1.3f, 1.3f, 8), true, true),
            GlyphShape(ring(15f, 12f, 1.3f, 1.3f, 8), true, true),
            GlyphShape(ring(9f, 17f, 1.3f, 1.3f, 8), true, true),
            GlyphShape(ring(15f, 17f, 1.3f, 1.3f, 8), true, true),
        ),
    )
    val MIX = Glyph(
        listOf(
            line(3f, 8f, 9f, 8f, 15f, 16f, 21f, 16f),
            line(3f, 16f, 9f, 16f, 15f, 8f, 21f, 8f),
        ),
    )
    val SLIDERS = Glyph(
        listOf(
            line(6f, 4f, 6f, 20f),
            line(12f, 4f, 12f, 20f),
            line(18f, 4f, 18f, 20f),
            fill(4f, 13f, 8f, 13f, 8f, 16f, 4f, 16f),
            fill(10f, 7f, 14f, 7f, 14f, 10f, 10f, 10f),
            fill(16f, 11f, 20f, 11f, 20f, 14f, 16f, 14f),
        ),
    )
    val LIBRARY = Glyph(
        listOf(
            line(5f, 4f, 5f, 20f),
            line(10f, 4f, 10f, 20f),
            line(14f, 5f, 19f, 19.5f),
        ),
    )
    val WARNING = Glyph(
        listOf(
            GlyphShape(floatArrayOf(12f, 3.5f, 21.5f, 20f, 2.5f, 20f), true, false),
            line(12f, 9.5f, 12f, 14f),
            GlyphShape(ring(12f, 17f, 1f, 1f, 8), true, true),
        ),
    )
    val HEADPHONES = Glyph(
        listOf(
            line(4.5f, 15f, 4.5f, 12f, 6f, 8f, 9f, 5.5f, 12f, 5f, 15f, 5.5f, 18f, 8f, 19.5f, 12f, 19.5f, 15f),
            fill(3.5f, 14f, 7.5f, 14f, 7.5f, 20f, 3.5f, 20f),
            fill(16.5f, 14f, 20.5f, 14f, 20.5f, 20f, 16.5f, 20f),
        ),
    )
    val LAPTOP = Glyph(
        listOf(
            GlyphShape(floatArrayOf(6f, 6f, 18f, 6f, 18f, 15f, 6f, 15f), true, false),
            line(3f, 18.5f, 21f, 18.5f),
        ),
    )
    val PENCIL = Glyph(listOf(line(4f, 20f, 5f, 15.5f, 15.5f, 5f, 19f, 8.5f, 8.5f, 19f, 4f, 20f), line(13f, 7.5f, 16.5f, 11f)))
    val DISC = Glyph(listOf(GlyphShape(ring(12f, 12f, 8.5f, 8.5f), true, false), GlyphShape(ring(12f, 12f, 2.5f, 2.5f, 12), true, false)))
    val PACK = Glyph(listOf(GlyphShape(floatArrayOf(12f, 3.5f, 20f, 8f, 20f, 16f, 12f, 20.5f, 4f, 16f, 4f, 8f), true, false), line(4f, 8f, 12f, 12.5f, 20f, 8f), line(12f, 12.5f, 12f, 20.5f)))
    val PERSON = Glyph(listOf(GlyphShape(ring(12f, 8f, 3.8f, 3.8f), true, false), line(5f, 20f, 6f, 16.5f, 9f, 14.5f, 15f, 14.5f, 18f, 16.5f, 19f, 20f)))
    val CHECK = Glyph(listOf(line(5f, 12.5f, 10f, 17.5f, 19f, 7f)))
    val CONNECT = Glyph(
        listOf(
            line(9f, 6f, 4f, 6f, 4f, 15f, 9f, 15f),
            line(2.5f, 18.5f, 9f, 18.5f),
            GlyphShape(floatArrayOf(11f, 5f, 20f, 5f, 20f, 19f, 11f, 19f), true, false),
            GlyphShape(ring(15.5f, 14.5f, 2.4f, 2.4f, 12), true, false),
            GlyphShape(ring(15.5f, 8.5f, 0.9f, 0.9f, 8), true, true),
        ),
    )
    val CHEVRON_LEFT = Glyph(listOf(line(14.5f, 6f, 8.5f, 12f, 14.5f, 18f)))
    val CHEVRON_RIGHT = Glyph(listOf(line(9.5f, 6f, 15.5f, 12f, 9.5f, 18f)))
    val CHEVRON_DOWN = Glyph(listOf(line(6f, 9.5f, 12f, 15.5f, 18f, 9.5f)))
    val LIST = Glyph(listOf(line(9f, 7f, 19f, 7f), line(9f, 12f, 19f, 12f), line(9f, 17f, 19f, 17f), line(5f, 7f, 6f, 7f), line(5f, 12f, 6f, 12f), line(5f, 17f, 6f, 17f)))
    val COMPACT = Glyph(listOf(line(5f, 7f, 19f, 7f), line(5f, 12f, 19f, 12f), line(5f, 17f, 19f, 17f)))
    val DISLIKE = Glyph(
        listOf(
            GlyphShape(floatArrayOf(6.5f, 3.5f, 16.5f, 3.5f, 16.5f, 13.5f, 14.8f, 13.5f, 14.1f, 14.2f, 12f, 20.5f, 10.7f, 20.5f, 9.8f, 19.4f, 9.7f, 18f, 10.4f, 13.5f, 4.6f, 13.5f, 3.4f, 12.3f, 3.4f, 11.3f, 5.2f, 4.5f), true, false),
            GlyphShape(floatArrayOf(16.5f, 3.5f, 20.5f, 3.5f, 20.5f, 13.5f, 16.5f, 13.5f), true, false),
        ),
    )
}
