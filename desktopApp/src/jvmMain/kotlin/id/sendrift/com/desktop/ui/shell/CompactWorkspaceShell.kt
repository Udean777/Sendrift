package id.sendrift.com.desktop.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.CircleIconButton
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopPage
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.DesktopTooltip
import id.sendrift.com.desktop.ui.DesktopViewport
import id.sendrift.com.desktop.ui.SendriftLogoMark
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.desktop.ui.devices.DevicesPane
import id.sendrift.com.desktop.ui.devices.WorkspaceModals
import id.sendrift.com.desktop.ui.history.HistoryPane
import id.sendrift.com.desktop.ui.transfer.TransferPane
import id.sendrift.com.desktop.ui.transfer.TransferStrip
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.formatDiscoveryStatusLabel

@Composable
internal fun CompactWorkspaceShell(
    state: SendriftUiState,
    page: DesktopPage,
    localDeviceName: String,
    darkTheme: Boolean,
    choosing: Boolean,
    modals: WorkspaceModals,
    isTransferActive: Boolean,
    recentCompleted: TransferHistoryRecord?,
    onToggleTheme: () -> Unit,
    onCheckUpdates: () -> Unit,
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
                        DesktopTooltip("Check for updates") {
                            CircleIconButton(
                                icon = DesktopIcons.Downloading,
                                contentDescription = "Check for updates",
                                size = 40.dp,
                                onClick = onCheckUpdates,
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

                    val live = !state.isAutoDiscoveryPaused && state.isDiscovering
                    val statusText = formatDiscoveryStatusLabel(state.isAutoDiscoveryPaused, state.discoveredPeers.size)
                    when (page) {
                        DesktopPage.NEARBY -> {
                            val statusInteraction = remember { MutableInteractionSource() }
                            DesktopTooltip(
                                text = if (state.isAutoDiscoveryPaused) "Resume local discovery" else "Pause local discovery",
                            ) {
                                StatusPill(
                                    label = statusText,
                                    background = if (live) palette.sageContainer else palette.amberContainer,
                                    foreground = if (live) palette.onSageContainer else palette.onAmberContainer,
                                    modifier =
                                        Modifier
                                            .heightIn(min = 38.dp)
                                            .desktopInteractive(statusInteraction, CircleShape, pressedScale = 0.96f)
                                            .clip(CircleShape)
                                            .clickable(
                                                interactionSource = statusInteraction,
                                                indication = androidx.compose.material3.ripple(),
                                                role = Role.Button,
                                            ) {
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
                        }

                        DesktopPage.TRANSFER -> {
                            StatusPill(
                                label = statusText,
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

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val offset = { size: Int -> if (forward) size / 14 else -size / 14 }
                            (
                                fadeIn(tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(DesktopMotion.SCREEN_MS, easing = FastOutSlowInEasing), offset)
                            ) togetherWith
                                (
                                    fadeOut(tween(140)) +
                                        slideOutHorizontally(tween(140)) { size -> -offset(size) }
                                )
                        },
                        label = "compactPageContent",
                    ) { currentPage ->
                        when (currentPage) {
                            DesktopPage.NEARBY -> {
                                Column(
                                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(20.dp),
                                ) {
                                    DevicesPane(
                                        modals = modals,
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
                                    modals = modals,
                                    state = state,
                                    viewport = DesktopViewport.COMPACT,
                                    dispatch = dispatch,
                                    modifier = Modifier.padding(bottom = 84.dp),
                                )
                            }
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
