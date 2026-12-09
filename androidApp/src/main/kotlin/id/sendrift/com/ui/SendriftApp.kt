package id.sendrift.com.ui

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sendrift.com.features.transfer.data.TransferRecordStatus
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
import id.sendrift.com.ui.screens.nearby.NearbyDevicesScreen
import id.sendrift.com.ui.screens.transfer.ActiveTransferScreen
import kotlinx.coroutines.launch

internal enum class AndroidViewport {
    COMPACT,
    LANDSCAPE_PHONE,
    MEDIUM,
    EXPANDED,
}

internal enum class SendriftTab(
    val tag: String,
    val title: String,
    val sidebarLabel: String,
) {
    NEARBY("tab_nearby", "Nearby", "Nearby & Send"),
    QUEUE("tab_queue", "Transfers", "Transfers"),
    HISTORY("tab_history", "History", "History"),
}

@Composable
fun SendriftApp(store: SendriftTransferStore) {
    val uiState by store.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(SendriftTab.NEARBY) }
    var sidebarOpen by rememberSaveable { mutableStateOf(true) }
    val systemDark = isSystemInDarkTheme()
    var darkTheme by rememberSaveable { mutableStateOf(systemDark) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { text ->
        uiScope.launch { snackbarHostState.showSnackbar(text) }
    }
    val deviceName = remember { Build.MODEL.ifBlank { "Android" } }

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

    SendriftAppContent(
        uiState = uiState,
        currentTab = currentTab,
        sidebarOpen = sidebarOpen,
        darkTheme = darkTheme,
        deviceName = deviceName,
        snackbarHostState = snackbarHostState,
        onSelectTab = { currentTab = it },
        onToggleSidebar = { sidebarOpen = it },
        onToggleTheme = { darkTheme = !darkTheme },
        onAction = store::dispatch,
        onShowMessage = showMessage,
    )
}

@Composable
internal fun SendriftAppContent(
    uiState: SendriftUiState,
    currentTab: SendriftTab,
    sidebarOpen: Boolean,
    darkTheme: Boolean,
    deviceName: String,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleSidebar: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    SendriftTheme(darkTheme = darkTheme) {
        SystemBarsAppearanceEffect(darkTheme = darkTheme)
        val isTransferActive = uiState.transferState.isActiveTransfer()
        val recentCompleted = uiState.historyRecords.firstOrNull { it.status == TransferRecordStatus.COMPLETED }

        Scaffold(
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            bottom = innerPadding.calculateBottomPadding(),
                        ),
            ) {
                val viewport =
                    when {
                        maxWidth < 600.dp -> AndroidViewport.COMPACT
                        maxHeight < 500.dp -> AndroidViewport.LANDSCAPE_PHONE
                        maxWidth < 1024.dp -> AndroidViewport.MEDIUM
                        else -> AndroidViewport.EXPANDED
                    }
                val showSplitPane =
                    when (viewport) {
                        AndroidViewport.COMPACT -> false
                        AndroidViewport.LANDSCAPE_PHONE -> !sidebarOpen || maxWidth >= 740.dp
                        AndroidViewport.MEDIUM -> !sidebarOpen
                        AndroidViewport.EXPANDED -> true
                    }

                if (viewport == AndroidViewport.COMPACT) {
                    CompactMobileShell(
                        uiState = uiState,
                        currentTab = currentTab,
                        deviceName = deviceName,
                        darkTheme = darkTheme,
                        isTransferActive = isTransferActive,
                        recentCompleted = recentCompleted,
                        onSelectTab = onSelectTab,
                        onToggleTheme = onToggleTheme,
                        onAction = onAction,
                        onShowMessage = onShowMessage,
                    )
                } else {
                    WideResponsiveShell(
                        uiState = uiState,
                        viewport = viewport,
                        currentTab = currentTab,
                        sidebarOpen = sidebarOpen,
                        showSplitPane = showSplitPane,
                        deviceName = deviceName,
                        darkTheme = darkTheme,
                        isTransferActive = isTransferActive,
                        recentCompleted = recentCompleted,
                        onSelectTab = onSelectTab,
                        onToggleSidebar = onToggleSidebar,
                        onToggleTheme = onToggleTheme,
                        onAction = onAction,
                        onShowMessage = onShowMessage,
                    )
                }
            }
        }

        when (val state = uiState.transferState) {
            is TransferState.ConfirmingSend -> {
                ConfirmSendSheet(
                    session = state.session,
                    localDeviceName = deviceName,
                    onConfirm = {
                        onAction(SendriftAction.ConfirmSend(state.session.sessionId))
                    },
                    onCancel = {
                        onAction(SendriftAction.CancelSendConfirmation(state.session.sessionId))
                    },
                )
            }

            is TransferState.AwaitingApproval -> {
                IncomingApprovalSheet(
                    session = state.session,
                    localDeviceName = deviceName,
                    verificationCode = state.verificationCode,
                    expiresAtMs = state.expiresAtMs,
                    onAccept = {
                        onAction(SendriftAction.AcceptTransfer(state.session.sessionId))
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

@Composable
private fun CompactMobileShell(
    uiState: SendriftUiState,
    currentTab: SendriftTab,
    deviceName: String,
    darkTheme: Boolean,
    isTransferActive: Boolean,
    recentCompleted: id.sendrift.com.features.transfer.data.TransferHistoryRecord?,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleTheme: () -> Unit,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val palette = SendriftThemeExtras.palette

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
    ) {
        // Warm Tactile Studio Mobile Header
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SendriftLogoMark(size = 32.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$deviceName · Local Wi-Fi",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Sendrift",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (currentTab) {
                    SendriftTab.NEARBY -> {
                        val live = !uiState.isAutoDiscoveryPaused && uiState.isDiscovering
                        val label =
                            if (uiState.isAutoDiscoveryPaused) {
                                "Paused"
                            } else {
                                "Live · ${uiState.discoveredPeers.size} nearby"
                            }
                        StatusPill(
                            label = label,
                            containerColor = if (live) palette.sageContainer else palette.amberContainer,
                            contentColor = if (live) palette.onSageContainer else palette.onAmberContainer,
                            modifier =
                                Modifier
                                    .testTag("toggle_discovery_button")
                                    .clickable(role = Role.Button) {
                                        if (uiState.isDiscovering) {
                                            onAction(SendriftAction.StopDiscovery)
                                        } else {
                                            onAction(SendriftAction.StartDiscovery)
                                        }
                                    },
                            leading = {
                                Icon(
                                    imageVector = if (uiState.isDiscovering) SendriftIcons.Pause else SendriftIcons.Play,
                                    contentDescription = null,
                                    tint = if (live) palette.onSageContainer else palette.onAmberContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                        )
                        CircleIconButton(
                            icon = SendriftIcons.Refresh,
                            contentDescription = "Refresh nearby devices",
                            size = 40.dp,
                            onClick = { onAction(SendriftAction.RefreshDiscovery) },
                        )
                    }

                    SendriftTab.QUEUE -> {
                        val live = !uiState.isAutoDiscoveryPaused && uiState.isDiscovering
                        StatusPill(
                            label =
                                if (uiState.isAutoDiscoveryPaused) {
                                    "Paused"
                                } else {
                                    "Live · ${uiState.discoveredPeers.size} nearby"
                                },
                            containerColor = if (live) palette.sageContainer else palette.amberContainer,
                            contentColor = if (live) palette.onSageContainer else palette.onAmberContainer,
                            leading = {
                                Icon(
                                    imageVector = SendriftIcons.Wifi,
                                    contentDescription = null,
                                    tint = if (live) palette.onSageContainer else palette.onAmberContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                        )
                    }

                    SendriftTab.HISTORY -> {
                        StatusPill(
                            label = "On device",
                            containerColor = palette.sageContainer,
                            contentColor = palette.onSageContainer,
                            leading = {
                                Icon(
                                    imageVector = SendriftIcons.CheckCircle,
                                    contentDescription = null,
                                    tint = palette.onSageContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                        )
                    }
                }

                CircleIconButton(
                    icon = if (darkTheme) SendriftIcons.LightMode else SendriftIcons.DarkMode,
                    contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
                    size = 40.dp,
                    onClick = onToggleTheme,
                )
            }
        }

        // Main Body + Floating Split Capsule Dock
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (currentTab) {
                SendriftTab.NEARBY -> {
                    NearbyDevicesScreen(
                        peers = uiState.discoveredPeers,
                        discoveryStatus = uiState.discoveryStatus,
                        isDiscovering = uiState.isDiscovering,
                        isAutoDiscoveryPaused = uiState.isAutoDiscoveryPaused,
                        isTransferActive = isTransferActive,
                        transferState = uiState.transferState,
                        viewport = AndroidViewport.COMPACT,
                        sidebarOpen = false,
                        bottomPadding = 96.dp,
                        onOpenTransfers = { onSelectTab(SendriftTab.QUEUE) },
                        onAction = onAction,
                        onShowMessage = onShowMessage,
                    )
                }

                SendriftTab.QUEUE -> {
                    ActiveTransferScreen(
                        transferState = uiState.transferState,
                        recent = recentCompleted,
                        inline = false,
                        bottomPadding = 96.dp,
                        onAction = onAction,
                        onNavigateToNearby = { onSelectTab(SendriftTab.NEARBY) },
                        onNavigateToHistory = { onSelectTab(SendriftTab.HISTORY) },
                        onShowMessage = onShowMessage,
                    )
                }

                SendriftTab.HISTORY -> {
                    HistoryScreen(
                        historyRecords = uiState.historyRecords,
                        searchQuery = uiState.searchQuery,
                        selectedStatusFilter = uiState.selectedStatusFilter,
                        bottomPadding = 96.dp,
                        onAction = onAction,
                        onShowMessage = onShowMessage,
                    )
                }
            }

            SendriftBottomBar(
                currentTab = currentTab,
                transferState = uiState.transferState,
                isTransferActive = isTransferActive,
                onSelectTab = onSelectTab,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun WideResponsiveShell(
    uiState: SendriftUiState,
    viewport: AndroidViewport,
    currentTab: SendriftTab,
    sidebarOpen: Boolean,
    showSplitPane: Boolean,
    deviceName: String,
    darkTheme: Boolean,
    isTransferActive: Boolean,
    recentCompleted: id.sendrift.com.features.transfer.data.TransferHistoryRecord?,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleSidebar: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val isLandscapePhone = viewport == AndroidViewport.LANDSCAPE_PHONE
    val sidebarWidth =
        when (viewport) {
            AndroidViewport.EXPANDED -> 256.dp
            AndroidViewport.MEDIUM -> 224.dp
            else -> 208.dp
        }
    val horizontalInset = if (viewport == AndroidViewport.EXPANDED) 24.dp else 16.dp

    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding(),
    ) {
        if (sidebarOpen) {
            Surface(
                modifier = Modifier.width(sidebarWidth).fillMaxHeight(),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(if (isLandscapePhone) 14.dp else 20.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(if (isLandscapePhone) 12.dp else 20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = deviceName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SendriftLogoMark(size = if (viewport == AndroidViewport.EXPANDED) 28.dp else 24.dp)
                                    Text(
                                        text = "Sendrift",
                                        style =
                                            if (viewport == AndroidViewport.EXPANDED) {
                                                MaterialTheme.typography.headlineLarge
                                            } else {
                                                MaterialTheme.typography.titleLarge
                                            },
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            CircleIconButton(
                                icon = SendriftIcons.Sidebar,
                                contentDescription = "Hide sidebar",
                                containerColor = palette.tonalSurface,
                                size = 36.dp,
                                onClick = { onToggleSidebar(false) },
                            )
                        }

                        Column(
                            modifier = Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            for (tab in SendriftTab.entries) {
                                val selected = currentTab == tab
                                val bg = if (selected) palette.terracottaContainer else Color.Transparent
                                val fg =
                                    if (selected) {
                                        palette.onTerracottaContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 44.dp)
                                            .clip(CircleShape)
                                            .background(bg)
                                            .selectable(
                                                selected = selected,
                                                role = Role.Tab,
                                                onClick = { onSelectTab(tab) },
                                            ).padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag(tab.tag),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = tabIcon(tab, selected),
                                            contentDescription = null,
                                            tint = fg,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = tab.sidebarLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = fg,
                                            maxLines = 1,
                                        )
                                    }
                                    if (tab == SendriftTab.QUEUE && isTransferActive) {
                                        NavCountBadge(count = "1")
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.size(12.dp))

                    // Sidebar Discovery Status Card
                    SendriftCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = palette.tonalSurface,
                        contentPadding = 12.dp,
                    ) {
                        val live = !uiState.isAutoDiscoveryPaused && uiState.isDiscovering
                        val statusLabel =
                            when {
                                uiState.isAutoDiscoveryPaused -> "Paused"
                                uiState.isDiscovering -> "Discovering"
                                else -> "Idle"
                            }
                        val count = uiState.discoveredPeers.size
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(
                                    label = statusLabel,
                                    containerColor = if (live) palette.sageContainer else palette.amberContainer,
                                    contentColor = if (live) palette.onSageContainer else palette.onAmberContainer,
                                    leading = {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(if (live) palette.sage else palette.amber),
                                        )
                                    },
                                )
                                Text(
                                    text = "$count ${if (count == 1) "peer" else "peers"}",
                                    style = SendriftThemeExtras.monoDigitStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SidebarSmallPill(
                                    label = if (uiState.isDiscovering) "Pause" else "Resume",
                                    onClick = {
                                        if (uiState.isDiscovering) {
                                            onAction(SendriftAction.StopDiscovery)
                                        } else {
                                            onAction(SendriftAction.StartDiscovery)
                                        }
                                    },
                                    modifier = Modifier.weight(1f).testTag("toggle_discovery_button"),
                                )
                                SidebarSmallPill(
                                    label = "Refresh",
                                    onClick = { onAction(SendriftAction.RefreshDiscovery) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            Box(
                modifier =
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(palette.border),
            )
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            // Top bar: icon-only reopen when sidebar hidden + network meta & theme toggle
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = horizontalInset,
                            vertical = if (isLandscapePhone) 8.dp else 14.dp,
                        ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!sidebarOpen) {
                        CircleIconButton(
                            icon = SendriftIcons.Sidebar,
                            contentDescription = "Show sidebar",
                            size = 38.dp,
                            onClick = { onToggleSidebar(true) },
                        )
                        SendriftLogoMark(size = 26.dp)
                        Text(
                            text = "Sendrift",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Local Wi-Fi · Direct P2P",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CircleIconButton(
                        icon = if (darkTheme) SendriftIcons.LightMode else SendriftIcons.DarkMode,
                        contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
                        size = 38.dp,
                        onClick = onToggleTheme,
                    )
                }
            }

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalInset),
            ) {
                when (currentTab) {
                    SendriftTab.NEARBY -> {
                        if (showSplitPane) {
                            Row(
                                modifier = Modifier.widthIn(max = 1160.dp).fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                Box(modifier = Modifier.weight(7f).fillMaxHeight()) {
                                    NearbyDevicesScreen(
                                        peers = uiState.discoveredPeers,
                                        discoveryStatus = uiState.discoveryStatus,
                                        isDiscovering = uiState.isDiscovering,
                                        isAutoDiscoveryPaused = uiState.isAutoDiscoveryPaused,
                                        isTransferActive = isTransferActive,
                                        transferState = uiState.transferState,
                                        viewport = viewport,
                                        sidebarOpen = sidebarOpen,
                                        showDockedStrip = false,
                                        horizontalPadding = 0.dp,
                                        onOpenTransfers = { onSelectTab(SendriftTab.QUEUE) },
                                        onAction = onAction,
                                        onShowMessage = onShowMessage,
                                    )
                                }
                                Box(modifier = Modifier.weight(5f).fillMaxHeight()) {
                                    ActiveTransferScreen(
                                        transferState = uiState.transferState,
                                        recent = recentCompleted,
                                        inline = true,
                                        horizontalPadding = 0.dp,
                                        onAction = onAction,
                                        onNavigateToNearby = { onSelectTab(SendriftTab.NEARBY) },
                                        onNavigateToHistory = { onSelectTab(SendriftTab.HISTORY) },
                                        onShowMessage = onShowMessage,
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                NearbyDevicesScreen(
                                    peers = uiState.discoveredPeers,
                                    discoveryStatus = uiState.discoveryStatus,
                                    isDiscovering = uiState.isDiscovering,
                                    isAutoDiscoveryPaused = uiState.isAutoDiscoveryPaused,
                                    isTransferActive = isTransferActive,
                                    transferState = uiState.transferState,
                                    viewport = viewport,
                                    sidebarOpen = sidebarOpen,
                                    showDockedStrip = false,
                                    scrollable = false,
                                    horizontalPadding = 0.dp,
                                    onOpenTransfers = { onSelectTab(SendriftTab.QUEUE) },
                                    onAction = onAction,
                                    onShowMessage = onShowMessage,
                                )
                                ActiveTransferScreen(
                                    transferState = uiState.transferState,
                                    recent = recentCompleted,
                                    inline = true,
                                    scrollable = false,
                                    horizontalPadding = 0.dp,
                                    onAction = onAction,
                                    onNavigateToNearby = { onSelectTab(SendriftTab.NEARBY) },
                                    onNavigateToHistory = { onSelectTab(SendriftTab.HISTORY) },
                                    onShowMessage = onShowMessage,
                                )
                            }
                        }
                    }

                    SendriftTab.QUEUE -> {
                        Box(modifier = Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                            ActiveTransferScreen(
                                transferState = uiState.transferState,
                                recent = recentCompleted,
                                inline = false,
                                horizontalPadding = 0.dp,
                                onAction = onAction,
                                onNavigateToNearby = { onSelectTab(SendriftTab.NEARBY) },
                                onNavigateToHistory = { onSelectTab(SendriftTab.HISTORY) },
                                onShowMessage = onShowMessage,
                            )
                        }
                    }

                    SendriftTab.HISTORY -> {
                        Box(modifier = Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                            HistoryScreen(
                                historyRecords = uiState.historyRecords,
                                searchQuery = uiState.searchQuery,
                                selectedStatusFilter = uiState.selectedStatusFilter,
                                horizontalPadding = 0.dp,
                                onAction = onAction,
                                onShowMessage = onShowMessage,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarSmallPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    Surface(
        modifier =
            modifier
                .heightIn(min = 36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(PaddingValues(horizontal = 8.dp, vertical = 6.dp)),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

private data class MobileDockSatellite(
    val isIncoming: Boolean,
    val label: String,
)

private fun resolveMobileDockSatellite(state: TransferState): MobileDockSatellite? =
    when (state) {
        is TransferState.Transferring -> {
            val total = state.session.items.sumOf { it.sizeBytes }
            val done = state.session.items.sumOf { it.bytesTransferred }
            val pct = if (total > 0L) ((done.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100) else 0
            MobileDockSatellite(isIncoming = state.session.isIncoming, label = "$pct%")
        }

        is TransferState.Paused ->
            MobileDockSatellite(isIncoming = state.session.isIncoming, label = "Paused")

        is TransferState.WaitingForPeerApproval ->
            MobileDockSatellite(isIncoming = state.session.isIncoming, label = "Waiting")

        is TransferState.AwaitingApproval ->
            MobileDockSatellite(isIncoming = true, label = "Review")

        is TransferState.ConfirmingSend ->
            MobileDockSatellite(isIncoming = false, label = "Review")

        else -> null
    }

@Composable
private fun SendriftBottomBar(
    currentTab: SendriftTab,
    transferState: TransferState,
    isTransferActive: Boolean,
    onSelectTab: (SendriftTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val satellite = resolveMobileDockSatellite(transferState)
    val showSatellite = satellite != null && currentTab != SendriftTab.QUEUE

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Row(
                modifier = Modifier.padding(5.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (tab in SendriftTab.entries) {
                    val selected = currentTab == tab
                    val showLabel = selected || !showSatellite
                    val bg = if (selected) palette.terracottaContainer else Color.Transparent
                    val fg =
                        if (selected) {
                            palette.onTerracottaContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    Row(
                        modifier =
                            Modifier
                                .heightIn(min = 44.dp)
                                .clip(CircleShape)
                                .background(bg)
                                .selectable(selected = selected, role = Role.Tab, onClick = { onSelectTab(tab) })
                                .padding(horizontal = if (showLabel) 14.dp else 12.dp, vertical = 6.dp)
                                .testTag(tab.tag),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = if (showLabel) null else tab.title,
                            tint = fg,
                            modifier = Modifier.size(18.dp),
                        )
                        AnimatedVisibility(
                            visible = showLabel,
                            enter = fadeIn() + expandHorizontally(),
                            exit = fadeOut() + shrinkHorizontally(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = tab.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fg,
                                    maxLines = 1,
                                )
                                if (tab == SendriftTab.QUEUE && isTransferActive && !showSatellite) {
                                    Spacer(Modifier.width(5.dp))
                                    NavCountBadge(count = "1")
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSatellite,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            if (satellite != null) {
                Surface(
                    modifier =
                        Modifier
                            .height(54.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onSelectTab(SendriftTab.QUEUE) },
                    shape = CircleShape,
                    color = palette.inverseSurface,
                    border = BorderStroke(1.dp, palette.onInverseSurface.copy(alpha = 0.14f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector =
                                if (satellite.isIncoming) {
                                    SendriftIcons.ReceiveArrow
                                } else {
                                    SendriftIcons.SendArrow
                                },
                            contentDescription = "Open active transfer",
                            tint = palette.inverseAccent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = satellite.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.inverseAccent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(
    tab: SendriftTab,
    selected: Boolean,
): ImageVector =
    when (tab) {
        SendriftTab.NEARBY -> if (selected) SendriftIcons.RadarActive else SendriftIcons.Radar
        SendriftTab.QUEUE -> if (selected) SendriftIcons.TransferActive else SendriftIcons.Transfer
        SendriftTab.HISTORY -> if (selected) SendriftIcons.HistoryActive else SendriftIcons.History
    }

private fun TransferState.isActiveTransfer(): Boolean =
    this is TransferState.ConfirmingSend ||
        this is TransferState.WaitingForPeerApproval ||
        this is TransferState.AwaitingApproval ||
        this is TransferState.Transferring ||
        this is TransferState.Paused

@Composable
private fun SystemBarsAppearanceEffect(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val activity = remember(view) { view.context.findComponentActivity() }
    DisposableEffect(activity, view, darkTheme) {
        if (activity != null) {
            val transparent = android.graphics.Color.TRANSPARENT
            val barStyle =
                if (darkTheme) {
                    SystemBarStyle.dark(transparent)
                } else {
                    SystemBarStyle.light(transparent, transparent)
                }
            activity.enableEdgeToEdge(
                statusBarStyle = barStyle,
                navigationBarStyle = barStyle,
            )
            val insetsController = WindowCompat.getInsetsController(activity.window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
        onDispose {}
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.findComponentActivity()
        else -> null
    }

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
        sidebarOpen = true,
        darkTheme = false,
        deviceName = "Pixel 9 Pro",
        snackbarHostState = remember { SnackbarHostState() },
        onSelectTab = {},
        onToggleSidebar = {},
        onToggleTheme = {},
        onAction = {},
        onShowMessage = {},
    )
}
