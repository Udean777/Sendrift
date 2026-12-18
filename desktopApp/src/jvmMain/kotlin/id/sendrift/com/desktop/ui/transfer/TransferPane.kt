package id.sendrift.com.desktop.ui.transfer

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState

@Composable
internal fun TransferPane(
    state: SendriftUiState,
    recent: TransferHistoryRecord?,
    isWide: Boolean,
    inline: Boolean,
    dispatch: (SendriftAction) -> Unit,
    onNavigateDevices: () -> Unit,
    onNavigateHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val transferState = state.transferState
    val palette = DesktopThemeExtras.palette
    val activeSession =
        when (transferState) {
            is TransferState.Transferring -> transferState.session
            is TransferState.Paused -> transferState.session
            is TransferState.Completed -> transferState.session
            else -> null
        }

    val activeSection: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Crossfade(
                    targetState = transferState is TransferState.Completed,
                    animationSpec = DesktopMotion.colorSpec(),
                    label = "transferHeading",
                ) { completed ->
                    Text(
                        text =
                            when {
                                completed -> "Transfer complete"
                                inline -> "Active transfers"
                                else -> "Active transfer"
                            },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                if (activeSession != null || transferState is TransferState.WaitingForPeerApproval) {
                    StatusPill(
                        label = "LAN · P2P",
                        background = palette.sageContainer,
                        foreground = palette.onSageContainer,
                    )
                }
            }

            when (transferState) {
                is TransferState.WaitingForPeerApproval -> {
                    WaitingApprovalCard(state = transferState, dispatch = dispatch)
                }

                is TransferState.Transferring,
                is TransferState.Paused,
                is TransferState.Completed,
                -> {
                    if (activeSession != null) {
                        TransferProgressCard(session = activeSession, state = transferState, dispatch = dispatch)
                    }
                }

                is TransferState.Error -> {
                    SendriftCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = palette.dangerContainer,
                        borderColor = palette.danger.copy(alpha = 0.35f),
                        contentPadding = 20.dp,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Transfer interrupted",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.onDangerContainer,
                            )
                            Text(
                                text = transferState.message,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.onDangerContainer,
                                textAlign = TextAlign.Center,
                            )
                            PillButton(
                                label = "Dismiss",
                                icon = null,
                                background = MaterialTheme.colorScheme.surface,
                                foreground = MaterialTheme.colorScheme.onSurface,
                                onClick = { dispatch(SendriftAction.DismissCompletedOrError) },
                            )
                        }
                    }
                }

                is TransferState.ConfirmingSend,
                is TransferState.AwaitingApproval,
                TransferState.Idle,
                is TransferState.Discovering,
                -> {
                    SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "No active transfer",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text =
                                    if (inline) {
                                        "Add files or text, then choose a recipient."
                                    } else {
                                        "Start a share to send files, notes, or links."
                                    },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (!inline) {
                                Spacer(Modifier.height(4.dp))
                                PillButton(
                                    label = "Start sharing",
                                    icon = null,
                                    background = palette.inset,
                                    foreground = MaterialTheme.colorScheme.onSurface,
                                    onClick = onNavigateDevices,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val effectiveRecent =
        if (state.historyRecords.isNotEmpty()) {
            state.historyRecords
        } else {
            listOfNotNull(recent)
        }
    val recentSection: @Composable () -> Unit = {
        RecentTransfersPanel(
            records = effectiveRecent,
            onViewAll = onNavigateHistory,
        )
    }

    val horizontalPad = if (isWide) 24.dp else 14.dp
    val verticalPad = if (isWide) 24.dp else 14.dp

    if (isWide && !inline) {
        Row(
            modifier =
                modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = verticalPad),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.weight(7f)) { activeSection() }
            Box(modifier = Modifier.weight(5f)) { recentSection() }
        }
    } else {
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = verticalPad),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            activeSection()
            recentSection()
        }
    }
}
