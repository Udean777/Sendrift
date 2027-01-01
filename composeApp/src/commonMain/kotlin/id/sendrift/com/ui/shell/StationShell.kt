package id.sendrift.com.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.features.transfer.domain.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.ui.SendriftTab
import id.sendrift.com.ui.components.SettingsTab
import id.sendrift.com.ui.screens.history.HistoryScreen
import id.sendrift.com.ui.screens.nearby.NearbyDevicesScreen
import id.sendrift.com.ui.screens.transfer.ActiveTransferScreen
import id.sendrift.com.ui.theme.SendriftIcons
import id.sendrift.com.ui.theme.SendriftLogoMark
import id.sendrift.com.ui.theme.SendriftMessage
import id.sendrift.com.ui.theme.SendriftMotion
import id.sendrift.com.ui.theme.SendriftThemeExtras
import id.sendrift.com.ui.theme.focusRing
import id.sendrift.com.ui.theme.rememberReducedMotion
import id.sendrift.com.ui.theme.tactilePress

@Composable
internal fun StationShell(
    uiState: SendriftUiState,
    currentTab: SendriftTab,
    draftResetKey: Int,
    stagedItems: List<TransferItem>,
    onStagedItemsChange: (List<TransferItem>) -> Unit,
    isWide: Boolean,
    deviceName: String,
    networkLabel: String,
    darkTheme: Boolean,
    isTransferActive: Boolean,
    recentCompleted: TransferHistoryRecord?,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: (SettingsTab) -> Unit,
    onCheckUpdates: () -> Unit,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (SendriftMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val transferBadgeSuffix =
        remember(uiState.transferState, currentTab, isTransferActive) {
            when (val state = uiState.transferState) {
                is TransferState.Transferring ->
                    if (currentTab != SendriftTab.QUEUE) {
                        val total = state.session.items.sumOf { it.sizeBytes }
                        val done = state.session.items.sumOf { it.bytesTransferred }
                        val pct = if (total > 0L) ((done.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100) else 0
                        " $pct%"
                    } else {
                        ""
                    }
                is TransferState.Paused ->
                    if (currentTab != SendriftTab.QUEUE) " Paused" else ""
                is TransferState.WaitingForPeerApproval,
                is TransferState.AwaitingApproval,
                -> if (currentTab != SendriftTab.QUEUE) " (1)" else ""
                else -> if (isTransferActive && currentTab != SendriftTab.QUEUE) " (1)" else ""
            }
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = 1152.dp)
                    .fillMaxSize(),
        ) {
            StationTopBar(
                currentTab = currentTab,
                isWide = isWide,
                darkTheme = darkTheme,
                transferBadgeSuffix = transferBadgeSuffix,
                onSelectTab = onSelectTab,
                onToggleTheme = onToggleTheme,
                onOpenSettings = { onOpenSettings(SettingsTab.DEVICE) },
                onCheckUpdates = onCheckUpdates,
            )

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
            ) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                        } else {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val offset = { size: Int -> if (forward) size / 16 else -size / 16 }
                            (
                                fadeIn(tween(SendriftMotion.SCREEN_MS, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(
                                        tween(SendriftMotion.SCREEN_MS, easing = FastOutSlowInEasing),
                                        offset,
                                    )
                            ) togetherWith
                                (
                                    fadeOut(tween(140)) +
                                        slideOutHorizontally(tween(140)) { size -> -offset(size) }
                                )
                        }
                    },
                    label = "stationTabContent",
                ) { tab ->
                    when (tab) {
                        SendriftTab.NEARBY -> {
                            NearbyDevicesScreen(
                                state = uiState,
                                draftResetKey = draftResetKey,
                                stagedItems = stagedItems,
                                onStagedItemsChange = onStagedItemsChange,
                                isTransferActive = isTransferActive,
                                isWide = isWide,
                                deviceName = deviceName,
                                networkLabel = networkLabel,
                                onOpenSettings = onOpenSettings,
                                onAction = onAction,
                                onShowMessage = onShowMessage,
                            )
                        }

                        SendriftTab.QUEUE -> {
                            ActiveTransferScreen(
                                transferState = uiState.transferState,
                                recent = recentCompleted,
                                recentRecords = uiState.historyRecords,
                                isWide = isWide,
                                inline = false,
                                horizontalPadding = if (isWide) 24.dp else 14.dp,
                                bottomPadding = 24.dp,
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
                                isWide = isWide,
                                horizontalPadding = if (isWide) 24.dp else 14.dp,
                                bottomPadding = 24.dp,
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

@Composable
private fun StationTopBar(
    currentTab: SendriftTab,
    isWide: Boolean,
    darkTheme: Boolean,
    transferBadgeSuffix: String,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onCheckUpdates: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette

    Column(modifier = Modifier.fillMaxWidth()) {
        if (isWide) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StationBrandTitle()
                StationNavTabs(
                    currentTab = currentTab,
                    isWide = true,
                    transferBadgeSuffix = transferBadgeSuffix,
                    onSelectTab = onSelectTab,
                )
                StationTopBarActions(
                    darkTheme = darkTheme,
                    onCheckUpdates = onCheckUpdates,
                    onToggleTheme = onToggleTheme,
                    onOpenSettings = onOpenSettings,
                )
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StationBrandTitle()
                    StationTopBarActions(
                        darkTheme = darkTheme,
                        onCheckUpdates = onCheckUpdates,
                        onToggleTheme = onToggleTheme,
                        onOpenSettings = onOpenSettings,
                    )
                }
                StationNavTabs(
                    currentTab = currentTab,
                    isWide = false,
                    transferBadgeSuffix = transferBadgeSuffix,
                    onSelectTab = onSelectTab,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        HorizontalDivider(color = palette.border)
    }
}

@Composable
private fun StationBrandTitle() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SendriftLogoMark(size = 36.dp)
        Text(
            text = "Sendrift",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun StationTopBarActions(
    darkTheme: Boolean,
    onCheckUpdates: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        StationGhostIconButton(
            icon = SendriftIcons.Downloading,
            contentDescription = "Check for updates",
            onClick = onCheckUpdates,
        )
        StationGhostIconButton(
            icon = if (darkTheme) SendriftIcons.LightMode else SendriftIcons.DarkMode,
            contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
            onClick = onToggleTheme,
        )
        StationGhostIconButton(
            icon = SendriftIcons.Settings,
            contentDescription = "Settings",
            onClick = onOpenSettings,
            modifier = Modifier.testTag("settings_button"),
        )
    }
}

@Composable
internal fun StationGhostIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier
                .size(44.dp)
                .tactilePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.94f)
                .focusRing(interactionSource = interactionSource, shape = CircleShape)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint =
                if (enabled) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                },
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun StationNavTabs(
    currentTab: SendriftTab,
    isWide: Boolean,
    transferBadgeSuffix: String,
    onSelectTab: (SendriftTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()

    DisableSelection {
        Row(
            modifier = modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(if (isWide) 8.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in SendriftTab.entries) {
                val selected = currentTab == tab
                val bg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = SendriftMotion.colorSpec(reducedMotion),
                    label = "stationNavBg",
                )
                val fg by animateColorAsState(
                    targetValue =
                        if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        },
                    animationSpec = SendriftMotion.colorSpec(reducedMotion),
                    label = "stationNavFg",
                )
                val interactionSource = remember { MutableInteractionSource() }
                val label =
                    if (tab == SendriftTab.QUEUE && transferBadgeSuffix.isNotEmpty()) {
                        "${tab.title}$transferBadgeSuffix"
                    } else {
                        tab.title
                    }

                Row(
                    modifier =
                        Modifier
                            .then(if (isWide) Modifier else Modifier.weight(1f))
                            .heightIn(min = 44.dp)
                            .tactilePress(interactionSource = interactionSource, pressedScale = 0.96f)
                            .focusRing(interactionSource = interactionSource, shape = CircleShape)
                            .clip(CircleShape)
                            .background(bg)
                            .selectable(
                                selected = selected,
                                interactionSource = interactionSource,
                                indication = androidx.compose.material3.ripple(),
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) },
                            ).padding(horizontal = if (isWide) 16.dp else 6.dp, vertical = 8.dp)
                            .testTag(tab.tag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isWide) 8.dp else 4.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = stationTabIcon(tab),
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = label,
                        style =
                            MaterialTheme.typography.labelLarge.copy(
                                fontSize = if (isWide) 15.sp else 13.5.sp,
                            ),
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StationIdentityBar(
    deviceName: String,
    networkLabel: String,
    isWide: Boolean,
    onOpenDeviceSettings: () -> Unit,
    onOpenConnectionSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IdentityPillButton(
            label = deviceName,
            emphasized = true,
            isWide = isWide,
            onClick = onOpenDeviceSettings,
        )
        IdentityPillButton(
            label = networkLabel,
            emphasized = false,
            isWide = isWide,
            onClick = onOpenConnectionSettings,
        )
    }
}

@Composable
private fun IdentityPillButton(
    label: String,
    emphasized: Boolean,
    isWide: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor =
        if (emphasized) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .tactilePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.97f)
                .focusRing(interactionSource = interactionSource, shape = CircleShape)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(
                    horizontal = if (isWide) 12.dp else 8.dp,
                    vertical = if (isWide) 6.dp else 4.dp,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style =
                if (emphasized) {
                    MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isWide) 20.sp else 16.sp,
                    )
                } else {
                    MaterialTheme.typography.labelLarge.copy(
                        fontSize = if (isWide) 14.5.sp else 13.sp,
                    )
                },
            color = contentColor.copy(alpha = if (enabled) 1f else 0.45f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun stationTabIcon(tab: SendriftTab): ImageVector =
    when (tab) {
        SendriftTab.NEARBY -> SendriftIcons.Radar
        SendriftTab.QUEUE -> SendriftIcons.Transfer
        SendriftTab.HISTORY -> SendriftIcons.History
    }
