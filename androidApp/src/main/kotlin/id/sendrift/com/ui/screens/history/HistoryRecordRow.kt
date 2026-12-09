package id.sendrift.com.ui.screens.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.displayLabel
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.InlineTextContentCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag

@Composable
internal fun HistoryRecordRow(
    record: TransferHistoryRecord,
    onCopyText: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val dirBg = if (record.isIncoming) palette.emeraldContainer else palette.cobaltContainer
    val dirFg = if (record.isIncoming) palette.onEmeraldContainer else palette.onCobaltContainer
    val dirIcon = if (record.isIncoming) SendriftIcons.ReceiveArrow else SendriftIcons.SendArrow

    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 12.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (record.textContent.isNullOrBlank()) 0.dp else 12.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(dirBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = dirIcon,
                        contentDescription = if (record.isIncoming) "Incoming" else "Outgoing",
                        tint = dirFg,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text =
                            "${if (record.isIncoming) "From" else "To"} ${record.peerName} " +
                                "(${record.peerOs.displayLabel()}) · ${formatBytes(record.sizeBytes)} · ${record.durationMs} ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusBadge(status = record.status)
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Trash,
                        contentDescription = "Delete record",
                        tint = palette.signalRed,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            val textContent = record.textContent?.takeIf { it.isNotBlank() }
            if (textContent != null) {
                InlineTextContentCard(
                    text = textContent,
                    isLink = record.itemKind == TransferItemKind.LINK,
                    onCopy = { onCopyText(textContent) },
                    onOpenLink = { onOpenLink(textContent) },
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(status: TransferRecordStatus) {
    val palette = SendriftThemeExtras.palette
    val (bg, fg) =
        when (status) {
            TransferRecordStatus.COMPLETED -> palette.emeraldContainer to palette.onEmeraldContainer
            TransferRecordStatus.FAILED -> palette.signalRedContainer to palette.onSignalRedContainer
            TransferRecordStatus.CANCELLED -> palette.amberContainer to palette.onAmberContainer
        }
    StatusTag(
        label = status.name,
        containerColor = bg,
        contentColor = fg,
    )
}
