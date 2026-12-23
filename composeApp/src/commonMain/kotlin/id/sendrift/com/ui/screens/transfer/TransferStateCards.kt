package id.sendrift.com.ui.screens.transfer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.features.transfer.presentation.formatThroughput
import id.sendrift.com.ui.components.PillActionButton
import id.sendrift.com.ui.components.VerificationDetails
import id.sendrift.com.ui.theme.SendriftCard
import id.sendrift.com.ui.theme.SendriftIcons
import id.sendrift.com.ui.theme.SendriftMotion
import id.sendrift.com.ui.theme.SendriftThemeExtras
import id.sendrift.com.ui.theme.StatusPill
import id.sendrift.com.ui.theme.focusRing
import id.sendrift.com.ui.theme.rememberReducedMotion
import id.sendrift.com.ui.theme.tactilePress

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
            Icon(
                imageVector = SendriftIcons.Radar,
                contentDescription = null,
                tint = palette.terracotta,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = "No active transfer",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text =
                    if (inline) {
                        "Choose a device, then pick what to send."
                    } else {
                        "Choose a device to send files, notes, or links."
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
                label = "Waiting for approval",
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
                label = "Cancel request",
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
                text = message.ifBlank { "Start a new transfer to try again." },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onDangerContainer,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            PillActionButton(
                label = if (retryable) "Dismiss" else "Dismiss",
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
