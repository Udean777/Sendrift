package id.sendrift.com.desktop.ui.transfer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.presentation.formatBytes

@Composable
internal fun RecentTransfersPanel(
    records: List<TransferHistoryRecord>,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val visible = records.take(5)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Recent transfers",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = if (records.isNotEmpty()) "View all (${records.size})" else "History",
                style = MaterialTheme.typography.labelLarge,
                color = palette.terracotta,
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(role = Role.Button, onClick = onViewAll)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        if (visible.isEmpty()) {
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "No transfers yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Completed transfers are stored locally on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                visible.forEachIndexed { index, record ->
                    if (index > 0) {
                        HorizontalDivider(color = palette.border)
                    }
                    val (statusLabel, statusBg, statusFg) =
                        when (record.status) {
                            TransferRecordStatus.COMPLETED ->
                                Triple("Completed", palette.sageContainer, palette.onSageContainer)

                            TransferRecordStatus.FAILED ->
                                Triple("Failed", palette.dangerContainer, palette.onDangerContainer)

                            TransferRecordStatus.CANCELLED ->
                                Triple("Cancelled", palette.inset, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    val (avatarBg, avatarFg, avatarIcon) =
                        when {
                            record.status == TransferRecordStatus.FAILED ->
                                Triple(palette.dangerContainer, palette.onDangerContainer, DesktopIcons.Warning)

                            record.isIncoming && record.status == TransferRecordStatus.COMPLETED ->
                                Triple(palette.terracottaContainer, palette.onTerracottaContainer, DesktopIcons.Download)

                            record.isIncoming ->
                                Triple(palette.inset, MaterialTheme.colorScheme.onSurfaceVariant, DesktopIcons.Download)

                            else ->
                                Triple(palette.inset, MaterialTheme.colorScheme.onSurface, DesktopIcons.Upload)
                        }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(avatarBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = avatarIcon,
                                contentDescription = null,
                                tint = avatarFg,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = record.fileName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val dir = if (record.isIncoming) "From" else "To"
                            Text(
                                text = "$dir ${record.peerName} · ${formatBytes(record.sizeBytes)}",
                                style = DesktopThemeExtras.metricStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusPill(
                            label = statusLabel,
                            background = statusBg,
                            foreground = statusFg,
                        )
                    }
                }
            }
        }
    }
}
