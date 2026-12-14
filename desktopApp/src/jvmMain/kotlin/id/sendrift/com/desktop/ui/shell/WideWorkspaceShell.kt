package id.sendrift.com.desktop.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.CircleIconButton
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopPage
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.DesktopTooltip
import id.sendrift.com.desktop.ui.DesktopViewport
import id.sendrift.com.desktop.ui.devices.DevicesPane
import id.sendrift.com.desktop.ui.history.HistoryPane
import id.sendrift.com.desktop.ui.NavCountBadge
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.SendriftLogoMark
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.transfer.TransferPane
import id.sendrift.com.desktop.ui.devices.WorkspaceModals
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.desktop.ui.transfer.RecentTransfersPanel
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.formatSidebarDiscoveryLabel

@Composable
internal fun WideWorkspaceShell(
    state: SendriftUiState,
    viewport: DesktopViewport,
    page: DesktopPage,
    sidebarOpen: Boolean,
    localDeviceName: String,
    darkTheme: Boolean,
    choosing: Boolean,
    modals: WorkspaceModals,
    isTransferActive: Boolean,
    recentCompleted: TransferHistoryRecord?,
    onToggleSidebar: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    onCheckUpdates: () -> Unit,
    navigate: (DesktopPage) -> Unit,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice, Boolean) -> Unit,
    sendTextFor: (PeerDevice, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette

    Row(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = sidebarOpen,
            enter =
                fadeIn(tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing)) +
                    expandHorizontally(tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(160)) + shrinkHorizontally(tween(160)),
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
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
                onCheckUpdates = onCheckUpdates,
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
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val offset = { size: Int -> if (forward) size / 18 else -size / 18 }
                        (
                            fadeIn(tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing), offset)
                        ) togetherWith
                            (
                                fadeOut(tween(140)) +
                                    slideOutHorizontally(tween(140)) { size -> -offset(size) }
                            )
                    },
                    label = "desktopPageContent",
                ) { currentPage ->
                    when (currentPage) {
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
                                            modals = modals,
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
                                        modals = modals,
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
                                modals = modals,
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
}

@Composable
internal fun WorkspaceSidebar(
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
                    DesktopTooltip("Hide sidebar") {
                        CircleIconButton(
                            icon = DesktopIcons.Sidebar,
                            contentDescription = "Hide sidebar",
                            containerColor = palette.inset,
                            size = 36.dp,
                            onClick = onHideSidebar,
                        )
                    }
                }

                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DesktopPage.entries.forEach { destination ->
                        val selected = destination == page
                        val navInteraction = remember { MutableInteractionSource() }
                        val hovered by navInteraction.collectIsHoveredAsState()
                        val bg by animateColorAsState(
                            targetValue =
                                when {
                                    selected -> palette.terracottaContainer
                                    hovered -> palette.inset
                                    else -> Color.Transparent
                                },
                            animationSpec = DesktopMotion.colorSpec(),
                            label = "sidebarNavBg",
                        )
                        val fg by animateColorAsState(
                            targetValue =
                                when {
                                    selected -> palette.onTerracottaContainer
                                    hovered -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            animationSpec = DesktopMotion.colorSpec(),
                            label = "sidebarNavFg",
                        )
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .desktopInteractive(navInteraction, CircleShape, pressedScale = 0.98f)
                                    .clip(CircleShape)
                                    .background(bg)
                                    .selectable(
                                        selected = selected,
                                        interactionSource = navInteraction,
                                        indication = androidx.compose.material3.ripple(),
                                        role = Role.Tab,
                                        onClick = { navigate(destination) },
                                    ).padding(horizontal = 14.dp, vertical = 10.dp),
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

            SendriftCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = palette.inset,
                borderColor = palette.border,
                cornerRadius = 20.dp,
                contentPadding = if (viewport == DesktopViewport.EXPANDED) 16.dp else 12.dp,
            ) {
                val live = !state.isAutoDiscoveryPaused && state.isDiscovering
                val statusLabel = formatSidebarDiscoveryLabel(state.isAutoDiscoveryPaused, state.isDiscovering)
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
internal fun WorkspaceTopBar(
    viewport: DesktopViewport,
    sidebarOpen: Boolean,
    darkTheme: Boolean,
    onShowSidebar: () -> Unit,
    onToggleTheme: () -> Unit,
    onCheckUpdates: () -> Unit,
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
                DesktopTooltip("Show sidebar") {
                    CircleIconButton(
                        icon = DesktopIcons.Sidebar,
                        contentDescription = "Show sidebar",
                        onClick = onShowSidebar,
                    )
                }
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
            DesktopTooltip("Check for updates") {
                CircleIconButton(
                    icon = DesktopIcons.Downloading,
                    contentDescription = "Check for updates",
                    onClick = onCheckUpdates,
                )
            }
            DesktopTooltip(if (darkTheme) "Switch to light theme" else "Switch to dark theme") {
                CircleIconButton(
                    icon = if (darkTheme) DesktopIcons.LightMode else DesktopIcons.DarkMode,
                    contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
                    onClick = onToggleTheme,
                )
            }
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
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg by animateColorAsState(
        targetValue = if (hovered) palette.insetHover else MaterialTheme.colorScheme.surface,
        animationSpec = DesktopMotion.colorSpec(),
        label = "sidebarPillBg",
    )
    Surface(
        modifier =
            modifier
                .heightIn(min = 38.dp)
                .desktopInteractive(interactionSource, CircleShape, pressedScale = 0.96f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
