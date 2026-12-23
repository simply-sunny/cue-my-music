@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.library.*
import mix.cuemymusic.client.player.*
import org.polyfrost.compose.render.ImageLoader
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.api.TinyFdApi
import org.polyfrost.oneconfig.api.ui.v1.components.*
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

private const val DESCRIPTION_MAX = 300
private const val NAME_MAX = 100

internal fun songStatus(): String = when (SongStore.phase) {
    SongStore.Phase.CHECKING -> "Checking for missing songs…"
    SongStore.Phase.READY -> "${missingSongs()} ready to download"
    SongStore.Phase.DOWNLOADING -> "Downloading ${percent()}%"
    SongStore.Phase.DONE -> "Download complete"
    SongStore.Phase.FAILED -> "Download incomplete"
    SongStore.Phase.IDLE -> ""
}

private fun missingSongs() = "${if (SongStore.count == 1) "1 song" else "${SongStore.count} songs"} (${megabytes(SongStore.total)})"

private fun megabytes(bytes: Long) = "${(bytes + 500_000) / 1_000_000} MB"

private fun percent() = if (SongStore.total <= 0) 0 else (SongStore.done * 100 / SongStore.total).toInt().coerceIn(0, 100)

@Composable
private fun SongDialog() {
    val dismiss = { SongStore.popup = false }
    val phase = SongStore.phase
    val title = when (phase) {
        SongStore.Phase.READY -> "Download missing songs?"
        SongStore.Phase.DOWNLOADING -> "Downloading songs"
        SongStore.Phase.DONE -> "Download complete"
        else -> "Download incomplete"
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
            SongStore.Phase.READY -> Text("${Presets.label(CueConfig.poolPreset)} uses songs not included in this version of Minecraft. Download ${missingSongs()} from Mojang into this instance.", color = secondary)
            SongStore.Phase.DOWNLOADING -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${percent()}% of ${megabytes(SongStore.total)}. Closing this keeps the download running.", color = secondary)
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(OneConfigTheme.current.textColorSecondary.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(percent() / 100f).height(6.dp).background(OneConfigTheme.current.textColor))
                }
            }
            SongStore.Phase.DONE -> Text("Downloaded songs are now in your library and game playlists.", color = secondary)
            else -> Text("Check your connection and try again. Songs that finished downloading are kept.", color = secondary)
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
            MusicPage.reconcileLibrary()
        }
        Dialog.ResetPools -> ResetPoolsDialog()
        is Dialog.ResetPool -> Confirm(
            "Reset \"${shown.pool.title}\"?",
            "Restores its default songs. Other game playlists are unaffected.",
            "Reset",
        ) { Pools.reset(shown.pool) }
        is Dialog.ResetSettings -> ResetSettingsDialog(shown.scope)
    }
}

@Composable
private fun ResetSettingsDialog(scope: ResetScope) {
    val (name, restored) = when (scope) {
        ResetScope.MUSIC -> "playback" to "Music Frequency, Soundtrack Version, Show Albums, Music Discs, Resume Music, Fade Out on Travel & Reload, and When Away"
        ResetScope.SOUND -> "sound" to "Pitch, Speed, 8D Audio, Normalize Loudness, Ignore Master Volume, Equalizer, and Background Noise"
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
            ResetScope.SOUND -> {
                CuePlayer.settleClock()
                CueConfig.resetSound()
                refreshMasterVolume()
            }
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

@Composable
private fun CreateDialog(shown: Dialog.Create) {
    var name by remember { mutableStateOf("My playlist ${Playlists.all.size + 1}".let { TextFieldValue(it, TextRange(0, it.length)) }) }
    val focus = remember { FocusRequester() }
    val create = {
        val playlist = Playlists.create(name.text.trim().ifEmpty { "My playlist" })
        if (shown.adding.isNotEmpty()) Playlists.addAll(playlist, shown.adding)
        close()
        MusicPage.go(Detail.Open(Collection.Playlist(playlist)))
    }
    ModalDialog(
        onDismiss = ::close,
        title = { DialogTitle("New playlist") },
        buttons = {
            TextButton("Cancel", ::close)
            TextButton("Create", create, style = ControlStyle.Primary)
        },
    ) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        TextField(name, { name = it }, Modifier.fillMaxWidth(), label = "Name", maxLength = NAME_MAX, focusRequester = focus, onSubmit = create)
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
    val choosePhoto = {
        pickImage { bytes, error ->
            problem = error
            if (bytes != null) {
                cover = bytes
                removeCover = false
            }
        }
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
                Cover(shownArt, 160.dp, Glyphs.NOTE, Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = choosePhoto))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton("Choose photo", choosePhoto)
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
                TextField(description, { description = it.take(DESCRIPTION_MAX) }, Modifier.fillMaxWidth(), label = "Description", placeholder = "Optional description", singleLine = false)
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
