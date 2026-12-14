package id.sendrift.com.desktop.ui.transfer

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.transfer.PillButton
import id.sendrift.com.desktop.ui.transfer.RecentTransfersPanel
import id.sendrift.com.desktop.ui.transfer.TransferProgressCard
import id.sendrift.com.desktop.ui.transfer.WaitingApprovalCard
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction

@Composable
internal fun TransferPane(
    state: TransferState,
    recent: TransferHistoryRecord?,
    inline: Boolean,
    dispatch: (SendriftAction) -> Unit,
    onNavigateDevices: () -> Unit,
    onNavigateHistory: () -> Unit,
    modifier: Modifier = Modifier,
    recentRecords: List<TransferHistoryRecord> = emptyList(),
    showRecent: Boolean = true,
) {
    val palette = DesktopThemeExtras.palette
    val activeSession =
        when (state) {
            is TransferState.Transferring -> state.session
            is TransferState.Paused -> state.session
            is TransferState.Completed -> state.session
            else -> null
        }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Crossfade(
                targetState = state is TransferState.Completed,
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
                    style = if (inline) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (activeSession != null || state is TransferState.WaitingForPeerApproval) {
                StatusPill(
                    label = "LAN · P2P",
                    background = palette.sageContainer,
                    foreground = palette.onSageContainer,
                )
            }
        }

        when (state) {
            is TransferState.WaitingForPeerApproval -> {
                WaitingApprovalCard(state = state, dispatch = dispatch)
            }

            is TransferState.Transferring,
            is TransferState.Paused,
            is TransferState.Completed,
            -> {
                val session = activeSession ?: return@Column
                TransferProgressCard(session = session, state = state, dispatch = dispatch)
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
                            text = state.message,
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
                                    "Choose a device, then pick what to send."
                                } else {
                                    "Choose a device to send files, notes, or links."
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (!inline) {
                            Spacer(Modifier.height(4.dp))
                            PillButton(
                                label = "Browse devices",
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

        if (showRecent) {
            val effectiveRecent =
                if (recentRecords.isNotEmpty()) {
                    recentRecords
                } else {
                    listOfNotNull(recent)
                }
            RecentTransfersPanel(
                records = effectiveRecent,
                onViewAll = onNavigateHistory,
            )
        }
    }
}
