package id.sendrift.com.ui.screens.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.presentation.SyncUiState
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag

@Composable
internal fun SyncStatusCard(
    pendingSyncCount: Long,
    syncState: SyncUiState,
    recordCount: Int,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val hasPending = pendingSyncCount > 0L

    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "$recordCount transfers",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    StatusTag(
                        label = if (hasPending) "$pendingSyncCount PENDING" else "SYNCED",
                        containerColor = if (hasPending) palette.amberContainer else palette.emeraldContainer,
                        contentColor = if (hasPending) palette.onAmberContainer else palette.onEmeraldContainer,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = syncStatusLabel(syncState),
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (syncState is SyncUiState.Failed) {
                            palette.signalRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onSyncNow,
                enabled = syncState !is SyncUiState.Syncing,
                shape = MaterialTheme.shapes.small,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.cobaltBlue,
                        contentColor = palette.onCobaltBlue,
                    ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier =
                    Modifier
                        .height(44.dp)
                        .testTag("sync_now_button"),
            ) {
                Icon(
                    imageVector = SendriftIcons.Sync,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (syncState is SyncUiState.Syncing) "Syncing..." else "Sync Now")
            }
        }
    }
}

@Composable
internal fun EmptyHistoryCard(
    isFiltered: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.tonalSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SendriftIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (isFiltered) "No matching transfers" else "No transfers yet",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text =
                    if (isFiltered) {
                        "Clear the filter or search query to view all transfers."
                    } else {
                        "Sent and received files will be logged here."
                    },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun syncStatusLabel(syncState: SyncUiState): String =
    when (syncState) {
        SyncUiState.Idle -> "Offline-first queue ready"
        SyncUiState.Syncing -> "Pushing & pulling history..."
        is SyncUiState.Synced ->
            "Synced up:${syncState.pushedCount} down:${syncState.pulledCount} (${syncState.resolvedConflicts} conflicts)"

        is SyncUiState.Failed -> "Sync failed (${syncState.pendingCount} pending): ${syncState.message}"
    }
