package id.sendrift.com.ui.screens.history

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.features.transfer.data.HistoryEntryGroup
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.data.groupHistoryRecords
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.PillActionButton
import id.sendrift.com.ui.SendriftAlertModal
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftMessage
import id.sendrift.com.ui.SendriftMessageTone
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftTheme
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.copyTextWithFeedback
import id.sendrift.com.ui.focusRing
import id.sendrift.com.ui.openUriExternal
import id.sendrift.com.ui.rememberReducedMotion
import id.sendrift.com.ui.tactilePress

@Composable
fun HistoryScreen(
    historyRecords: List<TransferHistoryRecord>,
    searchQuery: String,
    selectedStatusFilter: TransferRecordStatus?,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    modifier: Modifier = Modifier,
    isWide: Boolean = false,
    horizontalPadding: Dp = 20.dp,
    bottomPadding: Dp = 24.dp,
    onShowMessage: (SendriftMessage) -> Unit = {},
) {
    val context = LocalContext.current

    HistoryContent(
        historyRecords = historyRecords,
        searchQuery = searchQuery,
        selectedStatusFilter = selectedStatusFilter,
        isWide = isWide,
        horizontalPadding = horizontalPadding,
        bottomPadding = bottomPadding,
        onAction = onAction,
        onNavigateToNearby = onNavigateToNearby,
        onCopyText = { text ->
            copyTextWithFeedback(context, text, onShowMessage)
        },
        onOpenLink = { url ->
            if (!isSafeHttpLink(url) || !openUriExternal(context, url, "text/plain")) {
                onShowMessage(SendriftMessage("No browser found to open link", SendriftMessageTone.WARNING))
            }
        },
        modifier = modifier,
    )
}

private enum class HistoryDirectionFilter(
    val label: String,
) {
    ALL("All directions"),
    SENT("Sent"),
    RECEIVED("Received"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HistoryContent(
    historyRecords: List<TransferHistoryRecord>,
    searchQuery: String,
    selectedStatusFilter: TransferRecordStatus?,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onAction: (SendriftAction) -> Unit,
    onNavigateToNearby: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    isWide: Boolean = false,
) {
    val palette = SendriftThemeExtras.palette
    var directionFilter by rememberSaveable { mutableStateOf(HistoryDirectionFilter.ALL) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    val allGroupedRecords = remember(historyRecords) { groupHistoryRecords(historyRecords) }
    val groupedRecords =
        remember(allGroupedRecords, directionFilter) {
            when (directionFilter) {
                HistoryDirectionFilter.ALL -> allGroupedRecords
                HistoryDirectionFilter.SENT -> allGroupedRecords.filter { !it.isIncoming }
                HistoryDirectionFilter.RECEIVED -> allGroupedRecords.filter { it.isIncoming }
            }
        }
    val hasCancelled = remember(historyRecords) { historyRecords.any { it.status == TransferRecordStatus.CANCELLED } }
    val activeFilterCount =
        (if (selectedStatusFilter != null) 1 else 0) +
            (if (directionFilter != HistoryDirectionFilter.ALL) 1 else 0)
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var selectedGroup by remember { mutableStateOf<HistoryEntryGroup?>(null) }

    val activeGroup = selectedGroup
    if (activeGroup != null) {
        AndroidHistoryDetailScreen(
            group = activeGroup,
            onBack = { selectedGroup = null },
            onDelete = {
                activeGroup.items.forEach { item ->
                    onAction(SendriftAction.DeleteHistoryRecord(item.id))
                }
                selectedGroup = null
            },
            onCopyText = onCopyText,
            onOpenLink = onOpenLink,
            horizontalPadding = horizontalPadding,
            bottomPadding = bottomPadding,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPadding)
                .padding(top = if (isWide) 20.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Search Bar + Single Filter Trigger Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = palette.controlBorder,
                    ),
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag("history_search_field"),
            )

            HistoryFilterTriggerButton(
                activeCount = activeFilterCount,
                onClick = { showFilterSheet = true },
                modifier = Modifier.testTag("history_filter_button"),
            )
        }

        // Compact Active Filter Summary (only visible when a filter is active)
        if (activeFilterCount > 0) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                selectedStatusFilter?.let { status ->
                    ActiveFilterChip(
                        label =
                            when (status) {
                                TransferRecordStatus.COMPLETED -> "Completed"
                                TransferRecordStatus.FAILED -> "Failed"
                                TransferRecordStatus.CANCELLED -> "Cancelled"
                            },
                        onRemove = { onAction(SendriftAction.SelectStatusFilter(null)) },
                    )
                }
                if (directionFilter != HistoryDirectionFilter.ALL) {
                    ActiveFilterChip(
                        label = directionFilter.label,
                        onRemove = { directionFilter = HistoryDirectionFilter.ALL },
                    )
                }
            }
        }

        LocalHistorySummaryRow(
            recordCount = groupedRecords.size,
            onClearAll = { showClearAllConfirm = true },
        )

        LazyColumn(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("history_list"),
            contentPadding = PaddingValues(bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (groupedRecords.isEmpty()) {
                item {
                    EmptyHistoryCard(
                        isFiltered =
                            searchQuery.isNotBlank() ||
                                selectedStatusFilter != null ||
                                directionFilter != HistoryDirectionFilter.ALL,
                        onNavigateToNearby = onNavigateToNearby,
                        onClearFilters = {
                            onAction(SendriftAction.UpdateSearchQuery(""))
                            onAction(SendriftAction.SelectStatusFilter(null))
                            directionFilter = HistoryDirectionFilter.ALL
                        },
                    )
                }
            } else {
                items(groupedRecords, key = { it.id }, contentType = { "history_record" }) { group ->
                    HistoryRecordRow(
                        group = group,
                        onClick = { selectedGroup = group },
                        onCopyText = onCopyText,
                        onOpenLink = onOpenLink,
                        onDelete = {
                            group.items.forEach { item ->
                                onAction(SendriftAction.DeleteHistoryRecord(item.id))
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Filter history",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (activeFilterCount > 0) {
                        TextButton(
                            onClick = {
                                onAction(SendriftAction.SelectStatusFilter(null))
                                directionFilter = HistoryDirectionFilter.ALL
                            },
                        ) {
                            Text("Reset")
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Outcome",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        if (hasCancelled || selectedStatusFilter == TransferRecordStatus.CANCELLED) {
                            OutcomeFilterPill(
                                label = "Cancelled",
                                selected = selectedStatusFilter == TransferRecordStatus.CANCELLED,
                                onClick = { onAction(SendriftAction.SelectStatusFilter(TransferRecordStatus.CANCELLED)) },
                            )
                        }
                    }
                }

                HorizontalDivider(color = palette.border)

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Direction",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (dir in HistoryDirectionFilter.entries) {
                            OutcomeFilterPill(
                                label = dir.label,
                                selected = directionFilter == dir,
                                onClick = { directionFilter = dir },
                            )
                        }
                    }
                }

                PillActionButton(
                    label =
                        if (groupedRecords.isEmpty()) {
                            "Done"
                        } else {
                            "Show ${groupedRecords.size} ${if (groupedRecords.size == 1) "transfer" else "transfers"}"
                        },
                    background = MaterialTheme.colorScheme.primary,
                    foreground = MaterialTheme.colorScheme.onPrimary,
                    onClick = { showFilterSheet = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    SendriftAlertModal(
        visible = showClearAllConfirm,
        title = "Clear transfer history?",
        description = "This permanently clears the transfer list. Files you saved stay where they are.",
        confirmLabel = "Clear all",
        destructive = true,
        onDismiss = { showClearAllConfirm = false },
        onConfirm = {
            if (showClearAllConfirm) {
                showClearAllConfirm = false
                onAction(SendriftAction.ClearAllHistory)
            }
        },
    )
}

@Composable
private fun HistoryFilterTriggerButton(
    activeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val hasActive = activeCount > 0
    val interactionSource = remember { MutableInteractionSource() }

    Box(modifier = modifier) {
        Surface(
            modifier =
                Modifier
                    .size(52.dp)
                    .tactilePress(interactionSource = interactionSource, pressedScale = 0.94f)
                    .focusRing(interactionSource = interactionSource, shape = CircleShape)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = androidx.compose.material3.ripple(),
                        role = Role.Button,
                        onClick = onClick,
                    ),
            shape = CircleShape,
            color =
                if (hasActive) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
            border =
                BorderStroke(
                    width = 1.dp,
                    color = if (hasActive) MaterialTheme.colorScheme.primary else palette.controlBorder,
                ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = SendriftIcons.Filter,
                    contentDescription =
                        if (hasActive) "Filter history ($activeCount active)" else "Filter history",
                    tint =
                        if (hasActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (hasActive) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = activeCount.toString(),
                    style =
                        SendriftThemeExtras.monoDigitStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun ActiveFilterChip(
    label: String,
    onRemove: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier =
            Modifier
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClick = onRemove,
                ),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Icon(
                imageVector = SendriftIcons.Close,
                contentDescription = "Remove $label filter",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp),
            )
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
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "filterChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "filterChipFg",
    )
    Surface(
        modifier =
            Modifier
                .heightIn(min = 44.dp)
                .tactilePress(interactionSource, pressedScale = 0.96f)
                .focusRing(interactionSource, CircleShape)
                .clip(CircleShape)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Tab,
                    onClick = onClick,
                ),
        shape = CircleShape,
        color = bg,
        border = if (selected) null else BorderStroke(1.dp, palette.controlBorder),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = SendriftIcons.Check,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
            )
        }
    }
}

@Composable
private fun LocalHistorySummaryRow(
    recordCount: Int,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Stored locally",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (recordCount > 0) {
                val interactionSource = remember { MutableInteractionSource() }
                Surface(
                    modifier =
                        Modifier
                            .tactilePress(interactionSource = interactionSource, pressedScale = 0.96f)
                            .focusRing(interactionSource = interactionSource, shape = CircleShape)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = androidx.compose.material3.ripple(),
                                role = Role.Button,
                                onClick = onClearAll,
                            ),
                    shape = CircleShape,
                    color = palette.dangerContainer,
                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = "Clear all",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.onDangerContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHistoryCard(
    isFiltered: Boolean,
    onClearFilters: () -> Unit,
    onNavigateToNearby: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SendriftCard(modifier = modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isFiltered) SendriftIcons.Search else SendriftIcons.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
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
                        "Send or receive something to start your history."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.heightIn(min = 4.dp))
            PillActionButton(
                label = if (isFiltered) "Clear filters" else "Find nearby devices",
                background = palette.tonalSurface,
                foreground = MaterialTheme.colorScheme.onSurface,
                borderColor = palette.controlBorder,
                onClick = if (isFiltered) onClearFilters else onNavigateToNearby,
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
            onNavigateToNearby = {},
            onCopyText = {},
            onOpenLink = {},
        )
    }
}
