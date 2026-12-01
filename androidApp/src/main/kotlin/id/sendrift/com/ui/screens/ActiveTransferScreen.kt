package id.sendrift.com.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.displayLabel
import id.sendrift.com.ui.formatBytes
import id.sendrift.com.ui.formatOneDecimal

@Composable
fun ActiveTransferScreen(
    transferState: TransferState,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .testTag("active_transfer_screen"),
    ) {
        Spacer(Modifier.height(12.dp))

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
                TransferItemsList(items = transferState.session.items)
            }

            is TransferState.WaitingForPeerApproval -> {
                WaitingForApprovalCard(
                    session = transferState.session,
                    verificationCode = transferState.verificationCode,
                    onCancel = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                )
                Spacer(Modifier.height(12.dp))
                TransferItemsList(items = transferState.session.items)
            }

            is TransferState.AwaitingApproval -> {
                ApprovalPromptCard(
                    session = transferState.session,
                    verificationCode = transferState.verificationCode,
                    onAccept = { onAction(SendriftAction.AcceptTransfer(transferState.session.sessionId)) },
                    onDecline = { onAction(SendriftAction.DeclineTransfer(transferState.session.sessionId)) },
                )
            }

            is TransferState.Transferring -> {
                SessionHeaderCard(
                    session = transferState.session,
                    statusLabel = "Transferring · ${formatOneDecimal(transferState.throughputMbps)} MB/s",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { onAction(SendriftAction.PauseTransfer(transferState.session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Pause")
                        }
                        OutlinedButton(
                            onClick = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Cancel")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                TransferItemsList(items = transferState.session.items)
            }

            is TransferState.Paused -> {
                SessionHeaderCard(
                    session = transferState.session,
                    statusLabel = "Paused",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onAction(SendriftAction.ResumeTransfer(transferState.session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Resume")
                        }
                        OutlinedButton(
                            onClick = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Cancel")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                TransferItemsList(items = transferState.session.items)
            }

            is TransferState.Completed -> {
                val totalBytes = transferState.session.items.sumOf { it.sizeBytes }
                SessionHeaderCard(
                    session = transferState.session,
                    statusLabel = "Completed in ${transferState.durationMs} ms · ${formatBytes(totalBytes)}",
                ) {
                    Button(
                        onClick = { onAction(SendriftAction.DismissCompletedOrError) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Done")
                    }
                }
                Spacer(Modifier.height(12.dp))
                TransferItemsList(items = transferState.session.items)
            }

            is TransferState.Error -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Transfer Failed",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = transferState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { onAction(SendriftAction.DismissCompletedOrError) },
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "No Active Transfers",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Select a nearby peer to start chunked streaming.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Button(onClick = onFindDevices) {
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
    val totalSize = session.items.sumOf { it.sizeBytes }
    val sizeLabel = formatBytes(totalSize)
    val peerLabel = "${session.peer.name} (${session.peer.os.displayLabel()})"
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Confirm Outgoing Transfer",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Send ${session.items.size} file(s) · $sizeLabel to $peerLabel?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Send")
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun WaitingForApprovalCard(
    session: TransferSession,
    verificationCode: String,
    onCancel: () -> Unit,
) {
    val totalSize = session.items.sumOf { it.sizeBytes }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Waiting for ${session.peer.name}...",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Sending ${session.items.size} file(s) · ${formatBytes(totalSize)}. Waiting for recipient confirmation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (verificationCode.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Verification code: $verificationCode",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancel Request")
            }
        }
    }
}

@Composable
private fun ApprovalPromptCard(
    session: TransferSession,
    verificationCode: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val totalSize = session.items.sumOf { it.sizeBytes }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Incoming Transfer Request",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            val peerLabel = "${session.peer.name} (${session.peer.os.displayLabel()})"
            val sizeLabel = formatBytes(totalSize)
            Text(
                text = "$peerLabel wants to send ${session.items.size} file(s) · $sizeLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (verificationCode.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Verification code: $verificationCode",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Session #${session.sessionId}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onAccept,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Accept")
                }
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Decline")
                }
            }
        }
    }
}

@Composable
private fun SessionHeaderCard(
    session: TransferSession,
    statusLabel: String,
    actions: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (session.isIncoming) "From ${session.peer.name}" else "To ${session.peer.name}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = session.sessionId.take(16),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            actions()
        }
    }
}

@Composable
private fun TransferItemsList(items: List<TransferItem>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = items,
            key = { it.id },
            contentType = { "transfer_item" },
        ) { item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = item.fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${(item.progress * 100f).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { item.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
