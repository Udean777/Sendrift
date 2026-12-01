package id.sendrift.com.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.ui.screens.ActiveTransferScreen
import id.sendrift.com.ui.screens.HistoryScreen
import id.sendrift.com.ui.screens.NearbyDevicesScreen
import kotlinx.coroutines.launch

private enum class SendriftTab(
    val tag: String,
    val title: String,
) {
    NEARBY("tab_nearby", "Nearby"),
    QUEUE("tab_queue", "Queue"),
    HISTORY("tab_history", "History"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendriftApp(store: SendriftTransferStore) {
    val uiState by store.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(SendriftTab.NEARBY) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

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
        val palette = SendriftThemeExtras.palette

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Column {
                    TopAppBar(
                        colors =
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(palette.cobaltBlue),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = SendriftIcons.Transfer,
                                        contentDescription = null,
                                        tint = palette.onCobaltBlue,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = "Sendrift",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            }
                        },
                        actions = {
                            val statusText =
                                when {
                                    isTransferActive -> "Active Link"
                                    uiState.isDiscovering -> "Scanning"
                                    else -> "Paused"
                                }
                            val dotActive = isTransferActive || uiState.isDiscovering
                            val dotColor =
                                when {
                                    isTransferActive -> palette.emeraldGreen
                                    uiState.isDiscovering -> palette.cobaltBlue
                                    else -> palette.amberGold
                                }
                            Surface(
                                color = palette.tonalSurface,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.padding(end = 12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    BeaconDot(
                                        isActive = dotActive,
                                        activeColor = dotColor,
                                        idleColor = dotColor,
                                    )
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        },
                    )
                    HorizontalDivider(color = palette.border, thickness = 1.dp)
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column {
                    HorizontalDivider(color = palette.border, thickness = 1.dp)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        for (tab in SendriftTab.entries) {
                            val icon =
                                when (tab) {
                                    SendriftTab.NEARBY -> SendriftIcons.Radar
                                    SendriftTab.QUEUE -> SendriftIcons.Transfer
                                    SendriftTab.HISTORY -> SendriftIcons.History
                                }
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                colors =
                                    NavigationBarItemDefaults.colors(
                                        selectedIconColor = palette.cobaltBlue,
                                        selectedTextColor = palette.cobaltBlue,
                                        indicatorColor = palette.cobaltContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            when (tab) {
                                                SendriftTab.NEARBY ->
                                                    if (uiState.discoveredPeers.isNotEmpty()) {
                                                        Badge(
                                                            containerColor = palette.emeraldGreen,
                                                            contentColor = palette.onEmeraldGreen,
                                                        ) {
                                                            Text(uiState.discoveredPeers.size.toString())
                                                        }
                                                    }

                                                SendriftTab.QUEUE ->
                                                    if (isTransferActive) {
                                                        Badge(containerColor = palette.signalRed)
                                                    }

                                                SendriftTab.HISTORY ->
                                                    if (uiState.pendingSyncCount > 0) {
                                                        Badge(
                                                            containerColor = palette.amberGold,
                                                            contentColor = palette.onAmberContainer,
                                                        ) {
                                                            Text(uiState.pendingSyncCount.toString())
                                                        }
                                                    }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = tab.title,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.title,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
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
                        onShowMessage = { text ->
                            uiScope.launch { snackbarHostState.showSnackbar(text) }
                        },
                        modifier = contentModifier,
                    )

                SendriftTab.QUEUE ->
                    ActiveTransferScreen(
                        transferState = uiState.transferState,
                        onAction = store::dispatch,
                        onNavigateToNearby = { currentTab = SendriftTab.NEARBY },
                        onShowMessage = { text ->
                            uiScope.launch { snackbarHostState.showSnackbar(text) }
                        },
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
                        onShowMessage = { text ->
                            uiScope.launch { snackbarHostState.showSnackbar(text) }
                        },
                        modifier = contentModifier,
                    )
            }
        }

        when (val state = uiState.transferState) {
            is TransferState.ConfirmingSend -> {
                ConfirmSendSheet(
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
                IncomingApprovalSheet(
                    session = state.session,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmSendSheet(
    session: TransferSession,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val totalSize = session.items.sumOf { it.sizeBytes }
    val sizeLabel = formatBytes(totalSize)
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Confirm Send",
                    style = MaterialTheme.typography.titleLarge,
                )
                OsTag(os = session.peer.os)
            }

            Text(
                text = "Send ${session.items.size} item(s) ($sizeLabel) to ${session.peer.name}?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SessionFilePreview(session = session)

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
                            .height(48.dp)
                            .testTag("cancel_send_button"),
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
                            .height(48.dp)
                            .testTag("confirm_send_button"),
                ) {
                    Icon(
                        imageVector = SendriftIcons.SendArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Send")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IncomingApprovalSheet(
    session: TransferSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val totalSize = session.items.sumOf { it.sizeBytes }
    val sizeLabel = formatBytes(totalSize)
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = {},
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    StatusTag(
                        label = "INCOMING REQUEST",
                        containerColor = palette.signalRedContainer,
                        contentColor = palette.onSignalRedContainer,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = session.peer.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OsTag(os = session.peer.os)
            }

            Text(
                text = "Wants to send ${session.items.size} item(s) ($sizeLabel) over local Wi-Fi.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SessionFilePreview(session = session)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = palette.signalRed,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("decline_incoming_button"),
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
                            .height(48.dp)
                            .testTag("accept_incoming_button"),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Accept")
                }
            }
        }
    }
}

@Composable
private fun SessionFilePreview(session: TransferSession) {
    val palette = SendriftThemeExtras.palette
    SendriftPanel(
        containerColor = palette.tonalSurface,
        borderColor = palette.border,
        cornerRadius = 12.dp,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val previewItems = session.items.take(4)
            for (item in previewItems) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val kindLabel =
                            when (item.kind) {
                                TransferItemKind.LINK -> "LINK"
                                TransferItemKind.TEXT -> "TEXT"
                                TransferItemKind.MEDIA -> "MEDIA"
                                TransferItemKind.FILE -> null
                            }
                        if (kindLabel != null) {
                            StatusTag(
                                label = kindLabel,
                                containerColor =
                                    if (item.kind == TransferItemKind.LINK) {
                                        palette.cobaltContainer
                                    } else {
                                        palette.emeraldContainer
                                    },
                                contentColor =
                                    if (item.kind == TransferItemKind.LINK) {
                                        palette.onCobaltContainer
                                    } else {
                                        palette.onEmeraldContainer
                                    },
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = item.fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatBytes(item.sizeBytes),
                            style = SendriftThemeExtras.monoDigitStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val snippet = item.textContent?.takeIf { it.isNotBlank() }
                    if (snippet != null) {
                        Text(
                            text = snippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            val extraCount = session.items.size - previewItems.size
            if (extraCount > 0) {
                Text(
                    text = "+$extraCount more item(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.cobaltBlue,
                )
            }
        }
    }
}
