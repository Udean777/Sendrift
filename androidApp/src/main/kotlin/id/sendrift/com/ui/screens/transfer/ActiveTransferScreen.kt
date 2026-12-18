package id.sendrift.com.ui.screens.transfer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.SendriftAlertModal
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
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
    recentRecords: List<TransferHistoryRecord> = emptyList(),
    isWide: Boolean = false,
    scrollable: Boolean = true,
    horizontalPadding: Dp = 20.dp,
    bottomPadding: Dp = 20.dp,
    onShowMessage: (SendriftMessage) -> Unit = {},
) {
    val context = LocalContext.current

    ActiveTransferContent(
        transferState = transferState,
        recent = recent,
        recentRecords = recentRecords,
        isWide = isWide,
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
    recentRecords: List<TransferHistoryRecord> = emptyList(),
    isWide: Boolean = false,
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

    val visibleRecent =
        remember(recentRecords, transferState) {
            val completedId = (transferState as? TransferState.Completed)?.session?.sessionId
            recentRecords
                .filter { completedId == null || it.sessionId != completedId }
                .take(5)
        }

    val activeSection: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    style = MaterialTheme.typography.titleMedium,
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
        }
    }

    val recentSection: @Composable () -> Unit = {
        RecentTransfersPanel(
            records = visibleRecent,
            totalCount = recentRecords.size,
            fallbackRecent = recent?.takeIf { transferState !is TransferState.Completed },
            onNavigateHistory = onNavigateToHistory,
        )
    }

    if (isWide && !inline) {
        Row(
            modifier =
                containerModifier
                    .padding(horizontal = horizontalPadding)
                    .padding(top = 20.dp, bottom = bottomPadding)
                    .testTag("active_transfer_screen"),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.weight(7f)) { activeSection() }
            Box(modifier = Modifier.weight(5f)) { recentSection() }
        }
    } else {
        Column(
            modifier =
                containerModifier
                    .padding(horizontal = horizontalPadding)
                    .padding(top = 14.dp, bottom = bottomPadding)
                    .testTag("active_transfer_screen"),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            activeSection()
            recentSection()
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

@Composable
private fun RecentTransfersPanel(
    records: List<TransferHistoryRecord>,
    totalCount: Int,
    fallbackRecent: TransferHistoryRecord?,
    onNavigateHistory: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val itemsToShow =
        if (records.isNotEmpty()) {
            records
        } else if (fallbackRecent != null) {
            listOf(fallbackRecent)
        } else {
            emptyList()
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Recent transfers",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (totalCount > 0) {
                TextButton(onClick = onNavigateHistory) {
                    Text("Open history ($totalCount)")
                }
            }
        }

        if (itemsToShow.isNotEmpty()) {
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                itemsToShow.forEachIndexed { index, record ->
                    if (index > 0) {
                        HorizontalDivider(color = palette.border)
                    }
                    val statusLabel =
                        when (record.status) {
                            TransferRecordStatus.COMPLETED -> "Completed"
                            TransferRecordStatus.FAILED -> "Failed"
                            TransferRecordStatus.CANCELLED -> "Cancelled"
                        }
                    val statusBg =
                        when (record.status) {
                            TransferRecordStatus.COMPLETED -> palette.sageContainer
                            TransferRecordStatus.FAILED -> palette.dangerContainer
                            TransferRecordStatus.CANCELLED -> palette.tonalSurface
                        }
                    val statusFg =
                        when (record.status) {
                            TransferRecordStatus.COMPLETED -> palette.onSageContainer
                            TransferRecordStatus.FAILED -> palette.onDangerContainer
                            TransferRecordStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    val icon =
                        when {
                            record.status == TransferRecordStatus.FAILED -> SendriftIcons.Warning
                            record.isIncoming -> SendriftIcons.ReceiveArrow
                            else -> SendriftIcons.SendArrow
                        }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            record.status == TransferRecordStatus.FAILED -> palette.dangerContainer
                                            record.isIncoming && record.status == TransferRecordStatus.COMPLETED ->
                                                MaterialTheme.colorScheme.primaryContainer
                                            else -> palette.tonalSurface
                                        },
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint =
                                    when {
                                        record.status == TransferRecordStatus.FAILED -> palette.onDangerContainer
                                        record.isIncoming && record.status == TransferRecordStatus.COMPLETED ->
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = record.fileName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text =
                                    "${if (record.isIncoming) "From" else "To"} ${record.peerName} · " +
                                        formatBytes(record.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusPill(
                            label = statusLabel,
                            containerColor = statusBg,
                            contentColor = statusFg,
                        )
                    }
                }
            }
        } else {
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "No recent transfers",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Send or receive something to see it here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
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
