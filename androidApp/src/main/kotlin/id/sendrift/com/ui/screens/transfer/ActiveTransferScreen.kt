package id.sendrift.com.ui.screens.transfer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.SendriftTheme
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.copyTextToClipboard
import id.sendrift.com.ui.openUriExternal

@Composable
fun ActiveTransferScreen(
    transferState: TransferState,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current

    ActiveTransferContent(
        transferState = transferState,
        onAction = onAction,
        onNavigateToNearby = onNavigateToNearby,
        onCopyText = { text ->
            copyTextToClipboard(context, text)
            onShowMessage("Copied to clipboard")
        },
        onOpenUri = { rawUri, mimeType, missingAppMessage ->
            if (!openUriExternal(context, rawUri, mimeType)) {
                onShowMessage(missingAppMessage)
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun ActiveTransferContent(
    transferState: TransferState,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenUri: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette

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
            -> IdleQueueCard(onFindDevices = onNavigateToNearby)

            is TransferState.ConfirmingSend -> {
                val totalSize = transferState.session.items.sumOf { it.sizeBytes }
                PendingConfirmationSummaryCard(
                    session = transferState.session,
                    badgeLabel = "REVIEWING SEND",
                    badgeBg = palette.cobaltContainer,
                    badgeFg = palette.onCobaltContainer,
                    accentColor = palette.cobaltBlue,
                    headline = "To ${transferState.session.peer.name}",
                    subtitle = "${transferState.session.items.size} item(s) · ${formatBytes(totalSize)} — confirm in sheet",
                )
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = false,
                    onCopyText = onCopyText,
                    onOpenUri = onOpenUri,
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
                    onCopyText = onCopyText,
                    onOpenUri = onOpenUri,
                )
            }

            is TransferState.AwaitingApproval -> {
                val totalSize = transferState.session.items.sumOf { it.sizeBytes }
                PendingConfirmationSummaryCard(
                    session = transferState.session,
                    badgeLabel = "INCOMING REQUEST",
                    badgeBg = palette.signalRedContainer,
                    badgeFg = palette.onSignalRedContainer,
                    accentColor = palette.signalRed,
                    headline = transferState.session.peer.name,
                    subtitle =
                        "Wants to send ${transferState.session.items.size} item(s) · " +
                            "${formatBytes(totalSize)} — respond in sheet",
                )
            }

            is TransferState.Transferring -> {
                TransferringSessionCard(
                    state = transferState,
                    onPause = { onAction(SendriftAction.PauseTransfer(transferState.session.sessionId)) },
                    onCancel = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                )
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = false,
                    onCopyText = onCopyText,
                    onOpenUri = onOpenUri,
                )
            }

            is TransferState.Paused -> {
                PausedSessionCard(
                    state = transferState,
                    onResume = { onAction(SendriftAction.ResumeTransfer(transferState.session.sessionId)) },
                    onCancel = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                )
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = false,
                    onCopyText = onCopyText,
                    onOpenUri = onOpenUri,
                )
            }

            is TransferState.Completed -> {
                CompletedSessionCard(
                    state = transferState,
                    onDone = { onAction(SendriftAction.DismissCompletedOrError) },
                )
                Spacer(Modifier.height(12.dp))
                TransferItemsList(
                    items = transferState.session.items,
                    isIncoming = transferState.session.isIncoming,
                    isCompleted = true,
                    onCopyText = onCopyText,
                    onOpenUri = onOpenUri,
                )
            }

            is TransferState.Error -> {
                TransferErrorCard(
                    message = transferState.message,
                    retryable = transferState.retryable,
                    onDismiss = { onAction(SendriftAction.DismissCompletedOrError) },
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun ActiveTransferContentPreview() {
    SendriftTheme {
        ActiveTransferContent(
            transferState =
                TransferState.Transferring(
                    session =
                        TransferSession(
                            sessionId = "session-preview-1",
                            peer =
                                PeerDevice(
                                    id = "peer-1",
                                    name = "MacBook Pro",
                                    host = "192.168.1.18",
                                    port = 52891,
                                    os = DeviceOS.MACOS,
                                ),
                            items =
                                listOf(
                                    TransferItem(
                                        id = "item-1",
                                        fileName = "diagram.pdf",
                                        mimeType = "application/pdf",
                                        sizeBytes = 4_194_304L,
                                        bytesTransferred = 2_097_152L,
                                    ),
                                ),
                            isIncoming = false,
                        ),
                    throughputBytesPerSecond = 8_388_608L,
                    canPause = false,
                ),
            onAction = {},
            onNavigateToNearby = {},
            onCopyText = {},
            onOpenUri = { _, _, _ -> },
        )
    }
}
