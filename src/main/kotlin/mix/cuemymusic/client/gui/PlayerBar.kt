@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.gestures.Orientation
import org.polyfrost.oneconfig.api.ui.v1.components.ReorderState
import org.polyfrost.oneconfig.api.ui.v1.components.UiSound
import org.polyfrost.oneconfig.api.ui.v1.components.playUiSound
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.library.musicVolume
import mix.cuemymusic.client.library.setMusicVolume
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Devices
import mix.cuemymusic.client.player.Scheduling
import mix.cuemymusic.client.rave.RaveEntry
import mix.cuemymusic.client.rave.RaveManager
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
        Column(Modifier.width(420.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterVertically)) {
            val playbackAllowed = RaveManager.canControlPlayback
            val repeatAllowed = RaveManager.canChangeRepeat
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.graphicsLayer { alpha = if (playbackAllowed) 1f else 0.4f }) {
                    GlyphButton(Glyphs.PREVIOUS, if (playbackAllowed) "Previous" else "Host disabled playback controls", false, TRANSPORT) {
                        if (playbackAllowed) CuePlayer.previous()
                    }
                }
                Box(Modifier.graphicsLayer { alpha = if (playbackAllowed) 1f else 0.4f }) {
                    PlayButton(CuePlayer.isPlaying, TRANSPORT) {
                        if (playbackAllowed) CuePlayer.toggle()
                    }
                }
                Box(Modifier.graphicsLayer { alpha = if (playbackAllowed) 1f else 0.4f }) {
                    GlyphButton(Glyphs.NEXT, if (playbackAllowed) "Next" else "Host disabled playback controls", false, TRANSPORT) {
                        if (playbackAllowed) CuePlayer.next()
                    }
                }
                CuePlayer.repeatRevision
                val activeRepeat = if (RaveManager.active) RaveManager.sharedRepeat else CueConfig.repeat
                val repeatLabel = when {
                    !repeatAllowed -> "Host disabled repeat control"
                    activeRepeat == REPEAT_OFF -> "Repeat off"
                    activeRepeat == REPEAT_ONE -> "Repeat one"
                    else -> "Repeat all"
                }
                Box(Modifier.graphicsLayer { alpha = if (repeatAllowed) 1f else 0.4f }) {
                    GlyphButton(if (activeRepeat == REPEAT_ONE) Glyphs.REPEAT_ONE else Glyphs.REPEAT, repeatLabel, activeRepeat != REPEAT_OFF, TRANSPORT) {
                        if (repeatAllowed) CuePlayer.cycleRepeat()
                    }
                }
            }
            Progress(track)
        }
        Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(Glyphs.QUEUE, if (MusicPage.queueOpen) "Hide queue" else "Show queue", MusicPage.queueOpen) {
                MusicPage.queueOpen = !MusicPage.queueOpen
                if (MusicPage.queueOpen) MusicPage.devicesOpen = false
                MusicPage.savePrefs()
            }
            val connectActive = MusicPage.devicesOpen || RaveManager.active || RaveManager.pendingInvite != null
            val connectLabel = when {
                MusicPage.devicesOpen -> "Hide Connect"
                RaveManager.active -> "${RaveManager.hostName}'s Rave"
                RaveManager.pendingInvite != null -> "Join Rave"
                else -> "Connect"
            }
            GlyphButton(Glyphs.CONNECT, connectLabel, connectActive) {
                MusicPage.devicesOpen = !MusicPage.devicesOpen
                if (MusicPage.devicesOpen) MusicPage.queueOpen = false
                MusicPage.savePrefs()
            }
            Volume()
        }
    }
}

@Composable
private fun IdleStatus() {
    MusicPage.clock.intValue
    Text(status() ?: Scheduling.waitingSeconds?.let { "Next song in ${time(it.toDouble())}" } ?: "Nothing playing", color = OneConfigTheme.current.textColorSecondary)
}

@Composable
private fun Volume() {
    MusicPage.clock.intValue
    var dragging by remember { mutableStateOf<Float?>(null) }
    val muted = CuePlayer.muted
    GlyphButton(if (muted) Glyphs.SPEAKER_MUTED else Glyphs.SPEAKER, if (muted) "Unmute" else "Mute", false) { CuePlayer.toggleMute() }
    Slider(
        value = dragging ?: musicVolume(),
        onValueChange = {
            dragging = it
            setMusicVolume(it.toDouble())
        },
        onValueChangeFinished = {
            dragging = null
            mc.options.save()
        },
        modifier = Modifier.width(120.dp),
        size = ControlSize.Compact,
        contentDescription = "Music volume",
        sound = null,
    )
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
                )
                Box(Modifier.width(TIME_WIDTH.dp), contentAlignment = Alignment.CenterStart) { Timestamp(length) }
    }
}

private fun status(): String? = when {
    CuePlayer.Hold.RELOAD in CuePlayer.held -> "Reloading resources…"
    CuePlayer.Hold.AMBIENCE in CuePlayer.held && CuePlayer.playing -> "Paused for menu sounds"
    else -> null
}

internal fun dislike(track: Track) {
    val now = Dislikes.toggle(track)
    if (now) CuePlayer.refreshGame()
    if (now && !CueConfig.dislikeExplained) {
        CueConfig.dislikeExplained = true
        CueConfig.save()
        MusicPage.dialog = Dialog.DislikeInfo
    }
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
    var editMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf(emptySet<Long>()) }
    var anchorIndex by remember { mutableIntStateOf(-1) }
    if (queued.isEmpty() && editMode) {
        editMode = false
        selectedKeys = emptySet()
    }
    val reorder = quietReorder { from, to -> CuePlayer.moveQueued(from, to) }
    val reorderList = quietReorder { from, to ->
        val a = shownList.getOrNull(from)?.listIndex
        val b = shownList.getOrNull(to)?.listIndex
        if (a != null && b != null) CuePlayer.moveListItem(a, b)
    }
    val reorderGame = quietReorder { from, to -> CuePlayer.moveGameTrack(from, to) }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 12.dp, end = 12.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val header = if (editMode) "Edit queue (${selectedKeys.size})" else "Queue"
            Text(header, Modifier.weight(1f), style = OneConfigTheme.typography.titleSmall)
            if (editMode) {
                if (selectedKeys.isNotEmpty()) {
                    TextButton("Remove", {
                        val toRemove = queued.mapNotNull { it.queued }.filter { it.key in selectedKeys }
                        toRemove.forEach { CuePlayer.removeQueued(it) }
                        selectedKeys = emptySet()
                        anchorIndex = -1
                    })
                }
                TextButton("Done", {
                    editMode = false
                    selectedKeys = emptySet()
                    anchorIndex = -1
                })
            } else {
                if (queued.isNotEmpty()) {
                    TextButton("Edit", { editMode = true })
                    TextButton("Clear", { CuePlayer.clearQueue() })
                }
            }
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
                    item(key = "now") { QueueRow(now, true, null, null, onPlay = null) }
                }
                if (queued.isNotEmpty()) {
                    item(key = "q:h") { Label("Next in queue") }
                    for ((i, item) in queued.withIndex()) {
                        val qItem = item.queued!!
                        val selected = editMode && qItem.key in selectedKeys
                        item(key = "q:${qItem.key}") {
                            Box(Modifier.reorderItem(reorder, qItem.key, i, false)) {
                                QueueRow(
                                    track = item.track,
                                    current = false,
                                    item = if (editMode) null else qItem,
                                    handle = if (editMode) null else Modifier.reorderHandle(reorder, qItem.key),
                                    selected = selected,
                                    editMode = editMode,
                                    onSelect = {
                                        val keys = queued.map { it.queued!!.key }
                                        when {
                                            shiftDown() && anchorIndex >= 0 -> {
                                                val lo = minOf(anchorIndex, i).coerceAtLeast(0)
                                                val hi = maxOf(anchorIndex, i).coerceAtMost(keys.lastIndex)
                                                selectedKeys = (lo..hi).map { keys[it] }.toSet()
                                            }
                                            controlDown() -> {
                                                selectedKeys = if (qItem.key in selectedKeys) selectedKeys - qItem.key else selectedKeys + qItem.key
                                                anchorIndex = i
                                            }
                                            else -> {
                                                selectedKeys = if (qItem.key in selectedKeys) selectedKeys - qItem.key else selectedKeys + qItem.key
                                                anchorIndex = i
                                            }
                                        }
                                    },
                                    onPlay = { if (!editMode) CuePlayer.playQueued(qItem) },
                                )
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
                        item(key = "rq:${entry.entryId}#$i") {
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (editMode) {
            Text(if (selected) "✓" else "○", color = if (selected) OneConfigTheme.accent else theme.textColorSecondary)
        }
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
private fun QueueRow(
    track: Track,
    current: Boolean,
    item: CuePlayer.QueueItem?,
    handle: Modifier?,
    selected: Boolean = false,
    editMode: Boolean = false,
    onSelect: (() -> Unit)? = null,
    onPlay: (() -> Unit)? = null,
) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp))
            .then(if (selected) Modifier.background(theme.componentBackground) else Modifier)
            .then(
                when {
                    editMode && onSelect != null -> Modifier.clickable(onClick = onSelect)
                    onPlay != null -> Modifier.combinedClickable(onClick = {}, onDoubleClick = onPlay)
                    else -> Modifier
                },
            )
            .then(handle ?: Modifier)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (editMode && onSelect != null) {
            Text(if (selected) "✓" else "○", color = if (selected) OneConfigTheme.accent else theme.textColorSecondary)
        }
        Cover(track.art, 40.dp, Glyphs.NOTE)
        Column(Modifier.weight(1f)) {
            Text(track.title, color = if (current) OneConfigTheme.accent else theme.textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item != null) {
            GlyphButton(Glyphs.CLOSE, "Remove from queue", false) { CuePlayer.removeQueued(item) }
        }
    }
}

@Composable
private fun SeekBar(value: Float, length: Float, onDrag: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier) {
    val theme = OneConfigTheme.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var held by remember { mutableStateOf(false) }
    val active = length > 0
    val fraction = if (active) (value / length).coerceIn(0f, 1f) else 0f
    val thumb = animateFloatAsState(if (active && (hovered || held)) 1f else 0f, label = "seekThumb")
    val shape = theme.circleShape
    var widthPx by remember { mutableIntStateOf(0) }
    Box(
        modifier.height(PROGRESS).onSizeChanged { widthPx = it.width }.hoverable(source).semantics { contentDescription = "Seek" }.pointerInput(active, length) {
            if (!active) return@pointerInput
            fun at(x: Float) = (x / size.width).coerceIn(0f, 1f) * length
            awaitEachGesture {
                val down = awaitFirstDown()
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
        Box(Modifier.fillMaxWidth(fraction).height(SEEK_TRACK).clip(shape).background(if (hovered || held) theme.accentBrush else SolidColor(theme.textColor)))
        Box(
            Modifier.fillMaxWidth().wrapContentWidth(Alignment.Start).offset { IntOffset(((widthPx - SEEK_THUMB.toPx()) * fraction).roundToInt(), 0) }.size(SEEK_THUMB).graphicsLayer {
                alpha = thumb.value
                scaleX = 0.5f + thumb.value / 2f
                scaleY = 0.5f + thumb.value / 2f
            }.background(theme.controlThumbColor, shape),
        )
    }
}

private val SEEK_TRACK = 4.dp
private val SEEK_THUMB = 12.dp
