@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.Orientation
import org.polyfrost.oneconfig.api.ui.v1.components.MenuAction
import org.polyfrost.oneconfig.api.ui.v1.components.MenuEntry
import org.polyfrost.oneconfig.api.ui.v1.components.MenuSeparator
import org.polyfrost.oneconfig.api.ui.v1.components.contextMenu
import org.polyfrost.oneconfig.api.ui.v1.components.ReorderState
import org.polyfrost.oneconfig.api.ui.v1.components.UiSound
import org.polyfrost.oneconfig.api.ui.v1.components.playUiSound
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import org.polyfrost.oneconfig.api.ui.v1.components.AnchoredPopupButton
import org.polyfrost.oneconfig.api.ui.v1.components.Placement
import org.polyfrost.oneconfig.api.ui.v1.components.MenuSurface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.Dislikes
import mix.cuemymusic.client.config.Likes
import mix.cuemymusic.client.config.REPEAT_OFF
import mix.cuemymusic.client.config.REPEAT_ONE
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Analysis
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.library.musicVolume
import mix.cuemymusic.client.library.setMusicVolume
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Devices
import mix.cuemymusic.client.player.Scheduling
import mix.cuemymusic.client.player.Transitions
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.Slider
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.reorderHandle
import org.polyfrost.oneconfig.api.ui.v1.components.reorderItem
import org.polyfrost.oneconfig.api.ui.v1.components.rememberReorderState
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.utils.v1.dsl.mc

private val BAR_HEIGHT = 54.dp
private val BAR_TOP = 12.dp
private val FOOTER_HEIGHT = 73.dp
private val PAGE_INSET = 19.dp
private val TRANSPORT = 26.dp
private val PROGRESS = 16.dp
private const val TIME_WIDTH = 44

@Composable
internal fun NowPlaying() {
    val theme = OneConfigTheme.current
    val track = CuePlayer.nowPlaying
    // OneConfig's sidebar footer is 73 dp tall and this page is inset 19 dp from the bottom. Each dp rounds to whole
    // pixels on its own, so the bar takes the difference of the two rounded values to meet the footer divider exactly.
    val barHeight = with(LocalDensity.current) { (FOOTER_HEIGHT.roundToPx() - PAGE_INSET.roundToPx()).toDp() }
    Row(
        Modifier.fillMaxWidth().height(barHeight).drawBehind {
            drawLine(theme.borderColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1f)
        }.padding(start = 24.dp, end = 24.dp, top = barHeight - (BAR_HEIGHT - BAR_TOP)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (track != null) {
                Cover(track.art, 40.dp, Glyphs.NOTE)
                Column(Modifier.weight(1f, fill = false)) {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(status() ?: track.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val liked = Likes.ids.contains(track.id)
                    GlyphButton(if (liked) Glyphs.HEART_FILLED else Glyphs.HEART, if (liked) "Remove from Liked Songs" else "Add to Liked Songs", liked) { Likes.toggle(track) }
                    val disliked = Dislikes.ids.contains(track.id)
                    GlyphButton(Glyphs.DISLIKE, if (disliked) "Remove dislike" else "Dislike", disliked) { dislike(track) }
                }
            } else {
                IdleStatus()
            }
        }
        // The transport takes the middle in proportion to the window, up to 420 dp, instead of a fixed width that clips on a small one.
        Box(Modifier.weight(1.6f).fillMaxHeight(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                // Balances the repeat button, so play sits over the middle of the seek bar.
                Spacer(Modifier.size(TRANSPORT))
                SkipButton(Glyphs.PREVIOUS, "Previous", -1.0) { CuePlayer.previous() }
                PlayButton(CuePlayer.sounding, TRANSPORT) { CuePlayer.toggle() }
                SkipButton(Glyphs.NEXT, "Next", 1.0) { CuePlayer.next() }
                CuePlayer.repeatRevision
                val repeatLabel = when (CueConfig.repeat) {
                    REPEAT_OFF -> "Repeat off"
                    REPEAT_ONE -> "Repeat one"
                    else -> "Repeat all"
                }
                GlyphButton(if (CueConfig.repeat == REPEAT_ONE) Glyphs.REPEAT_ONE else Glyphs.REPEAT, repeatLabel, CueConfig.repeat != REPEAT_OFF, TRANSPORT) { CuePlayer.cycleRepeat() }
            }
            Progress(track)
        }
        }
        val compact = remember { mutableStateOf(false) }
        Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            // Leads the row so the spare room sits left of the buttons, not inside their spacing.
            if (compact.value) Spacer(Modifier.weight(1f).volumeRoom(compact))
            if (CuePlayer.fromLibrary) TextButton("Back to game music", { Undo.act("Back to game music") { CuePlayer.returnToGame() } }, size = ControlSize.Compact)
            GlyphButton(Glyphs.QUEUE, if (MusicPage.queueOpen) "Hide queue" else "Show queue", MusicPage.queueOpen) {
                MusicPage.queueOpen = !MusicPage.queueOpen
                if (MusicPage.queueOpen) MusicPage.devicesOpen = false
                MusicPage.savePrefs()
            }
            if (Devices.supported) {
                GlyphButton(Glyphs.CONNECT, if (MusicPage.devicesOpen) "Hide output devices" else "Output device", MusicPage.devicesOpen) {
                    MusicPage.devicesOpen = !MusicPage.devicesOpen
                    if (MusicPage.devicesOpen) MusicPage.queueOpen = false
                    MusicPage.savePrefs()
                }
            }
            Volume(compact)
        }
    }
}

@Composable
private fun IdleStatus() {
    MusicPage.clock.intValue
    Text(status() ?: Scheduling.waitingSeconds?.let { "Next song in ${time(it.toDouble())}" } ?: "Waiting for Minecraft music", color = OneConfigTheme.current.textColorSecondary)
}

@Composable
private fun RowScope.Volume(compact: MutableState<Boolean>) {
    MusicPage.clock.intValue
    var dragging by remember { mutableStateOf<Float?>(null) }
    val muted = CuePlayer.muted
    val speaker = if (muted) Glyphs.SPEAKER_MUTED else Glyphs.SPEAKER
    val mute = if (muted) "Unmute" else "Mute"
    val slider = @Composable { modifier: Modifier ->
        Slider(
            value = dragging ?: CuePlayer.volumeTarget?.toFloat() ?: musicVolume(),
            onValueChange = {
                dragging = it
                CuePlayer.glideVolume(it.toDouble())
            },
            onValueChangeFinished = {
                dragging?.let { CuePlayer.glideVolume(it.toDouble(), save = true) }
                dragging = null
            },
            modifier = modifier,
            size = ControlSize.Compact,
            contentDescription = "Music volume",
            sound = null,
        )
    }
    if (!compact.value) {
        GlyphButton(speaker, mute, false) { CuePlayer.toggleMute() }
        slider(Modifier.weight(1f).widthIn(max = 120.dp).volumeRoom(compact))
        return
    }
    // The gap lifts the panel clear of the bar's top divider.
    AnchoredPopupButton(GlyphPainter(speaker, Color.White), "Volume", placement = Placement.AboveCenter, gap = 24.dp) {
        // An outer width wins over the menu's 170dp minimum, so the panel hugs the slider.
        MenuSurface(Modifier.width(40.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // The knob hangs past the track end by its radius, so the top needs the extra room.
                slider(Modifier.padding(top = 12.dp, bottom = 2.dp).height(120.dp).vertical())
                GlyphButton(speaker, mute, false) { CuePlayer.toggleMute() }
            }
        }
    }
}

/** Flips to the compact volume below 80dp of room; the gap up to 88dp stops it flipping back and forth at the edge. */
@Composable
private fun Modifier.volumeRoom(compact: MutableState<Boolean>): Modifier {
    val density = LocalDensity.current
    return onSizeChanged {
        val w = with(density) { it.width.toDp() }
        if (compact.value) { if (w >= 88.dp) compact.value = false } else if (w < 80.dp) compact.value = true
    }
}

/** Lays the child out turned a quarter-turn, so a horizontal slider stands upright. */
private fun Modifier.vertical() = layout { m, c ->
    val p = m.measure(Constraints(minWidth = c.minHeight, maxWidth = c.maxHeight, minHeight = c.minWidth, maxHeight = c.maxWidth))
    layout(p.height, p.width) { p.placeWithLayer((p.height - p.width) / 2, (p.width - p.height) / 2) { rotationZ = -90f } }
}

@Composable
private fun Progress(track: Track?) {
    MusicPage.clock.intValue
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val length = track?.seconds?.takeIf { !it.isNaN() } ?: 0.0
    val shown = if (dragging) dragValue else CuePlayer.position.toFloat()
    Row(Modifier.height(PROGRESS), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(TIME_WIDTH.dp), contentAlignment = Alignment.CenterEnd) { Timestamp(shown.toDouble()) }
                SeekBar(
                    value = shown,
                    length = length.toFloat(),
                    onDrag = {
                        dragging = true
                        dragValue = it
                    },
                    onDone = {
                        if (dragging) CuePlayer.seek(dragValue.toDouble())
                        dragging = false
                    },
                    modifier = Modifier.weight(1f),
                    loop = track?.let { TrackSettings.loop(it) },
                    onLoop = { track?.let { t -> TrackSettings.setLoop(t, it) } },
                )
                Box(Modifier.width(TIME_WIDTH.dp), contentAlignment = Alignment.CenterStart) { Timestamp(length) }
    }
}

private fun status(): String? = when {
    CuePlayer.Hold.RELOAD in CuePlayer.held -> "Reloading resources…"
    CuePlayer.Hold.AMBIENCE in CuePlayer.held && CuePlayer.playing -> "Paused for menu sounds"
    CuePlayer.Hold.MEDIA in CuePlayer.held && CuePlayer.playing -> "Paused while other audio plays"
    CuePlayer.Hold.FOCUS in CuePlayer.held && CuePlayer.playing -> "Paused while Minecraft is in the background"
    CuePlayer.Hold.DEVICE_LOST in CuePlayer.held && CuePlayer.playing -> "Paused, output device disconnected"
    else -> null
}

internal fun dislike(track: Track) {
    if (!Dislikes.has(track)) {
        MusicPage.dialog = Dialog.ConfirmDislike(track)
        return
    }
    Dislikes.toggle(track)
}

internal fun confirmDislike(track: Track) {
    if (Dislikes.toggle(track)) CuePlayer.refreshGame()
}

/** A thin row between two songs that shows how they hand over and opens the mix editor. */
@Composable
internal fun MixChip(context: String, from: Track, to: Track) {
    if (!Transitions.enabled || from == to) return
    Transitions.revision
    Analysis.revision
    val theme = OneConfigTheme.current
    val t = Transitions.resolve(context, from, to)
    val open = {
        MusicPage.queueOpen = true
        MusicPage.go(Detail.Mix(context, from, to))
    }
    Row(
        Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = open).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(GlyphPainter(Glyphs.MIX, theme.textColorSecondary), null, Modifier.size(12.dp))
        Text("Transition · ${t.preset.label} · ${transitionLength(t.bars, from)}", Modifier.weight(1f), color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
        TextButton("Edit", open, size = ControlSize.Compact)
    }
}

@Composable
internal fun QueuePanel() {
    MusicPage.clock.intValue
    CuePlayer.repeatRevision
    CuePlayer.planRevision
    Dislikes.ids.size
    val theme = OneConfigTheme.current
    val list = rememberLazyListState()
    val now = CuePlayer.nowPlaying
    val upcoming = CuePlayer.upcoming()
    val game = CuePlayer.gameUpcoming()
    val queued = upcoming.filter { it.queued != null }
    val fromList = upcoming.filter { it.queued == null }
    val shownList = fromList.take(QUEUE_LIST_LIMIT)
    val reorder = quietReorder { from, to -> CuePlayer.moveQueued(from, to) }
    val reorderList = quietReorder { from, to ->
        val a = shownList.getOrNull(from)?.listIndex
        val b = shownList.getOrNull(to)?.listIndex
        if (a != null && b != null) CuePlayer.moveListItem(a, b)
    }
    val reorderGame = quietReorder { from, to -> CuePlayer.moveGameTrack(from, to) }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 12.dp, end = 12.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Queue", Modifier.weight(1f), style = OneConfigTheme.typography.titleSmall)
            if (queued.isNotEmpty() || (fromList.isNotEmpty() && CuePlayer.listKey != CuePlayer.GAME)) TextButton("Clear", { Undo.act("Queue cleared") { CuePlayer.clearQueue() } })
            GlyphButton(Glyphs.CLOSE, "Hide queue", false) {
                MusicPage.queueOpen = false
                MusicPage.savePrefs()
            }
        }
        if (now == null && upcoming.isEmpty() && game.isEmpty()) {
            EmptyState("Queue is empty", icon = "info")
            return@Column
        }
        ScrollContainer(list, Modifier.weight(1f), scrollbar = false) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                if (now != null) {
                    item(key = "now:h") { Label("Now playing") }
                    item(key = "now") { QueueRow(now, true, null, null, null) }
                    upcoming.firstOrNull()?.let { next -> item(key = "mix:now") { MixChip(CuePlayer.transitionContext(next.track), now, next.track) } }
                }
                if (queued.isNotEmpty()) {
                    item(key = "q:h") { Label("Next in queue") }
                    for ((i, item) in queued.withIndex()) {
                        item(key = "q:${item.queued!!.key}") {
                            val following = queued.getOrNull(i + 1)?.track ?: fromList.firstOrNull()?.track
                            // The mix row lives inside the item, or the gap between rows is dead space for a drag.
                            Box(Modifier.reorderItem(reorder, item.queued.key, i, false)) {
                                Column {
                                    QueueRow(item.track, false, item.queued, Modifier.reorderHandle(reorder, item.queued.key)) { CuePlayer.playQueued(item.queued) }
                                    if (following != null) MixChip(CuePlayer.transitionContext(following), item.track, following)
                                }
                            }
                        }
                    }
                }
                if (CueConfig.repeat == REPEAT_ONE && now != null) {
                    item(key = "r:one") { Label("Repeating this song") }
                }
                if (shownList.isNotEmpty() && CuePlayer.listKey != CuePlayer.GAME) {
                    item(key = "l:h") { Label("Next from ${listTitle()}") }
                    val listKeys = uniqueKeys("l:", shownList.map { it.track.id })
                    for ((i, item) in shownList.withIndex()) {
                        val key = listKeys[i]
                        item(key = key) {
                            Box(Modifier.reorderItem(reorderList, key, i, false)) {
                                Column {
                                    QueueRow(item.track, false, null, Modifier.reorderHandle(reorderList, key)) { CuePlayer.playListIndex(item.listIndex) }
                                    shownList.getOrNull(i + 1)?.let { following -> MixChip(CuePlayer.listKey ?: Transitions.CONTEXT_QUEUE, item.track, following.track) }
                                }
                            }
                        }
                    }
                    if (fromList.size > shownList.size) item(key = "l:more") { More() }
                }
                if (game.isNotEmpty()) {
                    item(key = "g:h") { Label("Next from game music") }
                    val gameKeys = uniqueKeys("g:", game.map { it.id })
                    for ((i, track) in game.withIndex()) {
                        val key = gameKeys[i]
                        item(key = key) {
                            Box(Modifier.reorderItem(reorderGame, key, i, false)) {
                                QueueRow(track, false, null, Modifier.reorderHandle(reorderGame, key)) { CuePlayer.playGameTrack(i) }
                            }
                        }
                    }
                    item(key = "g:more") { More() }
                }
            }
        }
    }
}

private const val QUEUE_LIST_LIMIT = 10

@Composable
private fun quietReorder(onMove: (Int, Int) -> Unit): ReorderState =
    rememberReorderState(Orientation.Vertical, { from, to ->
        onMove(from, to)
        playUiSound(UiSound.SliderTick)
    }, null, null)

private fun uniqueKeys(prefix: String, ids: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return ids.map { id ->
        val n = seen.merge(id, 1, Int::plus)!!
        "$prefix$id#$n"
    }
}

@Composable
private fun More() {
    Text("…", Modifier.padding(start = 8.dp, top = 2.dp, bottom = 12.dp), color = OneConfigTheme.current.textColorSecondary)
}

private fun listTitle(): String {
    val key = CuePlayer.listKey ?: return "library"
    return MusicPage.allCollections().firstOrNull { it.key == key }?.title ?: when (key) {
        CuePlayer.ALL -> "all songs"
        CuePlayer.SEARCH -> "search results"
        CuePlayer.GAME -> "game music"
        else -> "library"
    }
}

@Composable
private fun Label(text: String) {
    Text(text, Modifier.padding(top = 12.dp, bottom = 6.dp, start = 4.dp), color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.small)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(track: Track, current: Boolean, item: CuePlayer.QueueItem?, handle: Modifier?, onPlay: (() -> Unit)?) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp))
            .then(if (onPlay != null) Modifier.combinedClickable(onClick = {}, onDoubleClick = onPlay) else Modifier)
            .contextMenu(entries = {
                val rest = trackMenu(track, null, 0).drop(2)
                if (item != null) listOf<MenuEntry>(MenuAction("Remove from queue", { Undo.act("Removed from queue") { CuePlayer.removeQueued(item) } }), MenuSeparator) + rest else rest
            })
            .then(handle ?: Modifier)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Cover(track.art, 40.dp, Glyphs.NOTE)
        Column(Modifier.weight(1f)) {
            Text(track.title, color = if (current) OneConfigTheme.accent else theme.textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item != null) {
            GlyphButton(Glyphs.CLOSE, "Remove from queue", false) { Undo.act("Removed from queue") { CuePlayer.removeQueued(item) } }
        }
    }
}

@Composable
private fun SeekBar(value: Float, length: Float, onDrag: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier, loop: TrackSettings.Loop? = null, onLoop: (TrackSettings.Loop) -> Unit = {}) {
    val theme = OneConfigTheme.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var held by remember { mutableStateOf(false) }
    val active = length > 0
    val fraction = if (active) (value / length).coerceIn(0f, 1f) else 0f
    val thumb = animateFloatAsState(if (active && (hovered || held)) 1f else 0f, label = "seekThumb")
    val shape = theme.circleShape
    var widthPx by remember { mutableIntStateOf(0) }
    // A loop handle being dragged shows where it will land; the loop changes when it is let go.
    var loopDrag by remember { mutableStateOf<TrackSettings.Loop?>(null) }
    val savedLoop by rememberUpdatedState(loop)
    val shownLoop = loopDrag ?: loop
    Box(
        modifier.height(PROGRESS).onSizeChanged { widthPx = it.width }.hoverable(source).semantics { contentDescription = "Seek" }.pointerInput(active, length) {
            if (!active) return@pointerInput
            fun at(x: Float) = (x / size.width).coerceIn(0f, 1f) * length
            awaitEachGesture {
                val down = awaitFirstDown()
                val saved = savedLoop
                val grab = LOOP_GRAB.dp.toPx()
                val handle = when {
                    saved == null -> 0
                    abs(down.position.x - saved.start / length * size.width) <= grab && abs(down.position.x - saved.end / length * size.width) > grab -> 1
                    abs(down.position.x - saved.end / length * size.width) <= grab -> 2
                    else -> 0
                }
                if (handle != 0 && saved != null) {
                    down.consume()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        val t = at(change.position.x).toDouble()
                        loopDrag = if (handle == 1) saved.copy(start = t.coerceIn(0.0, saved.end - LOOP_GAP)) else saved.copy(end = t.coerceIn(saved.start + LOOP_GAP, length.toDouble()))
                        change.consume()
                    }
                    loopDrag?.let(onLoop)
                    loopDrag = null
                    return@awaitEachGesture
                }
                held = true
                onDrag(at(down.position.x))
                down.consume()
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) break
                    onDrag(at(change.position.x))
                    change.consume()
                }
                held = false
                onDone()
            }
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(SEEK_TRACK).clip(shape).background(theme.componentBackground))
        if (shownLoop != null && active) {
            val from = (shownLoop.start / length).toFloat().coerceIn(0f, 1f)
            val to = (shownLoop.end / length).toFloat().coerceIn(0f, 1f)
            Box(
                Modifier.offset { IntOffset((widthPx * from).roundToInt(), 0) }.width(with(LocalDensity.current) { (widthPx * (to - from)).toDp() })
                    .height(SEEK_TRACK).background(OneConfigTheme.accent.copy(alpha = 0.45f)),
            )
        }
        Box(Modifier.fillMaxWidth(fraction).height(SEEK_TRACK).clip(shape).background(if (hovered || held) theme.accentBrush else SolidColor(theme.textColor)))
        if (shownLoop != null && active) {
            for (at in listOf(shownLoop.start, shownLoop.end)) {
                Box(
                    Modifier.offset { IntOffset((widthPx * (at / length).toFloat().coerceIn(0f, 1f) - LOOP_TICK.dp.toPx() / 2).roundToInt(), 0) }
                        .size(LOOP_TICK.dp, LOOP_TICK_HEIGHT.dp).background(OneConfigTheme.accent, RoundedCornerShape(1.dp)),
                )
            }
        }
        Box(
            Modifier.fillMaxWidth().wrapContentWidth(Alignment.Start).offset { IntOffset(((widthPx - SEEK_THUMB.toPx()) * fraction).roundToInt(), 0) }.size(SEEK_THUMB).graphicsLayer {
                alpha = thumb.value
                scaleX = 0.5f + thumb.value / 2f
                scaleY = 0.5f + thumb.value / 2f
            }.background(theme.controlThumbColor, shape),
        )
    }
}

private const val LOOP_GRAB = 6
private const val LOOP_GAP = 1.0
private const val LOOP_TICK = 3
private const val LOOP_TICK_HEIGHT = 12
private val SEEK_TRACK = 4.dp
private val SEEK_THUMB = 12.dp

/** Click skips; holding it winds through the song instead. */
@Composable
private fun SkipButton(glyph: Glyph, label: String, direction: Double, onClick: () -> Unit) {
    var held by remember { mutableStateOf(false) }
    Box(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                held = false
                if (withTimeoutOrNull(HOLD_MILLIS) { waitForUpOrCancellation(PointerEventPass.Initial); true } == true) return@awaitEachGesture
                held = true
                do {
                    CuePlayer.seek(CuePlayer.position + direction * WIND_SECONDS)
                } while (withTimeoutOrNull(WIND_MILLIS) { waitForUpOrCancellation(PointerEventPass.Initial); true } != true)
            }
        },
    ) {
        GlyphButton(glyph, label, false, TRANSPORT) { if (!held) onClick() }
    }
}

private const val HOLD_MILLIS = 400L
private const val WIND_MILLIS = 150L
private const val WIND_SECONDS = 3.0
