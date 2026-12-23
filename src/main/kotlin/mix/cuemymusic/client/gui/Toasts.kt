@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.library.*
import mix.cuemymusic.client.player.CuePlayer
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.*
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

private const val TOAST_MILLIS = 4000L
private const val UNDO_LIMIT = 10

internal object Toasts {
    class Toast(val text: String, val undo: Boolean)

    var current by mutableStateOf<Toast?>(null)
        private set

    fun show(text: String, undo: Boolean = false) {
        current = Toast(text, undo)
    }

    fun dismiss() {
        current = null
    }
}

internal object Undo {
    private val steps = ArrayList<() -> Unit>()

    fun act(label: String, action: () -> () -> Unit) {
        steps.add(action())
        if (steps.size > UNDO_LIMIT) steps.removeAt(0)
        Toasts.show(label, undo = true)
    }

    fun undo(): Boolean {
        val step = steps.removeLastOrNull() ?: return false
        step()
        Toasts.show("Undone")
        return true
    }
}

internal fun enqueue(tracks: List<Track>, source: String?) = Undo.act("Added to queue") { CuePlayer.enqueueAll(tracks, source) }

internal fun playNext(tracks: List<Track>, source: String?) = Undo.act("Playing next") { CuePlayer.playNext(tracks, source) }

internal fun addTo(playlist: Playlists.Playlist, tracks: List<Track>) = Undo.act("Added to ${playlist.name}") { Playlists.addAll(playlist, tracks) }

internal fun addTo(pool: Pools.Pool, tracks: List<Track>) = Undo.act("Added to ${pool.title}") { Pools.addAll(pool, tracks) }

internal fun removeFrom(pool: Pools.Pool, tracks: List<Track>) = Undo.act("Removed from ${pool.title}") { Pools.removeAll(pool, tracks) }

internal fun dislike(track: Track) {
    if (Dislikes.has(track)) {
        Dislikes.toggle(track)
        return
    }
    Undo.act("Disliked. It won't play automatically.") {
        val liked = Likes.isLiked(track)
        Dislikes.toggle(track)
        CuePlayer.refreshGame();
        {
            if (Dislikes.has(track)) Dislikes.toggle(track)
            if (liked && !Likes.isLiked(track)) Likes.toggle(track)
        }
    }
}

@Composable
internal fun ToastHost(modifier: Modifier) {
    val toast = Toasts.current ?: return
    LaunchedEffect(toast) {
        delay(TOAST_MILLIS)
        if (Toasts.current === toast) Toasts.dismiss()
    }
    val theme = OneConfigTheme.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier.clip(shape).background(theme.componentBackground).border(1.dp, theme.borderColor, shape).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(toast.text, color = theme.textColor)
        if (toast.undo) TextButton("Undo", { Undo.undo() })
    }
}
