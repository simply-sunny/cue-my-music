@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.*
import androidx.compose.foundation.gestures.*
import org.polyfrost.oneconfig.api.ui.v1.components.*
import androidx.compose.foundation.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import androidx.compose.runtime.*
import androidx.compose.foundation.interaction.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.*
import androidx.compose.ui.graphics.*
import androidx.compose.foundation.layout.*
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.library.*
import mix.cuemymusic.client.player.*
import mix.cuemymusic.client.rave.*
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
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
    val barHeight = with(LocalDensity.current) { (FOOTER_HEIGHT.roundToPx() - PAGE_INSET.roundToPx()).toDp() }
    Row(
        Modifier.fillMaxWidth().height(barHeight).drawBehind {
            drawLine(theme.borderColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1f)
        }.padding(start = 24.dp, end = 24.dp, top = barHeight - (BAR_HEIGHT - BAR_TOP)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (track != null) {
                val openAlbum = { MusicPage.go(Detail.Open(albumFor(track) ?: Collection.Artist(track.primaryArtist))) }
                val openArtist = { MusicPage.go(Detail.Open(Collection.Artist(track.primaryArtist))) }
                Cover(track.art, 40.dp, Glyphs.NOTE, Modifier.clickable(onClick = openAlbum))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(track.title, Modifier.clickable(onClick = openAlbum), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(status() ?: track.artist, Modifier.clickable(onClick = openArtist), color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        Box(Modifier.weight(1.6f).fillMaxHeight(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                CuePlayer.shuffleRevision
                val controls = RaveManager.canControlPlayback
                val shuffle = CueConfig.shuffle && !RaveManager.active
                Box(Modifier.dimmed(RaveManager.active)) {
                    GlyphButton(Glyphs.SHUFFLE, if (RaveManager.active) "No shuffle in a Rave" else if (shuffle) "Shuffle on" else "Shuffle off", shuffle, TRANSPORT) { CuePlayer.toggleShuffle() }
                }
                Box(Modifier.dimmed(!controls)) { SkipButton(Glyphs.PREVIOUS, if (controls) "Previous" else HOST_ONLY, -1.0) { CuePlayer.previous() } }
                PlayButton(CuePlayer.sounding, TRANSPORT, enabled = controls) { CuePlayer.toggle() }
                Box(Modifier.dimmed(!controls)) { SkipButton(Glyphs.NEXT, if (controls) "Next" else HOST_ONLY, 1.0) { CuePlayer.next() } }
                CuePlayer.repeatRevision
                val repeat = if (RaveManager.active) RaveManager.sharedRepeat else CueConfig.repeat
                val repeatLabel = when {
                    !RaveManager.canChangeRepeat -> HOST_ONLY
                    repeat == REPEAT_OFF -> "Repeat off"
                    repeat == REPEAT_ONE -> "Repeat one"
                    else -> "Repeat all"
                }
                Box(Modifier.dimmed(!RaveManager.canChangeRepeat)) {
                    GlyphButton(if (repeat == REPEAT_ONE) Glyphs.REPEAT_ONE else Glyphs.REPEAT, repeatLabel, repeat != REPEAT_OFF, TRANSPORT) { CuePlayer.cycleRepeat() }
                }
            }
            Progress(track)
        }
        }
        val compact = remember { mutableStateOf(false) }
        Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            if (compact.value) Spacer(Modifier.weight(1f).volumeRoom(compact))
            if (CuePlayer.fromLibrary && !RaveManager.active) TextButton("Back to game music", { Undo.act("Back to game music") { CuePlayer.returnToGame() } }, size = ControlSize.Compact)
            GlyphButton(Glyphs.QUEUE, if (MusicPage.queueOpen) "Hide queue" else "Show queue", MusicPage.queueOpen) {
                MusicPage.queueOpen = !MusicPage.queueOpen
                MusicPage.raveOpen = false
                MusicPage.savePrefs()
            }
            if (RaveManager.polyPlusAvailable) {
                val label = when {
                    MusicPage.raveOpen -> "Hide Rave"
                    RaveManager.active -> "${RaveManager.hostName}'s Rave"
                    RaveManager.pendingInvite != null -> "Join Rave"
                    else -> "Rave"
                }
                GlyphButton(Glyphs.CONNECT, label, MusicPage.raveOpen || RaveManager.active || RaveManager.pendingInvite != null) { MusicPage.toggleRave() }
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
    AnchoredPopupButton(GlyphPainter(speaker, Color.White), "Volume", placement = Placement.AboveCenter, gap = 24.dp) {
        MenuSurface(Modifier.width(40.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                slider(Modifier.padding(vertical = 12.dp).height(120.dp).vertical())
            }
        }
    }
}

@Composable
private fun Modifier.volumeRoom(compact: MutableState<Boolean>): Modifier {
    val density = LocalDensity.current
    return onSizeChanged {
        val w = with(density) { it.width.toDp() }
        if (compact.value) { if (w >= 88.dp) compact.value = false } else if (w < 80.dp) compact.value = true
    }
}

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
                    loop = track?.takeIf { !RaveManager.active }?.let { TrackSettings.loop(it) },
                    onLoop = { track?.let { t -> TrackSettings.setLoop(t, it) } },
                )
                Box(Modifier.width(TIME_WIDTH.dp), contentAlignment = Alignment.CenterStart) { Timestamp(length) }
    }
}

private const val HOST_ONLY = "Only the host can change this"

private fun Modifier.dimmed(dim: Boolean) = if (dim) alpha(0.4f) else this

private fun status(): String? = when {
    CuePlayer.Hold.RELOAD in CuePlayer.held -> "Reloading resources…"
    CuePlayer.Hold.AMBIENCE in CuePlayer.held && CuePlayer.playing -> "Paused for menu sounds"
    CuePlayer.Hold.MEDIA in CuePlayer.held && CuePlayer.playing -> "Paused while other audio plays"
    CuePlayer.Hold.FOCUS in CuePlayer.held && CuePlayer.playing -> "Paused while in background"
    CuePlayer.Hold.EXPORT in CuePlayer.held && CuePlayer.playing -> "Paused while Keyframe exports"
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

@Composable
internal fun QueuePanel() {
    if (RaveManager.active) {
        RaveQueuePanel()
        return
    }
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
                }
                if (queued.isNotEmpty()) {
                    item(key = "q:h") { Label("Next in queue") }
                    for ((i, item) in queued.withIndex()) {
                        item(key = "q:${item.queued!!.key}") {
                            Box(Modifier.reorderItem(reorder, item.queued.key, i, false)) {
                                QueueRow(item.track, false, item.queued, Modifier.reorderHandle(reorder, item.queued.key)) { CuePlayer.playQueued(item.queued) }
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
                                QueueRow(item.track, false, null, Modifier.reorderHandle(reorderList, key)) { CuePlayer.playListIndex(item.listIndex) }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RaveQueuePanel() {
    val theme = OneConfigTheme.current
    val list = rememberLazyListState()
    val now = RaveManager.currentEntry
    val entries = RaveManager.sharedQueue
    var editMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var anchorIndex by remember { mutableIntStateOf(-1) }
    val reorder = quietReorder { from, to -> RaveManager.submitReorder(from, to) }

    Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 12.dp, end = 12.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val header = if (editMode) "Edit queue (${selectedIds.size})" else "Shared Queue"
            Text(header, Modifier.weight(1f), style = OneConfigTheme.typography.titleSmall)
            if (editMode) {
                val permittedSelected = entries.filter { it.entryId in selectedIds && RaveManager.canDeleteEntry(it) }.map { it.entryId }
                if (permittedSelected.isNotEmpty()) {
                    TextButton("Remove (${permittedSelected.size})", {
                        RaveManager.submitRemove(permittedSelected)
                        selectedIds = emptySet()
                        anchorIndex = -1
                    })
                }
                TextButton("Done", {
                    editMode = false
                    selectedIds = emptySet()
                    anchorIndex = -1
                })
            } else if (entries.isNotEmpty()) {
                TextButton("Edit", { editMode = true })
            }
            GlyphButton(Glyphs.CLOSE, "Hide queue", false) {
                MusicPage.queueOpen = false
                MusicPage.savePrefs()
            }
        }
        if (now == null && entries.isEmpty()) {
            EmptyState("Shared queue is empty", icon = "info")
            return@Column
        }
        ScrollContainer(list, Modifier.weight(1f), scrollbar = false) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                if (now != null) {
                    item(key = "rnow:h") { Label("Now playing") }
                    item(key = "rnow") {
                        RaveQueueRow(now, current = true, handle = null, selected = false, editMode = false, onSelect = {}, onPlay = null)
                    }
                }
                if (entries.isNotEmpty()) {
                    item(key = "rq:h") { Label("Next in queue") }
                    for ((i, entry) in entries.withIndex()) {
                        val selected = editMode && entry.entryId in selectedIds
                        item(key = "rq:${entry.entryId}") {
                            Box(Modifier.reorderItem(reorder, entry.entryId, i, false)) {
                                RaveQueueRow(
                                    entry = entry,
                                    current = false,
                                    handle = if (!editMode && RaveManager.canReorderQueue) Modifier.reorderHandle(reorder, entry.entryId) else null,
                                    selected = selected,
                                    editMode = editMode,
                                    onSelect = {
                                        val ids = entries.map { it.entryId }
                                        when {
                                            shiftDown() && anchorIndex >= 0 -> {
                                                val lo = minOf(anchorIndex, i).coerceAtLeast(0)
                                                val hi = maxOf(anchorIndex, i).coerceAtMost(ids.lastIndex)
                                                selectedIds = (lo..hi).map { ids[it] }.toSet()
                                            }
                                            else -> {
                                                selectedIds = if (entry.entryId in selectedIds) selectedIds - entry.entryId else selectedIds + entry.entryId
                                                anchorIndex = i
                                            }
                                        }
                                    },
                                    onPlay = {
                                        if (!editMode && RaveManager.canControlPlayback) {
                                            RaveManager.submitPlayEntry(entry.entryId)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RaveQueueRow(
    entry: RaveEntry,
    current: Boolean,
    handle: Modifier?,
    selected: Boolean,
    editMode: Boolean,
    onSelect: () -> Unit,
    onPlay: (() -> Unit)?,
) {
    val theme = OneConfigTheme.current
    val canDelete = RaveManager.canDeleteEntry(entry)
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp))
            .then(if (selected) Modifier.background(theme.componentBackground) else Modifier)
            .then(
                when {
                    editMode -> Modifier.clickable(onClick = onSelect)
                    onPlay != null -> Modifier.combinedClickable(onClick = {}, onDoubleClick = onPlay)
                    else -> Modifier
                },
            )
            .then(handle ?: Modifier)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (editMode) {
            Text(if (selected) "✓" else "○", color = if (selected) OneConfigTheme.accent else theme.textColorSecondary)
        }
        Cover(parseId(entry.trackId)?.let(MusicLibrary::get)?.art ?: Art.NONE, 40.dp, Glyphs.NOTE)
        Column(Modifier.weight(1f)) {
            Text(entry.title, color = if (current) OneConfigTheme.accent else theme.textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (entry.contributorUuid != null) {
            SkinHead(entry.contributorUuid, entry.contributorName, size = 20.dp)
        }
        if (!current && !editMode && canDelete) {
            GlyphButton(Glyphs.CLOSE, "Remove from queue", false) { RaveManager.submitRemove(listOf(entry.entryId)) }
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
