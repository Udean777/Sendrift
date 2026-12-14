package id.sendrift.com.desktop.ui.history

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.DesktopTooltip
import id.sendrift.com.desktop.ui.DesktopViewport
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.desktop.ui.devices.WorkspaceModals
import id.sendrift.com.desktop.ui.transfer.ReceivedTextField
import id.sendrift.com.features.transfer.data.HistoryEntryGroup
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.data.groupHistoryRecords
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.formatBytes
import java.awt.Desktop
import java.io.File
import java.net.URI
import java.text.DateFormat
import java.util.Date

@Composable
internal fun HistoryPane(
    state: SendriftUiState,
    modals: WorkspaceModals,
    dispatch: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
    viewport: DesktopViewport = DesktopViewport.EXPANDED,
) {
    val palette = DesktopThemeExtras.palette
    val query = state.searchQuery.trim().lowercase()
    val filtered =
        state.historyRecords.filter { record ->
            val matchesStatus = state.selectedStatusFilter == null || record.status == state.selectedStatusFilter
            val matchesQuery =
                query.isEmpty() ||
                    record.fileName.lowercase().contains(query) ||
                    (record.folderName?.lowercase()?.contains(query) == true) ||
                    record.peerName.lowercase().contains(query)
            matchesStatus && matchesQuery
        }
    val grouped = remember(filtered) { groupHistoryRecords(filtered) }
    var selectedGroup by remember { mutableStateOf<HistoryEntryGroup?>(null) }

    selectedGroup?.let { group ->
        val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
        DesktopHistoryDetailScreen(
            group = group,
            formattedDate = formatter.format(Date(group.createdAt)),
            viewport = viewport,
            onBack = { selectedGroup = null },
            onDelete = {
                group.items.forEach { item ->
                    dispatch(SendriftAction.DeleteHistoryRecord(item.id))
                }
                selectedGroup = null
            },
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (viewport == DesktopViewport.EXPANDED) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HistorySearchField(
                    query = state.searchQuery,
                    onQueryChange = { dispatch(SendriftAction.UpdateSearchQuery(it)) },
                    modifier = Modifier.weight(1f).widthIn(max = 420.dp),
                )
                HistoryFilterBar(
                    selectedStatusFilter = state.selectedStatusFilter,
                    hasCancelled = state.historyRecords.any { it.status == TransferRecordStatus.CANCELLED },
                    onSelect = { dispatch(SendriftAction.SelectStatusFilter(it)) },
                )
            }
        } else {
            HistorySearchField(
                query = state.searchQuery,
                onQueryChange = { dispatch(SendriftAction.UpdateSearchQuery(it)) },
                modifier = Modifier.fillMaxWidth(),
            )
            HistoryFilterBar(
                selectedStatusFilter = state.selectedStatusFilter,
                hasCancelled = state.historyRecords.any { it.status == TransferRecordStatus.CANCELLED },
                onSelect = { dispatch(SendriftAction.SelectStatusFilter(it)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${grouped.size} ${if (grouped.size == 1) "transfer" else "transfers"}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Stored locally on this device",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.historyRecords.isNotEmpty()) {
                    val clearInteraction = remember { MutableInteractionSource() }
                    val clearHovered by clearInteraction.collectIsHoveredAsState()
                    Surface(
                        modifier =
                            Modifier
                                .heightIn(min = 36.dp)
                                .desktopInteractive(clearInteraction, CircleShape, pressedScale = 0.96f)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = clearInteraction,
                                    indication = androidx.compose.material3.ripple(),
                                    role = Role.Button,
                                    onClick = { modals.showClearAllConfirm = true },
                                ),
                        shape = CircleShape,
                        color = if (clearHovered) palette.danger else palette.dangerContainer,
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "Clear all",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (clearHovered) palette.onDanger else palette.onDangerContainer,
                            )
                        }
                    }
                }
            }
        }

        if (grouped.isEmpty()) {
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (state.historyRecords.isEmpty()) "No transfers yet" else "No matching transfers",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            if (state.historyRecords.isEmpty()) {
                                "Send or receive something to start your history."
                            } else {
                                "Try a different search or filter."
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
            BoxWithConstraints(modifier = Modifier.weight(1f, fill = false).fillMaxWidth()) {
                val columns =
                    if (viewport == DesktopViewport.COMPACT || grouped.size == 1) {
                        1
                    } else {
                        (maxWidth / 340.dp).toInt().coerceIn(1, 3)
                    }
                val rows = remember(grouped, columns) { grouped.chunked(columns) }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(rows, key = { row -> row.joinToString("|") { it.id } }) { rowGroups ->
                        Row(
                            modifier = Modifier.fillMaxWidth().animateItem(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowGroups.forEach { group ->
                                HistoryGroupCard(
                                    group = group,
                                    formattedDate = formatter.format(Date(group.createdAt)),
                                    onClick = { selectedGroup = group },
                                    onDelete = {
                                        group.items.forEach { item ->
                                            dispatch(SendriftAction.DeleteHistoryRecord(item.id))
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        label = {
            Text("Search history")
        },
        placeholder = {
            Text(
                text = "Search files, links, or devices",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = DesktopIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
        trailingIcon =
            if (query.isNotEmpty()) {
                {
                    val clearInteraction = remember { MutableInteractionSource() }
                    DesktopTooltip("Clear search") {
                        Box(
                            modifier =
                                Modifier
                                    .size(36.dp)
                                    .desktopInteractive(clearInteraction, CircleShape, pressedScale = 0.92f)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = clearInteraction,
                                        indication = androidx.compose.material3.ripple(),
                                        role = Role.Button,
                                    ) {
                                        onQueryChange("")
                                    },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = DesktopIcons.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            } else {
                null
            },
        singleLine = true,
        shape = CircleShape,
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedBorderColor = palette.terracotta,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        modifier =
            modifier.onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && query.isNotEmpty()) {
                    onQueryChange("")
                    true
                } else {
                    false
                }
            },
    )
}

@Composable
private fun HistoryFilterBar(
    selectedStatusFilter: TransferRecordStatus?,
    hasCancelled: Boolean,
    onSelect: (TransferRecordStatus?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.selectableGroup().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HistoryFilterChip(
            label = "All",
            selected = selectedStatusFilter == null,
            onClick = { onSelect(null) },
        )
        HistoryFilterChip(
            label = "Completed",
            selected = selectedStatusFilter == TransferRecordStatus.COMPLETED,
            onClick = { onSelect(TransferRecordStatus.COMPLETED) },
        )
        HistoryFilterChip(
            label = "Failed",
            selected = selectedStatusFilter == TransferRecordStatus.FAILED,
            onClick = { onSelect(TransferRecordStatus.FAILED) },
        )
        if (hasCancelled) {
            HistoryFilterChip(
                label = "Cancelled",
                selected = selectedStatusFilter == TransferRecordStatus.CANCELLED,
                onClick = { onSelect(TransferRecordStatus.CANCELLED) },
            )
        }
    }
}

@Composable
private fun HistoryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg by animateColorAsState(
        targetValue =
            when {
                selected -> palette.terracotta
                hovered -> palette.inset
                else -> MaterialTheme.colorScheme.surface
            },
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopFilterChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) palette.onTerracotta else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopFilterChipFg",
    )
    Surface(
        modifier =
            Modifier
                .heightIn(min = 38.dp)
                .desktopInteractive(interactionSource, CircleShape, pressedScale = 0.96f)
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
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = DesktopIcons.CheckCircle,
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
private fun HistoryGroupCard(
    group: HistoryEntryGroup,
    formattedDate: String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val record = group.primaryItem
    val palette = DesktopThemeExtras.palette
    val (statusLabel, statusBg, statusFg) =
        when (group.status) {
            TransferRecordStatus.COMPLETED ->
                Triple("Completed", palette.sageContainer, palette.onSageContainer)

            TransferRecordStatus.FAILED ->
                Triple("Failed", palette.dangerContainer, palette.onDangerContainer)

            TransferRecordStatus.CANCELLED ->
                Triple("Cancelled", palette.inset, MaterialTheme.colorScheme.onSurfaceVariant)
        }
    val (avatarBg, avatarFg, avatarIcon) =
        when {
            group.status == TransferRecordStatus.FAILED ->
                Triple(palette.dangerContainer, palette.onDangerContainer, DesktopIcons.Warning)

            group.isFolder ->
                Triple(palette.terracottaContainer, palette.onTerracottaContainer, DesktopIcons.FolderOpen)

            record.itemKind == id.sendrift.com.features.transfer.domain.TransferItemKind.LINK ->
                Triple(palette.inset, MaterialTheme.colorScheme.onSurfaceVariant, DesktopIcons.Link)

            record.mimeType.startsWith("image/") ->
                Triple(palette.sageContainer, palette.onSageContainer, DesktopIcons.Image)

            record.itemKind == id.sendrift.com.features.transfer.domain.TransferItemKind.FILE ||
                record.itemKind == id.sendrift.com.features.transfer.domain.TransferItemKind.MEDIA ->
                Triple(palette.inset, MaterialTheme.colorScheme.onSurfaceVariant, DesktopIcons.FileText)

            group.isIncoming && group.status == TransferRecordStatus.COMPLETED ->
                Triple(palette.terracottaContainer, palette.onTerracottaContainer, DesktopIcons.Download)

            group.isIncoming ->
                Triple(palette.inset, MaterialTheme.colorScheme.onSurfaceVariant, DesktopIcons.Download)

            else ->
                Triple(palette.inset, MaterialTheme.colorScheme.onSurface, DesktopIcons.Upload)
        }

    SendriftCard(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        contentPadding = 12.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(avatarBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = avatarIcon,
                            contentDescription = null,
                            tint = avatarFg,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val direction = if (group.isIncoming) "From" else "To"
                        Text(
                            text = "$direction ${group.peerName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    label = statusLabel,
                    background = statusBg,
                    foreground = statusFg,
                )
            }

            if (!group.isFolder && group.isIncoming && group.status == TransferRecordStatus.COMPLETED) {
                ReceivedTextField(record.itemKind, record.textContent)
            }

            HorizontalDivider(color = palette.border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val countLabel = if (group.isFolder) "${group.items.size} items · " else ""
                Text(
                    text = "$countLabel${formatBytes(group.totalBytes)} · LAN",
                    style = DesktopThemeExtras.metricStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formattedDate,
                        style = DesktopThemeExtras.metricStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val deleteInteraction = remember { MutableInteractionSource() }
                    DesktopTooltip("Delete record") {
                        Box(
                            modifier =
                                Modifier
                                    .size(36.dp)
                                    .desktopInteractive(deleteInteraction, CircleShape, pressedScale = 0.92f)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = deleteInteraction,
                                        indication = androidx.compose.material3.ripple(),
                                        role = Role.Button,
                                        onClick = onDelete,
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = DesktopIcons.Trash,
                                contentDescription = "Delete ${group.title}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
