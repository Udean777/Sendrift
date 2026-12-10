package id.sendrift.com.ui.screens.transfer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.displayLabel
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.features.transfer.presentation.formatThroughput
import id.sendrift.com.ui.PillActionButton
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.components.VerificationDetails
import id.sendrift.com.ui.focusRing
import id.sendrift.com.ui.rememberReducedMotion
import id.sendrift.com.ui.tactilePress

@Composable
internal fun TransferStrip(
    state: TransferState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val transferring = state as? TransferState.Transferring
    val total = transferring?.session?.items?.sumOf { it.sizeBytes } ?: 0L
    val done = transferring?.session?.items?.sumOf { it.bytesTransferred } ?: 0L
    val progress = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    val reducedMotion = rememberReducedMotion()
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = SendriftMotion.progressSpec(reducedMotion),
        label = "stripProgress",
    )
    val stripInteraction = remember { MutableInteractionSource() }
    val stripShape = RoundedCornerShape(20.dp)

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .tactilePress(stripInteraction, pressedScale = 0.985f)
                .focusRing(stripInteraction, stripShape)
                .clip(stripShape)
                .clickable(
                    interactionSource = stripInteraction,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClick = onOpen,
                ),
        shape = stripShape,
        color = palette.inverseSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector =
                            if (transferring?.session?.isIncoming == true) {
                                SendriftIcons.ReceiveArrow
                            } else {
                                SendriftIcons.SendArrow
                            },
                        contentDescription = null,
                        tint = palette.inverseAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text =
                                if (transferring != null) {
                                    val prefix = if (transferring.session.isIncoming) "Receiving from" else "Sending to"
                                    "$prefix ${transferring.session.peer.name}"
                                } else {
                                    "No active transfer"
                                },
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.onInverseSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                if (transferring != null) {
                                    "${formatBytes(done)} / ${formatBytes(total)} · " +
                                        formatThroughput(transferring.throughputBytesPerSecond)
                                } else {
                                    "View transfers"
                                },
                            style = SendriftThemeExtras.monoDigitStyle,
                            color = palette.onInverseSurface.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (transferring != null) {
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.onInverseSurface,
                    )
                } else {
                    Icon(
                        imageVector = SendriftIcons.ArrowOutward,
                        contentDescription = null,
                        tint = palette.inverseAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (transferring != null) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = palette.inverseAccent,
                    trackColor = Color(0xFF575D59),
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
internal fun IdleQueueCard(
    inline: Boolean,
    onFindDevices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SendriftCard(modifier = modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "No active transfer",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text =
                    if (inline) {
                        "Pick a nearby device and choose an item from the send tray."
                    } else {
                        "Pick a nearby device to send files, notes, or links."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (!inline) {
                Spacer(Modifier.height(4.dp))
                PillActionButton(
                    label = "Browse devices",
                    background = palette.tonalSurface,
                    foreground = MaterialTheme.colorScheme.onSurface,
                    onClick = onFindDevices,
                )
            }
        }
    }
}

@Composable
internal fun WaitingForApprovalCard(
    session: TransferSession,
    verificationCode: String,
    expiresAtMs: Long,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SendriftCard(modifier = modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StatusPill(
                label = "Awaiting approval",
                containerColor = palette.amberContainer,
                contentColor = palette.onAmberContainer,
            )
            Text(
                text = "Ask ${session.peer.name} to confirm this code",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            VerificationDetails(verificationCode, expiresAtMs)
            PillActionButton(
                label = "Cancel offer",
                icon = SendriftIcons.Close,
                background = palette.dangerContainer,
                foreground = palette.onDangerContainer,
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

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
                                completed -> "${String.format(java.util.Locale.US, "%.1fs", durationMs / 1000.0)}"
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
internal fun TransferErrorCard(
    message: String,
    retryable: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SendriftCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = palette.dangerContainer,
        borderColor = palette.danger.copy(alpha = 0.35f),
        contentPadding = 20.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = SendriftIcons.Warning,
                contentDescription = null,
                tint = palette.onDangerContainer,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = "Transfer interrupted",
                style = MaterialTheme.typography.titleSmall,
                color = palette.onDangerContainer,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onDangerContainer,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            PillActionButton(
                label = if (retryable) "Back to ready" else "Dismiss",
                background = MaterialTheme.colorScheme.surface,
                foreground = MaterialTheme.colorScheme.onSurface,
                onClick = onDismiss,
            )
        }
    }
}

@Composable
internal fun RecentTransferCard(
    recent: TransferHistoryRecord,
    inline: Boolean,
    onNavigateHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val dir = if (recent.isIncoming) "From" else "To"

    if (inline) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = palette.inverseSurface,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Last transfer · $dir ${recent.peerName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onInverseSurface.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${recent.fileName} · ${formatBytes(recent.sizeBytes)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.onInverseSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = onNavigateHistory,
                    shape = CircleShape,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.terracotta,
                            contentColor = palette.onTerracotta,
                        ),
                ) {
                    Text("History", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    } else {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Just finished",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.CheckCircle,
                            contentDescription = null,
                            tint = palette.sage,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "$dir ${recent.peerName}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${recent.fileName} · ${formatBytes(recent.sizeBytes)}",
                                style = SendriftThemeExtras.monoDigitStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    StatusPill(
                        label = "Completed",
                        containerColor = palette.sageContainer,
                        contentColor = palette.onSageContainer,
                    )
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
