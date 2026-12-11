package id.sendrift.com.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftModalOverlay
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.transferItemIcon
import kotlinx.coroutines.delay

@Composable
internal fun PayloadReviewRow(item: TransferItem) {
    val palette = SendriftThemeExtras.palette
    val iconTint =
        when {
            item.kind == TransferItemKind.LINK || item.kind == TransferItemKind.TEXT -> {
                MaterialTheme.colorScheme.onSurface
            }

            item.mimeType.startsWith("image/") ||
                item.mimeType.startsWith("video/") ||
                item.mimeType.startsWith("audio/") -> palette.sage

            else -> palette.terracotta
        }
    val typeLabel =
        when {
            item.kind == TransferItemKind.LINK -> "Web link"
            item.kind == TransferItemKind.TEXT -> "Note"
            item.mimeType.startsWith("image/") -> "Photo"
            item.mimeType.startsWith("video/") -> "Video"
            item.mimeType.startsWith("audio/") -> "Audio"
            else -> "Document"
        }

    Column(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.tonalSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = transferItemIcon(item),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (item.kind == TransferItemKind.LINK) "URL" else formatBytes(item.sizeBytes),
                style = SendriftThemeExtras.monoDigitStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val snippet = item.textContent?.takeIf { it.isNotBlank() }
        if (snippet != null) {
            Text(
                text = snippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun TransferPrompt(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    SendriftModalOverlay(
        visible = true,
        onDismiss = onDismiss,
        dismissible = true,
    ) {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VerificationDetails(
    code: String,
    expiresAtMs: Long,
) {
    if (code.isBlank()) return
    val palette = SendriftThemeExtras.palette
    val digits = code.padEnd(4, ' ').take(4).toList()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            digits.forEach { digit ->
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.terracottaContainer)
                            .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = digit.toString(),
                        style =
                            MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 32.sp,
                                lineHeight = 38.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                        color = palette.onTerracottaContainer,
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                label = "Local LAN · Direct P2P",
                containerColor = palette.sageContainer,
                contentColor = palette.onSageContainer,
                leading = {
                    Icon(
                        imageVector = SendriftIcons.Lock,
                        contentDescription = null,
                        tint = palette.onSageContainer,
                        modifier = Modifier.size(14.dp),
                    )
                },
            )
            if (expiresAtMs > 0L) {
                val remaining =
                    produceState(
                        ((expiresAtMs - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0),
                        expiresAtMs,
                    ) {
                        value = ((expiresAtMs - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
                        while (value > 0) {
                            delay(1000)
                            value = ((expiresAtMs - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
                        }
                    }
                Text(
                    text = if (remaining.value > 0) "${remaining.value}s left" else "Expired",
                    style = SendriftThemeExtras.monoDigitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
