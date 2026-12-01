package id.sendrift.com.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.BeaconDot
import id.sendrift.com.ui.OsTag
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag
import id.sendrift.com.ui.formatBytes
import id.sendrift.com.ui.formatOneDecimal
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ActiveTransferScreen(
    transferState: TransferState,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit = {},
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .testTag("active_transfer_screen"),
    ) {
        Spacer(Modifier.height(14.dp))

        when (transferState) {
            TransferState.Idle,
            is TransferState.Discovering,
            -> {
                IdleQueueCard(onFindDevices = onNavigateToNearby)
            }

            is TransferState.ConfirmingSend -> {
                ConfirmSendCard(
                    session = transferState.session,
                    onConfirm = { onAction(SendriftAction.ConfirmSend(transferState.session.sessionId)) },
                    onCancel = { onAction(SendriftAction.CancelSendConfirmation(transferState.session.sessionId)) },
                )
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = false,
                    onShowMessage = onShowMessage,
                )
            }

            is TransferState.WaitingForPeerApproval -> {
                WaitingForApprovalCard(
                    session = transferState.session,
                    onCancel = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                )
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = false,
                    onShowMessage = onShowMessage,
                )
            }

            is TransferState.AwaitingApproval -> {
                ApprovalPromptCard(
                    session = transferState.session,
                    onAccept = { onAction(SendriftAction.AcceptTransfer(transferState.session.sessionId)) },
                    onDecline = { onAction(SendriftAction.DeclineTransfer(transferState.session.sessionId)) },
                )
            }

            is TransferState.Transferring -> {
                val palette = SendriftThemeExtras.palette
                SessionHeaderCard(
                    session = transferState.session,
                    badgeLabel = "LIVE TRANSFER",
                    badgeBg = palette.cobaltContainer,
                    badgeFg = palette.onCobaltContainer,
                    accentColor = palette.cobaltBlue,
                    isLive = true,
                    metricText = "${formatOneDecimal(transferState.throughputMbps)} MB/s",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onAction(SendriftAction.PauseTransfer(transferState.session.sessionId)) },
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
                        Button(
                            onClick = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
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
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = false,
                    onShowMessage = onShowMessage,
                )
            }

            is TransferState.Paused -> {
                val palette = SendriftThemeExtras.palette
                SessionHeaderCard(
                    session = transferState.session,
                    badgeLabel = "PAUSED",
                    badgeBg = palette.amberContainer,
                    badgeFg = palette.onAmberContainer,
                    accentColor = palette.amberGold,
                    isLive = false,
                    metricText = "Transfer paused",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { onAction(SendriftAction.ResumeTransfer(transferState.session.sessionId)) },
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
                            onClick = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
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
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = false,
                    onShowMessage = onShowMessage,
                )
            }

            is TransferState.Completed -> {
                val palette = SendriftThemeExtras.palette
                val totalBytes = transferState.session.items.sumOf { it.sizeBytes }
                SessionHeaderCard(
                    session = transferState.session,
                    badgeLabel = "COMPLETED",
                    badgeBg = palette.emeraldContainer,
                    badgeFg = palette.onEmeraldContainer,
                    accentColor = palette.emeraldGreen,
                    isLive = false,
                    metricText = "${formatBytes(totalBytes)} in ${transferState.durationMs} ms",
                ) {
                    Button(
                        onClick = { onAction(SendriftAction.DismissCompletedOrError) },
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
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = true,
                    onShowMessage = onShowMessage,
                )
            }

            is TransferState.Error -> {
                val palette = SendriftThemeExtras.palette
                SendriftPanel(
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
                            text = transferState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSignalRedContainer,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { onAction(SendriftAction.DismissCompletedOrError) },
                            shape = MaterialTheme.shapes.small,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = palette.signalRed,
                                    contentColor = palette.onSignalRed,
                                ),
                            modifier = Modifier.height(46.dp),
                        ) {
                            Text(if (transferState.retryable) "Dismiss & Retry Later" else "Dismiss")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IdleQueueCard(onFindDevices: () -> Unit) {
    val palette = SendriftThemeExtras.palette
    SendriftPanel(cornerRadius = 18.dp) {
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
private fun ConfirmSendCard(
    session: TransferSession,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val totalSize = session.items.sumOf { it.sizeBytes }
    SendriftPanel(
        cornerRadius = 20.dp,
        borderColor = palette.cobaltBlue.copy(alpha = 0.45f),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusTag(
                    label = "READY TO SEND",
                    containerColor = palette.cobaltContainer,
                    contentColor = palette.onCobaltContainer,
                )
                OsTag(os = session.peer.os)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "To ${session.peer.name}",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${session.items.size} item(s) · ${formatBytes(totalSize)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                Button(
                    onClick = onConfirm,
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.cobaltBlue,
                            contentColor = palette.onCobaltBlue,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(46.dp),
                ) {
                    Text("Send")
                }
            }
        }
    }
}

@Composable
private fun WaitingForApprovalCard(
    session: TransferSession,
    onCancel: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val totalSize = session.items.sumOf { it.sizeBytes }
    SendriftPanel(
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
private fun ApprovalPromptCard(
    session: TransferSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val totalSize = session.items.sumOf { it.sizeBytes }
    SendriftPanel(
        cornerRadius = 20.dp,
        borderColor = palette.signalRed.copy(alpha = 0.55f),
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
                    label = "INCOMING REQUEST",
                    containerColor = palette.signalRedContainer,
                    contentColor = palette.onSignalRedContainer,
                )
                OsTag(os = session.peer.os)
            }
            Column {
                Text(
                    text = session.peer.name,
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Wants to send ${session.items.size} item(s) · ${formatBytes(totalSize)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Session #${session.sessionId.take(16)}",
                style = SendriftThemeExtras.monoDigitStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.signalRed),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(46.dp),
                ) {
                    Text("Decline")
                }
                Button(
                    onClick = onAccept,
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
                    Text("Accept")
                }
            }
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
    actions: @Composable () -> Unit,
) {
    SendriftPanel(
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
private fun TransferItemsList(
    items: List<TransferItem>,
    isIncoming: Boolean,
    isCompleted: Boolean,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = SendriftThemeExtras.palette

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = items,
            key = { it.id },
            contentType = { "transfer_item" },
        ) { item ->
            val badgeText = itemBadgeLabel(item)
            val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
            val isDone = pct >= 100
            val barColor = if (isDone) palette.emeraldGreen else palette.cobaltBlue
            val trackColor = if (isDone) palette.emeraldContainer else palette.cobaltContainer

            SendriftPanel(cornerRadius = 12.dp) {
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
                            onCopy = {
                                copyTextToClipboard(context, textContent)
                                onShowMessage("Copied to clipboard")
                            },
                            onOpenLink = {
                                val opened = openUriExternal(context, textContent, "text/plain")
                                if (!opened) {
                                    onShowMessage("No browser found to open link")
                                }
                            },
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
                                    val opened = openUriExternal(context, item.localUri.orEmpty(), item.mimeType)
                                    if (!opened) {
                                        onShowMessage("No app installed to open ${item.fileName}")
                                    }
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
    }
}

@Composable
private fun InlineTextContentCard(
    text: String,
    isLink: Boolean,
    onCopy: () -> Unit,
    onOpenLink: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    var copiedRecently by remember(text) { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1_800.milliseconds)
            copiedRecently = false
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.tonalSurface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SelectionContainer {
                Text(
                    text = text,
                    style =
                        if (isLink) {
                            SendriftThemeExtras.monoDigitStyle.copy(color = palette.cobaltBlue)
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        copiedRecently = true
                        onCopy()
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(42.dp),
                ) {
                    Icon(
                        imageVector = if (copiedRecently) SendriftIcons.Check else SendriftIcons.Copy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (copiedRecently) "Copied" else "Copy")
                }

                if (isLink) {
                    Button(
                        onClick = onOpenLink,
                        shape = MaterialTheme.shapes.small,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = palette.cobaltBlue,
                                contentColor = palette.onCobaltBlue,
                            ),
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(42.dp),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.ExternalLink,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open Link")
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

private fun copyTextToClipboard(
    context: Context,
    text: String,
) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText("Sendrift", text))
}

private fun openUriExternal(
    context: Context,
    rawUri: String,
    mimeType: String,
): Boolean =
    runCatching {
        val parsed = rawUri.toUri()
        val intent =
            if (rawUri.startsWith("http://", ignoreCase = true) || rawUri.startsWith("https://", ignoreCase = true)) {
                Intent(Intent.ACTION_VIEW, parsed)
            } else {
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(parsed, mimeType.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
