package id.sendrift.com.desktop.ui.shell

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
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopPage
import id.sendrift.com.desktop.ui.DesktopSettingsTab
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.DesktopViewport
import id.sendrift.com.desktop.ui.SendriftLogoMark
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.desktop.ui.devices.DevicesPane
import id.sendrift.com.desktop.ui.history.HistoryPane
import id.sendrift.com.desktop.ui.transfer.TransferPane
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState

@Composable
internal fun DesktopStationShell(
    state: SendriftUiState,
    viewport: DesktopViewport,
    isWide: Boolean,
    page: DesktopPage,
    draftResetKey: Int,
    stagedItems: List<TransferItem>,
    onStagedItemsChange: (List<TransferItem>) -> Unit,
    localDeviceName: String,
    networkLabel: String,
    darkTheme: Boolean,
    choosing: Boolean,
    isTransferActive: Boolean,
    recentCompleted: TransferHistoryRecord?,
    onSelectPage: (DesktopPage) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: (DesktopSettingsTab) -> Unit,
    onCheckUpdates: () -> Unit,
    onPickFiles: (photosOnly: Boolean) -> Unit,
    onPickFolder: () -> Unit,
    dispatch: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val transferBadgeSuffix =
        remember(state.transferState, page, isTransferActive) {
            when (val ts = state.transferState) {
                is TransferState.Transferring ->
                    if (page != DesktopPage.TRANSFER) {
                        val total = ts.session.items.sumOf { it.sizeBytes }
                        val done = ts.session.items.sumOf { it.bytesTransferred }
                        val pct = if (total > 0L) ((done.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100) else 0
                        " $pct%"
                    } else {
                        ""
                    }
                is TransferState.Paused -> if (page != DesktopPage.TRANSFER) " Paused" else ""
                is TransferState.WaitingForPeerApproval,
                is TransferState.AwaitingApproval,
                -> if (page != DesktopPage.TRANSFER) " (1)" else ""
                else -> if (isTransferActive && page != DesktopPage.TRANSFER) " (1)" else ""
            }
        }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = 1152.dp)
                    .fillMaxSize(),
        ) {
            DesktopStationTopBar(
                currentPage = page,
                isWide = isWide,
                darkTheme = darkTheme,
                transferBadgeSuffix = transferBadgeSuffix,
                onSelectPage = onSelectPage,
                onCheckUpdates = onCheckUpdates,
                onToggleTheme = onToggleTheme,
                onOpenSettings = { onOpenSettings(DesktopSettingsTab.DEVICE) },
            )

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
            ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val offset = { size: Int -> if (forward) size / 18 else -size / 18 }
                        (
                            fadeIn(tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(
                                    tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing),
                                    offset,
                                )
                        ) togetherWith
                            (
                                fadeOut(tween(140)) +
                                    slideOutHorizontally(tween(140)) { size -> -offset(size) }
                            )
                    },
                    label = "desktopStationPage",
                ) { activePage ->
                    when (activePage) {
                        DesktopPage.NEARBY -> {
                            DevicesPane(
                                state = state,
                                isWide = isWide,
                                draftResetKey = draftResetKey,
                                stagedItems = stagedItems,
                                onStagedItemsChange = onStagedItemsChange,
                                deviceName = localDeviceName,
                                networkLabel = networkLabel,
                                choosing = choosing,
                                isTransferActive = isTransferActive,
                                onOpenSettings = onOpenSettings,
                                onPickFiles = onPickFiles,
                                onPickFolder = onPickFolder,
                                dispatch = dispatch,
                            )
                        }

                        DesktopPage.TRANSFER -> {
                            TransferPane(
                                state = state,
                                recent = recentCompleted,
                                isWide = isWide,
                                inline = false,
                                dispatch = dispatch,
                                onNavigateDevices = { onSelectPage(DesktopPage.NEARBY) },
                                onNavigateHistory = { onSelectPage(DesktopPage.HISTORY) },
                            )
                        }

                        DesktopPage.HISTORY -> {
                            HistoryPane(
                                state = state,
                                isWide = isWide,
                                viewport = viewport,
                                dispatch = dispatch,
                                onNavigateToShare = { onSelectPage(DesktopPage.NEARBY) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopStationTopBar(
    currentPage: DesktopPage,
    isWide: Boolean,
    darkTheme: Boolean,
    transferBadgeSuffix: String,
    onSelectPage: (DesktopPage) -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = DesktopThemeExtras.palette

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
                DesktopStationNavTabs(
                    currentPage = currentPage,
                    isWide = true,
                    transferBadgeSuffix = transferBadgeSuffix,
                    onSelectPage = onSelectPage,
                )
                DesktopStationActions(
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
                    DesktopStationActions(
                        darkTheme = darkTheme,
                        onCheckUpdates = onCheckUpdates,
                        onToggleTheme = onToggleTheme,
                        onOpenSettings = onOpenSettings,
                    )
                }
                DesktopStationNavTabs(
                    currentPage = currentPage,
                    isWide = false,
                    transferBadgeSuffix = transferBadgeSuffix,
                    onSelectPage = onSelectPage,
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
private fun DesktopStationActions(
    darkTheme: Boolean,
    onCheckUpdates: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        DesktopGhostIconButton(
            icon = DesktopIcons.Downloading,
            contentDescription = "Check for updates",
            onClick = onCheckUpdates,
        )
        DesktopGhostIconButton(
            icon = if (darkTheme) DesktopIcons.LightMode else DesktopIcons.DarkMode,
            contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme",
            onClick = onToggleTheme,
        )
        DesktopGhostIconButton(
            icon = DesktopIcons.Settings,
            contentDescription = "Settings",
            onClick = onOpenSettings,
        )
    }
}

@Composable
internal fun DesktopGhostIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 20.dp,
) {
    val palette = DesktopThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg by animateColorAsState(
        targetValue = if (enabled && hovered) palette.inset else Color.Transparent,
        animationSpec = DesktopMotion.colorSpec(),
        label = "ghostIconBg",
    )
    Box(
        modifier =
            modifier
                .size(44.dp)
                .hoverable(interactionSource = interactionSource, enabled = enabled)
                .desktopInteractive(interactionSource, CircleShape, enabled = enabled, pressedScale = 0.94f)
                .clip(CircleShape)
                .background(bg)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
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
private fun DesktopStationNavTabs(
    currentPage: DesktopPage,
    isWide: Boolean,
    transferBadgeSuffix: String,
    onSelectPage: (DesktopPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    Row(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(if (isWide) 8.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (item in DesktopPage.entries) {
            val selected = item == currentPage
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            val bg by animateColorAsState(
                targetValue =
                    when {
                        selected -> MaterialTheme.colorScheme.primaryContainer
                        hovered -> palette.inset
                        else -> Color.Transparent
                    },
                animationSpec = DesktopMotion.colorSpec(),
                label = "desktopNavBg",
            )
            val fg by animateColorAsState(
                targetValue =
                    if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                animationSpec = DesktopMotion.colorSpec(),
                label = "desktopNavFg",
            )
            val label =
                if (item == DesktopPage.TRANSFER && transferBadgeSuffix.isNotEmpty()) {
                    "${item.label}$transferBadgeSuffix"
                } else {
                    item.label
                }

            Row(
                modifier =
                    Modifier
                        .then(if (isWide) Modifier else Modifier.weight(1f))
                        .heightIn(min = 44.dp)
                        .hoverable(interactionSource = interactionSource)
                        .desktopInteractive(interactionSource, CircleShape, pressedScale = 0.96f)
                        .clip(CircleShape)
                        .background(bg)
                        .selectable(
                            selected = selected,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectPage(item) },
                        ).padding(horizontal = if (isWide) 16.dp else 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isWide) 8.dp else 4.dp, Alignment.CenterHorizontally),
            ) {
                Icon(
                    imageVector = item.icon,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopStationIdentityBar(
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
        DesktopIdentityPillButton(
            label = deviceName,
            emphasized = true,
            isWide = isWide,
            onClick = onOpenDeviceSettings,
        )
        DesktopIdentityPillButton(
            label = networkLabel,
            emphasized = false,
            isWide = isWide,
            onClick = onOpenConnectionSettings,
        )
    }
}

@Composable
private fun DesktopIdentityPillButton(
    label: String,
    emphasized: Boolean,
    isWide: Boolean,
    onClick: () -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg by animateColorAsState(
        targetValue = if (hovered) palette.inset else Color.Transparent,
        animationSpec = DesktopMotion.colorSpec(),
        label = "identityPillBg",
    )
    val contentColor =
        if (emphasized) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    Row(
        modifier =
            Modifier
                .heightIn(min = 44.dp)
                .hoverable(interactionSource = interactionSource)
                .desktopInteractive(interactionSource, CircleShape, pressedScale = 0.97f)
                .clip(CircleShape)
                .background(bg)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(
                    horizontal = if (isWide) 12.dp else 8.dp,
                    vertical = if (isWide) 6.dp else 4.dp,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
