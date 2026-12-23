package id.sendrift.com.ui.screens.transfer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.presentation.displayLabel
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.features.transfer.presentation.formatThroughput
import id.sendrift.com.ui.components.PillActionButton
import id.sendrift.com.ui.platform.formatOneDecimalSeconds
import id.sendrift.com.ui.theme.SendriftCard
import id.sendrift.com.ui.theme.SendriftIcons
import id.sendrift.com.ui.theme.SendriftMotion
import id.sendrift.com.ui.theme.SendriftThemeExtras
import id.sendrift.com.ui.theme.rememberReducedMotion

@Composable
internal fun ActiveSessionCard(
    session: TransferSession,
    completed: Boolean,
    paused: Boolean,
    canPause: Boolean,
    throughputBytesPerSecond: Long,
    durationMs: Long,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenUri: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val totalBytes = session.items.sumOf { it.sizeBytes }
    val transferredBytes =
        if (completed) {
            totalBytes
        } else {
            session.items.sumOf { it.bytesTransferred.coerceIn(0L, it.sizeBytes.coerceAtLeast(0L)) }
        }
    val progress =
        when {
            completed -> 1f
            totalBytes > 0L -> (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    SendriftCard(modifier = modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(palette.terracottaContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (session.isIncoming) SendriftIcons.ReceiveArrow else SendriftIcons.SendArrow,
                            contentDescription = null,
                            tint = palette.onTerracottaContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val prefix =
                            when {
                                completed && session.isIncoming -> "Received from"
                                completed -> "Sent to"
                                session.isIncoming -> "Receiving from"
                                else -> "Sending to"
                            }
                        Text(
                            text = "$prefix ${session.peer.name}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val count = session.items.size
                        Text(
                            text = "$count ${if (count == 1) "item" else "items"} · ${session.peer.os.displayLabel()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.terracotta,
                )
            }

            val reducedMotion = rememberReducedMotion()
            val animatedProgress by animateFloatAsState(
                targetValue = progress,
                animationSpec = SendriftMotion.progressSpec(reducedMotion),
                label = "activeSessionProgress",
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                    color = palette.terracotta,
                    trackColor = palette.tonalSurface,
                    strokeCap = StrokeCap.Round,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricWell(
                        label = "Transferred",
                        value = "${formatBytes(transferredBytes)} / ${formatBytes(totalBytes)}",
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        label =
                            when {
                                completed -> "Duration"
                                paused -> "Status"
                                else -> "Speed"
                            },
                        value =
                            when {
                                completed -> formatOneDecimalSeconds(durationMs)
                                paused -> "Paused"
                                else -> formatThroughput(throughputBytesPerSecond)
                            },
                        valueColor = palette.onTerracottaContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalDivider(color = palette.border)

            TransferItemsSection(
                items = session.items,
                isIncoming = session.isIncoming,
                isCompleted = completed,
                onCopyText = onCopyText,
                onOpenUri = onOpenUri,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    completed -> {
                        PillActionButton(
                            label = "Done",
                            icon = SendriftIcons.CheckCircle,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = onDone,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    paused -> {
                        PillActionButton(
                            label = "Resume",
                            icon = SendriftIcons.Play,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = onResume,
                            modifier = Modifier.weight(1f),
                        )
                        PillActionButton(
                            label = "Cancel",
                            icon = SendriftIcons.Close,
                            background = palette.dangerContainer,
                            foreground = palette.onDangerContainer,
                            borderColor = palette.danger.copy(alpha = 0.35f),
                            onClick = onCancel,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    else -> {
                        PillActionButton(
                            label = "Pause",
                            icon = SendriftIcons.Pause,
                            background = palette.tonalSurface,
                            foreground = MaterialTheme.colorScheme.onSurface,
                            enabled = canPause,
                            onClick = onPause,
                            modifier = Modifier.weight(1f),
                        )
                        PillActionButton(
                            label = "Cancel",
                            icon = SendriftIcons.Close,
                            background = palette.dangerContainer,
                            foreground = palette.onDangerContainer,
                            borderColor = palette.danger.copy(alpha = 0.35f),
                            onClick = onCancel,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricWell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(16.dp))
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
            style = SendriftThemeExtras.monoDigitStyle,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
