package id.sendrift.com.ui.shell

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.formatSidebarDiscoveryLabel
import id.sendrift.com.ui.AndroidViewport
import id.sendrift.com.ui.CircleIconButton
import id.sendrift.com.ui.NavCountBadge
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftLogoMark
import id.sendrift.com.ui.SendriftMessage
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftTab
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.focusRing
import id.sendrift.com.ui.rememberReducedMotion
import id.sendrift.com.ui.screens.history.HistoryScreen
import id.sendrift.com.ui.screens.nearby.ComposerState
import id.sendrift.com.ui.screens.nearby.NearbyDevicesScreen
import id.sendrift.com.ui.screens.transfer.ActiveTransferScreen
import id.sendrift.com.ui.tactilePress

@Composable
internal fun WideResponsiveShell(
    uiState: SendriftUiState,
    viewport: AndroidViewport,
    currentTab: SendriftTab,
    sidebarOpen: Boolean,
    showSplitPane: Boolean,
    deviceName: String,
    darkTheme: Boolean,
    isTransferActive: Boolean,
    recentCompleted: TransferHistoryRecord?,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleSidebar: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    composer: ComposerState,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (SendriftMessage) -> Unit,
    onCheckUpdates: () -> Unit = {},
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

    val reducedMotion = rememberReducedMotion()
    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding(),
    ) {
        AnimatedVisibility(
            visible = sidebarOpen,
            enter =
                if (reducedMotion) {
                    fadeIn(tween(1))
                } else {
                    fadeIn(tween(SendriftMotion.SCREEN_MS, easing = FastOutSlowInEasing)) +
                        expandHorizontally(tween(SendriftMotion.SCREEN_MS, easing = FastOutSlowInEasing))
                },
            exit =
                if (reducedMotion) {
                    fadeOut(tween(1))
                } else {
                    fadeOut(tween(160)) + shrinkHorizontally(tween(160))
                },
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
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
                                    size = 44.dp,
                                    onClick = { onToggleSidebar(false) },
                                )
                            }

                            Column(
                                modifier = Modifier.selectableGroup(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                for (tab in SendriftTab.entries) {
                                    val selected = currentTab == tab
                                    val bg by animateColorAsState(
                                        targetValue = if (selected) palette.terracottaContainer else Color.Transparent,
                                        animationSpec = SendriftMotion.colorSpec(reducedMotion),
                                        label = "sidebarTabBg",
                                    )
                                    val fg by animateColorAsState(
                                        targetValue =
                                            if (selected) {
                                                palette.onTerracottaContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        animationSpec = SendriftMotion.colorSpec(reducedMotion),
                                        label = "sidebarTabFg",
                                    )
                                    val tabInteraction = remember { MutableInteractionSource() }
                                    Row(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .tactilePress(tabInteraction, pressedScale = 0.98f)
                                                .focusRing(tabInteraction, CircleShape)
                                                .clip(CircleShape)
                                                .background(bg)
                                                .selectable(
                                                    selected = selected,
                                                    interactionSource = tabInteraction,
                                                    indication = androidx.compose.material3.ripple(),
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
                                                imageVector = sendriftTabIcon(tab, selected),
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

                        SendriftCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = palette.tonalSurface,
                            contentPadding = 12.dp,
                        ) {
                            val live = !uiState.isAutoDiscoveryPaused && uiState.isDiscovering
                            val statusLabel = formatSidebarDiscoveryLabel(uiState.isAutoDiscoveryPaused, uiState.isDiscovering)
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
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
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
                            size = 44.dp,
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
                        icon = SendriftIcons.Downloading,
                        contentDescription = "Check for updates",
                        size = 44.dp,
                        onClick = onCheckUpdates,
                    )
                    CircleIconButton(
                        icon = if (darkTheme) SendriftIcons.LightMode else SendriftIcons.DarkMode,
                        contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
                        size = 44.dp,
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
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                        } else {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val offset = { size: Int -> if (forward) size / 18 else -size / 18 }
                            (
                                fadeIn(tween(SendriftMotion.SCREEN_MS, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(SendriftMotion.SCREEN_MS, easing = FastOutSlowInEasing), offset)
                            ) togetherWith
                                (
                                    fadeOut(tween(140)) +
                                        slideOutHorizontally(tween(140)) { size -> -offset(size) }
                                )
                        }
                    },
                    label = "wideTabContent",
                ) { tab ->
                    when (tab) {
                        SendriftTab.NEARBY -> {
                            if (showSplitPane) {
                                Row(
                                    modifier = Modifier.widthIn(max = 1160.dp).fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                ) {
                                    Box(modifier = Modifier.weight(7f).fillMaxHeight()) {
                                        NearbyDevicesScreen(
                                            composer = composer,
                                            state = uiState,
                                            isTransferActive = isTransferActive,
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
                                        composer = composer,
                                        state = uiState,
                                        isTransferActive = isTransferActive,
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
                                    onNavigateToNearby = { onSelectTab(SendriftTab.NEARBY) },
                                    onShowMessage = onShowMessage,
                                )
                            }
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
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .tactilePress(interactionSource, pressedScale = 0.96f)
                .focusRing(interactionSource, CircleShape)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
