package id.sendrift.com.ui.screens.history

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SyncUiState
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftTheme
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.copyTextToClipboard
import id.sendrift.com.ui.openUriExternal

@Composable
fun HistoryScreen(
    historyRecords: List<TransferHistoryRecord>,
    searchQuery: String,
    selectedStatusFilter: TransferRecordStatus?,
    pendingSyncCount: Long,
    syncState: SyncUiState,
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current

    HistoryContent(
        historyRecords = historyRecords,
        searchQuery = searchQuery,
        selectedStatusFilter = selectedStatusFilter,
        pendingSyncCount = pendingSyncCount,
        syncState = syncState,
        onAction = onAction,
        onCopyText = { text ->
            copyTextToClipboard(context, text)
            onShowMessage("Copied to clipboard")
        },
        onOpenLink = { url ->
            if (!openUriExternal(context, url, "text/plain")) {
                onShowMessage("No browser found to open link")
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun HistoryContent(
    historyRecords: List<TransferHistoryRecord>,
    searchQuery: String,
    selectedStatusFilter: TransferRecordStatus?,
    pendingSyncCount: Long,
    syncState: SyncUiState,
    onAction: (SendriftAction) -> Unit,
    onCopyText: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(14.dp))

        SyncStatusCard(
            pendingSyncCount = pendingSyncCount,
            syncState = syncState,
            recordCount = historyRecords.size,
            onSyncNow = { onAction(SendriftAction.SyncNow) },
        )

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { onAction(SendriftAction.UpdateSearchQuery(it)) },
            placeholder = { Text("Search file or device...") },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            leadingIcon = {
                Icon(
                    imageVector = SendriftIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onAction(SendriftAction.UpdateSearchQuery("")) }) {
                        Icon(
                            imageVector = SendriftIcons.Close,
                            contentDescription = "Clear search",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = palette.cobaltBlue,
                    unfocusedBorderColor = palette.border,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("history_search_field"),
        )

        Spacer(Modifier.height(10.dp))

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
                shape = MaterialTheme.shapes.small,
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.cobaltBlue,
                        selectedLabelColor = palette.onCobaltBlue,
                    ),
            )
            for (status in TransferRecordStatus.entries) {
                val (chipBg, chipFg) =
                    when (status) {
                        TransferRecordStatus.COMPLETED -> palette.emeraldGreen to palette.onEmeraldGreen
                        TransferRecordStatus.FAILED -> palette.signalRed to palette.onSignalRed
                        TransferRecordStatus.CANCELLED -> palette.amberGold to palette.onAmberContainer
                    }
                FilterChip(
                    selected = selectedStatusFilter == status,
                    onClick = { onAction(SendriftAction.SelectStatusFilter(status)) },
                    label = { Text(status.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    shape = MaterialTheme.shapes.small,
                    colors =
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = chipBg,
                            selectedLabelColor = chipFg,
                        ),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (historyRecords.isEmpty()) {
            EmptyHistoryCard(isFiltered = searchQuery.isNotBlank() || selectedStatusFilter != null)
        } else {
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .testTag("history_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = historyRecords,
                    key = { it.id },
                    contentType = { "history_record" },
                ) { record ->
                    HistoryRecordRow(
                        record = record,
                        onCopyText = onCopyText,
                        onOpenLink = onOpenLink,
                        onDelete = { onAction(SendriftAction.DeleteHistoryRecord(record.id)) },
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun HistoryContentPreview() {
    SendriftTheme {
        HistoryContent(
            historyRecords =
                listOf(
                    TransferHistoryRecord(
                        id = "rec-1",
                        sessionId = "sess-1",
                        peerId = "peer-1",
                        peerName = "iPhone 16 Pro",
                        peerOs = DeviceOS.IOS,
                        fileName = "release-notes.pdf",
                        mimeType = "application/pdf",
                        sizeBytes = 1_572_864L,
                        status = TransferRecordStatus.COMPLETED,
                        isIncoming = true,
                        durationMs = 840L,
                        createdAt = 1_700_000_000_000L,
                        itemKind = TransferItemKind.FILE,
                    ),
                ),
            searchQuery = "",
            selectedStatusFilter = null,
            pendingSyncCount = 0L,
            syncState = SyncUiState.Idle,
            onAction = {},
            onCopyText = {},
            onOpenLink = {},
        )
    }
}
