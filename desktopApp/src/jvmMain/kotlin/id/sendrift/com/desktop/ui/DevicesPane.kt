package id.sendrift.com.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.detectTextTransferKind
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.displayLabel

private enum class ComposerKind {
    NOTE,
    LINK,
}

@Composable
internal fun DevicesPane(
    state: SendriftUiState,
    viewport: DesktopViewport,
    sidebarOpen: Boolean,
    choosing: Boolean,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice, Boolean) -> Unit,
    sendTextFor: (PeerDevice, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    var selectedPeerId by remember { mutableStateOf<String?>(null) }
    var composerKind by remember { mutableStateOf<ComposerKind?>(null) }
    var composerText by remember { mutableStateOf("") }
    var composerError by remember { mutableStateOf<String?>(null) }
    var quickText by remember { mutableStateOf("") }
    var quickError by remember { mutableStateOf<String?>(null) }
    var showRoomDialog by remember { mutableStateOf(false) }
    var roomInput by remember { mutableStateOf("") }

    if (showRoomDialog) {
        AlertDialog(
            onDismissRequest = { showRoomDialog = false },
            title = { Text("Join with a room code") },
            text = {
                OutlinedTextField(
                    value = roomInput,
                    onValueChange = { roomInput = it },
                    label = { Text("6-character room code") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRoomDialog = false
                    dispatch(SendriftAction.SetRelayRoom(roomInput))
                }) { Text("Join room") }
            },
            dismissButton = {
                TextButton(onClick = { showRoomDialog = false }) { Text("Cancel") }
            },
        )
    }

    val selectedPeer =
        state.discoveredPeers.firstOrNull { it.id == selectedPeerId }
            ?: state.discoveredPeers.firstOrNull()

    val active = state.transferState
    val canSend =
        !choosing &&
            !state.isAutoDiscoveryPaused &&
            (
                active is TransferState.Idle ||
                    active is TransferState.Discovering ||
                    active is TransferState.Completed ||
                    active is TransferState.Error
            )

    val headingStyle =
        when (viewport) {
            DesktopViewport.COMPACT -> MaterialTheme.typography.titleSmall
            DesktopViewport.MEDIUM -> MaterialTheme.typography.titleMedium
            DesktopViewport.EXPANDED -> MaterialTheme.typography.titleLarge
        }
    val headingColor =
        if (viewport == DesktopViewport.COMPACT) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onBackground
        }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Nearby Devices Section
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "1. Pick a nearby device",
                    style = headingStyle,
                    color = headingColor,
                )
                if (!state.isAutoDiscoveryPaused && selectedPeer != null) {
                    Text(
                        text = "${selectedPeer.name} selected",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onTerracottaContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            state.relayStatusText?.let { status ->
                Text(status, style = MaterialTheme.typography.labelMedium)
                state.relayRoomCode?.let { Text("Room $it", style = MaterialTheme.typography.labelMedium) }
                if (state.isRelayRoomChangePending) {
                    Text("Room will change after the current transfer.", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = {
                    roomInput = state.relayRoomCode.orEmpty()
                    showRoomDialog = true
                }) {
                    Text("Join with a room code")
                }
                if (state.relayRoomCode != null || state.isRelayRoomChangePending) {
                    TextButton(onClick = { dispatch(SendriftAction.SetRelayRoom(null)) }) {
                        Text("Return to automatic discovery")
                    }
                }
            }

            when (val status = state.discoveryStatus) {
                is DiscoveryStatus.Error -> {
                    DiscoveryFailureBanner(
                        message = status.message,
                        retry = { dispatch(SendriftAction.RefreshDiscovery) },
                    )
                }

                is DiscoveryStatus.PermissionDenied -> {
                    DiscoveryFailureBanner(
                        message = status.message,
                        retry = { dispatch(SendriftAction.RefreshDiscovery) },
                    )
                }

                DiscoveryStatus.Idle,
                is DiscoveryStatus.Scanning,
                -> {
                    if (state.isAutoDiscoveryPaused || state.discoveredPeers.isEmpty()) {
                        SendriftCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = 20.dp,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text =
                                        if (state.isAutoDiscoveryPaused) {
                                            "Discovery paused"
                                        } else {
                                            "Waiting for nearby devices"
                                        },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text =
                                        if (state.isAutoDiscoveryPaused) {
                                            "Resume discovery to advertise this computer and find nearby devices."
                                        } else {
                                            "Open Sendrift on another device on the same local network."
                                        },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else if (viewport == DesktopViewport.COMPACT) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            state.discoveredPeers.forEach { peer ->
                                PeerDeviceTile(
                                    peer = peer,
                                    selected = peer.id == selectedPeer?.id,
                                    showSelectedTag = false,
                                    compact = true,
                                    onClick = { selectedPeerId = peer.id },
                                    modifier = Modifier.width(144.dp),
                                )
                            }
                        }
                    } else {
                        val peers = state.discoveredPeers
                        val columns =
                            when {
                                peers.size == 1 -> 1
                                peers.size == 2 || peers.size == 4 -> 2
                                viewport == DesktopViewport.MEDIUM && sidebarOpen -> 3
                                else -> 2
                            }
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            peers.chunked(columns).forEach { rowPeers ->
                                val isFullRow = rowPeers.size == 1
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowPeers.forEach { peer ->
                                        PeerDeviceTile(
                                            peer = peer,
                                            selected = peer.id == selectedPeer?.id,
                                            showSelectedTag = viewport == DesktopViewport.EXPANDED,
                                            compact = false,
                                            wide = isFullRow,
                                            onClick = { selectedPeerId = peer.id },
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

        // 2. Tactile 2x2 Send Tray + Inline Quick Compose
        SendriftCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 16.dp,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val targetName =
                        if (!state.isAutoDiscoveryPaused && selectedPeer != null) {
                            selectedPeer.name
                        } else {
                            "a nearby device"
                        }
                    Text(
                        text = "2. Send to $targetName",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = DesktopIcons.ArrowOutward,
                        contentDescription = null,
                        tint = palette.terracotta,
                        modifier = Modifier.size(18.dp),
                    )
                }

                val enabled = selectedPeer != null && canSend
                val isHorizontalTile = viewport != DesktopViewport.COMPACT

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SendActionTile(
                            icon = DesktopIcons.FolderOpen,
                            label = "Files",
                            description = "Docs, archives",
                            containerColor = palette.terracottaContainer,
                            iconTint = palette.terracotta,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            horizontal = isHorizontalTile,
                            enabled = enabled,
                            onClick = { selectedPeer?.let { chooseFor(it, false) } },
                            modifier = Modifier.weight(1f),
                        )
                        SendActionTile(
                            icon = DesktopIcons.Images,
                            label = if (viewport == DesktopViewport.EXPANDED) "Photos & media" else "Photos",
                            description = "Camera & video",
                            containerColor = palette.inset,
                            iconTint = palette.sage,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            horizontal = isHorizontalTile,
                            enabled = enabled,
                            onClick = { selectedPeer?.let { chooseFor(it, true) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SendActionTile(
                            icon = DesktopIcons.Note,
                            label = "Quick note",
                            description = "Short message",
                            containerColor = palette.inset,
                            iconTint = MaterialTheme.colorScheme.onSurface,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            horizontal = isHorizontalTile,
                            enabled = enabled,
                            onClick = {
                                composerText = ""
                                composerError = null
                                composerKind = ComposerKind.NOTE
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SendActionTile(
                            icon = DesktopIcons.Link,
                            label = "Share link",
                            description = "Paste a URL",
                            containerColor = palette.inset,
                            iconTint = MaterialTheme.colorScheme.onSurface,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            horizontal = isHorizontalTile,
                            enabled = enabled,
                            onClick = {
                                composerText = ""
                                composerError = null
                                composerKind = ComposerKind.LINK
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (viewport != DesktopViewport.COMPACT) {
                    HorizontalDivider(color = palette.border)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Quick note or link",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = quickText,
                                onValueChange = {
                                    quickText = it
                                    if (quickError != null) quickError = null
                                },
                                enabled = enabled,
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text =
                                            if (selectedPeer != null) {
                                                "Paste a URL or note for ${selectedPeer.name}"
                                            } else {
                                                "Waiting for a nearby device"
                                            },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors =
                                    OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                        focusedBorderColor = palette.terracotta,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    ),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    val target = selectedPeer
                                    val trimmed = quickText.trim()
                                    if (target == null || !canSend) {
                                        quickError = "Pick an available nearby device first."
                                    } else if (trimmed.isEmpty()) {
                                        quickError = "Enter a note or link before sending."
                                    } else {
                                        quickError = null
                                        quickText = ""
                                        sendTextFor(target, trimmed)
                                    }
                                },
                                enabled = enabled && quickText.trim().isNotEmpty(),
                                shape = CircleShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = palette.terracotta,
                                        contentColor = palette.onTerracotta,
                                    ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Review & send", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (quickError != null) {
                            Text(
                                text = quickError.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.danger,
                            )
                        }
                    }
                }
            }
        }
    }

    val activeComposer = composerKind
    if (activeComposer != null && selectedPeer != null) {
        TextComposerDialog(
            kind = activeComposer,
            peerName = selectedPeer.name,
            text = composerText,
            error = composerError,
            onTextChange = {
                composerText = it
                composerError = null
            },
            onDismiss = { composerKind = null },
            onSubmit = {
                val trimmed = composerText.trim()
                if (trimmed.isEmpty()) {
                    composerError = "Enter a note or link before sending."
                } else if (activeComposer == ComposerKind.LINK &&
                    detectTextTransferKind(trimmed) != TransferItemKind.LINK
                ) {
                    composerError = "Enter a complete URL starting with https:// or http://."
                } else {
                    composerKind = null
                    sendTextFor(selectedPeer, trimmed)
                }
            },
        )
    }
}

@Composable
private fun PeerDeviceTile(
    peer: PeerDevice,
    selected: Boolean,
    showSelectedTag: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
) {
    val palette = DesktopThemeExtras.palette
    val containerColor = if (selected) palette.terracotta else MaterialTheme.colorScheme.surface
    val contentColor = if (selected) palette.onTerracotta else MaterialTheme.colorScheme.onSurface
    val secondaryColor =
        if (selected) {
            palette.onTerracotta.copy(alpha = 0.9f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    val badgeBg = if (selected) MaterialTheme.colorScheme.surface else palette.inset
    val badgeFg = if (selected) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val osSubtitle =
        if (selected && showSelectedTag) {
            "${peer.os.displayLabel()} · Selected"
        } else {
            peer.os.displayLabel()
        }

    Surface(
        modifier =
            modifier
                .heightIn(
                    min =
                        if (wide) {
                            66.dp
                        } else if (compact) {
                            98.dp
                        } else {
                            96.dp
                        },
                ).clip(RoundedCornerShape(16.dp))
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = if (selected) null else BorderStroke(1.dp, palette.border),
    ) {
        if (wide) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = deviceOsIcon(peer.os),
                    contentDescription = null,
                    tint = if (selected) palette.onTerracotta else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = peer.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = osSubtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(
                    label = "LAN",
                    background = badgeBg,
                    foreground = badgeFg,
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(if (compact) 12.dp else 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = deviceOsIcon(peer.os),
                        contentDescription = null,
                        tint = if (selected) palette.onTerracotta else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    StatusPill(
                        label = "LAN",
                        background = badgeBg,
                        foreground = badgeFg,
                    )
                }
                Spacer(Modifier.size(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = peer.name,
                        style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = osSubtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SendActionTile(
    icon: ImageVector,
    label: String,
    description: String,
    containerColor: Color,
    iconTint: Color,
    labelColor: Color,
    horizontal: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val alpha = if (enabled) 1f else 0.5f
    Surface(
        modifier =
            modifier
                .heightIn(min = if (horizontal) 56.dp else 88.dp)
                .clip(RoundedCornerShape(16.dp))
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = containerColor.copy(alpha = alpha),
    ) {
        if (horizontal) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = alpha),
                    modifier = Modifier.size(22.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = labelColor.copy(alpha = alpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = alpha),
                    modifier = Modifier.size(22.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = labelColor.copy(alpha = alpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TextComposerDialog(
    kind: ComposerKind,
    peerName: String,
    text: String,
    error: String?,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (kind == ComposerKind.LINK) "Share link" else "Quick note",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "To $peerName",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    placeholder = {
                        Text(if (kind == ComposerKind.LINK) "https://" else "Write a note")
                    },
                    singleLine = kind == ComposerKind.LINK,
                    minLines = if (kind == ComposerKind.LINK) 1 else 3,
                    maxLines = if (kind == ComposerKind.LINK) 1 else 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.danger,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                shape = CircleShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.terracotta,
                        contentColor = palette.onTerracotta,
                    ),
            ) {
                Text("Review transfer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = CircleShape) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun DiscoveryFailureBanner(
    message: String,
    retry: () -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    SendriftCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = palette.dangerContainer,
        borderColor = palette.danger.copy(alpha = 0.35f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onDangerContainer,
            )
            OutlinedButton(
                onClick = retry,
                shape = CircleShape,
            ) {
                Text("Retry")
            }
        }
    }
}
