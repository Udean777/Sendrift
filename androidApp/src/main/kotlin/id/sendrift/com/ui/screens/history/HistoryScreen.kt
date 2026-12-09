package id.sendrift.com.ui.screens.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.SendriftCard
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
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp,
    bottomPadding: Dp = 24.dp,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current

    HistoryContent(
        historyRecords = historyRecords,
        searchQuery = searchQuery,
        selectedStatusFilter = selectedStatusFilter,
        horizontalPadding = horizontalPadding,
        bottomPadding = bottomPadding,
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
    horizontalPadding: Dp,
    bottomPadding: Dp,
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
                .padding(horizontal = horizontalPadding)
                .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Pill Search Field
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { onAction(SendriftAction.UpdateSearchQuery(it)) },
            placeholder = {
                Text(
                    text = "Search files, links, or devices",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            singleLine = true,
            shape = CircleShape,
            leadingIcon = {
                Icon(
                    imageVector = SendriftIcons.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    focusedBorderColor = palette.terracotta,
                    unfocusedBorderColor = palette.border,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("history_search_field"),
        )

        // Outcome Filter Chips
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutcomeFilterPill(
                label = "All",
                selected = selectedStatusFilter == null,
                onClick = { onAction(SendriftAction.SelectStatusFilter(null)) },
            )
            OutcomeFilterPill(
                label = "Completed",
                selected = selectedStatusFilter == TransferRecordStatus.COMPLETED,
                onClick = { onAction(SendriftAction.SelectStatusFilter(TransferRecordStatus.COMPLETED)) },
            )
            OutcomeFilterPill(
                label = "Failed",
                selected = selectedStatusFilter == TransferRecordStatus.FAILED,
                onClick = { onAction(SendriftAction.SelectStatusFilter(TransferRecordStatus.FAILED)) },
            )
            OutcomeFilterPill(
                label = "Cancelled",
                selected = selectedStatusFilter == TransferRecordStatus.CANCELLED,
                onClick = { onAction(SendriftAction.SelectStatusFilter(TransferRecordStatus.CANCELLED)) },
            )
        }

        LocalHistorySummaryRow(recordCount = historyRecords.size)

        if (historyRecords.isEmpty()) {
            EmptyHistoryCard(isFiltered = searchQuery.isNotBlank() || selectedStatusFilter != null)
        } else {
            LazyColumn(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("history_list"),
                contentPadding = PaddingValues(bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(historyRecords, key = { it.id }, contentType = { "history_record" }) { record ->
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

@Composable
private fun OutcomeFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    Surface(
        modifier =
            Modifier
                .heightIn(min = 36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Tab, onClick = onClick),
        shape = CircleShape,
        color = if (selected) palette.terracotta else MaterialTheme.colorScheme.surface,
        border = if (selected) null else BorderStroke(1.dp, palette.border),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) palette.onTerracotta else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LocalHistorySummaryRow(
    recordCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$recordCount ${if (recordCount == 1) "transfer" else "transfers"}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Stored locally on this device",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyHistoryCard(
    isFiltered: Boolean,
    modifier: Modifier = Modifier,
) {
    SendriftCard(modifier = modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (isFiltered) "No matching transfers" else "No transfers yet",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text =
                    if (isFiltered) {
                        "Try a different search or filter."
                    } else {
                        "Transfer outcomes appear here automatically."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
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
            horizontalPadding = 20.dp,
            bottomPadding = 24.dp,
            onAction = {},
            onCopyText = {},
            onOpenLink = {},
        )
    }
}
