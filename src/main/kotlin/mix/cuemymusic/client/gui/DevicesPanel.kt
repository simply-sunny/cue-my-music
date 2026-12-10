@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.DeviceProfile
import mix.cuemymusic.client.config.DeviceProfiles
import mix.cuemymusic.client.player.Devices
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.Switch
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/** Where the music plays, from the player bar as Spotify's Connect panel is: the device playing, the others, and what each does when it comes and goes. */
@Composable
internal fun DevicesPanel() {
    val theme = OneConfigTheme.current
    val list = rememberLazyListState()
    var available by remember { mutableStateOf(Devices.all()) }
    var current by remember { mutableStateOf(Devices.selected()) }
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            available = Devices.all()
            current = Devices.selected()
            if (round++ % BATTERY_EVERY == 0) Devices.refreshBatteries()
            delay(1000)
        }
    }
    val others = available.map { Devices.display(it) }.distinct().filter { it != NO_DEVICE && it != current }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 12.dp, end = 12.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Connect", Modifier.weight(1f), style = OneConfigTheme.typography.titleSmall)
            GlyphButton(Glyphs.CLOSE, "Hide devices", false) { MusicPage.devicesOpen = false }
        }
        ScrollContainer(list, Modifier.kinetic(list).weight(1f), scrollbar = false) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(end = 4.dp)) {
                item { Spacer(Modifier.height(8.dp)) }
                if (current != null) {
                    item { DeviceRow(current!!, true, available) { current = it } }
                    item { Spacer(Modifier.height(4.dp)) }
                }
                if (others.isNotEmpty()) {
                    item { PanelLabel("Other devices") }
                    others.forEach { item(key = it) { DeviceRow(it, false, available) { name -> current = name } } }
                }
                if (current == null && others.isEmpty()) {
                    item {
                        EmptyState(
                            if (Devices.supported) "No output devices found" else "Device switching isn't supported in this version",
                            icon = "info",
                        )
                    }
                }
                if (Devices.supported) {
                    item { Spacer(Modifier.height(12.dp)) }
                    item {
                        val source = remember { MutableInteractionSource() }
                        val hovered by source.collectIsHoveredAsState()
                        Box(Modifier.hoverable(source)) {
                            Card {
                                OptionRow("Device settings", null, onClick = { openDeviceSettings() }) {
                                    if (hovered) Image(GlyphPainter(Glyphs.CHEVRON_RIGHT, theme.textColorSecondary), null, Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun DeviceRow(name: String, playing: Boolean, available: List<String>, onPick: (String) -> Unit) {
    val theme = OneConfigTheme.current
    val battery = Devices.batteries[name]
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
            .then(if (playing) Modifier.background(theme.componentBackground) else Modifier)
            .clickable { available.firstOrNull { Devices.display(it) == name }?.let { Devices.use(it); onPick(name) } }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(if (playing) OneConfigTheme.accent else theme.componentBackground), contentAlignment = Alignment.Center) {
            Image(GlyphPainter(deviceGlyph(name), if (playing) Color.White else theme.textColorSecondary), null, Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (playing) OneConfigTheme.accent else theme.textColor)
            val detail = listOfNotNull(
                if (playing) "Playing now" else null,
                if (name == Devices.systemDefault) "System default" else null,
                battery?.let { "$it%" },
            ).joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (playing) OneConfigTheme.accent else theme.textColorSecondary, style = OneConfigTheme.typography.small)
        }
    }
}

private fun deviceGlyph(name: String): Glyph =
    if (Regex("airpods|buds|headphone|headset|earphone|earbud|wh-|wf-|beats", RegexOption.IGNORE_CASE).containsMatchIn(name)) Glyphs.HEADPHONES
    else if (Regex("speaker|macbook|display|built-in", RegexOption.IGNORE_CASE).containsMatchIn(name)) Glyphs.LAPTOP
    else Glyphs.SPEAKER

@Composable
private fun PanelLabel(text: String) {
    Text(
        text,
        Modifier.padding(top = 16.dp, bottom = 8.dp, start = 4.dp),
        color = OneConfigTheme.current.textColorSecondary,
        style = OneConfigTheme.typography.small.copy(fontWeight = FontWeight.SemiBold),
    )
}

private const val NO_DEVICE = "(None)"
private const val BATTERY_EVERY = 15
