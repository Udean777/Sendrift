package id.sendrift.com.desktop.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopAlertModal
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.DesktopTooltip
import id.sendrift.com.desktop.ui.DesktopViewport
import id.sendrift.com.desktop.ui.QrCodeImage
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.desktop.ui.devices.ComposerKind
import id.sendrift.com.desktop.ui.devices.DiscoveryFailureBanner
import id.sendrift.com.desktop.ui.devices.PeerDeviceTile
import id.sendrift.com.desktop.ui.devices.SendActionTile
import id.sendrift.com.desktop.ui.devices.TextComposerDialog
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.detectTextTransferKind
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState

@Composable
internal fun DevicesPane(
    state: SendriftUiState,
    viewport: DesktopViewport,
    sidebarOpen: Boolean,
    choosing: Boolean,
    modals: WorkspaceModals,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice, Boolean) -> Unit,
    sendTextFor: (PeerDevice, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    var selectedPeerId by remember { mutableStateOf<String?>(null) }
    var quickText by remember { mutableStateOf("") }
    var quickError by remember { mutableStateOf<String?>(null) }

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
                    Text("Sendrift will switch rooms when this transfer ends.", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = {
                    modals.roomInput = state.relayRoomCode?.takeIf { it.length == 6 }.orEmpty()
                    modals.showRoomDialog = true
                }) {
                    Text("Join with an invitation")
                }
                if (state.privateRelayEnabled) {
                    TextButton(onClick = { dispatch(SendriftAction.CreateRelayInvite) }) {
                        Text("Create private invitation")
                    }
                }
                state.relayInvite?.let { invite ->
                    val inviteLink = "https://sendrift.pages.dev/app#invite=$invite"
                    QrCodeImage(content = inviteLink)
                    OutlinedTextField(
                        value = invite,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Invitation code") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = {
                            java.awt.Toolkit
                                .getDefaultToolkit()
                                .systemClipboard
                                .setContents(java.awt.datatransfer.StringSelection(inviteLink), null)
                        },
                    ) {
                        Text("Copy invite link")
                    }
                }
                if (state.relayRoomCode != null || state.isRelayRoomChangePending) {
                    TextButton(onClick = { dispatch(SendriftAction.SetRelayRoom(null)) }) {
                        Text("Find devices on this network")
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
                                            "No devices found yet"
                                        },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text =
                                        if (state.isAutoDiscoveryPaused) {
                                            "Resume discovery to make this computer visible and find nearby devices."
                                        } else {
                                            "Open Sendrift on another device on the same local network."
                                        },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else if (viewport == DesktopViewport.COMPACT) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.discoveredPeers, key = { it.id }) { peer ->
                                PeerDeviceTile(
                                    peer = peer,
                                    selected = peer.id == selectedPeer?.id,
                                    showSelectedTag = false,
                                    compact = true,
                                    onClick = { selectedPeerId = peer.id },
                                    modifier = Modifier.width(144.dp).animateItem(),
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
                            description = "Documents and archives",
                            containerColor = palette.terracottaContainer,
                            iconTint = palette.onTerracottaContainer,
                            labelColor = palette.onTerracottaContainer,
                            descriptionColor = palette.onTerracottaContainer.copy(alpha = 0.88f),
                            horizontal = isHorizontalTile,
                            enabled = enabled,
                            onClick = { selectedPeer?.let { chooseFor(it, false) } },
                            modifier = Modifier.weight(1f),
                        )
                        SendActionTile(
                            icon = DesktopIcons.Images,
                            label = if (viewport == DesktopViewport.EXPANDED) "Photos & media" else "Photos",
                            description = "Photos and videos",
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
                            description = "Write a note",
                            containerColor = palette.inset,
                            iconTint = MaterialTheme.colorScheme.onSurface,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            horizontal = isHorizontalTile,
                            enabled = enabled,
                            onClick = {
                                selectedPeer?.let { modals.openComposer(it, ComposerKind.NOTE) }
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
                                selectedPeer?.let { modals.openComposer(it, ComposerKind.LINK) }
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
                            val submitQuick = {
                                val target = selectedPeer
                                val trimmed = quickText.trim()
                                if (target == null || !canSend) {
                                    quickError = "Choose a device to send to."
                                } else if (trimmed.isEmpty()) {
                                    quickError = "Write a note or paste a link."
                                } else {
                                    quickError = null
                                    quickText = ""
                                    sendTextFor(target, trimmed)
                                }
                            }
                            OutlinedTextField(
                                value = quickText,
                                onValueChange = {
                                    quickText = it
                                    if (quickError != null) quickError = null
                                },
                                enabled = enabled,
                                singleLine = true,
                                label = { Text("Note or URL") },
                                placeholder = {
                                    Text(
                                        text =
                                            if (selectedPeer != null) {
                                                "Write a note or paste a link for ${selectedPeer.name}"
                                            } else {
                                                "Choose a device first"
                                            },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                isError = quickError != null,
                                shape = RoundedCornerShape(12.dp),
                                colors =
                                    OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                        focusedBorderColor = palette.terracotta,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    ),
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .onPreviewKeyEvent { event ->
                                            if (event.type == KeyEventType.KeyDown &&
                                                event.key == Key.Enter &&
                                                enabled &&
                                                quickText.trim().isNotEmpty()
                                            ) {
                                                submitQuick()
                                                true
                                            } else {
                                                false
                                            }
                                        },
                            )
                            Button(
                                onClick = submitQuick,
                                enabled = enabled && quickText.trim().isNotEmpty(),
                                shape = CircleShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = palette.terracotta,
                                        contentColor = palette.onTerracotta,
                                    ),
                                modifier =
                                    Modifier
                                        .heightIn(min = 48.dp)
                                        .pointerHoverIcon(
                                            if (enabled &&
                                                quickText.trim().isNotEmpty()
                                            ) {
                                                PointerIcon.Hand
                                            } else {
                                                PointerIcon.Default
                                            },
                                        ),
                            ) {
                                Text("Review transfer", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (quickError != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            ) {
                                Icon(
                                    imageVector = DesktopIcons.Warning,
                                    contentDescription = null,
                                    tint = palette.danger,
                                    modifier = Modifier.size(14.dp),
                                )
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
    }
}

internal class WorkspaceModals {
    var showRoomDialog by mutableStateOf(false)
    var roomInput by mutableStateOf("")
    var showClearAllConfirm by mutableStateOf(false)
    private var composerOpen by mutableStateOf(false)
    private var composerPeer by mutableStateOf<PeerDevice?>(null)
    private var composerKind by mutableStateOf(ComposerKind.NOTE)
    private var composerText by mutableStateOf("")
    private var composerError by mutableStateOf<String?>(null)

    fun openComposer(
        peer: PeerDevice,
        kind: ComposerKind,
    ) {
        composerPeer = peer
        composerKind = kind
        composerText = ""
        composerError = null
        composerOpen = true
    }

    @Composable
    fun Dialogs(
        dispatch: (SendriftAction) -> Unit,
        sendTextFor: (PeerDevice, String) -> Unit,
    ) {
        DesktopAlertModal(
            visible = showRoomDialog,
            title = "Join with an invitation",
            confirmLabel = "Join room",
            onDismiss = { showRoomDialog = false },
            onConfirm = {
                showRoomDialog = false
                dispatch(SendriftAction.SetRelayRoom(roomInput))
            },
        ) {
            OutlinedTextField(
                value = roomInput,
                onValueChange = { roomInput = it },
                label = { Text("Invitation link or code") },
                singleLine = true,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                                showRoomDialog = false
                                dispatch(SendriftAction.SetRelayRoom(roomInput))
                                true
                            } else {
                                false
                            }
                        },
            )
        }

        DesktopAlertModal(
            visible = showClearAllConfirm,
            title = "Clear transfer history?",
            description = "This permanently clears the transfer list. Files you saved stay where they are.",
            confirmLabel = "Clear all",
            destructive = true,
            onDismiss = { showClearAllConfirm = false },
            onConfirm = {
                showClearAllConfirm = false
                dispatch(SendriftAction.ClearAllHistory)
            },
        )

        TextComposerDialog(
            visible = composerOpen,
            kind = composerKind,
            peerName = composerPeer?.name.orEmpty(),
            text = composerText,
            error = composerError,
            onTextChange = {
                composerText = it
                composerError = null
            },
            onDismiss = { composerOpen = false },
            onSubmit = {
                val target = composerPeer ?: return@TextComposerDialog
                val trimmed = composerText.trim()
                if (trimmed.isEmpty()) {
                    composerError = "Write a note or paste a link."
                } else if (composerKind == ComposerKind.LINK &&
                    detectTextTransferKind(trimmed) != TransferItemKind.LINK
                ) {
                    composerError = "Paste a full link starting with https:// or http://."
                } else {
                    composerOpen = false
                    sendTextFor(target, trimmed)
                }
            },
        )
    }
}
