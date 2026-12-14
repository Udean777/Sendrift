package id.sendrift.com.ui.screens.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.HistoryEntryGroup
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.displayLabel
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.InlineTextContentCard
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import java.text.DateFormat
import java.util.Date

@Composable
internal fun HistoryRecordRow(
    group: HistoryEntryGroup,
    onClick: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val record = group.primaryItem
    val palette = SendriftThemeExtras.palette
    val (avatarBg, avatarFg, avatarIcon) =
        when {
            group.status == TransferRecordStatus.FAILED ->
                Triple(palette.dangerContainer, palette.onDangerContainer, SendriftIcons.Warning)

            group.isFolder ->
                Triple(palette.terracottaContainer, palette.onTerracottaContainer, SendriftIcons.File)

            record.itemKind == TransferItemKind.LINK ->
                Triple(palette.tonalSurface, MaterialTheme.colorScheme.onSurfaceVariant, SendriftIcons.Link)

            record.mimeType.startsWith("image/") ->
                Triple(palette.sageContainer, palette.onSageContainer, SendriftIcons.Image)

            record.itemKind == TransferItemKind.FILE || record.itemKind == TransferItemKind.MEDIA ->
                Triple(palette.tonalSurface, MaterialTheme.colorScheme.onSurfaceVariant, SendriftIcons.File)

            group.isIncoming && group.status == TransferRecordStatus.COMPLETED ->
                Triple(palette.terracottaContainer, palette.onTerracottaContainer, SendriftIcons.ReceiveArrow)

            group.isIncoming ->
                Triple(palette.tonalSurface, MaterialTheme.colorScheme.onSurfaceVariant, SendriftIcons.ReceiveArrow)

            else ->
                Triple(palette.tonalSurface, MaterialTheme.colorScheme.onSurface, SendriftIcons.SendArrow)
        }
    val (statusLabel, statusBg, statusFg) =
        when (group.status) {
            TransferRecordStatus.COMPLETED ->
                Triple("Completed", palette.sageContainer, palette.onSageContainer)

            TransferRecordStatus.FAILED ->
                Triple("Failed", palette.dangerContainer, palette.onDangerContainer)

            TransferRecordStatus.CANCELLED ->
                Triple("Cancelled", palette.tonalSurface, MaterialTheme.colorScheme.onSurfaceVariant)
        }

    SendriftCard(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        contentPadding = 12.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(avatarBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = avatarIcon,
                            contentDescription = null,
                            tint = avatarFg,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                "${if (group.isIncoming) "From" else "To"} ${group.peerName} · " +
                                    group.peerOs.displayLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    label = statusLabel,
                    containerColor = statusBg,
                    contentColor = statusFg,
                )
            }

            if (!group.isFolder) {
                val textContent = record.textContent?.takeIf { it.isNotBlank() }
                if (textContent != null) {
                    InlineTextContentCard(
                        text = textContent,
                        isLink = record.itemKind == TransferItemKind.LINK,
                        onCopy = { onCopyText(textContent) },
                        onOpenLink = { onOpenLink(textContent) },
                        maxLines = 4,
                        textStyle = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            HorizontalDivider(color = palette.border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val countLabel = if (group.isFolder) "${group.items.size} items · " else ""
                Text(
                    text = "$countLabel${formatBytes(group.totalBytes)} · LAN",
                    style = SendriftThemeExtras.monoDigitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val formattedDate =
                        remember(group.createdAt) {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(group.createdAt))
                        }
                    Text(
                        text = formattedDate,
                        style = SendriftThemeExtras.monoDigitStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.Trash,
                            contentDescription = "Delete record",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
