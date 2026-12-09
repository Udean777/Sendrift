package id.sendrift.com.ui.screens.transfer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.InlineTextContentCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras

@Composable
internal fun TransferItemsList(
    items: List<TransferItem>,
    isIncoming: Boolean,
    isCompleted: Boolean,
    onCopyText: (String) -> Unit,
    onOpenUri: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = items,
            key = { it.id },
            contentType = { "transfer_item" },
        ) { item ->
            TransferItemRowCard(
                item = item,
                isIncoming = isIncoming,
                isCompleted = isCompleted,
                onCopyText = onCopyText,
                onOpenUri = onOpenUri,
            )
        }
    }
}

@Composable
private fun TransferItemRowCard(
    item: TransferItem,
    isIncoming: Boolean,
    isCompleted: Boolean,
    onCopyText: (String) -> Unit,
    onOpenUri: (String, String, String) -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val badgeText = itemBadgeLabel(item)
    val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
    val isDone = pct >= 100
    val barColor = if (isDone) palette.emeraldGreen else palette.cobaltBlue
    val trackColor = if (isDone) palette.emeraldContainer else palette.cobaltContainer

    SendriftPanel(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 12.dp,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDone) palette.emeraldContainer else palette.cobaltContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDone) palette.onEmeraldContainer else palette.onCobaltContainer,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}",
                        style = SendriftThemeExtras.monoDigitStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = barColor,
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { item.progress },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                color = barColor,
                trackColor = trackColor,
            )

            val textContent = item.textContent?.takeIf { it.isNotBlank() }
            if (textContent != null) {
                Spacer(Modifier.height(12.dp))
                InlineTextContentCard(
                    text = textContent,
                    isLink = item.kind == TransferItemKind.LINK,
                    onCopy = { onCopyText(textContent) },
                    onOpenLink = { onOpenUri(textContent, "text/plain", "No browser found to open link") },
                )
            }
            if (isCompleted && isIncoming && !item.localUri.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = savedLocationLabel(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            onOpenUri(
                                item.localUri.orEmpty(),
                                item.mimeType,
                                "No app installed to open ${item.fileName}",
                            )
                        },
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.ExternalLink,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open")
                    }
                }
            }
        }
    }
}

private fun itemBadgeLabel(item: TransferItem): String =
    when (item.kind) {
        TransferItemKind.LINK -> "LINK"
        TransferItemKind.TEXT -> "TEXT"
        TransferItemKind.MEDIA -> {
            val mime = item.mimeType.lowercase()
            when {
                mime.startsWith("image/") -> "IMG"
                mime.startsWith("video/") -> "VID"
                else -> "MED"
            }
        }

        TransferItemKind.FILE ->
            item.fileName
                .substringAfterLast('.', "")
                .uppercase()
                .take(4)
                .ifBlank { "FILE" }
    }

private fun savedLocationLabel(item: TransferItem): String {
    val mime = item.mimeType.lowercase()
    return when {
        mime.startsWith("image/") -> "Saved to Pictures/Sendrift"
        mime.startsWith("video/") -> "Saved to Movies/Sendrift"
        else -> "Saved to Downloads/Sendrift"
    }
}
