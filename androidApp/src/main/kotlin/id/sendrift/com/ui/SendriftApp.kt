package id.sendrift.com.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.ui.components.ConfirmSendSheet
import id.sendrift.com.ui.components.IncomingApprovalSheet
import id.sendrift.com.ui.screens.history.HistoryScreen
import id.sendrift.com.ui.screens.nearby.NearbyDevicesContent
import id.sendrift.com.ui.screens.nearby.NearbyDevicesScreen
import id.sendrift.com.ui.screens.transfer.ActiveTransferScreen
import kotlinx.coroutines.launch

internal enum class SendriftTab(
    val tag: String,
    val title: String,
) {
    NEARBY("tab_nearby", "Nearby"),
    QUEUE("tab_queue", "Queue"),
    HISTORY("tab_history", "History"),
}

@Composable
fun SendriftApp(store: SendriftTransferStore) {
    val uiState by store.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(SendriftTab.NEARBY) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { text ->
        uiScope.launch { snackbarHostState.showSnackbar(text) }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        store.dispatch(SendriftAction.OnForeground)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        store.dispatch(SendriftAction.OnBackground)
    }

    LaunchedEffect(store) {
        store.events.collect { event ->
            when (event) {
                is SendriftUiEvent.Message -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    val isTransferActive = uiState.transferState.isActiveTransfer()

    SendriftAppContent(
        uiState = uiState,
        currentTab = currentTab,
        snackbarHostState = snackbarHostState,
        onSelectTab = { currentTab = it },
        onAction = store::dispatch,
    ) { tab, contentModifier ->
        when (tab) {
            SendriftTab.NEARBY ->
                NearbyDevicesScreen(
                    peers = uiState.discoveredPeers,
                    discoveryStatus = uiState.discoveryStatus,
                    isDiscovering = uiState.isDiscovering,
                    isAutoDiscoveryPaused = uiState.isAutoDiscoveryPaused,
                    isTransferActive = isTransferActive,
                    onAction = store::dispatch,
                    onShowMessage = showMessage,
                    modifier = contentModifier,
                )

            SendriftTab.QUEUE ->
                ActiveTransferScreen(
                    transferState = uiState.transferState,
                    onAction = store::dispatch,
                    onNavigateToNearby = { currentTab = SendriftTab.NEARBY },
                    onShowMessage = showMessage,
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
                    onShowMessage = showMessage,
                    modifier = contentModifier,
                )
        }
    }
}

@Composable
internal fun SendriftAppContent(
    uiState: SendriftUiState,
    currentTab: SendriftTab,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (SendriftTab) -> Unit,
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
    tabContent: @Composable (SendriftTab, Modifier) -> Unit,
) {
    val isTransferActive = uiState.transferState.isActiveTransfer()

    SendriftTheme {
        Scaffold(
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                SendriftTopBar(
                    isTransferActive = isTransferActive,
                    isDiscovering = uiState.isDiscovering,
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                SendriftBottomBar(
                    currentTab = currentTab,
                    nearbyCount = uiState.discoveredPeers.size,
                    isTransferActive = isTransferActive,
                    pendingSyncCount = uiState.pendingSyncCount,
                    onSelectTab = onSelectTab,
                )
            },
        ) { innerPadding ->
            tabContent(currentTab, Modifier.padding(innerPadding))
        }

        when (val state = uiState.transferState) {
            is TransferState.ConfirmingSend -> {
                ConfirmSendSheet(
                    session = state.session,
                    onConfirm = {
                        onAction(SendriftAction.ConfirmSend(state.session.sessionId))
                        onSelectTab(SendriftTab.QUEUE)
                    },
                    onCancel = {
                        onAction(SendriftAction.CancelSendConfirmation(state.session.sessionId))
                    },
                )
            }

            is TransferState.AwaitingApproval -> {
                IncomingApprovalSheet(
                    session = state.session,
                    onAccept = {
                        onAction(SendriftAction.AcceptTransfer(state.session.sessionId))
                        onSelectTab(SendriftTab.QUEUE)
                    },
                    onDecline = {
                        onAction(SendriftAction.DeclineTransfer(state.session.sessionId))
                    },
                )
            }

            else -> Unit
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendriftTopBar(
    isTransferActive: Boolean,
    isDiscovering: Boolean,
) {
    val palette = SendriftThemeExtras.palette
    val statusText =
        when {
            isTransferActive -> "Active Link"
            isDiscovering -> "Scanning"
            else -> "Paused"
        }
    val dotActive = isTransferActive || isDiscovering
    val dotColor =
        when {
            isTransferActive -> palette.emeraldGreen
            isDiscovering -> palette.cobaltBlue
            else -> palette.amberGold
        }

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
}

@Composable
private fun SendriftBottomBar(
    currentTab: SendriftTab,
    nearbyCount: Int,
    isTransferActive: Boolean,
    pendingSyncCount: Long,
    onSelectTab: (SendriftTab) -> Unit,
) {
    val palette = SendriftThemeExtras.palette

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
                    onClick = { onSelectTab(tab) },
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
                                        if (nearbyCount > 0) {
                                            Badge(
                                                containerColor = palette.emeraldGreen,
                                                contentColor = palette.onEmeraldGreen,
                                            ) {
                                                Text(nearbyCount.toString())
                                            }
                                        }

                                    SendriftTab.QUEUE ->
                                        if (isTransferActive) {
                                            Badge(containerColor = palette.signalRed)
                                        }

                                    SendriftTab.HISTORY ->
                                        if (pendingSyncCount > 0L) {
                                            Badge(
                                                containerColor = palette.amberGold,
                                                contentColor = palette.onAmberContainer,
                                            ) {
                                                Text(pendingSyncCount.toString())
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
}

private fun TransferState.isActiveTransfer(): Boolean =
    this is TransferState.ConfirmingSend ||
        this is TransferState.WaitingForPeerApproval ||
        this is TransferState.AwaitingApproval ||
        this is TransferState.Transferring ||
        this is TransferState.Paused

@Preview(showBackground = true)
@Composable
internal fun SendriftAppContentPreview() {
    val previewPeers =
        listOf(
            PeerDevice(
                id = "peer-1",
                name = "iPhone 16 Pro",
                host = "192.168.1.24",
                port = 52891,
                os = DeviceOS.IOS,
                isTrusted = true,
            ),
        )
    val previewState =
        SendriftUiState(
            discoveredPeers = previewPeers,
            discoveryStatus = DiscoveryStatus.Scanning(peers = previewPeers),
            isDiscovering = true,
        )
    SendriftAppContent(
        uiState = previewState,
        currentTab = SendriftTab.NEARBY,
        snackbarHostState = remember { SnackbarHostState() },
        onSelectTab = {},
        onAction = {},
    ) { _, contentModifier ->
        NearbyDevicesContent(
            peers = previewState.discoveredPeers,
            discoveryStatus = previewState.discoveryStatus,
            isDiscovering = previewState.isDiscovering,
            isAutoDiscoveryPaused = previewState.isAutoDiscoveryPaused,
            isTransferActive = false,
            onRefresh = {},
            onToggleDiscovery = {},
            onStartDiscovery = {},
            onOpenSendSheet = {},
            modifier = contentModifier,
        )
    }
}
