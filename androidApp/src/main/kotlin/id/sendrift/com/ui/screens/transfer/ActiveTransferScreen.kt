package id.sendrift.com.ui.screens.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.SendriftTheme
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.copyTextToClipboard
import id.sendrift.com.ui.openUriExternal

@Composable
fun ActiveTransferScreen(
    transferState: TransferState,
    recent: TransferHistoryRecord?,
    inline: Boolean,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    onNavigateToHistory: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    horizontalPadding: Dp = 20.dp,
    bottomPadding: Dp = 20.dp,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current

    ActiveTransferContent(
        transferState = transferState,
        recent = recent,
        inline = inline,
        scrollable = scrollable,
        horizontalPadding = horizontalPadding,
        bottomPadding = bottomPadding,
        onAction = onAction,
        onNavigateToNearby = onNavigateToNearby,
        onNavigateToHistory = onNavigateToHistory,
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
    recent: TransferHistoryRecord?,
    inline: Boolean,
    scrollable: Boolean,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenUri: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val hasActive =
        transferState is TransferState.Transferring ||
            transferState is TransferState.Paused ||
            transferState is TransferState.Completed ||
            transferState is TransferState.WaitingForPeerApproval

    val containerModifier =
        if (scrollable) {
            modifier.fillMaxSize().verticalScroll(rememberScrollState())
        } else {
            modifier.fillMaxWidth()
        }

    Column(
        modifier =
            containerModifier
                .padding(horizontal = horizontalPadding)
                .padding(top = 4.dp, bottom = bottomPadding)
                .testTag("active_transfer_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    when {
                        transferState is TransferState.Completed -> "Transfer complete"
                        inline -> "Active transfers"
                        else -> "Active transfer"
                    },
                style = if (inline) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (hasActive) {
                StatusPill(
                    label = "LAN · P2P",
                    containerColor = palette.sageContainer,
                    contentColor = palette.onSageContainer,
                )
            }
        }

        when (transferState) {
            TransferState.Idle,
            is TransferState.Discovering,
            is TransferState.ConfirmingSend,
            is TransferState.AwaitingApproval,
            -> IdleQueueCard(inline = inline, onFindDevices = onNavigateToNearby)

            is TransferState.WaitingForPeerApproval -> {
                WaitingForApprovalCard(
                    session = transferState.session,
                    verificationCode = transferState.verificationCode,
                    expiresAtMs = transferState.expiresAtMs,
                    onCancel = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                )
            }

            is TransferState.Transferring -> {
                ActiveSessionCard(
                    session = transferState.session,
                    completed = false,
                    paused = false,
                    canPause = transferState.canPause,
                    throughputBytesPerSecond = transferState.throughputBytesPerSecond,
                    durationMs = 0L,
                    onPause = { onAction(SendriftAction.PauseTransfer(transferState.session.sessionId)) },
                    onResume = {},
                    onCancel = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                    onDone = {},
                    onCopyText = onCopyText,
                    onOpenUri = onOpenUri,
                )
            }

            is TransferState.Paused -> {
                ActiveSessionCard(
                    session = transferState.session,
                    completed = false,
                    paused = true,
                    canPause = false,
                    throughputBytesPerSecond = 0L,
                    durationMs = 0L,
                    onPause = {},
                    onResume = { onAction(SendriftAction.ResumeTransfer(transferState.session.sessionId)) },
                    onCancel = { onAction(SendriftAction.CancelTransfer(transferState.session.sessionId)) },
                    onDone = {},
                    onCopyText = onCopyText,
                    onOpenUri = onOpenUri,
                )
            }

            is TransferState.Completed -> {
                ActiveSessionCard(
                    session = transferState.session,
                    completed = true,
                    paused = false,
                    canPause = false,
                    throughputBytesPerSecond = 0L,
                    durationMs = transferState.durationMs,
                    onPause = {},
                    onResume = {},
                    onCancel = {},
                    onDone = { onAction(SendriftAction.DismissCompletedOrError) },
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

        if (recent != null && transferState !is TransferState.Completed) {
            RecentTransferCard(
                recent = recent,
                inline = inline,
                onNavigateHistory = onNavigateToHistory,
            )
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
                    canPause = true,
                ),
            recent = null,
            inline = false,
            scrollable = true,
            horizontalPadding = 20.dp,
            bottomPadding = 20.dp,
            onAction = {},
            onNavigateToNearby = {},
            onNavigateToHistory = {},
            onCopyText = {},
            onOpenUri = { _, _, _ -> },
        )
    }
}
