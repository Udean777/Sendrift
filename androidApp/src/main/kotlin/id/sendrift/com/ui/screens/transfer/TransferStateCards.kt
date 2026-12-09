package id.sendrift.com.ui.screens.transfer

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.features.transfer.presentation.formatThroughput
import id.sendrift.com.ui.BeaconDot
import id.sendrift.com.ui.OsTag
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag

@Composable
internal fun IdleQueueCard(
    onFindDevices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.cobaltContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SendriftIcons.Transfer,
                    contentDescription = null,
                    tint = palette.cobaltBlue,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "No Active Transfers",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Pick a nearby device to stream files, media, or text over local Wi-Fi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onFindDevices,
                shape = MaterialTheme.shapes.small,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.cobaltBlue,
                        contentColor = palette.onCobaltBlue,
                    ),
                modifier = Modifier.height(46.dp),
            ) {
                Icon(
                    imageVector = SendriftIcons.Radar,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Browse Nearby Devices")
            }
        }
    }
}

@Composable
internal fun PendingConfirmationSummaryCard(
    session: TransferSession,
    badgeLabel: String,
    badgeBg: Color,
    badgeFg: Color,
    accentColor: Color,
    headline: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        borderColor = accentColor.copy(alpha = 0.5f),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusTag(
                    label = badgeLabel,
                    containerColor = badgeBg,
                    contentColor = badgeFg,
                )
                OsTag(os = session.peer.os)
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun WaitingForApprovalCard(
    session: TransferSession,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val totalSize = session.items.sumOf { it.sizeBytes }
    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        borderColor = palette.amberGold.copy(alpha = 0.6f),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusTag(
                    label = "WAITING FOR APPROVAL",
                    containerColor = palette.amberContainer,
                    contentColor = palette.onAmberContainer,
                )
                OsTag(os = session.peer.os)
            }
            Column {
                Text(
                    text = "Waiting for ${session.peer.name}...",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${session.items.size} item(s) · ${formatBytes(totalSize)} queued for transfer",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                color = palette.amberGold,
                trackColor = palette.amberContainer,
            )
            OutlinedButton(
                onClick = onCancel,
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.signalRed),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp),
            ) {
                Text("Cancel Request")
            }
        }
    }
}

@Composable
internal fun TransferringSessionCard(
    state: TransferState.Transferring,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SessionHeaderCard(
        session = state.session,
        badgeLabel = "LIVE TRANSFER",
        badgeBg = palette.cobaltContainer,
        badgeFg = palette.onCobaltContainer,
        accentColor = palette.cobaltBlue,
        isLive = true,
        metricText = formatThroughput(state.throughputBytesPerSecond),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.canPause) {
                OutlinedButton(
                    onClick = onPause,
                    shape = MaterialTheme.shapes.small,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(46.dp),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Pause")
                }
            }
            Button(
                onClick = onCancel,
                shape = MaterialTheme.shapes.small,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.signalRed,
                        contentColor = palette.onSignalRed,
                    ),
                modifier =
                    Modifier
                        .weight(1f)
                        .height(46.dp),
            ) {
                Icon(
                    imageVector = SendriftIcons.Close,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Cancel")
            }
        }
    }
}

@Composable
internal fun PausedSessionCard(
    state: TransferState.Paused,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SessionHeaderCard(
        session = state.session,
        badgeLabel = "PAUSED",
        badgeBg = palette.amberContainer,
        badgeFg = palette.onAmberContainer,
        accentColor = palette.amberGold,
        isLive = false,
        metricText = "Transfer paused",
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onResume,
                shape = MaterialTheme.shapes.small,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.emeraldGreen,
                        contentColor = palette.onEmeraldGreen,
                    ),
                modifier =
                    Modifier
                        .weight(1f)
                        .height(46.dp),
            ) {
                Icon(
                    imageVector = SendriftIcons.Play,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Resume")
            }
            OutlinedButton(
                onClick = onCancel,
                shape = MaterialTheme.shapes.small,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(46.dp),
            ) {
                Text("Cancel")
            }
        }
    }
}

@Composable
internal fun CompletedSessionCard(
    state: TransferState.Completed,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val totalBytes = state.session.items.sumOf { it.sizeBytes }
    SessionHeaderCard(
        session = state.session,
        badgeLabel = "COMPLETED",
        badgeBg = palette.emeraldContainer,
        badgeFg = palette.onEmeraldContainer,
        accentColor = palette.emeraldGreen,
        isLive = false,
        metricText = "${formatBytes(totalBytes)} in ${state.durationMs} ms",
        modifier = modifier,
    ) {
        Button(
            onClick = onDone,
            shape = MaterialTheme.shapes.small,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.emeraldGreen,
                    contentColor = palette.onEmeraldGreen,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(46.dp),
        ) {
            Icon(
                imageVector = SendriftIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("Done")
        }
    }
}

@Composable
private fun SessionHeaderCard(
    session: TransferSession,
    badgeLabel: String,
    badgeBg: Color,
    badgeFg: Color,
    accentColor: Color,
    isLive: Boolean,
    metricText: String,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        borderColor = accentColor.copy(alpha = 0.5f),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BeaconDot(
                        isActive = isLive,
                        activeColor = accentColor,
                        idleColor = accentColor,
                    )
                    StatusTag(
                        label = badgeLabel,
                        containerColor = badgeBg,
                        contentColor = badgeFg,
                    )
                }
                OsTag(os = session.peer.os)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (session.isIncoming) "From ${session.peer.name}" else "To ${session.peer.name}",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = metricText,
                    style = MaterialTheme.typography.headlineMedium,
                    color = accentColor,
                )
                Text(
                    text = "#${session.sessionId.take(10)}",
                    style = SendriftThemeExtras.monoDigitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(14.dp))
            actions()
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
    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        containerColor = palette.signalRedContainer,
        borderColor = palette.signalRed.copy(alpha = 0.5f),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            StatusTag(
                label = "TRANSFER FAILED",
                containerColor = palette.signalRed,
                contentColor = palette.onSignalRed,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSignalRedContainer,
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onDismiss,
                shape = MaterialTheme.shapes.small,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.signalRed,
                        contentColor = palette.onSignalRed,
                    ),
                modifier = Modifier.height(46.dp),
            ) {
                Text(if (retryable) "Dismiss & Retry Later" else "Dismiss")
            }
        }
    }
}
