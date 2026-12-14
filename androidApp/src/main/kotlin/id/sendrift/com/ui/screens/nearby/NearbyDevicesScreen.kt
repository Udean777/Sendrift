package id.sendrift.com.ui.screens.nearby

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.ui.AndroidViewport
import id.sendrift.com.ui.SendriftAlertModal
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftMessage
import id.sendrift.com.ui.SendriftMessageTone
import id.sendrift.com.ui.SendriftModalOverlay
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.components.QrCodeImage
import id.sendrift.com.ui.components.QrScannerDialog
import id.sendrift.com.ui.readClipboardPlainText
import id.sendrift.com.ui.resolveTransferItems
import id.sendrift.com.ui.screens.transfer.TransferStrip
import kotlinx.coroutines.launch

@Composable
internal fun NearbyDevicesScreen(
    state: SendriftUiState,
    isTransferActive: Boolean,
    viewport: AndroidViewport,
    sidebarOpen: Boolean,
    onOpenTransfers: () -> Unit,
    composer: ComposerState,
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
    showDockedStrip: Boolean = true,
    scrollable: Boolean = true,
    horizontalPadding: Dp = 20.dp,
    bottomPadding: Dp = 20.dp,
    onShowMessage: (SendriftMessage) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedPeerId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPickerPeer by remember { mutableStateOf<PeerDevice?>(null) }
    val peers = state.discoveredPeers
    val selectedPeer = peers.firstOrNull { it.id == selectedPeerId } ?: peers.firstOrNull()

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            val targetPeer = pendingPickerPeer
            pendingPickerPeer = null
            if (targetPeer != null && uris.isNotEmpty()) {
                scope.launch {
                    val items = resolveTransferItems(context, uris, TransferItemKind.FILE)
                    if (items.isNotEmpty()) {
                        onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = items))
                    } else {
                        onShowMessage(SendriftMessage("Could not read selected files.", SendriftMessageTone.ERROR))
                    }
                }
            }
        }

    val mediaPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia(),
        ) { uris ->
            val targetPeer = pendingPickerPeer
            pendingPickerPeer = null
            if (targetPeer != null && uris.isNotEmpty()) {
                scope.launch {
                    val items = resolveTransferItems(context, uris, TransferItemKind.MEDIA)
                    if (items.isNotEmpty()) {
                        onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = items))
                    } else {
                        onShowMessage(SendriftMessage("Could not read selected media.", SendriftMessageTone.ERROR))
                    }
                }
            }
        }

    NearbyDevicesContent(
        peers = peers,
        selectedPeer = selectedPeer,
        discoveryStatus = state.discoveryStatus,
        isDiscovering = state.isDiscovering,
        isAutoDiscoveryPaused = state.isAutoDiscoveryPaused,
        isTransferActive = isTransferActive,
        transferState = state.transferState,
        roomControls = { RelayRoomControls(state, onAction) },
        viewport = viewport,
        sidebarOpen = sidebarOpen,
        showDockedStrip = showDockedStrip,
        scrollable = scrollable,
        horizontalPadding = horizontalPadding,
        bottomPadding = bottomPadding,
        onSelectPeer = { selectedPeerId = it.id },
        onStartDiscovery = { onAction(SendriftAction.StartDiscovery) },
        onPickFiles = { peer ->
            pendingPickerPeer = peer
            filePickerLauncher.launch(arrayOf("*/*"))
        },
        onPickMedia = { peer ->
            pendingPickerPeer = peer
            mediaPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
            )
        },
        onOpenComposer = composer::open,
        onOpenTransfers = onOpenTransfers,
        modifier = modifier,
    )
}

internal class ComposerState {
    var visible by mutableStateOf(false)
    var peer by mutableStateOf<PeerDevice?>(null)
        private set
    var mode by mutableStateOf(ComposerMode.NOTE)
        private set

    fun open(
        peer: PeerDevice,
        mode: ComposerMode,
    ) {
        this.peer = peer
        this.mode = mode
        visible = true
    }
}

@Composable
internal fun ComposerOverlay(
    composer: ComposerState,
    onAction: (SendriftAction) -> Unit,
) {
    val context = LocalContext.current
    SendriftModalOverlay(
        visible = composer.visible,
        onDismiss = { composer.visible = false },
        dismissible = true,
    ) {
        composer.peer?.let { targetPeer ->
            TextComposerSheet(
                peer = targetPeer,
                mode = composer.mode,
                onDismiss = { composer.visible = false },
                onPasteFromClipboard = { readClipboardPlainText(context) },
                onSend = { rawText ->
                    composer.visible = false
                    val item =
                        createTextTransferItem(
                            id = "text-${System.currentTimeMillis()}",
                            rawText = rawText,
                        )
                    onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = listOf(item)))
                },
            )
        }
    }
}

@Composable
private fun RelayRoomControls(
    state: SendriftUiState,
    onAction: (SendriftAction) -> Unit,
) {
    val status = state.relayStatusText ?: return
    val context = LocalContext.current
    var showRoomDialog by rememberSaveable { mutableStateOf(false) }
    var showQrScanner by rememberSaveable { mutableStateOf(false) }
    var roomInput by remember { mutableStateOf("") }

    Column {
        Text(
            text = status,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.relayRoomCode?.let { Text("Room $it", style = MaterialTheme.typography.labelMedium) }
        if (state.isRelayRoomChangePending) {
            Text("Sendrift will switch rooms when this transfer ends.", style = MaterialTheme.typography.labelMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                roomInput = state.relayRoomCode?.takeIf { it.length == 6 }.orEmpty()
                showRoomDialog = true
            }) {
                Text("Join with an invitation")
            }
            TextButton(onClick = { showQrScanner = true }) {
                Text("Scan QR")
            }
        }
        if (state.privateRelayEnabled) {
            TextButton(onClick = { onAction(SendriftAction.CreateRelayInvite) }) {
                Text("Create private invitation")
            }
        }
        state.relayInvite?.let { invite ->
            val inviteLink = "https://sendrift.pages.dev/app#invite=$invite"
            QrCodeImage(content = inviteLink, modifier = Modifier.padding(vertical = 8.dp))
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
                    val manager = context.getSystemService(android.content.ClipboardManager::class.java)
                    manager?.setPrimaryClip(android.content.ClipData.newPlainText("Sendrift invite", inviteLink))
                },
            ) {
                Text("Copy invite link")
            }
        }
        if (state.relayRoomCode != null || state.isRelayRoomChangePending) {
            TextButton(onClick = { onAction(SendriftAction.SetRelayRoom(null)) }) {
                Text("Find devices on this network")
            }
        }
    }

    SendriftAlertModal(
        visible = showRoomDialog,
        title = "Join with an invitation",
        confirmLabel = "Join room",
        onDismiss = { showRoomDialog = false },
        onConfirm = {
            showRoomDialog = false
            onAction(SendriftAction.SetRelayRoom(roomInput))
        },
    ) {
        OutlinedTextField(
            value = roomInput,
            onValueChange = { roomInput = it },
            label = { Text("Invitation link or code") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    QrScannerDialog(
        visible = showQrScanner,
        onDismiss = { showQrScanner = false },
        onScanned = { scanned -> onAction(SendriftAction.SetRelayRoom(scanned)) },
    )
}

@Composable
internal fun NearbyDevicesContent(
    peers: List<PeerDevice>,
    selectedPeer: PeerDevice?,
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    isAutoDiscoveryPaused: Boolean,
    isTransferActive: Boolean,
    transferState: TransferState,
    viewport: AndroidViewport,
    sidebarOpen: Boolean,
    showDockedStrip: Boolean,
    scrollable: Boolean,
    horizontalPadding: Dp,
    bottomPadding: Dp,
    onSelectPeer: (PeerDevice) -> Unit,
    onStartDiscovery: () -> Unit,
    onPickFiles: (PeerDevice) -> Unit,
    onPickMedia: (PeerDevice) -> Unit,
    onOpenComposer: (PeerDevice, ComposerMode) -> Unit,
    onOpenTransfers: () -> Unit,
    roomControls: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val canSend = !isAutoDiscoveryPaused && !isTransferActive && selectedPeer != null
    val isCompact = viewport == AndroidViewport.COMPACT
    val headingStyle =
        when (viewport) {
            AndroidViewport.COMPACT -> MaterialTheme.typography.titleSmall
            AndroidViewport.EXPANDED -> MaterialTheme.typography.titleLarge
            else -> MaterialTheme.typography.titleMedium
        }
    val headingColor =
        if (isCompact) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onBackground
        }

    val scrollModifier =
        if (scrollable) {
            modifier.fillMaxSize().verticalScroll(rememberScrollState())
        } else {
            modifier.fillMaxWidth()
        }

    Column(
        modifier =
            scrollModifier
                .padding(horizontal = horizontalPadding)
                .padding(top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. Nearby Devices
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
                if (!isAutoDiscoveryPaused && selectedPeer != null) {
                    Text(
                        text = "${selectedPeer.name} selected",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onTerracottaContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            roomControls()

            if (isAutoDiscoveryPaused ||
                peers.isEmpty() ||
                discoveryStatus is DiscoveryStatus.Error ||
                discoveryStatus is DiscoveryStatus.PermissionDenied
            ) {
                EmptyDiscoveryState(
                    discoveryStatus = discoveryStatus,
                    isDiscovering = isDiscovering,
                    isAutoDiscoveryPaused = isAutoDiscoveryPaused,
                    onStartDiscovery = onStartDiscovery,
                )
            } else if (isCompact) {
                LazyRow(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("nearby_peers_list"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(peers, key = { it.id }) { peer ->
                        PeerDeviceTile(
                            peer = peer,
                            selected = peer.id == selectedPeer?.id,
                            showSelectedTag = false,
                            compact = true,
                            onClick = { onSelectPeer(peer) },
                            modifier = Modifier.width(144.dp).animateItem(),
                        )
                    }
                }
            } else {
                val columns =
                    if (viewport == AndroidViewport.MEDIUM && sidebarOpen) {
                        3
                    } else {
                        2
                    }
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("nearby_peers_list"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    peers.chunked(columns).forEach { rowPeers ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowPeers.forEach { peer ->
                                key(peer.id) {
                                    PeerDeviceTile(
                                        peer = peer,
                                        selected = peer.id == selectedPeer?.id,
                                        showSelectedTag = viewport == AndroidViewport.EXPANDED,
                                        compact = false,
                                        onClick = { onSelectPeer(peer) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            repeat(columns - rowPeers.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // 2. Tactile 2x2 Send Tray
        SendriftCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = if (viewport == AndroidViewport.EXPANDED) 20.dp else 16.dp,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val targetName =
                        if (!isAutoDiscoveryPaused && selectedPeer != null) {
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
                        imageVector = SendriftIcons.ArrowOutward,
                        contentDescription = null,
                        tint = palette.terracotta,
                        modifier = Modifier.size(18.dp),
                    )
                }

                val isHorizontalTile = !isCompact
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SendActionTile(
                            icon = SendriftIcons.File,
                            label = "Files",
                            description = "Documents and archives",
                            containerColor = palette.terracottaContainer,
                            iconTint = palette.onTerracottaContainer,
                            contentColor = palette.onTerracottaContainer,
                            secondaryContentColor = palette.onTerracottaContainer.copy(alpha = 0.88f),
                            horizontal = isHorizontalTile,
                            enabled = canSend,
                            onClick = { selectedPeer?.let(onPickFiles) },
                            modifier = Modifier.weight(1f),
                        )
                        SendActionTile(
                            icon = SendriftIcons.Photo,
                            label = if (viewport == AndroidViewport.EXPANDED) "Photos & media" else "Photos",
                            description = "Photos and videos",
                            containerColor = palette.tonalSurface,
                            iconTint = palette.sage,
                            horizontal = isHorizontalTile,
                            enabled = canSend,
                            onClick = { selectedPeer?.let(onPickMedia) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SendActionTile(
                            icon = SendriftIcons.TextNote,
                            label = "Quick note",
                            description = "Write a note",
                            containerColor = palette.tonalSurface,
                            iconTint = MaterialTheme.colorScheme.onSurface,
                            horizontal = isHorizontalTile,
                            enabled = canSend,
                            onClick = { selectedPeer?.let { onOpenComposer(it, ComposerMode.NOTE) } },
                            modifier = Modifier.weight(1f),
                        )
                        SendActionTile(
                            icon = SendriftIcons.Link,
                            label = "Share link",
                            description = "Paste a URL",
                            containerColor = palette.tonalSurface,
                            iconTint = MaterialTheme.colorScheme.onSurface,
                            horizontal = isHorizontalTile,
                            enabled = canSend,
                            onClick = { selectedPeer?.let { onOpenComposer(it, ComposerMode.LINK) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (showDockedStrip && isCompact) {
            TransferStrip(
                state = transferState,
                onOpen = onOpenTransfers,
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}
