package id.sendrift.com.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.features.transfer.presentation.formatThroughput
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun TransferPane(
    state: TransferState,
    dispatch: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (state) {
            is TransferState.WaitingForPeerApproval -> {
                Text("Waiting for ${state.session.peer.name} to accept")
                Text(state.verificationCode, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace))
                Countdown(state.expiresAtMs)
                OutlinedButton(onClick = { dispatch(SendriftAction.CancelTransfer(state.session.sessionId)) }) {
                    Text("Cancel transfer")
                }
                FileList(state.session.items)
            }

            is TransferState.Transferring -> {
                Text(if (state.session.isIncoming) "Receiving from ${state.session.peer.name}" else "Sending to ${state.session.peer.name}")
                val total = state.session.items.sumOf { it.sizeBytes.toDouble() }
                val done = state.session.items.sumOf { it.bytesTransferred.toDouble() }
                val progress = if (total > 0) (done / total).toFloat().coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("${(progress * 100).toInt()}% · ${formatThroughput(state.throughputBytesPerSecond)}")
                OutlinedButton(onClick = { dispatch(SendriftAction.CancelTransfer(state.session.sessionId)) }) {
                    Text("Cancel transfer")
                }
                FileList(state.session.items, showProgress = true)
            }

            is TransferState.Completed -> {
                val summary =
                    if (state.session.isIncoming) {
                        "Files saved to Downloads/Sendrift."
                    } else {
                        "Files delivered to ${state.session.peer.name}."
                    }
                Text(summary)
                TextButton(onClick = { dispatch(SendriftAction.DismissCompletedOrError) }) { Text("Done") }
                FileList(state.session.items)
            }

            is TransferState.Error -> {
                Text(state.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { dispatch(SendriftAction.DismissCompletedOrError) }) { Text("Dismiss") }
            }

            is TransferState.ConfirmingSend -> Text("Review the files to send.")
            is TransferState.AwaitingApproval -> Text("Review the incoming files.")
            is TransferState.Paused -> Text("Transfer paused.")
            TransferState.Idle, is TransferState.Discovering -> Text("No active transfer.")
        }
    }
}

private data class ApprovalPrompt(
    val session: TransferSession,
    val title: String,
    val confirmLabel: String,
    val acceptAction: SendriftAction,
    val declineAction: SendriftAction,
    val verificationCode: String?,
    val expiresAtMs: Long,
)

@Composable
internal fun ApprovalDialog(
    state: TransferState,
    dispatch: (SendriftAction) -> Unit,
) {
    val prompt =
        when (state) {
            is TransferState.ConfirmingSend ->
                ApprovalPrompt(
                    session = state.session,
                    title = "Send files to ${state.session.peer.name}?",
                    confirmLabel = "Send files",
                    acceptAction = SendriftAction.ConfirmSend(state.session.sessionId),
                    declineAction = SendriftAction.CancelSendConfirmation(state.session.sessionId),
                    verificationCode = null,
                    expiresAtMs = 0L,
                )

            is TransferState.AwaitingApproval ->
                ApprovalPrompt(
                    session = state.session,
                    title = "Receive files from ${state.session.peer.name}?",
                    confirmLabel = "Accept files",
                    acceptAction = SendriftAction.AcceptTransfer(state.session.sessionId),
                    declineAction = SendriftAction.DeclineTransfer(state.session.sessionId),
                    verificationCode = state.verificationCode,
                    expiresAtMs = state.expiresAtMs,
                )

            TransferState.Idle,
            is TransferState.Discovering,
            is TransferState.WaitingForPeerApproval,
            is TransferState.Transferring,
            is TransferState.Paused,
            is TransferState.Completed,
            is TransferState.Error,
            -> null
        } ?: return

    AlertDialog(
        onDismissRequest = { dispatch(prompt.declineAction) },
        title = { Text(prompt.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (prompt.verificationCode != null) {
                    Text("Check that this code matches the sender’s device.")
                    Text(
                        text = prompt.verificationCode,
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                    Countdown(prompt.expiresAtMs)
                }
                Text("${prompt.session.items.size} file(s) · ${formatBytes(prompt.session.items.sumOf { it.sizeBytes })}")
                FileList(
                    items = prompt.session.items,
                    modifier = Modifier.widthIn(max = 440.dp).weight(1f, fill = false),
                )
            }
        },
        confirmButton = {
            Button(onClick = { dispatch(prompt.acceptAction) }) {
                Text(prompt.confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = { dispatch(prompt.declineAction) }) {
                Text(if (prompt.session.isIncoming) "Decline" else "Cancel")
            }
        },
    )
}

@Composable
private fun Countdown(expiresAtMs: Long) {
    if (expiresAtMs <= 0L) return
    var seconds by remember(expiresAtMs) { mutableStateOf(0L) }
    LaunchedEffect(expiresAtMs) {
        do {
            seconds = ((expiresAtMs - System.currentTimeMillis() + 999L) / 1_000L).coerceAtLeast(0L)
            if (seconds > 0L) delay(250.milliseconds)
        } while (seconds > 0L)
    }
    Text("Expires in ${seconds}s")
}

@Composable
private fun FileList(
    items: List<TransferItem>,
    modifier: Modifier = Modifier,
    showProgress: Boolean = false,
) {
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it.id }) { file ->
            Column {
                Text(file.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val size = formatBytes(file.sizeBytes)
                Text(
                    if (showProgress) "${formatBytes(file.bytesTransferred)} / $size" else size,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
