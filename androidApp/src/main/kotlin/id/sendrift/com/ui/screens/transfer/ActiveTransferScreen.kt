package id.sendrift.com.ui.screens.transfer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import id.sendrift.com.ui.SendriftAlertModal
import id.sendrift.com.ui.SendriftMessage
import id.sendrift.com.ui.SendriftMessageTone
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftTheme
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.copyTextWithFeedback
import id.sendrift.com.ui.openUriExternal
import id.sendrift.com.ui.rememberReducedMotion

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
    onShowMessage: (SendriftMessage) -> Unit = {},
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
            copyTextWithFeedback(context, text, onShowMessage)
        },
        onOpenUri = { rawUri, mimeType, missingAppMessage ->
            if (!openUriExternal(context, rawUri, mimeType)) {
                onShowMessage(SendriftMessage(missingAppMessage, SendriftMessageTone.WARNING))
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
    val activeSessionId =
        when (transferState) {
            is TransferState.Transferring -> transferState.session.sessionId
            is TransferState.Paused -> transferState.session.sessionId
            else -> null
        }
    var cancelSessionId by remember(activeSessionId) { mutableStateOf<String?>(null) }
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

        val reducedMotion = rememberReducedMotion()
        AnimatedContent(
            targetState = transferState,
            contentKey = { state ->
                when (state) {
                    TransferState.Idle,
                    is TransferState.Discovering,
                    is TransferState.ConfirmingSend,
                    is TransferState.AwaitingApproval,
                    -> "idle"

                    is TransferState.WaitingForPeerApproval -> "waiting-${state.session.sessionId}"
                    is TransferState.Transferring -> "active-${state.session.sessionId}"
                    is TransferState.Paused -> "paused-${state.session.sessionId}"
                    is TransferState.Completed -> "completed-${state.session.sessionId}"
                    is TransferState.Error -> "error"
                }
            },
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                } else {
                    fadeIn(tween(SendriftMotion.SCREEN_MS, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(140))
                }
            },
            label = "transferStateCard",
        ) { state ->
            when (state) {
                TransferState.Idle,
                is TransferState.Discovering,
                is TransferState.ConfirmingSend,
                is TransferState.AwaitingApproval,
                -> IdleQueueCard(inline = inline, onFindDevices = onNavigateToNearby)

                is TransferState.WaitingForPeerApproval -> {
                    WaitingForApprovalCard(
                        session = state.session,
                        verificationCode = state.verificationCode,
                        expiresAtMs = state.expiresAtMs,
                        onCancel = { onAction(SendriftAction.CancelTransfer(state.session.sessionId)) },
                    )
                }

                is TransferState.Transferring -> {
                    ActiveSessionCard(
                        session = state.session,
                        completed = false,
                        paused = false,
                        canPause = state.canPause,
                        throughputBytesPerSecond = state.throughputBytesPerSecond,
                        durationMs = 0L,
                        onPause = { onAction(SendriftAction.PauseTransfer(state.session.sessionId)) },
                        onResume = {},
                        onCancel = {
                            if (state.session.sessionId == activeSessionId) cancelSessionId = activeSessionId
                        },
                        onDone = {},
                        onCopyText = onCopyText,
                        onOpenUri = onOpenUri,
                    )
                }

                is TransferState.Paused -> {
                    ActiveSessionCard(
                        session = state.session,
                        completed = false,
                        paused = true,
                        canPause = false,
                        throughputBytesPerSecond = 0L,
                        durationMs = 0L,
                        onPause = {},
                        onResume = { onAction(SendriftAction.ResumeTransfer(state.session.sessionId)) },
                        onCancel = {
                            if (state.session.sessionId == activeSessionId) cancelSessionId = activeSessionId
                        },
                        onDone = {},
                        onCopyText = onCopyText,
                        onOpenUri = onOpenUri,
                    )
                }

                is TransferState.Completed -> {
                    ActiveSessionCard(
                        session = state.session,
                        completed = true,
                        paused = false,
                        canPause = false,
                        throughputBytesPerSecond = 0L,
                        durationMs = state.durationMs,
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
                        message = state.message,
                        retryable = state.retryable,
                        onDismiss = { onAction(SendriftAction.DismissCompletedOrError) },
                    )
                }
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

    SendriftAlertModal(
        visible = cancelSessionId != null && cancelSessionId == activeSessionId,
        title = "Cancel this transfer?",
        description = "You’ll need to start a new transfer for any items that haven’t arrived.",
        confirmLabel = "Cancel transfer",
        cancelLabel = "Keep transferring",
        destructive = true,
        onDismiss = { cancelSessionId = null },
        onConfirm = {
            val requestedSessionId = cancelSessionId
            cancelSessionId = null
            if (requestedSessionId != null && requestedSessionId == activeSessionId) {
                onAction(SendriftAction.CancelTransfer(requestedSessionId))
            }
        },
    )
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
