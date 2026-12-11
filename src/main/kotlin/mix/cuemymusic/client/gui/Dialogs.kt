@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.Playlists
import mix.cuemymusic.client.library.Art
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Pools
import mix.cuemymusic.client.library.Presets
import mix.cuemymusic.client.library.SongStore
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Scheduling
import org.polyfrost.compose.render.ImageLoader
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.api.TinyFdApi
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.DialogTitle
import org.polyfrost.oneconfig.api.ui.v1.components.ModalDialog
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

private const val DESCRIPTION_MAX = 300
private const val NAME_MAX = 100

internal fun songStatus(): String = when (SongStore.phase) {
    SongStore.Phase.CHECKING -> "Looking up songs"
    SongStore.Phase.READY -> "${SongStore.count} songs to download, ${megabytes(SongStore.total)}"
    SongStore.Phase.DOWNLOADING -> "Downloading ${percent()}%"
    SongStore.Phase.DONE -> "Songs downloaded"
    SongStore.Phase.FAILED -> "Some songs didn't download"
    SongStore.Phase.IDLE -> ""
}

private fun megabytes(bytes: Long) = "${(bytes + 500_000) / 1_000_000} MB"

private fun percent() = if (SongStore.total <= 0) 0 else (SongStore.done * 100 / SongStore.total).toInt().coerceIn(0, 100)

@Composable
private fun SongDialog() {
    val dismiss = { SongStore.popup = false }
    val phase = SongStore.phase
    val title = when (phase) {
        SongStore.Phase.READY -> "Download missing songs?"
        SongStore.Phase.DOWNLOADING -> "Downloading songs"
        SongStore.Phase.DONE -> "Songs downloaded"
        else -> "Some songs didn't download"
    }
    ModalDialog(
        onDismiss = dismiss,
        title = { DialogTitle(title) },
        buttons = {
            when (phase) {
                SongStore.Phase.READY -> {
                    TextButton("Not now", dismiss)
                    TextButton("Download", { SongStore.start() }, style = ControlStyle.Primary)
                }
                SongStore.Phase.DOWNLOADING -> {
                    TextButton("Cancel", { SongStore.cancel() })
                    TextButton("Close", dismiss, style = ControlStyle.Primary)
                }
                SongStore.Phase.FAILED -> {
                    TextButton("Close", dismiss)
                    TextButton("Try again", { SongStore.start() }, style = ControlStyle.Primary)
                }
                else -> TextButton("Done", { SongStore.dismiss() }, style = ControlStyle.Primary)
            }
        },
    ) {
        val secondary = OneConfigTheme.current.textColorSecondary
        when (phase) {
            SongStore.Phase.READY -> Text("${Presets.label(CueConfig.poolPreset)} plays songs this version of Minecraft doesn't have. ${SongStore.count} songs (${megabytes(SongStore.total)}) will be downloaded from Mojang and kept in this instance.", color = secondary)
            SongStore.Phase.DOWNLOADING -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${percent()}% of ${megabytes(SongStore.total)}. Closing this keeps the download going.", color = secondary)
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(OneConfigTheme.current.textColorSecondary.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(percent() / 100f).height(6.dp).background(OneConfigTheme.current.textColor))
                }
            }
            SongStore.Phase.DONE -> Text("The songs are in your library and the game playlists.", color = secondary)
            else -> Text("Check the connection and try again. Songs already downloaded are kept.", color = secondary)
        }
    }
}

@Composable
internal fun Dialogs() {
    if (SongStore.popup && MusicPage.dialog == null) SongDialog()
    when (val shown = MusicPage.dialog) {
        null -> Unit
        is Dialog.Create -> CreateDialog(shown)
        is Dialog.Details -> DetailsDialog(shown.playlist)
        is Dialog.DeletePlaylist -> Confirm(
            "Delete \"${shown.playlist.name}\"?",
            "Songs stay in your library.",
            "Delete",
        ) {
            Undo.act("Playlist deleted") { Playlists.delete(shown.playlist) }
            MusicPage.detail = null
        }
        Dialog.ResetPools -> ResetPoolsDialog()
        is Dialog.ResetPool -> Confirm(
            "Reset \"${shown.pool.title}\"?",
            "Restores its default songs. Other game playlists are unaffected.",
            "Reset",
        ) { Pools.reset(shown.pool) }
        is Dialog.ResetSettings -> ResetSettingsDialog(shown.scope)
        Dialog.Tour -> TourDialog()
        is Dialog.ConfirmDislike -> Confirm(
            "Stop playing this on its own?",
            "\"${shown.track.title}\" won't come on by itself anymore. You can still play it yourself.",
            "Dislike",
        ) { confirmDislike(shown.track) }
    }
}

@Composable
private fun ResetSettingsDialog(scope: ResetScope) {
    val (name, restored) = when (scope) {
        ResetScope.MUSIC -> "playback" to "Music Frequency, Soundtrack Version, Music Discs and Resume"
        ResetScope.SOUND -> "sound" to "Pitch, Speed, 8D Audio, Normalize Loudness and the Equalizer"
        ResetScope.REACTIONS -> "effects" to "every setting on the Effects tab"
    }
    Confirm("Reset $name settings?", "Restores $restored to their defaults.", "Reset") {
        when (scope) {
            ResetScope.MUSIC -> {
                CueConfig.resetMusic()
                MusicLibrary.refresh()
                Scheduling.apply()
                CuePlayer.clearRememberedPools()
                CuePlayer.refreshGame()
            }
            ResetScope.SOUND -> CueConfig.resetSound()
            ResetScope.REACTIONS -> CueConfig.resetReactions()
        }
        refreshSettings()
    }
}

private fun close() {
    MusicPage.dialog = null
}

@Composable
private fun Confirm(title: String, text: String, action: String, onConfirm: () -> Unit) {
    ModalDialog(
        onDismiss = ::close,
        title = { DialogTitle(title) },
        buttons = {
            TextButton("Cancel", ::close)
            TextButton(action, {
                onConfirm()
                close()
            }, style = ControlStyle.Danger)
        },
    ) {
        Text(text, color = OneConfigTheme.current.textColorSecondary)
    }
}

private val TOUR = listOf(
    "Your library" to "Playlists, albums and resource packs are on the left. Game playlists choose what plays in each place, like the title screen or the Nether.",
    "Search" to "Find any song from the box at the top right.",
    "The player" to "Play, skip, like a song and choose where it plays from the bar at the bottom. Settings is under the library.",
    "Open it anytime" to "Type /cmm, or set an Open Player key in Settings, under Controls.",
)

@Composable
private fun TourDialog() {
    var step by remember { mutableStateOf(0) }
    val done = {
        MusicPage.toured = true
        MusicPage.savePrefs()
        close()
    }
    val last = step == TOUR.lastIndex
    ModalDialog(
        onDismiss = done,
        title = { DialogTitle(TOUR[step].first) },
        buttons = {
            if (!last) TextButton("Skip", done)
            TextButton(if (last) "Done" else "Next", { if (last) done() else step++ }, style = ControlStyle.Primary)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(TOUR[step].second, color = OneConfigTheme.current.textColorSecondary)
            Text("${step + 1} of ${TOUR.size}", color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.small)
        }
    }
}

@Composable
private fun CreateDialog(shown: Dialog.Create) {
    var name by remember { mutableStateOf("My playlist ${Playlists.all.size + 1}") }
    ModalDialog(
        onDismiss = ::close,
        title = { DialogTitle("New playlist") },
        buttons = {
            TextButton("Cancel", ::close)
            TextButton("Create", {
                val playlist = Playlists.create(name.trim().ifEmpty { "My playlist" }.take(NAME_MAX))
                if (shown.adding.isNotEmpty()) Playlists.addAll(playlist, shown.adding)
                close()
                MusicPage.go(Detail.Open(Collection.Playlist(playlist)))
            }, style = ControlStyle.Primary)
        },
    ) {
        TextField(name, { name = it.take(NAME_MAX) }, Modifier.fillMaxWidth(), label = "Name")
    }
}

@Composable
private fun DetailsDialog(playlist: Playlists.Playlist) {
    var name by remember { mutableStateOf(playlist.name) }
    var description by remember { mutableStateOf(playlist.description) }
    var cover by remember { mutableStateOf<ByteArray?>(null) }
    var removeCover by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val shownArt = when {
        cover != null -> Art.image("draft/${cover.hashCode()}", cover!!)
        removeCover -> Art.NONE
        else -> playlist.cover
    }
    ModalDialog(
        onDismiss = ::close,
        width = 560.dp,
        title = { DialogTitle("Edit details") },
        buttons = {
            TextButton("Cancel", ::close)
            TextButton("Save", {
                Playlists.update(playlist, name.trim().ifEmpty { playlist.name }.take(NAME_MAX), description.trim(), cover, removeCover)
                close()
            }, style = ControlStyle.Primary)
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Cover(shownArt, 160.dp, Glyphs.NOTE, Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                    pickImage { bytes, error ->
                        problem = error
                        if (bytes != null) {
                            cover = bytes
                            removeCover = false
                        }
                    }
                })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton("Choose photo", {
                        pickImage { bytes, error ->
                            problem = error
                            if (bytes != null) {
                                cover = bytes
                                removeCover = false
                            }
                        }
                    })
                    if (shownArt != Art.NONE && (cover != null || playlist.cover != Art.NONE)) {
                        TextButton("Remove", {
                            cover = null
                            removeCover = true
                        })
                    }
                }
                problem?.let { Text(it, Modifier.width(200.dp), color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.small) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(name, { name = it.take(NAME_MAX) }, Modifier.fillMaxWidth(), label = "Name")
                TextField(description, { description = it.take(DESCRIPTION_MAX) }, Modifier.fillMaxWidth(), label = "Description", placeholder = "Add an optional description", singleLine = false)
                Text("${description.length}/$DESCRIPTION_MAX", color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.caption)
            }
        }
    }
}

@Composable
private fun ResetPoolsDialog() {
    val edited = Pools.edited
    ModalDialog(
        onDismiss = ::close,
        title = { DialogTitle("Reset all game playlists?") },
        buttons = {
            TextButton("Cancel", ::close)
            TextButton(if (edited.size == 1) "Reset 1 playlist" else "Reset ${edited.size} playlists", {
                Pools.resetAll()
                close()
            }, style = ControlStyle.Danger)
        },
    ) {
        Text("Restores the default songs in these game playlists:", color = OneConfigTheme.current.textColorSecondary)
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (pool in edited) {
                val added = Pools.members(pool).count { it.source == Pools.Source.ADDED || it.source == Pools.Source.MISSING }
                val removed = pool.baseline.count { b -> Pools.members(pool).none { it.location == b.location } }
                Text("${pool.title} · $added added, $removed removed")
            }
        }
    }
}

private val pickingImage = AtomicBoolean(false)

private fun pickImage(onPicked: (ByteArray?, String?) -> Unit) {
    if (!pickingImage.compareAndSet(false, true)) return
    Thread {
        var bytes: ByteArray? = null
        var error: String? = null
        try {
            val path = TinyFdApi.getInstance().openFileSelector("Choose cover image", null, arrayOf("*.png", "*.jpg", "*.jpeg"), "Images")
            if (path != null) {
                bytes = runCatching { Files.readAllBytes(path) }.getOrNull()?.takeIf { data ->
                    when {
                        data.size > Playlists.MAX_COVER_BYTES -> {
                            error = "Image is over 4 MB."
                            false
                        }
                        runCatching { ImageLoader.fromBytes(data) }.getOrNull() == null -> {
                            error = "Couldn't read this image. Use a PNG or JPEG."
                            false
                        }
                        else -> true
                    }
                }
            }
        } finally {
            mc.execute {
                try {
                    onPicked(bytes, error)
                } finally {
                    pickingImage.set(false)
                }
            }
        }
    }.apply { isDaemon = true; name = "cuemymusic-file-picker" }.start()
}
