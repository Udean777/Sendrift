package id.sendrift.com.ui.shell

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.formatDiscoveryStatusLabel
import id.sendrift.com.ui.AndroidViewport
import id.sendrift.com.ui.CircleIconButton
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
internal fun CompactMobileShell(
    uiState: SendriftUiState,
    currentTab: SendriftTab,
    deviceName: String,
    darkTheme: Boolean,
    isTransferActive: Boolean,
    recentCompleted: TransferHistoryRecord?,
    onSelectTab: (SendriftTab) -> Unit,
    onToggleTheme: () -> Unit,
    composer: ComposerState,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (SendriftMessage) -> Unit,
    onCheckUpdates: () -> Unit = {},
) {
    val palette = SendriftThemeExtras.palette

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 14.dp),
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
                    if (currentTab == SendriftTab.NEARBY) {
                        CircleIconButton(
                            icon = SendriftIcons.Refresh,
                            contentDescription = "Refresh nearby devices",
                            size = 44.dp,
                            onClick = { onAction(SendriftAction.RefreshDiscovery) },
                        )
                    }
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$deviceName · Local Wi-Fi",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                val live = !uiState.isAutoDiscoveryPaused && uiState.isDiscovering
                val statusLabel = formatDiscoveryStatusLabel(uiState.isAutoDiscoveryPaused, uiState.discoveredPeers.size)
                when (currentTab) {
                    SendriftTab.NEARBY -> {
                        val statusInteraction = remember { MutableInteractionSource() }
                        StatusPill(
                            label = statusLabel,
                            containerColor = if (live) palette.sageContainer else palette.amberContainer,
                            contentColor = if (live) palette.onSageContainer else palette.onAmberContainer,
                            modifier =
                                Modifier
                                    .testTag("toggle_discovery_button")
                                    .heightIn(min = 44.dp)
                                    .tactilePress(statusInteraction, pressedScale = 0.96f)
                                    .focusRing(statusInteraction, CircleShape)
                                    .clickable(
                                        interactionSource = statusInteraction,
                                        indication = androidx.compose.material3.ripple(),
                                        role = Role.Button,
                                    ) {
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
                    }

                    SendriftTab.QUEUE -> {
                        StatusPill(
                            label = statusLabel,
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
            }
        }

        val reducedMotion = rememberReducedMotion()
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                    } else {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val offset = { size: Int -> if (forward) size / 14 else -size / 14 }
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
                label = "compactTabContent",
            ) { tab ->
                when (tab) {
                    SendriftTab.NEARBY -> {
                        NearbyDevicesScreen(
                            composer = composer,
                            state = uiState,
                            isTransferActive = isTransferActive,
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
                            onNavigateToNearby = { onSelectTab(SendriftTab.NEARBY) },
                            onShowMessage = onShowMessage,
                        )
                    }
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
