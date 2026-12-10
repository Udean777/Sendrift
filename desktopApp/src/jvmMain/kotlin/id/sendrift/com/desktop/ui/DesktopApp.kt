package id.sendrift.com.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.UUID

internal enum class DesktopViewport {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

internal enum class DesktopPage(
    val mobileLabel: String,
    val sidebarLabel: String,
    val icon: ImageVector,
    val activeIcon: ImageVector,
) {
    NEARBY("Nearby", "Nearby & Send", DesktopIcons.Broadcast, DesktopIcons.BroadcastActive),
    TRANSFER("Transfers", "Transfers", DesktopIcons.Transfer, DesktopIcons.TransferActive),
    HISTORY("History", "History", DesktopIcons.History, DesktopIcons.HistoryActive),
}

@Composable
internal fun DesktopWindow(
    store: SendriftTransferStore,
    closing: Boolean,
    localDeviceName: String,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    chooseFiles: (photosOnly: Boolean) -> List<File>,
) {
    val state by store.uiState.collectAsState()
    var page by remember { mutableStateOf(DesktopPage.NEARBY) }
    var sidebarOpen by remember { mutableStateOf(true) }
    var choosing by remember { mutableStateOf(false) }
    var currentViewport by remember { mutableStateOf(DesktopViewport.EXPANDED) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(store) {
        store.events.collect { event ->
            when (event) {
                is SendriftUiEvent.Message -> {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(event.text)
                    }
                }
            }
        }
    }

    LaunchedEffect(state.transferState::class) {
        val isActiveOrDone =
            state.transferState is TransferState.WaitingForPeerApproval ||
                state.transferState is TransferState.Transferring ||
                state.transferState is TransferState.Completed
        if (isActiveOrDone && currentViewport == DesktopViewport.COMPACT) {
            page = DesktopPage.TRANSFER
        }
    }

    if (closing) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Closing Sendrift...", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val viewport =
                when {
                    maxWidth < 768.dp -> DesktopViewport.COMPACT
                    maxWidth < 1024.dp -> DesktopViewport.MEDIUM
                    else -> DesktopViewport.EXPANDED
                }
            LaunchedEffect(viewport) {
                currentViewport = viewport
            }

            DesktopContent(
                state = state,
                viewport = viewport,
                page = page,
                sidebarOpen = sidebarOpen,
                localDeviceName = localDeviceName,
                darkTheme = darkTheme,
                choosing = choosing,
                onToggleSidebar = { sidebarOpen = it },
                onToggleTheme = onToggleTheme,
                navigate = { page = it },
                dispatch = store::dispatch,
                chooseFor = { peer, photosOnly ->
                    choosing = true
                    scope.launch {
                        try {
                            val files = chooseFiles(photosOnly)
                            if (files.isNotEmpty()) {
                                val items = withContext(Dispatchers.IO) { files.map { it.toTransferItem() } }
                                store.dispatch(SendriftAction.PrepareSendFiles(peer, items))
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            launch { snackbar.showSnackbar(failure.message ?: "Unable to open selected files") }
                        } finally {
                            choosing = false
                        }
                    }
                },
                sendTextFor = { peer, rawText ->
                    val item = createTextTransferItem(UUID.randomUUID().toString(), rawText)
                    store.dispatch(SendriftAction.PrepareSendFiles(peer, listOf(item)))
                },
            )
        }
    }
}

@Composable
internal fun DesktopContent(
    state: SendriftUiState,
    viewport: DesktopViewport,
    page: DesktopPage,
    sidebarOpen: Boolean,
    localDeviceName: String,
    darkTheme: Boolean,
    choosing: Boolean,
    onToggleSidebar: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    navigate: (DesktopPage) -> Unit,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice, Boolean) -> Unit,
    sendTextFor: (PeerDevice, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val isTransferActive =
        state.transferState is TransferState.ConfirmingSend ||
            state.transferState is TransferState.WaitingForPeerApproval ||
            state.transferState is TransferState.AwaitingApproval ||
            state.transferState is TransferState.Transferring ||
            state.transferState is TransferState.Paused
    val recentCompleted = state.historyRecords.firstOrNull { it.status == TransferRecordStatus.COMPLETED }

    if (viewport == DesktopViewport.COMPACT) {
        CompactWorkspaceShell(
            state = state,
            page = page,
            localDeviceName = localDeviceName,
            darkTheme = darkTheme,
            choosing = choosing,
            isTransferActive = isTransferActive,
            recentCompleted = recentCompleted,
            onToggleTheme = onToggleTheme,
            navigate = navigate,
            dispatch = dispatch,
            chooseFor = chooseFor,
            sendTextFor = sendTextFor,
            modifier = modifier,
        )
    } else {
        Row(modifier = modifier.fillMaxSize()) {
            if (sidebarOpen) {
                WorkspaceSidebar(
                    state = state,
                    viewport = viewport,
                    page = page,
                    localDeviceName = localDeviceName,
                    isTransferActive = isTransferActive,
                    onHideSidebar = { onToggleSidebar(false) },
                    navigate = navigate,
                    dispatch = dispatch,
                )
                Box(
                    modifier =
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(palette.border),
                )
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                WorkspaceTopBar(
                    viewport = viewport,
                    sidebarOpen = sidebarOpen,
                    darkTheme = darkTheme,
                    onShowSidebar = { onToggleSidebar(true) },
                    onToggleTheme = onToggleTheme,
                )

                val horizontalPadding = if (viewport == DesktopViewport.EXPANDED) 24.dp else 20.dp
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 8.dp),
                    contentAlignment = Alignment.TopStart,
                ) {
                    when (page) {
                        DesktopPage.NEARBY -> {
                            val showSplit = viewport == DesktopViewport.EXPANDED || !sidebarOpen
                            if (showSplit) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                                ) {
                                    Column(
                                        modifier =
                                            Modifier
                                                .weight(7f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        DevicesPane(
                                            state = state,
                                            viewport = viewport,
                                            sidebarOpen = sidebarOpen,
                                            choosing = choosing,
                                            dispatch = dispatch,
                                            chooseFor = chooseFor,
                                            sendTextFor = sendTextFor,
                                        )
                                    }
                                    Column(
                                        modifier =
                                            Modifier
                                                .weight(5f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        TransferPane(
                                            state = state.transferState,
                                            recent = recentCompleted,
                                            recentRecords = state.historyRecords,
                                            inline = true,
                                            dispatch = dispatch,
                                            onNavigateDevices = { navigate(DesktopPage.NEARBY) },
                                            onNavigateHistory = { navigate(DesktopPage.HISTORY) },
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    DevicesPane(
                                        state = state,
                                        viewport = viewport,
                                        sidebarOpen = sidebarOpen,
                                        choosing = choosing,
                                        dispatch = dispatch,
                                        chooseFor = chooseFor,
                                        sendTextFor = sendTextFor,
                                    )
                                    TransferPane(
                                        state = state.transferState,
                                        recent = recentCompleted,
                                        recentRecords = state.historyRecords,
                                        inline = true,
                                        dispatch = dispatch,
                                        onNavigateDevices = { navigate(DesktopPage.NEARBY) },
                                        onNavigateHistory = { navigate(DesktopPage.HISTORY) },
                                    )
                                }
                            }
                        }

                        DesktopPage.TRANSFER -> {
                            if (viewport == DesktopViewport.EXPANDED) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                                ) {
                                    Column(
                                        modifier =
                                            Modifier
                                                .weight(7f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        TransferPane(
                                            state = state.transferState,
                                            recent = recentCompleted,
                                            recentRecords = state.historyRecords,
                                            inline = false,
                                            showRecent = false,
                                            dispatch = dispatch,
                                            onNavigateDevices = { navigate(DesktopPage.NEARBY) },
                                            onNavigateHistory = { navigate(DesktopPage.HISTORY) },
                                        )
                                    }
                                    Column(
                                        modifier =
                                            Modifier
                                                .weight(5f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        RecentTransfersPanel(
                                            records = state.historyRecords,
                                            onViewAll = { navigate(DesktopPage.HISTORY) },
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    TransferPane(
                                        state = state.transferState,
                                        recent = recentCompleted,
                                        recentRecords = state.historyRecords,
                                        inline = false,
                                        dispatch = dispatch,
                                        onNavigateDevices = { navigate(DesktopPage.NEARBY) },
                                        onNavigateHistory = { navigate(DesktopPage.HISTORY) },
                                    )
                                }
                            }
                        }

                        DesktopPage.HISTORY -> {
                            HistoryPane(
                                state = state,
                                viewport = viewport,
                                dispatch = dispatch,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }

    ApprovalDialog(
        state = state.transferState,
        localDeviceName = localDeviceName,
        dispatch = dispatch,
    )
}

@Composable
private fun CompactWorkspaceShell(
    state: SendriftUiState,
    page: DesktopPage,
    localDeviceName: String,
    darkTheme: Boolean,
    choosing: Boolean,
    isTransferActive: Boolean,
    recentCompleted: id.sendrift.com.features.transfer.data.TransferHistoryRecord?,
    onToggleTheme: () -> Unit,
    navigate: (DesktopPage) -> Unit,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice, Boolean) -> Unit,
    sendTextFor: (PeerDevice, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxSize(),
        ) {
            // Mobile Warm Tactile Studio Header (2-row layout to prevent crowding on narrow windows)
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SendriftLogoMark(size = 32.dp)
                        Text(
                            text = "Sendrift",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (page == DesktopPage.NEARBY) {
                            CircleIconButton(
                                icon = DesktopIcons.Refresh,
                                contentDescription = "Refresh nearby devices",
                                size = 40.dp,
                                onClick = { dispatch(SendriftAction.RefreshDiscovery) },
                            )
                        }
                        CircleIconButton(
                            icon = if (darkTheme) DesktopIcons.LightMode else DesktopIcons.DarkMode,
                            contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
                            size = 40.dp,
                            onClick = onToggleTheme,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$localDeviceName · Local Wi-Fi",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    when (page) {
                        DesktopPage.NEARBY -> {
                            val live = !state.isAutoDiscoveryPaused && state.isDiscovering
                            val statusText =
                                if (state.isAutoDiscoveryPaused) {
                                    "Paused"
                                } else {
                                    "Live · ${state.discoveredPeers.size} nearby"
                                }
                            StatusPill(
                                label = statusText,
                                background = if (live) palette.sageContainer else palette.amberContainer,
                                foreground = if (live) palette.onSageContainer else palette.onAmberContainer,
                                modifier =
                                    Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(role = Role.Button) {
                                            if (state.isAutoDiscoveryPaused) {
                                                dispatch(SendriftAction.StartDiscovery)
                                            } else {
                                                dispatch(SendriftAction.StopDiscovery)
                                            }
                                        },
                                leading = {
                                    Icon(
                                        imageVector = if (state.isAutoDiscoveryPaused) DesktopIcons.Play else DesktopIcons.Pause,
                                        contentDescription = null,
                                        tint = if (live) palette.onSageContainer else palette.onAmberContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                },
                            )
                        }

                        DesktopPage.TRANSFER -> {
                            val live = !state.isAutoDiscoveryPaused && state.isDiscovering
                            StatusPill(
                                label = if (state.isAutoDiscoveryPaused) "Paused" else "Live · ${state.discoveredPeers.size} nearby",
                                background = if (live) palette.sageContainer else palette.amberContainer,
                                foreground = if (live) palette.onSageContainer else palette.onAmberContainer,
                                leading = {
                                    Icon(
                                        imageVector = DesktopIcons.Wifi,
                                        contentDescription = null,
                                        tint = if (live) palette.onSageContainer else palette.onAmberContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                },
                            )
                        }

                        DesktopPage.HISTORY -> {
                            StatusPill(
                                label = "Local · History",
                                background = palette.sageContainer,
                                foreground = palette.onSageContainer,
                                leading = {
                                    Icon(
                                        imageVector = DesktopIcons.CloudCheck,
                                        contentDescription = null,
                                        tint = palette.onSageContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // Main Content + Floating Split Capsule Dock
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    when (page) {
                        DesktopPage.NEARBY -> {
                            Column(
                                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                DevicesPane(
                                    state = state,
                                    viewport = DesktopViewport.COMPACT,
                                    sidebarOpen = false,
                                    choosing = choosing,
                                    dispatch = dispatch,
                                    chooseFor = chooseFor,
                                    sendTextFor = sendTextFor,
                                )
                                TransferStrip(
                                    state = state.transferState,
                                    onOpen = { navigate(DesktopPage.TRANSFER) },
                                )
                                Spacer(Modifier.height(84.dp))
                            }
                        }

                        DesktopPage.TRANSFER -> {
                            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                TransferPane(
                                    state = state.transferState,
                                    recent = recentCompleted,
                                    recentRecords = state.historyRecords,
                                    inline = false,
                                    dispatch = dispatch,
                                    onNavigateDevices = { navigate(DesktopPage.NEARBY) },
                                    onNavigateHistory = { navigate(DesktopPage.HISTORY) },
                                )
                                Spacer(Modifier.height(84.dp))
                            }
                        }

                        DesktopPage.HISTORY -> {
                            HistoryPane(
                                state = state,
                                viewport = DesktopViewport.COMPACT,
                                dispatch = dispatch,
                                modifier = Modifier.padding(bottom = 84.dp),
                            )
                        }
                    }
                }

                FloatingSplitDock(
                    page = page,
                    transferState = state.transferState,
                    isTransferActive = isTransferActive,
                    onSelectPage = navigate,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
}

private data class DockSatelliteInfo(
    val isIncoming: Boolean,
    val label: String,
)

private fun resolveDockSatellite(state: TransferState): DockSatelliteInfo? =
    when (state) {
        is TransferState.Transferring -> {
            val total = state.session.items.sumOf { it.sizeBytes }
            val done = state.session.items.sumOf { it.bytesTransferred }
            val pct = if (total > 0L) ((done.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100) else 0
            DockSatelliteInfo(isIncoming = state.session.isIncoming, label = "$pct%")
        }

        is TransferState.Paused ->
            DockSatelliteInfo(isIncoming = state.session.isIncoming, label = "Paused")

        is TransferState.WaitingForPeerApproval ->
            DockSatelliteInfo(isIncoming = state.session.isIncoming, label = "Waiting")

        is TransferState.AwaitingApproval ->
            DockSatelliteInfo(isIncoming = true, label = "Review")

        is TransferState.ConfirmingSend ->
            DockSatelliteInfo(isIncoming = false, label = "Review")

        else -> null
    }

@Composable
private fun FloatingSplitDock(
    page: DesktopPage,
    transferState: TransferState,
    isTransferActive: Boolean,
    onSelectPage: (DesktopPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val satellite = resolveDockSatellite(transferState)
    val showSatellite = satellite != null && page != DesktopPage.TRANSFER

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
                modifier = Modifier.padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopPage.entries.forEach { destination ->
                    val selected = destination == page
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
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(role = Role.Tab) { onSelectPage(destination) }
                                .padding(horizontal = if (showLabel) 14.dp else 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (selected) destination.activeIcon else destination.icon,
                            contentDescription = if (showLabel) null else destination.mobileLabel,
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
                                    text = destination.mobileLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fg,
                                    maxLines = 1,
                                )
                                if (destination == DesktopPage.TRANSFER && isTransferActive && !showSatellite) {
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
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(role = Role.Button) { onSelectPage(DesktopPage.TRANSFER) },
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
                            imageVector = if (satellite.isIncoming) DesktopIcons.Download else DesktopIcons.Upload,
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

@Composable
private fun WorkspaceSidebar(
    state: SendriftUiState,
    viewport: DesktopViewport,
    page: DesktopPage,
    localDeviceName: String,
    isTransferActive: Boolean,
    onHideSidebar: () -> Unit,
    navigate: (DesktopPage) -> Unit,
    dispatch: (SendriftAction) -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    val sidebarWidth = if (viewport == DesktopViewport.EXPANDED) 232.dp else 204.dp
    val sidebarPadding = 16.dp

    Surface(
        modifier = Modifier.width(sidebarWidth).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(sidebarPadding),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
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
                            text = localDeviceName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SendriftLogoMark(size = if (viewport == DesktopViewport.EXPANDED) 28.dp else 24.dp)
                            Text(
                                text = "Sendrift",
                                style =
                                    if (viewport == DesktopViewport.EXPANDED) {
                                        MaterialTheme.typography.headlineLarge
                                    } else {
                                        MaterialTheme.typography.titleLarge
                                    },
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    CircleIconButton(
                        icon = DesktopIcons.Sidebar,
                        contentDescription = "Hide sidebar",
                        containerColor = palette.inset,
                        size = 32.dp,
                        onClick = onHideSidebar,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DesktopPage.entries.forEach { destination ->
                        val selected = destination == page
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
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable(role = Role.Tab) { navigate(destination) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (selected) destination.activeIcon else destination.icon,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = destination.sidebarLabel,
                                    style =
                                        if (viewport == DesktopViewport.EXPANDED) {
                                            MaterialTheme.typography.labelLarge
                                        } else {
                                            MaterialTheme.typography.labelMedium
                                        },
                                    fontWeight = FontWeight.SemiBold,
                                    color = fg,
                                    maxLines = 1,
                                )
                            }
                            if (destination == DesktopPage.TRANSFER && isTransferActive) {
                                NavCountBadge(count = "1")
                            }
                        }
                    }
                }
            }

            // Bottom Discovery Status Card
            SendriftCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = palette.inset,
                borderColor = palette.border,
                cornerRadius = 20.dp,
                contentPadding = if (viewport == DesktopViewport.EXPANDED) 16.dp else 12.dp,
            ) {
                val live = !state.isAutoDiscoveryPaused && state.isDiscovering
                val statusLabel =
                    when {
                        state.isAutoDiscoveryPaused -> "Paused"
                        state.isDiscovering -> "Discovering"
                        else -> "Idle"
                    }
                val peerCount = state.discoveredPeers.size
                val peerLabel = "$peerCount ${if (peerCount == 1) "peer" else "peers"}"

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            label = statusLabel,
                            background = if (live) palette.sageContainer else palette.amberContainer,
                            foreground = if (live) palette.onSageContainer else palette.onAmberContainer,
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
                            text = peerLabel,
                            style = DesktopThemeExtras.metricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SidebarPillAction(
                            label = if (state.isAutoDiscoveryPaused) "Resume" else "Pause",
                            onClick = {
                                if (state.isAutoDiscoveryPaused) {
                                    dispatch(SendriftAction.StartDiscovery)
                                } else {
                                    dispatch(SendriftAction.StopDiscovery)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SidebarPillAction(
                            label = "Refresh",
                            onClick = { dispatch(SendriftAction.RefreshDiscovery) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceTopBar(
    viewport: DesktopViewport,
    sidebarOpen: Boolean,
    darkTheme: Boolean,
    onShowSidebar: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    val horizontalPadding = if (viewport == DesktopViewport.EXPANDED) 24.dp else 20.dp

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = horizontalPadding, end = horizontalPadding, top = 14.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!sidebarOpen) {
                CircleIconButton(
                    icon = DesktopIcons.Sidebar,
                    contentDescription = "Show sidebar",
                    onClick = onShowSidebar,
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
                icon = if (darkTheme) DesktopIcons.LightMode else DesktopIcons.DarkMode,
                contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
                onClick = onToggleTheme,
            )
        }
    }
}

@Composable
internal fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    size: androidx.compose.ui.unit.Dp = 36.dp,
    enabled: Boolean = true,
) {
    val palette = DesktopThemeExtras.palette
    Surface(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) contentColor else contentColor.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SidebarPillAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    Surface(
        modifier =
            modifier
                .heightIn(min = 34.dp)
                .clip(CircleShape)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(PaddingValues(horizontal = 10.dp, vertical = 6.dp)),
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

@Composable
private fun NavCountBadge(count: String) {
    val palette = DesktopThemeExtras.palette
    Box(
        modifier =
            Modifier
                .clip(CircleShape)
                .background(palette.terracotta)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = count,
            style = DesktopThemeExtras.metricStyle,
            fontWeight = FontWeight.SemiBold,
            color = palette.onTerracotta,
        )
    }
}

private fun File.toTransferItem(): TransferItem {
    val path = toPath()
    require(Files.isRegularFile(path) && Files.isReadable(path)) { "Unable to read $name" }
    return TransferItem(
        id = UUID.randomUUID().toString(),
        fileName = name,
        mimeType = Files.probeContentType(path) ?: "application/octet-stream",
        sizeBytes = Files.size(path),
        localUri = path.toUri().toString(),
    )
}
