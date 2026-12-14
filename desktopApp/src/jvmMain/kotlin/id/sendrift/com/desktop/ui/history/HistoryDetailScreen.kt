package id.sendrift.com.desktop.ui.history

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.DesktopViewport
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.transfer.ReceivedTextField
import id.sendrift.com.features.transfer.data.HistoryEntryGroup
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.presentation.formatBytes
import java.awt.Desktop
import java.io.File
import java.net.URI
import javax.imageio.ImageIO

@Composable
internal fun DesktopHistoryDetailScreen(
    group: HistoryEntryGroup,
    formattedDate: String,
    viewport: DesktopViewport,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    var selectedItemId by remember(group.id) { mutableStateOf(group.items.firstOrNull()?.id) }
    val selectedItem = group.items.find { it.id == selectedItemId } ?: group.items.firstOrNull()
    val durationLabel =
        if (group.durationMs > 0) "${"%.1f".format(group.durationMs / 1000.0)}s" else "—"
    val speedLabel =
        if (group.durationMs > 0 && group.totalBytes > 0) {
            val bytesPerSec = group.totalBytes.toDouble() / (group.durationMs / 1000.0)
            "${formatBytes(bytesPerSec.toLong())}/s"
        } else {
            "—"
        }

    Column(
        modifier = modifier.fillMaxWidth(),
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
                Text("Delete transfer", color = palette.danger)
            }
        }

        SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (group.isFolder) "Folder: ${group.title}" else group.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val directionLabel = if (group.isIncoming) "Received from" else "Sent to"
                Text(
                    text = "$directionLabel ${group.peerName} (${group.peerOs.name}) · ${group.status.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column {
                        Text("Total size", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatBytes(group.totalBytes), style = DesktopThemeExtras.metricStyle)
                    }
                    Column {
                        Text("Items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${group.items.size}", style = DesktopThemeExtras.metricStyle)
                    }
                    Column {
                        Text("Duration", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(durationLabel, style = DesktopThemeExtras.metricStyle)
                    }
                    Column {
                        Text("Avg speed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(speedLabel, style = DesktopThemeExtras.metricStyle)
                    }
                    Column {
                        Text("Date", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formattedDate, style = DesktopThemeExtras.metricStyle)
                    }
                }
            }
        }

        val showExplorerSplit = group.items.size > 1 && viewport != DesktopViewport.COMPACT
        if (showExplorerSplit) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SendriftCard(modifier = Modifier.weight(0.42f), contentPadding = 12.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (group.isFolder) "Files in ${group.title}" else "Items (${group.items.size})",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(group.items, key = { it.id }) { item ->
                                val isSelected = selectedItem?.id == item.id
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) palette.terracottaContainer else Color.Transparent)
                                            .clickable { selectedItemId = item.id }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = item.relativePath ?: item.fileName,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = formatBytes(item.sizeBytes),
                                        style = DesktopThemeExtras.metricStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                if (selectedItem != null) {
                    DesktopItemPreviewCard(
                        item = selectedItem,
                        modifier = Modifier.weight(0.58f),
                    )
                }
            }
        } else {
            if (group.items.size > 1) {
                SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(group.items, key = { it.id }) { item ->
                            val isSelected = selectedItem?.id == item.id
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) palette.terracottaContainer else Color.Transparent)
                                        .clickable { selectedItemId = item.id }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = item.relativePath ?: item.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(formatBytes(item.sizeBytes), style = DesktopThemeExtras.metricStyle)
                            }
                        }
                    }
                }
            }
            if (selectedItem != null) {
                DesktopItemPreviewCard(item = selectedItem, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DesktopItemPreviewCard(
    item: TransferHistoryRecord,
    modifier: Modifier = Modifier,
) {
    SendriftCard(modifier = modifier, contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.relativePath ?: item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.mimeType} · ${formatBytes(item.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item.savedUri?.let { uriStr ->
                    val file = runCatching { File(URI.create(uriStr)) }.getOrNull()
                    if (file != null && file.exists() && Desktop.isDesktopSupported()) {
                        TextButton(onClick = { runCatching { Desktop.getDesktop().open(file) } }) {
                            Text("Open file")
                        }
                    }
                }
            }
            item.textContent?.takeIf { it.isNotBlank() }?.let { text ->
                ReceivedTextField(item.itemKind, text)
            }
            val previewBitmap =
                remember(item.savedUri, item.mimeType, item.fileName) {
                    loadDesktopImagePreview(item.savedUri, item.mimeType, item.fileName)
                }
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = item.fileName,
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .clip(RoundedCornerShape(10.dp)),
                )
            } else if (item.textContent.isNullOrBlank()) {
                Text(
                    text = "Preview is only available for image files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val desktopImageExtensions =
    setOf("png", "jpg", "jpeg", "avif", "webp", "gif", "svg", "bmp", "ico", "tif", "tiff", "heic", "heif", "jxl")

private fun loadDesktopImagePreview(
    savedUri: String?,
    mimeType: String,
    fileName: String,
): ImageBitmap? {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val isImage = mimeType.startsWith("image/", ignoreCase = true) || ext in desktopImageExtensions
    if (savedUri.isNullOrBlank() || !isImage) return null
    return runCatching {
        val file = File(URI.create(savedUri))
        if (!file.exists()) return null
        runCatching {
            org.jetbrains.skia.Image
                .makeFromEncoded(file.readBytes())
                .toComposeImageBitmap()
        }.getOrNull() ?: ImageIO.read(file)?.toComposeImageBitmap()
    }.getOrNull()
}
