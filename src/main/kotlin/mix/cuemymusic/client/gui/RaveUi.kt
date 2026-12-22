@file:OptIn(ExperimentalOneConfigUiApi::class, ExperimentalFoundationApi::class)

package mix.cuemymusic.client.gui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.rave.RaveManager
import mix.cuemymusic.client.rave.RavePackManager
import mix.cuemymusic.client.rave.RaveParticipant
import mix.cuemymusic.client.rave.RaveParticipantStatus
import mix.cuemymusic.client.rave.RavePermissions
import mix.cuemymusic.client.rave.RaveRole
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.Switch
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import kotlin.math.abs

private val HEAD_COLORS = listOf(
    Color(0xFF4C8DF6),
    Color(0xFF57C98E),
    Color(0xFFE08B4F),
    Color(0xFFB56CE2),
    Color(0xFFE05D72),
    Color(0xFF4BB8C9),
)

@Composable
internal fun SkinHead(
    uuid: String?,
    name: String?,
    size: Dp = 20.dp,
    isHost: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (uuid == null) return
    val theme = OneConfigTheme.current
    val display = name?.takeIf { it.isNotBlank() } ?: uuid.take(8)
    val label = if (isHost) "$display (Host)" else display
    val color = HEAD_COLORS[abs(uuid.hashCode()) % HEAD_COLORS.size]
    val initial = display.firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    TooltipArea(
        tooltip = {
            Box(
                Modifier.clip(RoundedCornerShape(6.dp))
                    .background(theme.pageBackground)
                    .border(1.dp, theme.borderColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(label, style = OneConfigTheme.typography.small)
            }
        },
        modifier = modifier,
    ) {
        Box(
            Modifier.size(size)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
                .then(if (isHost) Modifier.border(1.5.dp, OneConfigTheme.accent, RoundedCornerShape(4.dp)) else Modifier)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Text(initial, color = Color.White, style = OneConfigTheme.typography.small.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
internal fun RavePanel() {
    val theme = OneConfigTheme.current
    var showParticipants by remember { mutableStateOf(false) }
    var showHostSettings by remember { mutableStateOf(false) }
    var showGuestSettings by remember { mutableStateOf(false) }

    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 12.dp, end = 12.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (RaveManager.active) "${RaveManager.hostName}'s Rave" else "Rave",
                Modifier.weight(1f),
                style = OneConfigTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (RaveManager.active) {
                val count = RaveManager.participants.size
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable { showParticipants = !showParticipants }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (p in RaveManager.participants.take(4)) {
                        SkinHead(p.uuid, p.name, size = 18.dp, isHost = p.role == RaveRole.HOST)
                    }
                    Text("$count", style = OneConfigTheme.typography.small, color = theme.textColorSecondary)
                }
            }
            GlyphButton(Glyphs.CLOSE, "Hide Rave", false) { MusicPage.toggleRave() }
        }
        ScrollContainer(list, Modifier.weight(1f), scrollbar = false) {
        LazyColumn(Modifier.fillMaxSize(), list) {
        item {
        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RaveManager.statusBanner?.let { banner ->
            Text(banner, style = OneConfigTheme.typography.small, color = theme.textColorSecondary)
        }

        when {
            !RaveManager.polyPlusAvailable -> {
                Text(
                    "Rave needs a version of PolyPlus that supports it.",
                    style = OneConfigTheme.typography.small,
                    color = theme.textColorSecondary,
                )
            }

            RaveManager.party == null -> {
                Text(
                    "Join or create a PolyPlus party to listen together in a Rave.",
                    style = OneConfigTheme.typography.small,
                    color = theme.textColorSecondary,
                )
            }

            !RaveManager.active -> {
                val invite = RaveManager.pendingInvite
                if (invite != null && invite.partyId == RaveManager.party?.partyId) {
                    Text(
                        "Your party has an active Rave (${invite.hostName}).",
                        style = OneConfigTheme.typography.small,
                        color = theme.textColorSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val label = when {
                            RaveManager.rejoinPending -> "Requested..."
                            RaveManager.kickedFromCurrent -> "Request to rejoin"
                            else -> "Join Rave"
                        }
                        TextButton(label, { if (!RaveManager.rejoinPending) RaveManager.joinRave() })
                    }
                } else {
                    Text(
                        "Listen to your queue together with your PolyPlus party.",
                        style = OneConfigTheme.typography.small,
                        color = theme.textColorSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton("Start a Rave", { RaveManager.startRave() })
                    }
                }
            }

            else -> {
                if (RaveManager.localMissingAudio) {
                    Text(
                        "This track is unavailable on your device.",
                        style = OneConfigTheme.typography.small,
                        color = Color(0xFFE08B4F),
                    )
                }

                // Participant Popover / Drawer
                if (showParticipants) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(theme.pageBackground)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Participants", style = OneConfigTheme.typography.small, color = theme.textColorSecondary)
                        for (p in RaveManager.participants) {
                            ParticipantRow(p)
                        }
                    }
                }

                // Resource Pack Consents / Downloads
                if (RavePackManager.packStatuses.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Shared Packs", style = OneConfigTheme.typography.small, color = theme.textColorSecondary)
                        for ((sha, st) in RavePackManager.packStatuses) {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(theme.pageBackground).padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(st.offer.name, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val sub = when (st.state) {
                                        RavePackManager.PackDownloadState.PENDING_CONSENT -> "From ${st.offer.ownerName} (${st.offer.sizeBytes / 1024} KB)"
                                        RavePackManager.PackDownloadState.DOWNLOADING -> "Downloading ${(st.progress * 100).toInt()}%"
                                        RavePackManager.PackDownloadState.READY -> "Ready"
                                        RavePackManager.PackDownloadState.DECLINED -> "Declined (local silence)"
                                        RavePackManager.PackDownloadState.FAILED -> st.error ?: "Download failed"
                                    }
                                    Text(sub, style = OneConfigTheme.typography.small, color = theme.textColorSecondary)
                                }
                                when (st.state) {
                                    RavePackManager.PackDownloadState.PENDING_CONSENT,
                                    RavePackManager.PackDownloadState.FAILED,
                                    RavePackManager.PackDownloadState.DECLINED -> {
                                        TextButton("Download", {
                                            RaveManager.acceptPack(sha)
                                        })
                                    }
                                    RavePackManager.PackDownloadState.DOWNLOADING -> {
                                        TextButton("Cancel", { RavePackManager.cancelDownload(sha) })
                                    }
                                    RavePackManager.PackDownloadState.READY -> {}
                                }
                            }
                        }
                    }
                }

                // Controls Row
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (RaveManager.isHost) {
                        TextButton(if (showHostSettings) "Hide settings" else "Guest settings", { showHostSettings = !showHostSettings })
                        TextButton("End Rave", { RaveManager.endRave() })
                    } else {
                        TextButton(if (showGuestSettings) "Hide settings" else "Options", { showGuestSettings = !showGuestSettings })
                        TextButton("Leave Rave", { RaveManager.leaveRave() })
                    }
                }

                if (RaveManager.isHost && showHostSettings) {
                    val perms = RaveManager.permissions
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RaveToggleRow("Guests can control playback", perms.allowPlayback) {
                            RaveManager.updatePermissions(perms.copy(allowPlayback = it))
                        }
                        RaveToggleRow("Guests can reorder queue", perms.allowReorder) {
                            RaveManager.updatePermissions(perms.copy(allowReorder = it))
                        }
                        RaveToggleRow("Guests can delete others' songs", perms.allowDeleteOthers) {
                            RaveManager.updatePermissions(perms.copy(allowDeleteOthers = it))
                        }
                        RaveToggleRow("Guests can change repeat", perms.allowRepeat) {
                            RaveManager.updatePermissions(perms.copy(allowRepeat = it))
                        }
                    }
                }

                if (RaveManager.isGuest && showGuestSettings) {
                    var adoptEq by remember { mutableStateOf(CueConfig.raveAdoptHostEq) }
                    var retainPacks by remember { mutableStateOf(CueConfig.raveRetainPacks) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RaveToggleRow("Adopt host equalizer", adoptEq) {
                            adoptEq = it
                            CueConfig.raveAdoptHostEq = it
                            CueConfig.save()
                        }
                        RaveToggleRow("Retain Rave packs on exit", retainPacks) {
                            retainPacks = it
                            CueConfig.raveRetainPacks = it
                            CueConfig.save()
                        }
                    }
                }
            }
        }
        if (RaveManager.polyPlusAvailable && !RaveManager.active) {
            var invitations by remember { mutableStateOf(CueConfig.raveInvitations) }
            RaveToggleRow("Rave invitations", invitations) {
                invitations = it
                CueConfig.raveInvitations = it
                CueConfig.save()
            }
        }
        }
        }
        }
        }
    }
}

@Composable
private fun ParticipantRow(p: RaveParticipant) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SkinHead(p.uuid, p.name, size = 20.dp, isHost = p.role == RaveRole.HOST)
        Column(Modifier.weight(1f)) {
            Text(p.name, style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val statusText = when (p.status) {
                RaveParticipantStatus.TUNED_IN -> if (p.muted) "Muted" else "Tuned in"
                RaveParticipantStatus.DOWNLOADING -> "Downloading ${((p.downloadProgress ?: 0f) * 100).toInt()}%"
                RaveParticipantStatus.RELOADING -> "Reloading"
                RaveParticipantStatus.RECONNECTING -> "Reconnecting"
                RaveParticipantStatus.MISSING_AUDIO -> "Missing audio"
                RaveParticipantStatus.MUTED -> "Muted"
            }
            Text(statusText, style = OneConfigTheme.typography.small, color = theme.textColorSecondary)
        }
        if (RaveManager.isHost && p.role != RaveRole.HOST) {
            TextButton("Remove", { RaveManager.kickParticipant(p.uuid) })
        }
    }
}

@Composable
private fun RaveToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), style = OneConfigTheme.typography.small)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
