package id.sendrift.com.ui.screens.transfer

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.components.InlineTextContentCard
import id.sendrift.com.ui.theme.SendriftIcons
import id.sendrift.com.ui.theme.SendriftMotion
import id.sendrift.com.ui.theme.SendriftThemeExtras
import id.sendrift.com.ui.theme.StatusPill
import id.sendrift.com.ui.theme.rememberReducedMotion

@Composable
internal fun TransferItemsSection(
    items: List<TransferItem>,
    isIncoming: Boolean,
    isCompleted: Boolean,
    onCopyText: (String) -> Unit,
    onOpenUri: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Files in this transfer",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        items.forEach { item ->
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
    val reducedMotion = rememberReducedMotion()
    val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
    val isDone = isCompleted || pct >= 100
    val isMoving = !isDone && pct > 0
    val rowBg by animateColorAsState(
        targetValue = if (isMoving) palette.terracottaContainer else palette.tonalSurface,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "transferItemRowBg",
    )
    val titleColor =
        if (isMoving) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurface
    val subColor =
        if (isMoving) palette.onTerracottaContainer.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(rowBg)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector =
                        when {
                            isDone -> SendriftIcons.CheckCircle
                            isMoving -> SendriftIcons.Downloading
                            else -> SendriftIcons.Clock
                        },
                    contentDescription = null,
                    tint =
                        when {
                            isDone -> palette.sage
                            isMoving -> palette.onTerracottaContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    modifier = Modifier.size(16.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.labelLarge,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text =
                            if (isMoving) {
                                "${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}"
                            } else {
                                formatBytes(item.sizeBytes)
                            },
                        style = SendriftThemeExtras.monoDigitStyle,
                        color = subColor,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            when {
                isMoving -> {
                    Text(
                        text = "$pct%",
                        style = SendriftThemeExtras.monoDigitStyle,
                        color = palette.onTerracottaContainer,
                    )
                }

                isDone -> {
                    StatusPill(
                        label = "Done",
                        containerColor = palette.sageContainer,
                        contentColor = palette.onSageContainer,
                    )
                }

                else -> {
                    StatusPill(
                        label = "Queued",
                        containerColor = palette.insetHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        val textContent = item.textContent?.takeIf { it.isNotBlank() }
        if (textContent != null) {
            InlineTextContentCard(
                text = textContent,
                isLink = item.kind == TransferItemKind.LINK,
                onCopy = { onCopyText(textContent) },
                onOpenLink = { onOpenUri(textContent, "text/plain", "No browser found to open link") },
            )
        }

        if (isCompleted && isIncoming && !item.localUri.isNullOrBlank()) {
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
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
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

private fun savedLocationLabel(item: TransferItem): String {
    val mime = item.mimeType.lowercase()
    return when {
        mime.startsWith("image/") -> "Saved to Pictures/Sendrift"
        mime.startsWith("video/") -> "Saved to Movies/Sendrift"
        else -> "Saved to Downloads/Sendrift"
    }
}
