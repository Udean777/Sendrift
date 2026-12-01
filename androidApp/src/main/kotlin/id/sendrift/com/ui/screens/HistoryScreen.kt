package id.sendrift.com.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SyncUiState
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag
import id.sendrift.com.ui.displayLabel
import id.sendrift.com.ui.formatBytes
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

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
            SendriftPanel(cornerRadius = 16.dp) {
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
                    val isFiltered = searchQuery.isNotBlank() || selectedStatusFilter != null
                    Text(
                        text = if (isFiltered) "No matching transfers" else "No transfers yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text =
                            if (searchQuery.isNotBlank() || selectedStatusFilter != null) {
                                "Clear the filter or search query to view all transfers."
                            } else {
                                "Sent and received files will be logged here."
                            },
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = historyRecords,
                    key = { it.id },
                    contentType = { "history_record" },
                ) { record ->
                    HistoryRecordRow(
                        record = record,
                        onCopyText = { text ->
                            val manager =
                                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            manager?.setPrimaryClip(ClipData.newPlainText("Sendrift", text))
                            onShowMessage("Copied to clipboard")
                        },
                        onOpenLink = { url ->
                            val opened =
                                runCatching {
                                    val intent =
                                        Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    context.startActivity(intent)
                                    true
                                }.getOrDefault(false)
                            if (!opened) {
                                onShowMessage("No browser found to open link")
                            }
                        },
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
    val palette = SendriftThemeExtras.palette
    val hasPending = pendingSyncCount > 0L

    SendriftPanel(cornerRadius = 16.dp) {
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
private fun HistoryRecordRow(
    record: TransferHistoryRecord,
    onCopyText: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val dirBg = if (record.isIncoming) palette.emeraldContainer else palette.cobaltContainer
    val dirFg = if (record.isIncoming) palette.onEmeraldContainer else palette.onCobaltContainer
    val dirIcon = if (record.isIncoming) SendriftIcons.ReceiveArrow else SendriftIcons.SendArrow
    var copiedRecently by remember(record.id, record.textContent) { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1_800.milliseconds)
            copiedRecently = false
        }
    }

    SendriftPanel(cornerRadius = 12.dp) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (record.textContent.isNullOrBlank()) 0.dp else 12.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(dirBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = dirIcon,
                        contentDescription = if (record.isIncoming) "Incoming" else "Outgoing",
                        tint = dirFg,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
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
                        text = "${if (record.isIncoming) "From" else "To"} ${record.peerName} (${record.peerOs.displayLabel()}) · ${
                            formatBytes(record.sizeBytes)
                        } · ${record.durationMs} ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusBadge(status = record.status)
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Trash,
                        contentDescription = "Delete record",
                        tint = palette.signalRed,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            val textContent = record.textContent?.takeIf { it.isNotBlank() }
            if (textContent != null) {
                val isLink = record.itemKind == TransferItemKind.LINK
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.tonalSurface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SelectionContainer {
                            Text(
                                text = textContent,
                                style =
                                    if (isLink) {
                                        SendriftThemeExtras.monoDigitStyle.copy(color = palette.cobaltBlue)
                                    } else {
                                        MaterialTheme.typography.bodySmall
                                    },
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    copiedRecently = true
                                    onCopyText(textContent)
                                },
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(38.dp),
                            ) {
                                Icon(
                                    imageVector = if (copiedRecently) SendriftIcons.Check else SendriftIcons.Copy,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (copiedRecently) "Copied" else "Copy")
                            }
                            if (isLink) {
                                Button(
                                    onClick = { onOpenLink(textContent) },
                                    shape = MaterialTheme.shapes.small,
                                    colors =
                                        ButtonDefaults.buttonColors(
                                            containerColor = palette.cobaltBlue,
                                            contentColor = palette.onCobaltBlue,
                                        ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .height(38.dp),
                                ) {
                                    Icon(
                                        imageVector = SendriftIcons.ExternalLink,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open Link")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: TransferRecordStatus) {
    val palette = SendriftThemeExtras.palette
    val (bg, fg) =
        when (status) {
            TransferRecordStatus.COMPLETED -> palette.emeraldContainer to palette.onEmeraldContainer
            TransferRecordStatus.FAILED -> palette.signalRedContainer to palette.onSignalRedContainer
            TransferRecordStatus.CANCELLED -> palette.amberContainer to palette.onAmberContainer
        }
    StatusTag(
        label = status.name,
        containerColor = bg,
        contentColor = fg,
    )
}

private fun syncStatusLabel(syncState: SyncUiState): String =
    when (syncState) {
        SyncUiState.Idle -> "Offline-first queue ready"
        SyncUiState.Syncing -> "Pushing & pulling history..."
        is SyncUiState.Synced ->
            "Synced up:${syncState.pushedCount} down:${syncState.pulledCount} (${syncState.resolvedConflicts} conflicts)"

        is SyncUiState.Failed -> "Sync failed (${syncState.pendingCount} pending): ${syncState.message}"
    }
