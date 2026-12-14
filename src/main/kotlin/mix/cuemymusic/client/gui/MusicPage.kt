@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import mix.cuemymusic.client.library.Presets
import com.google.gson.JsonArray
import org.polyfrost.oneconfig.api.ui.v1.components.MenuEntry
import org.polyfrost.oneconfig.api.ui.v1.components.contextMenu
import org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox
import org.polyfrost.oneconfig.api.ui.v1.components.TooltipPlacement
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import mix.cuemymusic.client.config.CueConfig
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import kotlinx.coroutines.delay
import mix.cuemymusic.client.config.Dislikes
import mix.cuemymusic.client.config.Likes
import mix.cuemymusic.client.config.Playlists
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.client.library.Art
import mix.cuemymusic.client.library.Catalog
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.PackInfo
import mix.cuemymusic.client.library.PackList
import mix.cuemymusic.client.library.Pools
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Devices
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI
import org.polyfrost.oneconfig.api.ui.v1.components.Chip
import org.polyfrost.oneconfig.api.ui.v1.components.IconButton
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigPage
import org.polyfrost.oneconfig.api.ui.v1.page.PageGroup
import org.polyfrost.oneconfig.api.ui.v1.page.PageText
import org.polyfrost.oneconfig.api.ui.v1.page.currentPageSearchQueryOrNull
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigScreens
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import java.text.Normalizer
import java.util.Locale

internal const val TICK_MS = 250L
private const val LIBRARY_DEFAULT = 300f
private const val LIBRARY_MIN = 200f
private const val LIBRARY_MAX = 480f
private const val LIBRARY_COLLAPSED = 56f
private const val COLLAPSE_SNAP = 40f
private const val CREATE_LABEL_WIDTH = 260f
private const val QUEUE_DEFAULT = 340f
private const val QUEUE_MIN = 260f
private const val QUEUE_MAX = 520f
private const val DETAIL_MIN = 420f
private const val DIM_ALPHA = 0.5f
private const val HANDLES = 14f

sealed class Collection(val key: String, val title: String) {
    data object Liked : Collection("liked", "Liked Songs")
    data object Disliked : Collection("disliked", "Disliked Songs")
    class Playlist(val playlist: Playlists.Playlist) : Collection(CuePlayer.PLAYLIST_PREFIX + playlist.id, playlist.name)
    class Album(val album: Catalog.Album) : Collection("album:${album.name}", album.name)
    class Pack(val pack: PackInfo) : Collection("pack:${pack.id}", pack.name)
    class Listed(val list: PackList) : Collection("list:${list.key}", list.name)
    class Pool(val pool: Pools.Pool) : Collection(CuePlayer.POOL_PREFIX + pool.key, pool.title)
    class Artist(val name: String) : Collection("artist:$name", name)

    fun tracks(): List<Track> = when (this) {
        Liked -> MusicLibrary.tracks(Likes.ids)
        Disliked -> MusicLibrary.tracks(Dislikes.ids)
        is Playlist -> Playlists.tracks(playlist)
        is Album -> MusicLibrary.byAlbum(album.name)
        is Pack -> MusicLibrary.byPack(pack.id)
        is Listed -> MusicLibrary.tracks(list.ids).filter { it.packId == list.packId }
        is Pool -> Pools.visibleTracks(pool)
        is Artist -> MusicLibrary.all.filter { it.primaryArtist == name }
    }

    fun art(): Art = when (this) {
        Liked, Disliked -> Art.NONE
        is Playlist -> playlist.cover.takeIf { it != Art.NONE } ?: tracks().firstOrNull()?.art ?: Art.NONE
        is Album -> Art.block(album.texture)
        is Pack -> pack.art
        is Listed -> list.art
        is Pool -> Pools.art(pool) ?: tracks().firstOrNull()?.art ?: Art.NONE
        is Artist -> tracks().firstOrNull()?.art ?: Art.NONE
    }

    fun kind(): String = when (this) {
        Liked, Disliked, is Playlist -> "Playlist"
        is Album -> "Album"
        is Pack -> "Resource pack"
        is Listed -> if (list.album) "Album" else "Playlist"
        is Pool -> "Game playlist"
        is Artist -> "Artist"
    }

    fun byline(): String {
        val count = tracks().size
        val songs = if (count == 1) "1 song" else "$count songs"
        return when (this) {
            is Album -> listOfNotNull(tracks().map { it.artist }.distinct().singleOrNull(), songs).joinToString(" · ")
            is Pack -> listOfNotNull(pack.author, songs).joinToString(" · ")
            is Listed -> listOfNotNull(list.author, songs).joinToString(" · ")
            is Pool -> when {
                Pools.redirected(pool) -> "Plays " + Pools.effective(pool).title
                count == 0 && Presets.active -> "No music"
                else -> listOfNotNull(pool.context, songs, if (Pools.isEdited(pool)) "Edited" else null).joinToString(" · ")
            }
            else -> songs
        }
    }

    fun glyph(): Glyph = when (this) {
        Liked -> Glyphs.HEART_FILLED
        Disliked -> Glyphs.DISLIKE
        is Pool -> Glyphs.MIX
        else -> Glyphs.NOTE
    }

    val editable: Boolean get() = this is Playlist || (this is Pool && !Pools.redirected(pool))

    val dimmed: Boolean get() = this is Pool && Presets.active && (Pools.redirected(pool) || Pools.visibleTracks(pool).isEmpty())

    override fun equals(other: Any?): Boolean = other is Collection && other.key == key

    override fun hashCode(): Int = key.hashCode()
}

internal enum class Shelf(val label: String, val glyph: Glyph) {
    PLAYLISTS("Playlists", Glyphs.LIST), ALBUMS("Albums", Glyphs.DISC), PACKS("Resource packs", Glyphs.PACK), POOLS("Game playlists", Glyphs.MIX), ARTISTS("Artists", Glyphs.PERSON)
}

internal sealed interface Detail {
    class Open(val collection: Collection) : Detail
    data object Settings : Detail
    class TrackSound(val track: Track) : Detail
    data object EditedSongs : Detail
    class Mix(val context: String, val from: Track, val to: Track) : Detail
}

internal enum class ResetScope { MUSIC, SOUND, REACTIONS }

internal sealed interface Dialog {
    class Create(val adding: List<Track>) : Dialog
    class Details(val playlist: Playlists.Playlist) : Dialog
    class DeletePlaylist(val playlist: Playlists.Playlist) : Dialog
    data object ResetPools : Dialog
    class ResetPool(val pool: Pools.Pool) : Dialog
    class ResetSettings(val scope: ResetScope) : Dialog
    class ConfirmDislike(val track: Track) : Dialog
    data object Tour : Dialog
}

object MusicPage : OneConfigPage(
    "cuemymusic:music",
    PageText.literal("Music"),
    "assets/cuemymusic/ico/music.svg",
    PageGroup.MODS_AND_OPTIONS,
) {
    override val order: Int get() = 400

    override val searchPlaceholder: PageText get() = PageText.literal("Search music")

    private val PREFS = Store.file("ui.json")

    internal var detail: Detail? by mutableStateOf(null)
    private val history = mutableStateListOf<Detail>()
    private val ahead = mutableStateListOf<Detail>()
    private val open = mutableStateListOf(Shelf.PLAYLISTS)
    private var narrow = false
    internal var dialog: Dialog? by mutableStateOf(null)
    internal var queueOpen by mutableStateOf(false)
    internal var devicesOpen by mutableStateOf(false)
    internal val clock = mutableIntStateOf(0)
    internal var compact by mutableStateOf(false)
    private var libraryWidth by mutableFloatStateOf(LIBRARY_DEFAULT)
    private var collapsed by mutableStateOf(false)
    private var queueWidth by mutableFloatStateOf(QUEUE_DEFAULT)
    /** What the last layout showed, which is narrower than the saved widths in a small window. */
    private var shownLibrary = LIBRARY_DEFAULT
    private var shownQueue = QUEUE_DEFAULT
    private var room = 0f
    private var showing = false
    private var prefsLoaded = false

    val isShowing: Boolean get() = showing && OneConfigScreens.current() != null

    fun open() {
        OneConfigUI.open(this)
    }

    fun openSettings() {
        if (detail != Detail.Settings) go(Detail.Settings)
        open()
    }

    fun openDevices() {
        if (!Devices.supported) return
        queueOpen = false
        devicesOpen = true
        open()
    }

    fun toggle() {
        if (showing && OneConfigScreens.current() != null) OneConfigScreens.display(null) else open()
    }

    // The page's search box cannot be cleared from here, so opening something sets its text aside until it changes.
    private var typed = ""
    private var leftSearch by mutableStateOf("")

    internal fun go(next: Detail) {
        leftSearch = typed
        detail?.let { history.add(it) }
        ahead.clear()
        detail = next
    }

    internal fun goBack(): Boolean {
        val previous = history.removeLastOrNull() ?: return false
        leftSearch = ""
        detail?.let { ahead.add(it) }
        detail = previous
        return true
    }

    internal fun goForward(): Boolean {
        val next = ahead.removeLastOrNull() ?: return false
        leftSearch = typed
        detail?.let { history.add(it) }
        detail = next
        return true
    }

    internal fun openCollection(key: String?) {
        val found = key?.let { k -> allCollections().firstOrNull { it.key == k } } ?: return
        go(Detail.Open(found))
    }

    internal fun reconcileLibrary() {
        fun reconcile(entry: Detail): Detail? = when (entry) {
            is Detail.Open -> when (val c = entry.collection) {
                Collection.Liked -> if (Likes.ids.isNotEmpty()) entry else null
                Collection.Disliked -> if (Dislikes.ids.isNotEmpty()) entry else null
                is Collection.Playlist -> if (c.playlist in Playlists.all) entry else null
                is Collection.Album -> if (MusicLibrary.byAlbum(c.album.name).isNotEmpty()) entry else null
                is Collection.Pack -> MusicLibrary.packs.firstOrNull { it.id == c.pack.id }?.let { Detail.Open(Collection.Pack(it)) }
                is Collection.Listed -> MusicLibrary.lists.firstOrNull { it.key == c.list.key }?.let { Detail.Open(Collection.Listed(it)) }
                is Collection.Pool -> Pools.get(c.pool.event)?.let { Detail.Open(Collection.Pool(it)) }
                is Collection.Artist -> if (MusicLibrary.all.any { it.primaryArtist == c.name }) entry else null
            }
            is Detail.TrackSound -> MusicLibrary.get(entry.track.location)?.let { Detail.TrackSound(it) }
            is Detail.Mix -> if (MusicLibrary.get(entry.from.location) != null && MusicLibrary.get(entry.to.location) != null) entry else null
            Detail.Settings, Detail.EditedSongs -> entry
        }
        val keptHistory = history.mapNotNull(::reconcile)
        history.clear()
        history.addAll(keptHistory)
        val keptAhead = ahead.mapNotNull(::reconcile)
        ahead.clear()
        ahead.addAll(keptAhead)
        detail = detail?.let { reconcile(it) ?: history.removeLastOrNull() }
        selection.picked = emptySet()
        selection.anchor = -1
        val currentDialog = dialog
        if (currentDialog is Dialog.ResetPool) {
            dialog = Pools.get(currentDialog.pool.event)?.let { Dialog.ResetPool(it) }
        }
    }

    @Composable
    override fun Content() {
        DisposableEffect(Unit) {
            showing = true
            loadPrefs()
            if (!toured) dialog = Dialog.Tour
            onDispose {
                showing = false
                savePrefs()
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(TICK_MS)
                clock.intValue++
            }
        }
        MusicLibrary.revision
        Pools.revision
        presetRevision
        val query = currentPageSearchQueryOrNull.orEmpty().trim()
        typed = query
        if (query != leftSearch) leftSearch = ""
        val collections = collections()
        val shown = detail ?: collections.firstOrNull { it is Collection.Album || it is Collection.Playlist }?.let { Detail.Open(it) } ?: Detail.Settings
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(
            Modifier.fillMaxSize().focusRequester(focus).focusable().onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.Z && (event.isCtrlPressed || event.isMetaPressed)) return@onPreviewKeyEvent Undo.undo()
                if (!event.isAltPressed) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> goBack()
                    Key.DirectionRight -> goForward()
                    else -> false
                }
            },
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val available = maxWidth.value - HANDLES
            var lib = if (collapsed) LIBRARY_COLLAPSED else libraryWidth
            val showDevices = devicesOpen && Devices.supported
            val side = queueOpen || showDevices
            var queue = if (side) queueWidth else 0f
            var over = lib + queue + DETAIL_MIN - available
            if (over > 0 && side) {
                val cut = minOf(over, queue - QUEUE_MIN)
                queue -= cut
                over -= cut
            }
            if (over > 0 && !collapsed) {
                val cut = minOf(over, lib - LIBRARY_MIN)
                lib -= cut
                over -= cut
            }
            narrow = !collapsed && over > 0
            if (narrow) lib = LIBRARY_COLLAPSED
            shownLibrary = lib
            shownQueue = queue
            room = available
            Row(Modifier.fillMaxSize()) {
                Library(collections, shown, lib)
                ResizeHandle()
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val inner = shown is Detail.TrackSound || shown is Detail.Mix || shown == Detail.Settings
                    if (inner && history.isNotEmpty() && !(query.isNotEmpty() && query != leftSearch)) {
                        Row(Modifier.padding(start = 16.dp, top = 8.dp)) {
                            GlyphButton(Glyphs.CHEVRON_LEFT, "Back", false) { goBack() }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (query.isNotEmpty() && query != leftSearch) {
                        SearchResults(query)
                    } else when (shown) {
                        is Detail.Open -> CollectionView(shown.collection)
                        Detail.Settings -> SettingsView()
                        is Detail.TrackSound -> TrackSoundView(shown.track)
                        is Detail.Mix -> TransitionEditor(shown.context, shown.from, shown.to)
                        Detail.EditedSongs -> EditedSongsView()
                    }
                    }
                }
                if (side) {
                    QueueHandle()
                    Box(Modifier.width(queue.dp).fillMaxHeight()) { if (showDevices) DevicesPanel() else QueuePanel() }
                }
            }
            ToastHost(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            }
            NowPlaying()
        }
        Dialogs()
    }

    @Composable
    private fun ResizeHandle() = DragHandle(
        start = { shownLibrary },
        direction = 1f,
    ) { raw ->
        if (raw < LIBRARY_MIN - COLLAPSE_SNAP) {
            collapsed = true
        } else {
            collapsed = false
            // No wider than what fits, so the handle stays under the pointer.
            val beside = if (shownQueue > 0f) QUEUE_MIN else 0f
            libraryWidth = raw.coerceIn(LIBRARY_MIN, (room - DETAIL_MIN - beside).coerceIn(LIBRARY_MIN, LIBRARY_MAX))
        }
    }

    @Composable
    private fun QueueHandle() = DragHandle(
        start = { shownQueue },
        direction = -1f,
    ) { raw ->
        if (raw < QUEUE_MIN - COLLAPSE_SNAP) {
            queueOpen = false
            devicesOpen = false
            savePrefs()
        } else {
            val beside = if (collapsed) LIBRARY_COLLAPSED else LIBRARY_MIN
            queueWidth = raw.coerceIn(QUEUE_MIN, (room - DETAIL_MIN - beside).coerceIn(QUEUE_MIN, QUEUE_MAX))
            // The library gives way first, or it would take the new width straight back from this panel.
            if (!collapsed && !narrow) libraryWidth = minOf(libraryWidth, (room - DETAIL_MIN - queueWidth).coerceAtLeast(LIBRARY_MIN))
        }
    }

    /** A divider dragged sideways. [resize] gets the width the pointer asks for, counted from the width on screen. */
    @Composable
    private fun DragHandle(start: () -> Float, direction: Float, resize: (Float) -> Unit) {
        val density = LocalDensity.current
        val hover = remember { MutableInteractionSource() }
        val hovered by hover.collectIsHoveredAsState()
        var dragging by remember { mutableStateOf(false) }
        Box(
            Modifier.width(7.dp).fillMaxHeight().hoverable(hover).pointerInput(Unit) {
                var raw = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        raw = start()
                        dragging = true
                    },
                    onDragEnd = {
                        dragging = false
                        savePrefs()
                    },
                    onDragCancel = { dragging = false },
                ) { change, amount ->
                    change.consume()
                    raw += direction * amount / density.density
                    resize(raw)
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val active = hovered || dragging
            Box(Modifier.width(if (active) 3.dp else 1.dp).fillMaxHeight().background(if (active) OneConfigTheme.accent else OneConfigTheme.current.componentBackground))
        }
    }

    private val folded: Boolean get() = collapsed || narrow

    private fun shelfItems(shelf: Shelf, collections: List<Collection>): List<Collection> = when (shelf) {
        Shelf.PLAYLISTS -> collections.filter { it == Collection.Liked || it == Collection.Disliked || it is Collection.Playlist || (it is Collection.Listed && !it.list.album) }
        Shelf.ALBUMS -> collections.filter { it is Collection.Album || (it is Collection.Listed && it.list.album) }
        Shelf.PACKS -> collections.filterIsInstance<Collection.Pack>()
        Shelf.POOLS -> Pools.all.map { Collection.Pool(it) }
        Shelf.ARTISTS -> artists().map { Collection.Artist(it) }
    }

    @Composable
    private fun Library(collections: List<Collection>, shown: Detail, width: Float) {
        val list = rememberLazyListState()
        val theme = OneConfigTheme.current
        Column(Modifier.width(width.dp).fillMaxHeight().padding(start = if (folded) 6.dp else 16.dp, top = 8.dp, end = if (folded) 2.dp else 8.dp, bottom = 8.dp)) {
            if (folded) {
                Column(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
                        GlyphButton(Glyphs.LIBRARY, "Expand library", false) {
                            collapsed = false
                            savePrefs()
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
                        GlyphButton(Glyphs.PLUS, "New playlist", false) { dialog = Dialog.Create(emptyList()) }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlyphButton(Glyphs.LIBRARY, "Collapse library", false) {
                        collapsed = true
                        savePrefs()
                    }
                    Text("Library", modifier = Modifier.weight(1f).padding(start = 4.dp), style = OneConfigTheme.typography.titleSmall)
                    if (width >= CREATE_LABEL_WIDTH) {
                        TextButton("New playlist", { dialog = Dialog.Create(emptyList()) }, leading = { Image(GlyphPainter(Glyphs.PLUS, theme.textColor), null, Modifier.size(14.dp)) })
                    } else {
                        GlyphButton(Glyphs.PLUS, "New playlist", false) { dialog = Dialog.Create(emptyList()) }
                    }
                }
            }
            ScrollContainer(list, Modifier.weight(1f).clipToBounds(), scrollbar = false) {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(top = if (folded) 0.dp else 4.dp)) {
                    for (shelf in Shelf.entries) {
                        val items = shelfItems(shelf, collections)
                        if (items.isEmpty()) continue
                        val expanded = shelf in open
                        item(key = "h:" + shelf.name) {
                            ShelfHeader(shelf, items.size, expanded) {
                                if (expanded) open.remove(shelf) else open.add(shelf)
                                savePrefs()
                            }
                        }
                        if (!expanded) continue
                        if (shelf == Shelf.POOLS && !folded) {
                            item(key = "pools:tools") { PoolTools() }
                        }
                        items(items, key = { it.key }) { collection ->
                            val selected = shown is Detail.Open && shown.collection == collection
                            LibraryRow(collection.art(), collection.glyph(), collection.title, collection.byline(), selected, collection.kind(), collection is Collection.Artist, menu = { collectionMenu(collection) }, dim = collection.dimmed) {
                                go(Detail.Open(collection))
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(theme.componentBackground))
            LibraryRow(Art.NONE, Glyphs.SLIDERS, "Settings", null, shown == Detail.Settings, null) { go(Detail.Settings) }
        }
    }

    @Composable
    private fun ShelfHeader(shelf: Shelf, count: Int, expanded: Boolean, onClick: () -> Unit) {
        val theme = OneConfigTheme.current
        val label = shelf.label
        val source = remember { MutableInteractionSource() }
        val hovered by source.collectIsHoveredAsState()
        val chevron = GlyphPainter(if (expanded) Glyphs.CHEVRON_DOWN else Glyphs.CHEVRON_RIGHT, theme.textColorSecondary)
        if (folded) {
            TooltipBox(
                tooltip = { Text("$label · $count", maxLines = 1) },
                placement = TooltipPlacement.AboveStart,
                offset = DpOffset(64.dp, 44.dp),
                delayMillis = 0,
            ) {
                Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(36.dp).clip(RoundedCornerShape(8.dp)).hoverable(source).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
                    if (hovered) Image(chevron, label, Modifier.size(14.dp))
                    else Image(GlyphPainter(shelf.glyph, theme.textColorSecondary), label, Modifier.size(18.dp))
                }
            }
            return
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp).height(36.dp).clip(RoundedCornerShape(8.dp)).hoverable(source).clickable(onClick = onClick).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, Modifier.weight(1f), style = OneConfigTheme.typography.titleSmall, maxLines = 1)
            if (hovered) Image(chevron, null, Modifier.size(12.dp))
            else Text(count.toString(), color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
        }
    }

    @Composable
    private fun PoolTools() {
        val theme = OneConfigTheme.current
        if (Pools.edited.isEmpty()) return
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (Pools.edited.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${Pools.edited.size} edited", Modifier.weight(1f), color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
                    TextButton("Reset all", { dialog = Dialog.ResetPools })
                }
            }
        }
    }

    @Composable
    private fun LibraryRow(art: Art, glyph: Glyph, title: String, subtitle: String?, selected: Boolean, kind: String?, circle: Boolean = false, menu: (() -> List<MenuEntry>)? = null, dim: Boolean = false, onClick: () -> Unit) {
        if (!folded) return LibraryRowBody(art, glyph, title, subtitle, selected, circle, menu, dim, onClick)
        val theme = OneConfigTheme.current
        TooltipBox(
            tooltip = {
                Column {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (kind != null) Text(kind, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
                }
            },
            placement = TooltipPlacement.AboveStart,
            offset = DpOffset(64.dp, 46.dp),
            delayMillis = 0,
        ) {
            LibraryRowBody(art, glyph, title, subtitle, selected, circle, menu, dim, onClick)
        }
    }

    @Composable
    private fun LibraryRowBody(art: Art, glyph: Glyph, title: String, subtitle: String?, selected: Boolean, circle: Boolean, menu: (() -> List<MenuEntry>)?, dim: Boolean, onClick: () -> Unit) {
        val theme = OneConfigTheme.current
        val compactRow = subtitle == null
        // Folded, a cover's tile is as tall as the rail is wide, leaving the same margin on every side.
        val height = when {
            compactRow -> 36.dp
            folded -> 48.dp
            else -> 60.dp
        }
        Row(
            Modifier.fillMaxWidth().height(height).graphicsLayer { alpha = if (dim) DIM_ALPHA else 1f }.clip(RoundedCornerShape(8.dp))
                .background(if (selected) theme.componentBackground else Color.Transparent)
                .clickable(onClick = onClick).then(if (menu != null) Modifier.contextMenu(entries = menu) else Modifier)
                .padding(horizontal = if (folded) 0.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (folded) Arrangement.Center else Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.width(if (compactRow && !folded) 24.dp else 44.dp), contentAlignment = Alignment.Center) {
                if (compactRow && art.bitmap == null) {
                    Image(GlyphPainter(glyph, theme.textColorSecondary), null, Modifier.size(18.dp))
                } else {
                    Cover(art, if (compactRow) 24.dp else 44.dp, glyph, circle = circle)
                }
            }
            if (!folded) {
                Column(Modifier.weight(1f)) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (selected) OneConfigTheme.accent else theme.textColor)
                    if (subtitle != null) Text(subtitle, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    internal fun collections(): List<Collection> {
        val albums = if (CueConfig.showAlbums) (Catalog.ALBUMS + Catalog.DISCS + Catalog.UNKNOWN_ALBUM).filter { MusicLibrary.byAlbum(it.name).isNotEmpty() } else emptyList()
        return listOfNotNull(Collection.Liked.takeIf { Likes.ids.isNotEmpty() }, Collection.Disliked.takeIf { Dislikes.ids.isNotEmpty() }) + Playlists.all.map { Collection.Playlist(it) } + albums.map { Collection.Album(it) } + MusicLibrary.lists.filter { CueConfig.showAlbums || !it.album }.map { Collection.Listed(it) } + unlistedPacks().map { Collection.Pack(it) }
    }

    private fun unlistedPacks(): List<PackInfo> {
        val listed = MusicLibrary.lists.filter { !it.album }.flatMapTo(HashSet()) { it.ids }
        return MusicLibrary.packs.filter { pack -> MusicLibrary.byPack(pack.id).any { it.id !in listed } }
    }

    internal fun allCollections(): List<Collection> =
        collections() + Pools.all.map { Collection.Pool(it) } + artists().map { Collection.Artist(it) }

    internal fun artists(): List<String> = MusicLibrary.all.map { it.primaryArtist }.distinct().sortedBy { it.lowercase(Locale.ROOT) }

    private val MARKS = Regex("\\p{M}+")

    internal fun fold(text: String): String {
        if (text.all { it.code < 128 }) return text.lowercase(Locale.ROOT)
        return Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)
    }

    /** Whether the first-open tour has been seen or skipped. */
    internal var toured = false

    private fun loadPrefs() {
        if (prefsLoaded) return
        prefsLoaded = true
        val root = Store.read(PREFS) ?: return
        libraryWidth = root["libraryWidth"]?.asFloat?.coerceIn(LIBRARY_MIN, LIBRARY_MAX) ?: LIBRARY_DEFAULT
        collapsed = root["libraryCollapsed"]?.asBoolean ?: false
        compact = root["compact"]?.asBoolean ?: false
        toured = root["toured"]?.asBoolean ?: false
        queueOpen = root["queueOpen"]?.asBoolean ?: false
        queueWidth = root["queueWidth"]?.asFloat?.coerceIn(QUEUE_MIN, QUEUE_MAX) ?: QUEUE_DEFAULT
        root.getAsJsonArray("open")?.let { saved ->
            open.clear()
            saved.forEach { e -> Shelf.entries.firstOrNull { it.name == e.asString }?.let(open::add) }
        }
    }

    internal fun savePrefs() {
        Store.write(PREFS, JsonObject().apply {
            addProperty("libraryWidth", libraryWidth)
            addProperty("libraryCollapsed", collapsed)
            addProperty("compact", compact)
            addProperty("toured", toured)
            addProperty("queueOpen", queueOpen)
            addProperty("queueWidth", queueWidth)
            add("open", JsonArray().apply { open.forEach { add(it.name) } })
        })
    }
}
