@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.dsp.OrbitPattern
import mix.cuemymusic.client.dsp.OrbitSettings
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.player.CuePlayer
import org.polyfrost.compose.minecraft.mc.McPlayerFaces
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.IconButton
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.page.PageText
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val STAGE_HEIGHT = 260
private const val STAGE_WIDTH = 320
private const val SIDE_BY_SIDE = 680
private const val SLIDER = 160
private const val TILE_HEIGHT = 40
private const val RADIUS = 0.4f
private const val DOT_COUNT = 700
private const val PATH_STEPS = 120
private const val HEAD = 0.24f
private const val SPHERE = 0.935f
private const val EAR_LABEL = 1.43f
private const val WAVE_SPREAD = 0.28f
private const val PITCH = 0.45f
private const val PITCH_LIMIT = 1.1f
private const val FASTEST = 4f
private const val SLOWEST = 30f

/** Evenly spread over a unit sphere, as x, y, z. */
private val DOTS = Array(DOT_COUNT) { i ->
    val y = 1 - 2 * (i + 0.5f) / DOT_COUNT
    val r = sqrt(1 - y * y)
    val a = i * PI.toFloat() * (3 - sqrt(5f))
    floatArrayOf(cos(a) * r, y, sin(a) * r)
}

/** One side of the head: its top-left corner, then its across, down and outward directions. */
private class Side(val corner: IntArray, val across: IntArray, val down: IntArray, val out: IntArray)

/** Front, back, right, left, top and bottom, in the order [skin] gives their pixels. */
private val SIDES = listOf(
    Side(intArrayOf(-1, 1, 1), intArrayOf(2, 0, 0), intArrayOf(0, -2, 0), intArrayOf(0, 0, 1)),
    Side(intArrayOf(1, 1, -1), intArrayOf(-2, 0, 0), intArrayOf(0, -2, 0), intArrayOf(0, 0, -1)),
    Side(intArrayOf(-1, 1, -1), intArrayOf(0, 0, 2), intArrayOf(0, -2, 0), intArrayOf(-1, 0, 0)),
    Side(intArrayOf(1, 1, 1), intArrayOf(0, 0, -2), intArrayOf(0, -2, 0), intArrayOf(1, 0, 0)),
    Side(intArrayOf(-1, 1, -1), intArrayOf(2, 0, 0), intArrayOf(0, 0, 2), intArrayOf(0, 1, 0)),
    Side(intArrayOf(-1, -1, 1), intArrayOf(2, 0, 0), intArrayOf(0, 0, -2), intArrayOf(0, -1, 0)),
)

/** Shown when the game has no face for the player. */
private val STEVE = listOf("hhhhhhhh", "hhhhhhhh", "hssssssh", "ssssssss", "swessews", "sssnnsss", "ssmssmss", "ssmmmmss")
private val PALETTE = mapOf(
    'h' to Color(0xFF2F1E0F), 's' to Color(0xFFB5896C), 'w' to Color(0xFFFFFFFF), 'e' to Color(0xFF523D89),
    'n' to Color(0xFF6A4030), 'm' to Color(0xFF45220F),
)

/** The player's own face, hat included, as a pixel of its 8 by 8. */
private fun face(): ((Int, Int) -> Color)? {
    val id = McPlayerFaces.localPlayerId() ?: return null
    val face = (McPlayerFaces.layers(id) ?: McPlayerFaces.defaultLayers(id))?.flattened ?: return null
    return { u, v ->
        val i = (((2 * v + 1) * face.height / 16) * face.width + (2 * u + 1) * face.width / 16) * 4
        fun byte(offset: Int) = face.pixels[i + offset].toInt() and 255
        Color(byte(0), byte(1), byte(2))
    }
}

/**
 * The head, side by side. Only a face can be read, so the other sides are coloured from it: hair from the top row,
 * cheeks from its edges.
 */
private fun skin(): List<List<List<Color>>> {
    val at = face() ?: { u, v -> PALETTE.getValue(STEVE[v][u]) }
    fun side(pixel: (Int, Int) -> Color) = List(8) { v -> List(8) { u -> pixel(u, v) } }
    // [back] is how far from the face a pixel of a side is.
    fun cheek(edge: Int, back: Int, v: Int) = if (v < 2 || (back > 3 && v < 6)) at(back, 0) else at(edge, v)
    return listOf(
        side(at),
        side { u, v -> at((u + v) % 8, if (v < 6) 0 else 1) },
        side { u, v -> cheek(0, 7 - u, v) },
        side { u, v -> cheek(7, u, v) },
        side { u, v -> at((u + v * 3) % 8, 0) },
        side { u, _ -> at(u, 7) },
    )
}

private class StageBuffers {
    val dotX = FloatArray(DOT_COUNT)
    val dotY = FloatArray(DOT_COUNT)
    val dotZ = FloatArray(DOT_COUNT)
    val dotScale = FloatArray(DOT_COUNT)
    val dotNear = FloatArray(DOT_COUNT)
    val pathX = FloatArray(PATH_STEPS + 1)
    val pathY = FloatArray(PATH_STEPS + 1)
    val pathZ = FloatArray(PATH_STEPS + 1)
    val pathScale = FloatArray(PATH_STEPS + 1)
    val path = Path()
}

/** Turns the scene by [yaw] and [pitch] and flattens it, with a little perspective. */
private class Camera(yaw: Float, pitch: Float, private val cx: Float, private val cy: Float, private val radius: Float) {
    private val cyy = cos(yaw)
    private val sy = sin(yaw)
    private val cp = cos(pitch)
    private val sp = sin(pitch)
    var x = 0f
    var y = 0f
    var depth = 0f
    var scale = 0f

    fun project(ix: Float, iy: Float, iz: Float) {
        val x1 = ix * cyy + iz * sy
        val z1 = -ix * sy + iz * cyy
        val y2 = iy * cp - z1 * sp
        val z2 = iy * sp + z1 * cp
        val k = 4 / (4 - z2)
        x = cx + x1 * radius * k
        y = cy - y2 * radius * k
        depth = z2
        scale = k
    }
}

/**
 * The 8D picture: your head inside a sphere of dots, with the sound's path round it. Left and right are the head's
 * own, so turning the view only changes where you look from.
 */
@Composable
internal fun OrbitStage(value: OrbitSettings, change: (OrbitSettings) -> Unit, done: () -> Unit, track: Track? = null) {
    var frame by remember { mutableLongStateOf(0L) }
    var yaw by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(PITCH) }
    var editing by remember { mutableStateOf(false) }
    // The sound's time and the rings' time, kept while the song is paused.
    val clock = remember { DoubleArray(2) }
    val buffers = remember { StageBuffers() }
    val skin = remember(McPlayerFaces.revision) { skin() }
    val dim = OneConfigTheme.current.textColorSecondary
    val accent = OneConfigTheme.accent
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame = it }
    }
    fun turn(x: Float, y: Float) {
        yaw = (yaw + x) % (2 * PI.toFloat())
        pitch = (pitch + y).coerceIn(-PITCH_LIMIT, PITCH_LIMIT)
    }
    @Composable
    fun Stage(modifier: Modifier) {
        Box(modifier.height(STAGE_HEIGHT.dp), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures { input, drag ->
                            input.consume()
                            turn(drag.x * 0.008f, drag.y * 0.006f)
                        }
                    }
                    // A sideways two-finger swipe turns the view; up and down still scrolls the page.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type != PointerEventType.Scroll) continue
                                val by = event.changes.first().scrollDelta
                                if (abs(by.x) <= abs(by.y)) continue
                                event.changes.forEach { it.consume() }
                                turn(-by.x * 0.12f, 0f)
                            }
                        }
                    },
            ) {
                // Follow the song when it is moving by these settings, and keep a preview turning otherwise.
                val song = CuePlayer.nowPlaying
                val follows = if (track == null) song != null && TrackSettings.of(song)?.orbit == null else song == track
                val now = frame / 1e9
                if (!follows || CuePlayer.sounding || clock[1] == 0.0) {
                    clock[0] = if (follows) CuePlayer.streamSeconds else now
                    clock[1] = now
                }
                scene(value, value.angle(clock[0]), yaw, pitch, clock[1], skin, dim, accent, buffers)
            }
            // In dp from the middle of the stage. The head faces +z, so its left is +x.
            val ears = Camera(yaw, pitch, 0f, 0f, STAGE_HEIGHT * RADIUS)
            ears.project(EAR_LABEL, 0f, 0f)
            Text("L", Modifier.offset(ears.x.dp, ears.y.dp), color = dim, style = OneConfigTheme.typography.caption)
            ears.project(-EAR_LABEL, 0f, 0f)
            Text("R", Modifier.offset(ears.x.dp, ears.y.dp), color = dim, style = OneConfigTheme.typography.caption)
        }
    }

    fun reset() {
        yaw = 0f
        pitch = PITCH
        change(OrbitSettings(value.on, CueConfig.ORBIT_SECONDS, false))
        done()
    }

    @Composable
    fun Paths(modifier: Modifier) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Path", Modifier.weight(1f), color = dim, style = OneConfigTheme.typography.small)
                TextButton("Reset", ::reset)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (pattern in OrbitPattern.entries) {
                    Tile(pattern, pattern == value.pattern, Modifier.weight(1f)) {
                        change(value.copy(pattern = pattern))
                        done()
                    }
                }
            }
        }
    }

    @Composable
    fun LapTime(width: Int?) = SliderField(value.seconds, { change(value.copy(seconds = it)) }, FASTEST..SLOWEST, 1f, digits = 0, unit = "s", width = width, onDone = done)

    @Composable
    fun Direction() = Choice(listOf("Clockwise", "Counter"), if (value.reverse) 1 else 0) {
        change(value.copy(reverse = it == 1))
        done()
    }

    @Composable
    fun Reverb(width: Int?) = SliderField(value.room * 100, { change(value.copy(room = it / 100)) }, 0f..100f, 5f, digits = 0, unit = "%", width = width, onDone = done)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= SIDE_BY_SIDE.dp) {
            // Every setting beside the picture, so neither side is left blank.
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Stage(Modifier.width(STAGE_WIDTH.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Paths(Modifier.fillMaxWidth())
                    Labelled("Lap Time") { LapTime(null) }
                    Labelled("Reverb") { Reverb(null) }
                    Labelled("Direction") { Direction() }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().animateContentSize()) {
                Stage(Modifier.fillMaxWidth())
                // Read like any other setting, with the rest tucked away until the pencil is pressed.
                val way = if (value.reverse) "Counterclockwise" else "Clockwise"
                OptionRow(value.pattern.label, "%.0f s a lap, %s, %.0f%% reverb".format(value.seconds, way.lowercase(), value.room * 100), divider = true) {
                    IconButton(
                        painter = GlyphPainter(if (editing) Glyphs.CHECK else Glyphs.PENCIL, OneConfigTheme.current.textColor),
                        contentDescription = if (editing) "Done" else "Edit",
                        onClick = { editing = !editing },
                    )
                }
                if (editing) {
                    Divider()
                    Paths(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                    OptionRow("Lap Time", null, divider = true) { LapTime(SLIDER) }
                    OptionRow("Direction", null, divider = true) { Direction() }
                    OptionRow("Reverb", null, divider = true) { Reverb(SLIDER) }
                }
            }
        }
    }
}

@Composable
private fun Labelled(label: String, control: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.small)
        // One height, so sliders and buttons are spaced alike.
        Box(Modifier.height(36.dp), contentAlignment = Alignment.CenterStart) { control() }
    }
}

/** One path to pick, shown as its own shape from above. */
@Composable
private fun Tile(pattern: OrbitPattern, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    val accent = OneConfigTheme.accent
    val corners = RoundedCornerShape(10.dp)
    val ink = if (selected) theme.textColor else theme.textColorSecondary
    Row(
        modifier.height(TILE_HEIGHT.dp).clip(corners)
            .background(if (selected) accent.copy(alpha = 0.18f) else theme.componentBackground)
            .border(1.dp, if (selected) accent else theme.borderColor, corners)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val reach = size.minDimension * 0.46f
            val path = Path()
            for (i in 0..PATH_STEPS) {
                val a = i * 2 * PI / PATH_STEPS
                val x = center.x + pattern.x(a).toFloat() * reach
                val y = center.y - pattern.z(a).toFloat() * reach
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, ink, style = Stroke(2 * density, cap = StrokeCap.Round))
        }
        Text(pattern.label, color = ink, style = theme.typography.caption, maxLines = 1)
    }
}

@Composable
private fun Choice(labels: List<String>, selected: Int, pick: (Int) -> Unit) {
    TabRow(labels.mapIndexed { i, label -> TabItem("$i", PageText.literal(label)) }, "$selected", { pick(it.toInt()) }, fill = false)
}

private fun DrawScope.scene(
    settings: OrbitSettings,
    angle: Double,
    yaw: Float,
    pitch: Float,
    now: Double,
    skin: List<List<List<Color>>>,
    dim: Color,
    accent: Color,
    buf: StageBuffers,
) {
    val radius = size.height * RADIUS
    val cx = size.width / 2
    val cy = size.height / 2
    val camera = Camera(yaw, pitch, cx, cy, radius)
    // The pattern's x is to the listener's right, which is the head's -x.
    val sx = -settings.pattern.x(angle).toFloat()
    val sz = settings.pattern.z(angle).toFloat()
    val reach = sqrt(sx * sx + sz * sz)
    for (i in DOTS.indices) {
        val d = DOTS[i]
        val toward = if (reach < 0.01f) 0f else max(0f, (d[0] * sx + d[2] * sz) / reach)
        val near = toward.pow(10) * min(1f, reach)
        val swell = SPHERE * (1 + 0.1f * near)
        camera.project(d[0] * swell, d[1] * swell, d[2] * swell)
        buf.dotX[i] = camera.x
        buf.dotY[i] = camera.y
        buf.dotZ[i] = camera.depth
        buf.dotScale[i] = camera.scale
        buf.dotNear[i] = near
    }
    fun dots(front: Boolean) {
        for (i in DOTS.indices) {
            val z = buf.dotZ[i]
            if ((z >= 0) != front) continue
            val near = buf.dotNear[i]
            val depth = (z / SPHERE + 1) / 2
            val colour = lerp(dim, accent, min(1f, near * 1.6f)).copy(alpha = min(1f, 0.12f + 0.45f * depth + 0.8f * near))
            drawCircle(colour, (0.9f + 1.1f * depth + 2f * near) * buf.dotScale[i] * density / 2, Offset(buf.dotX[i], buf.dotY[i]))
        }
    }
    // The whole path, brighter along the stretch just covered.
    val way = if (settings.reverse) -1 else 1
    for (i in 0..PATH_STEPS) {
        val a = angle - way * i * 2 * PI / PATH_STEPS
        camera.project(-settings.pattern.x(a).toFloat() * SPHERE, 0f, settings.pattern.z(a).toFloat() * SPHERE)
        buf.pathX[i] = camera.x
        buf.pathY[i] = camera.y
        buf.pathZ[i] = camera.depth
        buf.pathScale[i] = camera.scale
    }
    fun trail(front: Boolean) {
        for (i in 0 until PATH_STEPS) {
            if (((buf.pathZ[i] + buf.pathZ[i + 1]) / 2 >= 0) != front) continue
            val tail = max(0f, 1 - i / (PATH_STEPS * 0.45f))
            val depth = (buf.pathZ[i] / SPHERE + 1) / 2
            drawLine(
                accent.copy(alpha = min(1f, 0.16f + 0.18f * depth + 0.66f * tail)),
                Offset(buf.pathX[i], buf.pathY[i]),
                Offset(buf.pathX[i + 1], buf.pathY[i + 1]),
                (1.2f + 3f * tail) * buf.pathScale[i] * density / 2,
                StrokeCap.Round,
            )
        }
    }
    camera.project(sx * SPHERE, 0f, sz * SPHERE)
    val orbAt = Offset(camera.x, camera.y)
    val orbFront = camera.depth >= 0
    val orbScale = camera.scale
    fun orb() {
        val big = 9f * orbScale * density / 2
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent), orbAt, big * 4), big * 4, orbAt)
        for (i in 0..1) {
            val spread = ((now / 1.4 + i * 0.5) % 1).toFloat()
            drawCircle(accent.copy(alpha = 0.5f * (1 - spread)), big * (1 + 2.6f * spread), orbAt, style = Stroke(density))
        }
        drawCircle(accent, big, orbAt)
    }
    // An ear's waves light up as the sound comes round to its side.
    fun waves(front: Boolean) {
        for (side in -1..1 step 2) {
            camera.project(side.toFloat(), 0f, 0f)
            if ((camera.depth >= 0) != front) continue
            val level = max(0f, side * sx).coerceAtMost(1f)
            for (i in 0..2) {
                val r = 1.1f + 0.075f * i
                buf.path.reset()
                for (step in -4..4) {
                    val up = step * WAVE_SPREAD / 4
                    camera.project(side * r * cos(up), r * sin(up), 0f)
                    if (step == -4) buf.path.moveTo(camera.x, camera.y) else buf.path.lineTo(camera.x, camera.y)
                }
                val colour = lerp(dim, accent, level).copy(alpha = (0.1f + 0.8f * level) * (1 - 0.28f * i))
                drawPath(buf.path, colour, style = Stroke(2 * density, cap = StrokeCap.Round))
            }
        }
    }
    waves(false)
    dots(false)
    trail(false)
    if (!orbFront) orb()
    // The head sits level; only the sphere and path are seen from a little above.
    head(Camera(yaw, pitch - PITCH, cx, cy, radius), skin, buf.path)
    dots(true)
    trail(true)
    waves(true)
    if (orbFront) orb()
}

private fun DrawScope.head(camera: Camera, skin: List<List<List<Color>>>, shape: Path) {
    for ((side, pixels) in SIDES.zip(skin)) {
        camera.project(side.out[0].toFloat(), side.out[1].toFloat(), side.out[2].toFloat())
        val facing = camera.depth
        if (facing <= 0.02f) continue
        fun corner(u: Int, v: Int) {
            camera.project(
                (side.corner[0] + side.across[0] * u / 8f + side.down[0] * v / 8f) * HEAD,
                (side.corner[1] + side.across[1] * u / 8f + side.down[1] * v / 8f) * HEAD,
                (side.corner[2] + side.across[2] * u / 8f + side.down[2] * v / 8f) * HEAD,
            )
        }
        fun quad(u: Int, v: Int, size: Int) {
            shape.reset()
            corner(u, v); shape.moveTo(camera.x, camera.y)
            corner(u + size, v); shape.lineTo(camera.x, camera.y)
            corner(u + size, v + size); shape.lineTo(camera.x, camera.y)
            corner(u, v + size); shape.lineTo(camera.x, camera.y)
            shape.close()
        }
        // The side's colour underneath hides the hairline gaps between pixels.
        quad(0, 0, 8)
        drawPath(shape, pixels[4][4])
        for (v in 0 until 8) for (u in 0 until 8) {
            quad(u, v, 1)
            drawPath(shape, pixels[v][u])
        }
        quad(0, 0, 8)
        drawPath(shape, Color.Black.copy(alpha = (0.38f * (1 - facing)).coerceIn(0f, 1f)))
    }
}
