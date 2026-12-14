package id.sendrift.com.ui.screens.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import id.sendrift.com.features.transfer.data.HistoryEntryGroup
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.displayLabel
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.InlineTextContentCard
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.openUriExternal

@Composable
internal fun AndroidHistoryDetailScreen(
    group: HistoryEntryGroup,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val palette = SendriftThemeExtras.palette
    var selectedItemId by remember(group.id) { mutableStateOf(group.items.firstOrNull()?.id) }
    val activeItem = group.items.firstOrNull { it.id == selectedItemId } ?: group.items.firstOrNull()
    val dateStr =
        remember(group.createdAt) {
            java.text.DateFormat
                .getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                .format(java.util.Date(group.createdAt))
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding)
                .padding(top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) {
                Text("← Back to history")
            }
            TextButton(onClick = onDelete) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if (group.isFolder) "Folder: ${group.title}" else group.title,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "${if (group.isIncoming) "From" else "To"} ${group.peerName} · ${group.peerOs.displayLabel()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        label =
                            when (group.status) {
                                TransferRecordStatus.COMPLETED -> "Completed"
                                TransferRecordStatus.FAILED -> "Failed"
                                TransferRecordStatus.CANCELLED -> "Cancelled"
                            },
                        containerColor =
                            when (group.status) {
                                TransferRecordStatus.COMPLETED -> palette.sageContainer
                                TransferRecordStatus.FAILED -> palette.dangerContainer
                                TransferRecordStatus.CANCELLED -> palette.tonalSurface
                            },
                        contentColor =
                            when (group.status) {
                                TransferRecordStatus.COMPLETED -> palette.onSageContainer
                                TransferRecordStatus.FAILED -> palette.onDangerContainer
                                TransferRecordStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetadataTile(
                        label = "Size",
                        value = formatBytes(group.totalBytes),
                        modifier = Modifier.weight(1f),
                    )
                    MetadataTile(
                        label = "Items",
                        value = "${group.items.size}",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetadataTile(
                        label = "Duration",
                        value = formatDurationMs(group.durationMs),
                        modifier = Modifier.weight(1f),
                    )
                    MetadataTile(
                        label = "Avg speed",
                        value = formatAverageSpeed(group.totalBytes, group.durationMs),
                        modifier = Modifier.weight(1f),
                    )
                }
                MetadataTile(
                    label = "Date",
                    value = dateStr,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (group.isFolder && group.items.size > 1) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Files in ${group.title} (${group.items.size})",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    group.items.forEach { item ->
                        val isSelected = item.id == activeItem?.id
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) palette.terracottaContainer else palette.tonalSurface)
                                    .clickable { selectedItemId = item.id }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.relativePath ?: item.fileName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatBytes(item.sizeBytes),
                                style = SendriftThemeExtras.monoDigitStyle,
                                color = if (isSelected) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (activeItem != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = activeItem.relativePath ?: activeItem.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${activeItem.mimeType.ifBlank { "application/octet-stream" }} · ${formatBytes(
                                    activeItem.sizeBytes,
                                )}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        activeItem.savedUri?.takeIf { it.isNotBlank() }?.let { uri ->
                            TextButton(
                                onClick = { openUriExternal(context, uri, activeItem.mimeType) },
                            ) {
                                Text("Open file")
                            }
                        }
                    }

                    activeItem.textContent?.takeIf { it.isNotBlank() }?.let { text ->
                        InlineTextContentCard(
                            text = text,
                            isLink = activeItem.itemKind == TransferItemKind.LINK,
                            onCopy = { onCopyText(text) },
                            onOpenLink = { onOpenLink(text) },
                            maxLines = 20,
                            textStyle = MaterialTheme.typography.bodySmall,
                        )
                    }

                    val imagePreview =
                        remember(activeItem.savedUri, activeItem.mimeType, activeItem.fileName) {
                            loadAndroidImagePreview(context, activeItem.savedUri, activeItem.mimeType, activeItem.fileName)
                        }

                    when {
                        imagePreview != null -> {
                            Image(
                                bitmap = imagePreview,
                                contentDescription = activeItem.fileName,
                                contentScale = ContentScale.Fit,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 360.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                            )
                        }
                        activeItem.textContent.isNullOrBlank() -> {
                            Text(
                                text =
                                    if (!activeItem.savedUri.isNullOrBlank()) {
                                        "Preview is only available for image files. Tap Open file to view it."
                                    } else {
                                        "File reference is no longer available."
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(10.dp))
                .background(palette.tonalSurface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatDurationMs(durationMs: Long): String {
    if (durationMs <= 0L) return "—"
    if (durationMs < 1000L) return "< 1s"
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return if (minutes > 0L) "${minutes}m ${seconds}s" else "${seconds}s"
}

private fun formatAverageSpeed(
    totalBytes: Long,
    durationMs: Long,
): String {
    if (totalBytes <= 0L || durationMs <= 0L) return "—"
    val bytesPerSec = (totalBytes.toDouble() * 1000.0 / durationMs.toDouble()).toLong().coerceAtLeast(1L)
    return "${formatBytes(bytesPerSec)}/s"
}

private val androidImageExtensions =
    setOf("png", "jpg", "jpeg", "avif", "webp", "gif", "svg", "bmp", "ico", "tif", "tiff", "heic", "heif", "jxl")

private fun loadAndroidImagePreview(
    context: android.content.Context,
    savedUri: String?,
    mimeType: String,
    fileName: String,
): ImageBitmap? {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val isImage = mimeType.startsWith("image/", ignoreCase = true) || ext in androidImageExtensions
    if (savedUri.isNullOrBlank() || !isImage) return null
    return runCatching {
        val uri = savedUri.toUri()
        val bounds =
            android.graphics.BitmapFactory
                .Options()
                .apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
        }
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        val sample = if (maxDim > 640) (maxDim / 320).coerceAtLeast(1) else 1
        val opts =
            android.graphics.BitmapFactory
                .Options()
                .apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            android.graphics.BitmapFactory
                .decodeStream(stream, null, opts)
                ?.asImageBitmap()
        }
    }.getOrNull()
}
