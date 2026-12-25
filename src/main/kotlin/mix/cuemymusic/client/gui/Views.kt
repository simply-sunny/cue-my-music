@file:OptIn(ExperimentalOneConfigUiApi::class, ExperimentalFoundationApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.animation.core.*
import mix.cuemymusic.client.library.*
import androidx.compose.foundation.*
import org.polyfrost.oneconfig.api.ui.v1.components.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.style.*
//? if < 1.21.10 {
/*import net.minecraft.client.gui.screens.Screen*/
//?}
import androidx.compose.ui.unit.*
import mix.cuemymusic.client.config.*
import kotlinx.coroutines.launch
import mix.cuemymusic.client.player.*
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.a11y.Motion
import org.polyfrost.oneconfig.api.ui.v1.page.PageText
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import kotlin.math.sin

private const val SEARCH_LIMIT = 8
private const val SEARCH_SONGS = 3
private const val FIND_LIMIT = 30

internal class Selection {
    var scope by mutableStateOf<ListKey?>(null)
    var picked by mutableStateOf<Set<Int>>(emptySet())
    var anchor by mutableIntStateOf(-1)

    fun reset(key: ListKey) {
        if (scope == key) return
        scope = key
        picked = emptySet()
        anchor = -1
    }

    fun click(index: Int, size: Int) {
        when {
            shiftDown() && anchor >= 0 && picked.isNotEmpty() -> picked = (minOf(anchor, index)..maxOf(anchor, index)).filter { it < size }.toSet()
            controlDown() -> {
                picked = if (index in picked) picked - index else picked + index
                anchor = index
            }
            else -> {
                picked = setOf(index)
                anchor = index
            }
        }
    }
}

internal val selection = Selection()

private enum class SortCol { TITLE, ALBUM, TIME }

@Composable
internal fun CollectionView(collection: Collection) {
    Playlists.all.size
    TrackSettings.revision
    Dislikes.ids.size
    val rawTracks = collection.tracks()
    var sortCol by remember(collection.key) { mutableStateOf<SortCol?>(null) }
    var sortAsc by remember(collection.key) { mutableStateOf(true) }
    var filter by remember(collection.key) { mutableStateOf("") }
    val pool = (collection as? Collection.Pool)?.pool
    val sortedRows = remember(rawTracks, filter, sortCol, sortAsc, pool) {
        val words = MusicPage.fold(filter).split(' ').filter { it.isNotEmpty() }
        val base = rawTracks.withIndex().filter { (_, track) ->
            words.isEmpty() || MusicPage.fold("${track.title} ${track.artist} ${track.album}").let { text -> words.all { it in text } }
        }
        when (sortCol) {
            null -> base
            SortCol.TITLE -> base.sortedWith(compareBy<IndexedValue<Track>, String>(String.CASE_INSENSITIVE_ORDER) { it.value.title }.let { if (sortAsc) it else it.reversed() })
            SortCol.ALBUM -> base.sortedWith(compareBy<IndexedValue<Track>, String>(String.CASE_INSENSITIVE_ORDER) {
                pool?.let { p -> Pools.visibleMembers(p).firstOrNull { m -> m.location == it.value.location }?.let(::provenance) } ?: it.value.album
            }.let { if (sortAsc) it else it.reversed() })
            SortCol.TIME -> base.sortedWith(compareBy<IndexedValue<Track>> { it.value.seconds }.let { if (sortAsc) it else it.reversed() })
        }
    }
    val tracks = remember(sortedRows) { sortedRows.map { it.value } }
    fun sortBy(col: SortCol) {
        selection.picked = emptySet()
        when {
            sortCol != col -> { sortCol = col; sortAsc = true }
            sortAsc -> sortAsc = false
            else -> { sortCol = null; sortAsc = true }
        }
    }
    fun originalPicked(): Set<Int> = selection.picked.mapNotNull { sortedRows.getOrNull(it)?.index }.toSet()
    selection.reset(collection.key)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val theme = OneConfigTheme.current
    val focus = remember { FocusRequester() }
    val playlist = (collection as? Collection.Playlist)?.playlist
    val hidden = pool?.let(Pools::hiddenMembers).orEmpty()
    var showHidden by remember(collection.key, CueConfig.poolPreset) { mutableStateOf(false) }
    val reorder = rememberReorderState { from, to -> playlist?.let { Playlists.move(it, from, to) } }
    fun reveal(row: Int, step: Int) {
        val above = if (showHidden && hidden.isNotEmpty()) hidden.size + 1 else 0
        val at = above + if (collection is Collection.Artist) byAlbum(tracks).flatMap { listOf(-1) + it.value.map { entry -> entry.index } }.indexOf(row) else row
        val info = list.layoutInfo
        val height = info.visibleItemsInfo.lastOrNull()?.size ?: return
        val shown = info.visibleItemsInfo.firstOrNull { it.index == at }
        // One row of slack, since the selection bar takes the bottom of the list on the first pick
        if (shown != null && shown.offset >= info.viewportStartOffset && shown.offset + shown.size + height <= info.viewportEndOffset) return
        val room = info.viewportEndOffset - info.viewportStartOffset
        scope.launch { list.scrollToItem(at, if (step > 0) height * 2 - room else 0) }
    }
    Column(
        Modifier.fillMaxSize().padding(start = 24.dp, top = 8.dp).focusRequester(focus).focusable().onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val command = event.isCtrlPressed || event.isMetaPressed
            when {
                command && event.key == Key.A -> {
                    selection.picked = tracks.indices.toSet()
                    selection.anchor = 0
                    true
                }
                event.key == Key.Escape && selection.picked.isNotEmpty() -> {
                    selection.picked = emptySet()
                    true
                }
                (event.key == Key.DirectionDown || event.key == Key.DirectionUp) && tracks.isNotEmpty() -> {
                    val step = if (event.key == Key.DirectionDown) 1 else -1
                    val from = selection.picked.let { if (it.isEmpty()) selection.anchor else if (step > 0) it.max() else it.min() }
                    val to = (from + step).coerceIn(0, tracks.lastIndex)
                    if (event.isShiftPressed && selection.anchor >= 0) {
                        selection.picked = (minOf(selection.anchor, to)..maxOf(selection.anchor, to)).toSet()
                    } else {
                        selection.picked = setOf(to)
                        selection.anchor = to
                    }
                    reveal(to, step)
                    true
                }
                event.key == Key.Enter && selection.picked.isNotEmpty() -> {
                    CuePlayer.play(collection.key, tracks, selection.picked.min())
                    true
                }
                (event.key == Key.Delete || event.key == Key.Backspace) && selection.picked.isNotEmpty() && collection.editable -> {
                    removeSelected(collection, tracks, originalPicked())
                    true
                }
                else -> false
            }
        },
    ) {
        Header(collection, tracks, if (rawTracks.size > FILTER_MIN) filter else null) {
            filter = it
            selection.picked = emptySet()
        }
        if (pool != null && Presets.active) {
            val label = Presets.label(CueConfig.poolPreset)
            val text = when {
                Pools.redirected(pool) -> label + ": plays " + Pools.effective(pool).title + " music here."
                rawTracks.isEmpty() -> label + ": no music plays here."
                hidden.isNotEmpty() -> label + ": " + hidden.size + (if (hidden.size == 1) " song hidden." else " songs hidden.")
                else -> null
            }
            if (text != null) Notice(Glyphs.WARNING, text) {
                if (hidden.isNotEmpty()) TextButton(if (showHidden) "Hide songs" else "Show songs", {
                    showHidden = !showHidden
                    list.requestScrollToItem(0)
                })
                TextButton("Change", { MusicPage.openSettings() })
            }
        }
        if (pool != null && Pools.isEdited(pool) && rawTracks.isEmpty() && !Presets.active) {
            Notice(Glyphs.WARNING, "No songs in this game playlist") {
                TextButton("Restore default songs", { MusicPage.dialog = Dialog.ResetPool(pool) })
            }
        }
        if (playlist != null) {
            val missing = Playlists.missing(playlist)
            if (missing > 0) Notice(Glyphs.WARNING, if (missing == 1) "1 song unavailable. Enable its resource pack or mod to play it." else "$missing songs unavailable. Enable their resource pack or mod to play them.") {}
        }
        if (rawTracks.isEmpty() && pool == null) {
            if (!collection.editable) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { when (collection) {
                    Collection.Liked -> EmptyState("Songs you like show up here", icon = "info", text = "Click the heart next to a song.")
                    Collection.Disliked -> EmptyState("Songs you dislike show up here", icon = "info", text = "Choose Dislike in a song's menu.")
                    else -> EmptyState("No songs", icon = "info")
                } }
            }
        } else {
            if (collection !is Collection.Artist && tracks.size > 1) {
                SortHeader(collection, sortCol, sortAsc, ::sortBy)
            }
            ScrollContainer(list, Modifier.weight(1f), scrollbar = false) {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(end = 12.dp)) {
                    if (showHidden && hidden.isNotEmpty()) {
                        item(key = "hidden:heading") {
                            Text("Hidden by ${Presets.label(CueConfig.poolPreset)}", Modifier.padding(start = 8.dp, top = 4.dp, bottom = 6.dp), style = OneConfigTheme.typography.titleSmall)
                        }
                        for (member in hidden) {
                            item(key = "hidden:${member.location}") {
                                val track = member.track
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(track?.title ?: member.location.path, Modifier.weight(1f), color = theme.textColorSecondary)
                                    if (track != null) Text(track.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
                                }
                            }
                        }
                    }
                    if (tracks.isEmpty() && rawTracks.isNotEmpty()) {
                        item(key = "none") { Text("No songs match \"$filter\"", Modifier.padding(8.dp), color = theme.textColorSecondary) }
                    }
                    if (collection is Collection.Artist) {
                        for ((album, entries) in byAlbum(tracks)) {
                            item(key = "album:$album") {
                                Text(album, Modifier.padding(top = 12.dp, bottom = 4.dp, start = 8.dp), style = OneConfigTheme.typography.titleSmall)
                            }
                            for (entry in entries) trackItem(collection, tracks, entry.index, entry.value, null, focus)
                        }
                    } else {
                        for ((index, track) in tracks.withIndex()) {
                            trackItem(collection, tracks, index, track, if (playlist != null && sortCol == null && filter.isBlank()) reorder else null, focus, sortedRows[index].index)
                        }
                    }
                    if (collection.editable) item(key = "find") { FindSongs(collection) }
                }
            }
        }
        if (rawTracks.isEmpty() && collection.editable && pool == null) FindSongs(collection)
        SelectionBar(selection.picked.size, { selection.picked = emptySet() }, Modifier.align(Alignment.CenterHorizontally).padding(end = 24.dp, bottom = 8.dp)) {
            val picked = selection.picked.sorted().mapNotNull { tracks.getOrNull(it) }
            TextButton("Play next", { playNext(picked, collection.key) })
            TextButton("Add to queue", { enqueue(picked, collection.key) })
            MoreButton(addToEntries(picked), size = ControlSize.Regular)
            if (collection.editable) TextButton("Remove", { removeSelected(collection, tracks, originalPicked()) })
        }
    }
}

private fun byAlbum(tracks: List<Track>) = tracks.withIndex().groupBy { it.value.album }

private fun removeSelected(collection: Collection, tracks: List<Track>, originalIndices: Set<Int>) {
    val picked = selection.picked
    when (collection) {
        is Collection.Playlist -> Undo.act("Removed ${originalIndices.size} from playlist") { Playlists.removeAll(collection.playlist, originalIndices) }
        is Collection.Pool -> removeFrom(collection.pool, picked.mapNotNull { tracks.getOrNull(it) })
        else -> return
    }
    selection.picked = emptySet()
}

@Composable
private fun SortHeader(collection: Collection, sortCol: SortCol?, sortAsc: Boolean, onSort: (SortCol) -> Unit) {
    val theme = OneConfigTheme.current
    val accent = OneConfigTheme.accent
    val roomy = !MusicPage.queueOpen
    val showAlbum = roomy && (collection is Collection.Pool || collection.kind() != "Album")
    fun label(base: String, col: SortCol): String = if (sortCol == col) "$base ${if (sortAsc) "↑" else "↓"}" else base
    fun color(col: SortCol) = if (sortCol == col) accent else theme.textColorSecondary
    val style = OneConfigTheme.typography.small
    Column(Modifier.fillMaxWidth().padding(end = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("#", Modifier.width(28.dp), textAlign = TextAlign.Center, color = theme.textColorSecondary, style = style)
            if (!MusicPage.compact) Spacer(Modifier.width(40.dp))
            Text(label("Title", SortCol.TITLE), Modifier.weight(1f).clickable { onSort(SortCol.TITLE) }, color = color(SortCol.TITLE), style = style, maxLines = 1)
            if (showAlbum) {
                val mid = if (collection is Collection.Pool) "Source" else "Album"
                Text(label(mid, SortCol.ALBUM), Modifier.weight(0.6f).clickable { onSort(SortCol.ALBUM) }, color = color(SortCol.ALBUM), style = style, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Spacer(Modifier.width(ACTION_COLUMN))
                Spacer(Modifier.width(ACTION_COLUMN))
                Text(label("Time", SortCol.TIME), Modifier.width(TIME_COLUMN).clickable { onSort(SortCol.TIME) }, textAlign = TextAlign.End, color = color(SortCol.TIME), style = style, maxLines = 1)
                Spacer(Modifier.width(ACTION_COLUMN))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(theme.borderColor.copy(alpha = theme.borderColor.alpha * 0.5f)))
    }
}

private fun LazyListScope.trackItem(
    collection: Collection,
    tracks: List<Track>,
    index: Int,
    track: Track,
    reorder: ReorderState?,
    focus: FocusRequester,
    removeIndex: Int = index,
) {
    val key = "${track.id}#${if (reorder != null) tracks.take(index).count { it.id == track.id } else index}"
    item(key = key) {
        val rowModifier = if (reorder != null) Modifier.reorderItem(reorder, key, index) else Modifier
        Box(rowModifier) {
            TrackRow(index, track, collection, tracks, reorder, key, removeIndex, focus)
        }
    }
}

private const val FILTER_MIN = 8
private val STACK_BELOW = 600.dp

@Composable
private fun Header(collection: Collection, tracks: List<Track>, filter: String?, onFilter: (String) -> Unit) {
    val theme = OneConfigTheme.current
    val playlist = (collection as? Collection.Playlist)?.playlist
    val pool = (collection as? Collection.Pool)?.pool
    val edit = { playlist?.let { MusicPage.dialog = Dialog.Details(it) } }
    BoxWithConstraints {
        val stacked = maxWidth < STACK_BELOW
        val actions: @Composable RowScope.() -> Unit = {
            if (filter != null) {
                TextField(filter, onFilter, if (stacked) Modifier.weight(1f).widthIn(max = 164.dp) else Modifier.width(164.dp), placeholder = "Filter", leadingIcon = "search")
            }
            if (pool != null && CueConfig.resumeMusic && CueConfig.resumePerPool) {
                Pools.revision
                TooltipBox("Picks up where this game playlist left off when you come back to it.") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Resume", color = theme.textColorSecondary)
                        Switch(Pools.resumes(pool), { Pools.setResume(pool, it) }, label = "Resume", stateLabel = false)
                    }
                }
            }
            val mine = CuePlayer.listKey == collection.key && CuePlayer.current != null
            if (tracks.size > 1) {
                CuePlayer.shuffleRevision
                Slot(ACTION_COLUMN) {
                    GlyphButton(Glyphs.SHUFFLE, "Shuffle play", CueConfig.shuffle && mine) {
                        CuePlayer.playShuffled(collection.key, tracks)
                    }
                }
            }
            Slot(ACTION_COLUMN) {
                PlayButton(mine && CuePlayer.sounding, 44.dp, enabled = tracks.isNotEmpty() || mine) {
                    if (mine) CuePlayer.toggle() else CuePlayer.playAll(collection.key, tracks)
                }
            }
            Slot(TIME_COLUMN) { MoreButton(collectionMenu(collection), size = ControlSize.Regular) }
            Slot(ACTION_COLUMN) {
                GlyphButton(if (MusicPage.compact) Glyphs.LIST else Glyphs.COMPACT, if (MusicPage.compact) "List view" else "Compact view", false) {
                    MusicPage.compact = !MusicPage.compact
                    MusicPage.savePrefs()
                }
            }
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (stacked) 12.dp else 20.dp)) {
                MusicPage.BackButton()
                Box(if (playlist != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable { edit() } else Modifier) {
                    Cover(collection.art(), if (stacked) 88.dp else 132.dp, collection.glyph())
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(collection.kind(), style = OneConfigTheme.typography.small, color = theme.textColorSecondary)
                    Text(
                        collection.title,
                        modifier = if (playlist != null) Modifier.clickable { edit() } else Modifier,
                        style = if (stacked) OneConfigTheme.typography.titleLarge else OneConfigTheme.typography.display,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    playlist?.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = theme.textColorSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    if (pool != null) Pools.place(pool)?.let { Text(it, style = OneConfigTheme.typography.small, color = theme.textColorSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(collection.byline(), style = OneConfigTheme.typography.small, color = theme.textColorSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!stacked) Row(Modifier.padding(end = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
            }
            if (stacked) Row(Modifier.fillMaxWidth().padding(top = 12.dp, end = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Notice(glyph: Glyph, text: String, action: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.fillMaxWidth().padding(end = 24.dp, bottom = 12.dp).clip(RoundedCornerShape(10.dp)).background(theme.componentBackground).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(GlyphPainter(glyph, theme.textColor), null, Modifier.size(18.dp))
        Text(text, Modifier.weight(1f))
        action()
    }
}

@Composable
private fun TrackRow(index: Int, track: Track, collection: Collection, tracks: List<Track>, reorder: ReorderState?, key: String, removeIndex: Int, focus: FocusRequester) {
    val theme = OneConfigTheme.current
    val current = CuePlayer.nowPlaying == track
    val playing = current && CuePlayer.sounding
    val picked = index in selection.picked
    val joinTop = picked && adjacentPicked(index, index - 1, collection, tracks)
    val joinBot = picked && adjacentPicked(index, index + 1, collection, tracks)
    val compact = MusicPage.compact
    val height: Dp = if (compact) 36.dp else 56.dp
    val accent = OneConfigTheme.accent
    val rowShape = RoundedCornerShape(
        topStart = if (joinTop) 0.dp else 8.dp,
        topEnd = if (joinTop) 0.dp else 8.dp,
        bottomEnd = if (joinBot) 0.dp else 8.dp,
        bottomStart = if (joinBot) 0.dp else 8.dp,
    )
    Row(
        Modifier.fillMaxWidth().height(height).clip(rowShape)
            .background(if (picked) accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable {
                focus.requestFocus()
                if (shiftDown() || controlDown()) {
                    selection.click(index, tracks.size)
                } else {
                    selection.picked = emptySet()
                    selection.anchor = index
                    CuePlayer.play(collection.key, tracks, index)
                }
            }
            .contextMenu(entries = { trackMenu(track, collection, removeIndex) })
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
            if (reorder != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(GlyphPainter(Glyphs.GRIP, theme.textColorSecondary), "Drag to reorder", Modifier.size(14.dp).reorderHandle(reorder, key))
                    TrackIndex(index, current, picked, playing)
                }
            } else {
                TrackIndex(index, current, picked, playing)
            }
        }
        if (!compact) Cover(track.art, 40.dp, Glyphs.NOTE)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(track.title, Modifier.weight(1f, fill = false), color = if (current) accent else if (Dislikes.has(track)) theme.textColorSecondary else theme.textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (Dislikes.has(track)) Image(GlyphPainter(Glyphs.DISLIKE, theme.textColorSecondary), "Disliked", Modifier.size(12.dp))
                if (TrackSettings.hasOverrides(track)) Image(GlyphPainter(Glyphs.SLIDERS, theme.textColorSecondary), "Custom audio settings", Modifier.size(12.dp))
            }
            if (!compact) Text(track.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val pool = (collection as? Collection.Pool)?.pool
        val roomy = !MusicPage.queueOpen
        if (pool != null && roomy) {
            val member = Pools.visibleMembers(pool).firstOrNull { it.location == track.location }
            Text(member?.let(::provenance) ?: "", modifier = Modifier.weight(0.6f), color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (pool == null && roomy && collection.kind() != "Album") {
            Text(track.album, modifier = Modifier.weight(0.6f), color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val liked = Likes.ids.contains(track.id)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Slot(ACTION_COLUMN) {
                GlyphButton(Glyphs.SLIDERS, "Song settings", TrackSettings.hasOverrides(track)) { MusicPage.go(Detail.TrackSound(track)) }
            }
            Slot(ACTION_COLUMN) {
                GlyphButton(if (liked) Glyphs.HEART_FILLED else Glyphs.HEART, if (liked) "Remove from Liked Songs" else "Add to Liked Songs", liked) { Likes.toggle(track) }
            }
            Timestamp(track.seconds, Modifier.width(TIME_COLUMN), TextAlign.End)
            Slot(ACTION_COLUMN) { MoreButton(trackMenu(track, collection, removeIndex), size = ControlSize.Regular) }
        }
    }
}

private fun adjacentPicked(index: Int, other: Int, collection: Collection, tracks: List<Track>): Boolean {
    if (other !in selection.picked) return false
    val a = tracks.getOrNull(index) ?: return false
    val b = tracks.getOrNull(other) ?: return false
    return collection !is Collection.Artist || a.album == b.album
}

private val ACTION_COLUMN = 32.dp
private val TIME_COLUMN = 44.dp

@Composable
private fun Slot(width: Dp, content: @Composable () -> Unit) {
    Box(Modifier.width(width).wrapContentWidth(unbounded = true), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun PlayingBars() {
    val color = OneConfigTheme.accent
    val phase = Motion.animateInfiniteFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(800, easing = LinearEasing)), "Playing bars")
    Canvas(Modifier.size(14.dp).semantics { contentDescription = "Now playing" }) {
        val unit = size.width / 7f
        for (bar in 0..2) {
            val height = unit * (2.2f + 1.4f * sin(phase.value + bar * 2.1f))
            drawRoundRect(color, Offset(unit * (1 + bar * 2), size.height - unit - height), Size(unit, height), CornerRadius(unit / 2f))
        }
    }
}

@Composable
private fun TrackIndex(index: Int, current: Boolean, picked: Boolean, playing: Boolean) {
    if (playing) {
        PlayingBars()
        return
    }
    val theme = OneConfigTheme.current
    Text(
        "${index + 1}",
        color = if (picked || current) OneConfigTheme.accent else theme.textColorSecondary,
        style = OneConfigTheme.typography.small.copy(fontFeatureSettings = "tnum"),
    )
}

internal fun provenance(member: Pools.Member): String = when (member.source) {
    Pools.Source.VANILLA -> "Minecraft"
    Pools.Source.PACK -> member.origin ?: "Resource pack"
    Pools.Source.MOD -> member.origin ?: "Mod"
    Pools.Source.ADDED -> "Added"
    Pools.Source.MISSING -> "Unavailable"
}

internal fun collectionMenu(collection: Collection): List<MenuEntry> {
    val entries = mutableListOf<MenuEntry>(
        MenuAction("Play", { CuePlayer.playAll(collection.key, collection.tracks()) }),
        MenuAction("Add to queue", { enqueue(collection.tracks(), collection.key) }),
    )
    when (collection) {
        is Collection.Playlist -> {
            entries += MenuAction("Edit details", { MusicPage.dialog = Dialog.Details(collection.playlist) })
            entries += MenuSeparator
            entries += MenuAction("Delete playlist", { MusicPage.dialog = Dialog.DeletePlaylist(collection.playlist) })
        }
        is Collection.Pool -> if (Pools.isEdited(collection.pool)) {
            entries += MenuSeparator
            entries += MenuAction("Restore default songs", { MusicPage.dialog = Dialog.ResetPool(collection.pool) })
        }
        else -> {}
    }
    return entries
}

internal fun addToEntries(tracks: List<Track>): List<MenuEntry> {
    val playlists = Playlists.all.map { p -> MenuAction(p.name, { addTo(p, tracks) }) } +
        listOfNotNull(MenuSeparator.takeIf { Playlists.all.isNotEmpty() }, MenuAction("New playlist", { MusicPage.dialog = Dialog.Create(tracks) }))
    val pools = Pools.all.groupBy {
        when {
            it.context == "Biome" && it.event.path.startsWith("music.nether.") -> "Nether biomes"
            it.context == "Biome" -> "Overworld biomes"
            it.context == "Menu" || it.context == "Dimension" -> "Menus and dimensions"
            else -> it.context
        }
    }.map { (group, members) ->
        MenuAction(group, {}, children = members.map { p -> MenuAction(p.title, { addTo(p, tracks) }) })
    }
    return listOfNotNull(
        MenuAction("Add to playlist", {}, children = playlists),
        pools.takeIf { it.isNotEmpty() }?.let { MenuAction("Add to game playlist", {}, children = it) },
    )
}

internal fun albumFor(track: Track): Collection? = MusicPage.collections().firstOrNull {
    it is Collection.Album && track.packId == null && it.title == track.album ||
        it is Collection.Listed && it.list.album && track.id in it.list.ids ||
        it is Collection.Pack && it.title == track.album
}

internal fun trackMenu(track: Track, collection: Collection?, index: Int): List<MenuEntry> {
    val entries = mutableListOf<MenuEntry>(
        MenuAction("Play next", { playNext(listOf(track), collection?.key) }),
        MenuAction("Add to queue", { enqueue(listOf(track), collection?.key) }),
    )
    entries += addToEntries(listOf(track))
    entries += MenuSeparator
    entries += MenuAction("Go to artist", { MusicPage.go(Detail.Open(Collection.Artist(track.primaryArtist))) })
    albumFor(track)?.let { album ->
        entries += MenuAction("Go to album", { MusicPage.go(Detail.Open(album)) })
    }
    entries += MenuAction("Song settings", { MusicPage.go(Detail.TrackSound(track)) })
    entries += MenuAction(if (Dislikes.has(track)) "Remove dislike" else "Dislike", { dislike(track) })
    when (collection) {
        is Collection.Playlist -> {
            entries += MenuSeparator
            entries += MenuAction("Remove from this playlist", { Undo.act("Removed from playlist") { Playlists.remove(collection.playlist, index) } })
        }
        is Collection.Pool -> {
            entries += MenuSeparator
            entries += MenuAction("Remove from this game playlist", { removeFrom(collection.pool, listOf(track)) })
        }
        else -> Unit
    }
    return entries
}

@Composable
private fun FindSongs(collection: Collection) {
    val theme = OneConfigTheme.current
    var query by remember(collection.key) { mutableStateOf("") }
    val playlist = (collection as? Collection.Playlist)?.playlist
    val pool = (collection as? Collection.Pool)?.pool
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(theme.componentBackground))
        Text(if (pool != null) "Add songs to this game playlist" else "Add songs to this playlist", style = OneConfigTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        TextField(query, { query = it }, Modifier.width(360.dp), placeholder = "Search songs", leadingIcon = "search")
        if (query.isNotBlank()) {
            val words = MusicPage.fold(query).split(' ').filter { it.isNotEmpty() }
            val found = MusicLibrary.all.filter { t -> MusicPage.fold("${t.title} ${t.artist} ${t.album}").let { text -> words.all { it in text } } }.take(FIND_LIMIT)
            if (found.isEmpty()) Text("No songs match \"$query\"", color = theme.textColorSecondary)
            for (track in found) {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Cover(track.art, 36.dp, Glyphs.NOTE)
                    Column(Modifier.weight(1f)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${track.artist} · ${track.album}", color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val inPool = pool != null && Pools.contains(pool, track)
                    TextButton(if (inPool) "Added" else "Add", {
                        playlist?.let { addTo(it, listOf(track)) }
                        if (pool != null && !inPool) addTo(pool, listOf(track))
                    }, enabled = !inPool)
                }
            }
        }
    }
}

@Composable
internal fun Timestamp(seconds: Double, modifier: Modifier = Modifier, align: TextAlign? = null) {
    Text(
        time(seconds),
        modifier = modifier,
        textAlign = align,
        color = OneConfigTheme.current.textColorSecondary,
        style = OneConfigTheme.typography.small.copy(fontFeatureSettings = "tnum"),
        maxLines = 1,
    )
}

@Composable
internal fun SearchResults(query: String) {
    MusicLibrary.revision
    Pools.revision
    val words = MusicPage.fold(query).split(' ').filter { it.isNotEmpty() }
    fun hit(text: String) = MusicPage.fold(text).let { t -> words.all { it in t } }
    fun named(track: Track) = hit("${track.title} ${track.id.replace('_', ' ')}")
    val tracks = MusicLibrary.all.filter { hit("${it.title} ${it.artist} ${it.album} ${it.id.replace('_', ' ')}") }
    val artistHits = MusicPage.artists().filter(::hit).take(SEARCH_LIMIT).map { Collection.Artist(it) }
    val poolHits = Pools.all.filter { hit(it.title + " " + it.context) }.take(SEARCH_LIMIT).map { Collection.Pool(it) }
    val albums = MusicPage.collections().filter {
        (it is Collection.Album || it is Collection.Pack || it is Collection.Listed || it is Collection.Playlist) &&
            (hit(it.title) || (it is Collection.Pack && (hit(it.pack.id) || it.tracks().any(::named))))
    }.take(SEARCH_LIMIT).map { c ->
        val all = c.tracks()
        Found(c, all, all.indices.sortedBy { !named(all[it]) }.take(SEARCH_SONGS).sorted())
    }
    val shown = albums.flatMapTo(HashSet()) { found -> found.picks.map { found.tracks[it] } }
    val covered = albums.flatMapTo(HashSet()) { it.tracks }
    val others = tracks.filter { it !in shown && (it !in covered || named(it)) }
    val list = rememberLazyListState()
    var tab by remember(query) { mutableStateOf("all") }
    if (artistHits.isEmpty() && poolHits.isEmpty() && albums.isEmpty() && tracks.isEmpty()) {
        EmptyState("Nothing matches \"$query\"", icon = "search")
        return
    }
    val tabs = buildList {
        add(TabItem("all", PageText.literal("All")))
        if (tracks.isNotEmpty()) add(TabItem("songs", PageText.literal("Songs")))
        if (albums.isNotEmpty()) add(TabItem("albums", PageText.literal("Collections")))
        if (artistHits.isNotEmpty()) add(TabItem("artists", PageText.literal("Artists")))
        if (poolHits.isNotEmpty()) add(TabItem("pools", PageText.literal("Game playlists")))
    }
    val active = if (tabs.any { it.value == tab }) tab else "all"
    Column(Modifier.fillMaxSize()) {
        if (tabs.size > 2) {
            TabRow(tabs, active, { tab = it }, Modifier.padding(start = 24.dp, top = 8.dp, end = 12.dp, bottom = 4.dp), fill = false)
        }
        ScrollContainer(list, Modifier.weight(1f).fillMaxWidth(), scrollbar = false) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(start = 24.dp, end = 12.dp)) {
                if (active == "all" || active == "artists") for (c in artistHits) item(key = "c:${c.key}") { SmallResult(c) }
                if (active == "all" || active == "pools") for (c in poolHits) item(key = "c:${c.key}") { SmallResult(c) }
                if (active == "all" || active == "albums") for (found in albums) item(key = "c:${found.collection.key}") { AlbumResult(found) }
                val songs = if (active == "songs") tracks else if (active == "all") others else emptyList()
                if (songs.isNotEmpty()) {
                    if (active == "all") {
                        item(key = "h:songs") { Text(if (albums.isEmpty()) "Songs" else "Other songs", Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp), style = OneConfigTheme.typography.titleSmall) }
                    }
                    for ((index, track) in songs.withIndex()) item(key = "s:${track.id}:$index") { SearchSong(index, track, null) }
                }
            }
        }
    }
}

private class Found(val collection: Collection, val tracks: List<Track>, val picks: List<Int>)

@Composable
private fun SmallResult(collection: Collection) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).clickable { MusicPage.go(Detail.Open(collection)) }.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(collection.art(), 28.dp, collection.glyph())
        Text(collection.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(collection.kind(), color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.small)
    }
}

@Composable
private fun AlbumResult(found: Found) {
    val theme = OneConfigTheme.current
    val collection = found.collection
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.width(96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Cover(collection.art(), 96.dp, collection.glyph(), Modifier.clickable { MusicPage.go(Detail.Open(collection)) })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                val mine = CuePlayer.listKey == collection.key && CuePlayer.current != null
                PlayButton(mine && CuePlayer.sounding, 32.dp) {
                    if (mine) CuePlayer.toggle() else CuePlayer.playAll(collection.key, found.tracks)
                }
                Box(Modifier.offset(x = 8.dp)) { GlyphButton(Glyphs.ADD_TO_QUEUE, "Add to queue", false) { enqueue(found.tracks, collection.key) } }
            }
        }
        Column(Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { MusicPage.go(Detail.Open(collection)) }.padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text(collection.title, style = OneConfigTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${collection.kind()} · ${collection.byline()}", color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            for (index in found.picks) SearchSong(index, found.tracks[index], collection)
            if (found.tracks.size > found.picks.size) {
                Text(
                    "Show all ${found.tracks.size}",
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { MusicPage.go(Detail.Open(collection)) }.padding(horizontal = 8.dp, vertical = 4.dp),
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.small,
                )
            }
        }
    }
}

@Composable
private fun SearchSong(index: Int, track: Track, collection: Collection?) {
    val theme = OneConfigTheme.current
    val current = CuePlayer.nowPlaying == track
    Row(
        Modifier.fillMaxWidth().height(if (collection == null) 48.dp else 36.dp).clip(RoundedCornerShape(8.dp))
            .clickable { CuePlayer.playOne(track) }
            .contextMenu(entries = { trackMenu(track, collection, index) })
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (collection != null) {
            Box(Modifier.width(20.dp), contentAlignment = Alignment.CenterStart) { TrackIndex(index, current, false, current && CuePlayer.sounding) }
        }
        if (collection == null) Cover(track.art, 32.dp, Glyphs.NOTE)
        val titleColor = if (current) OneConfigTheme.accent else if (Dislikes.has(track)) theme.textColorSecondary else theme.textColor
        if (collection != null) {
            Text(track.title, Modifier.weight(1f), color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Column(Modifier.weight(1f)) {
                Text(track.title, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.artist} · ${track.album}", color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GlyphButton(Glyphs.SLIDERS, "Song settings", TrackSettings.hasOverrides(track)) { MusicPage.go(Detail.TrackSound(track)) }
        val liked = Likes.ids.contains(track.id)
        GlyphButton(if (liked) Glyphs.HEART_FILLED else Glyphs.HEART, if (liked) "Remove from Liked Songs" else "Add to Liked Songs", liked) { Likes.toggle(track) }
        Timestamp(track.seconds, Modifier.width(44.dp), TextAlign.End)
        MoreButton(trackMenu(track, collection, index), size = ControlSize.Regular)
    }
}

@Composable
internal fun EditedSongsView() {
    TrackSettings.revision
    val theme = OneConfigTheme.current
    val tracks = MusicLibrary.all.filter { TrackSettings.hasOverrides(it) }
    val list = rememberLazyListState()
    Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 8.dp, end = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MusicPage.BackButton()
            Text("Edited Songs", style = OneConfigTheme.typography.titleLarge)
        }
        Text("Songs with custom audio settings.", color = theme.textColorSecondary, modifier = Modifier.padding(bottom = 12.dp))
        if (tracks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState("No edited songs", icon = "info", text = "Open a song's menu and choose Song settings.")
            }
            return@Column
        }
        ScrollContainer(list, Modifier.weight(1f), scrollbar = false) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                items(tracks.size) { i ->
                    val track = tracks[i]
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(8.dp)).clickable { MusicPage.go(Detail.TrackSound(track)) }.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Cover(track.art, 40.dp, Glyphs.NOTE)
                        Column(Modifier.weight(1f)) {
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(TrackSettings.summary(track), color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
                        Image(GlyphPainter(Glyphs.CHEVRON_RIGHT, theme.textColorSecondary), null, Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

internal fun shiftDown(): Boolean =
    //? if >= 1.21.10 {
    mc.hasShiftDown()
    //?} else {
    /*Screen.hasShiftDown()*/
    //?}

private fun controlDown(): Boolean =
    //? if >= 1.21.10 {
    mc.hasControlDown()
    //?} else {
    /*Screen.hasControlDown()*/
    //?}
