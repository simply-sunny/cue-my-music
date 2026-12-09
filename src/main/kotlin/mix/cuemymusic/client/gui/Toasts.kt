@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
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

/** Ctrl/Cmd+Z brings back the last queue clear, queue removal, playlist deletion or removed songs. */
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

@Composable
internal fun ToastHost(modifier: Modifier) {
    val toast = Toasts.current ?: return
    LaunchedEffect(toast) {
        delay(TOAST_MILLIS)
        if (Toasts.current === toast) Toasts.dismiss()
    }
    val theme = OneConfigTheme.current
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(theme.componentBackground).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(toast.text, color = theme.textColor)
        if (toast.undo) TextButton("Undo", { Undo.undo() })
    }
}
