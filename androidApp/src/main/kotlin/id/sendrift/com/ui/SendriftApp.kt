package id.sendrift.com.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.ui.screens.ActiveTransferScreen
import id.sendrift.com.ui.screens.HistoryScreen
import id.sendrift.com.ui.screens.NearbyDevicesScreen

private enum class SendriftTab(
    val tag: String,
) {
    NEARBY("tab_nearby"),
    QUEUE("tab_queue"),
    HISTORY("tab_history"),
}

@Composable
fun SendriftApp(store: SendriftTransferStore) {
    val uiState by store.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(SendriftTab.NEARBY) }
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        store.dispatch(SendriftAction.OnForeground)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        store.dispatch(SendriftAction.OnBackground)
    }

    LaunchedEffect(store) {
        store.events.collect { event ->
            val text =
                when (event) {
                    is SendriftUiEvent.Message -> event.text
                }
            snackbarHostState.showSnackbar(text)
        }
    }

    val isTransferActive =
        uiState.transferState is TransferState.ConfirmingSend ||
            uiState.transferState is TransferState.WaitingForPeerApproval ||
            uiState.transferState is TransferState.AwaitingApproval ||
            uiState.transferState is TransferState.Transferring ||
            uiState.transferState is TransferState.Paused

    SendriftTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Sendrift") },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    for (tab in SendriftTab.entries) {
                        val label =
                            when (tab) {
                                SendriftTab.NEARBY -> "Nearby (${uiState.discoveredPeers.size})"
                                SendriftTab.QUEUE -> if (isTransferActive) "Queue ●" else "Queue"
                                SendriftTab.HISTORY -> "History (${uiState.historyRecords.size})"
                            }
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            icon = {
                                Text(
                                    text =
                                        when (tab) {
                                            SendriftTab.NEARBY -> "N"
                                            SendriftTab.QUEUE -> "Q"
                                            SendriftTab.HISTORY -> "H"
                                        },
                                )
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag(tab.tag),
                        )
                    }
                }
            },
        ) { innerPadding ->
            val contentModifier = Modifier.padding(innerPadding)
            when (currentTab) {
                SendriftTab.NEARBY ->
                    NearbyDevicesScreen(
                        peers = uiState.discoveredPeers,
                        discoveryStatus = uiState.discoveryStatus,
                        isDiscovering = uiState.isDiscovering,
                        isAutoDiscoveryPaused = uiState.isAutoDiscoveryPaused,
                        isTransferActive = isTransferActive,
                        onAction = store::dispatch,
                        modifier = contentModifier,
                    )

                SendriftTab.QUEUE ->
                    ActiveTransferScreen(
                        transferState = uiState.transferState,
                        onAction = store::dispatch,
                        onNavigateToNearby = { currentTab = SendriftTab.NEARBY },
                        modifier = contentModifier,
                    )

                SendriftTab.HISTORY ->
                    HistoryScreen(
                        historyRecords = uiState.historyRecords,
                        searchQuery = uiState.searchQuery,
                        selectedStatusFilter = uiState.selectedStatusFilter,
                        pendingSyncCount = uiState.pendingSyncCount,
                        syncState = uiState.syncState,
                        onAction = store::dispatch,
                        modifier = contentModifier,
                    )
            }
        }

        when (val state = uiState.transferState) {
            is TransferState.ConfirmingSend -> {
                ConfirmSendDialog(
                    session = state.session,
                    onConfirm = {
                        store.dispatch(SendriftAction.ConfirmSend(state.session.sessionId))
                        currentTab = SendriftTab.QUEUE
                    },
                    onCancel = {
                        store.dispatch(SendriftAction.CancelSendConfirmation(state.session.sessionId))
                    },
                )
            }

            is TransferState.AwaitingApproval -> {
                IncomingApprovalDialog(
                    session = state.session,
                    verificationCode = state.verificationCode,
                    onAccept = {
                        store.dispatch(SendriftAction.AcceptTransfer(state.session.sessionId))
                        currentTab = SendriftTab.QUEUE
                    },
                    onDecline = {
                        store.dispatch(SendriftAction.DeclineTransfer(state.session.sessionId))
                    },
                )
            }

            else -> Unit
        }
    }
}

@Composable
private fun ConfirmSendDialog(
    session: TransferSession,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val totalSize = session.items.sumOf { it.sizeBytes }
    val sizeLabel = formatBytes(totalSize)
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text("Confirm File Send")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Send ${session.items.size} file(s) ($sizeLabel) to ${session.peer.name} (${session.peer.os.displayLabel()})?",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(2.dp))
                SessionFilePreview(session = session)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_send_button"),
            ) {
                Text("Send")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_send_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun IncomingApprovalDialog(
    session: TransferSession,
    verificationCode: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val totalSize = session.items.sumOf { it.sizeBytes }
    val sizeLabel = formatBytes(totalSize)
    val peerLabel = "${session.peer.name} (${session.peer.os.displayLabel()})"
    AlertDialog(
        onDismissRequest = {},
        title = {
            Text("Incoming File Request")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "$peerLabel wants to send ${session.items.size} file(s) · $sizeLabel.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (verificationCode.isNotBlank()) {
                    Text(
                        text = "Verification code: $verificationCode",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                SessionFilePreview(session = session)
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                modifier = Modifier.testTag("accept_incoming_button"),
            ) {
                Text("Accept")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDecline,
                modifier = Modifier.testTag("decline_incoming_button"),
            ) {
                Text("Decline")
            }
        },
    )
}

@Composable
private fun SessionFilePreview(session: TransferSession) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val previewItems = session.items.take(3)
        for (item in previewItems) {
            Text(
                text = "• ${item.fileName} (${formatBytes(item.sizeBytes)})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val extraCount = session.items.size - previewItems.size
        if (extraCount > 0) {
            Text(
                text = "• +$extraCount more file(s)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
