package id.sendrift.com.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SyncUiState
import id.sendrift.com.ui.displayLabel
import id.sendrift.com.ui.formatBytes

@Composable
fun HistoryScreen(
    historyRecords: List<TransferHistoryRecord>,
    searchQuery: String,
    selectedStatusFilter: TransferRecordStatus?,
    pendingSyncCount: Long,
    syncState: SyncUiState,
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))

        SyncStatusCard(
            pendingSyncCount = pendingSyncCount,
            syncState = syncState,
            recordCount = historyRecords.size,
            onSyncNow = { onAction(SendriftAction.SyncNow) },
        )

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { onAction(SendriftAction.UpdateSearchQuery(it)) },
            placeholder = { Text("Search file or device...") },
            singleLine = true,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("history_search_field"),
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedStatusFilter == null,
                onClick = { onAction(SendriftAction.SelectStatusFilter(null)) },
                label = { Text("All") },
            )
            for (status in TransferRecordStatus.entries) {
                FilterChip(
                    selected = selectedStatusFilter == status,
                    onClick = { onAction(SendriftAction.SelectStatusFilter(status)) },
                    label = { Text(status.name.lowercase().replaceFirstChar { it.uppercase() }) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (historyRecords.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "No transfers yet",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Sent and received files will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .testTag("history_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = historyRecords,
                    key = { it.id },
                    contentType = { "history_record" },
                ) { record ->
                    HistoryRecordRow(
                        record = record,
                        onDelete = { onAction(SendriftAction.DeleteHistoryRecord(record.id)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncStatusCard(
    pendingSyncCount: Long,
    syncState: SyncUiState,
    recordCount: Int,
    onSyncNow: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$recordCount transfers · $pendingSyncCount pending sync",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = syncStatusLabel(syncState),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onSyncNow,
                    enabled = syncState !is SyncUiState.Syncing,
                    modifier = Modifier.testTag("sync_now_button"),
                ) {
                    Text(if (syncState is SyncUiState.Syncing) "Syncing..." else "Sync Now")
                }
            }
        }
    }
}

@Composable
private fun HistoryRecordRow(
    record: TransferHistoryRecord,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${if (record.isIncoming) "From" else "To"} ${record.peerName} (${record.peerOs.displayLabel()}) · ${formatBytes(
                        record.sizeBytes,
                    )} · ${record.durationMs} ms",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusBadge(status = record.status)
            TextButton(onClick = onDelete) {
                Text("Del")
            }
        }
    }
}

@Composable
private fun StatusBadge(status: TransferRecordStatus) {
    val (bg, fg) =
        when (status) {
            TransferRecordStatus.COMPLETED ->
                MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer

            TransferRecordStatus.FAILED ->
                MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer

            TransferRecordStatus.CANCELLED ->
                MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        }
    Surface(
        color = bg,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = status.name,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

private fun syncStatusLabel(syncState: SyncUiState): String =
    when (syncState) {
        SyncUiState.Idle -> "Offline-first queue ready"
        SyncUiState.Syncing -> "Pushing & pulling history..."
        is SyncUiState.Synced ->
            "Synced ↑${syncState.pushedCount} ↓${syncState.pulledCount} (${syncState.resolvedConflicts} conflicts)"

        is SyncUiState.Failed -> "Sync failed (${syncState.pendingCount} pending): ${syncState.message}"
    }
