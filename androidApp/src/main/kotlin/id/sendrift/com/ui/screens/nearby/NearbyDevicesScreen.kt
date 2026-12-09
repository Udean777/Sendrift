package id.sendrift.com.ui.screens.nearby

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.SendriftTheme
import id.sendrift.com.ui.readClipboardPlainText
import id.sendrift.com.ui.resolveClipboardTransferItem
import id.sendrift.com.ui.resolveTransferItems
import kotlinx.coroutines.launch

@Composable
fun NearbyDevicesScreen(
    peers: List<PeerDevice>,
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    isAutoDiscoveryPaused: Boolean,
    isTransferActive: Boolean,
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPickerPeer by remember { mutableStateOf<PeerDevice?>(null) }
    var sendSourcePeer by remember { mutableStateOf<PeerDevice?>(null) }
    var textComposerPeer by remember { mutableStateOf<PeerDevice?>(null) }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            val targetPeer = pendingPickerPeer
            pendingPickerPeer = null
            if (targetPeer != null && uris.isNotEmpty()) {
                scope.launch {
                    val items = resolveTransferItems(context, uris, TransferItemKind.FILE)
                    onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = items))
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
                    onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = items))
                }
            }
        }

    NearbyDevicesContent(
        peers = peers,
        discoveryStatus = discoveryStatus,
        isDiscovering = isDiscovering,
        isAutoDiscoveryPaused = isAutoDiscoveryPaused,
        isTransferActive = isTransferActive,
        onRefresh = { onAction(SendriftAction.RefreshDiscovery) },
        onToggleDiscovery = {
            if (isDiscovering) {
                onAction(SendriftAction.StopDiscovery)
            } else {
                onAction(SendriftAction.StartDiscovery)
            }
        },
        onStartDiscovery = { onAction(SendriftAction.StartDiscovery) },
        onOpenSendSheet = { peer -> sendSourcePeer = peer },
        modifier = modifier,
    )

    sendSourcePeer?.let { targetPeer ->
        SendSourceSheet(
            peer = targetPeer,
            onDismiss = { sendSourcePeer = null },
            onPickFiles = {
                sendSourcePeer = null
                pendingPickerPeer = targetPeer
                filePickerLauncher.launch(arrayOf("*/*"))
            },
            onPickMedia = {
                sendSourcePeer = null
                pendingPickerPeer = targetPeer
                mediaPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                )
            },
            onComposeText = {
                sendSourcePeer = null
                textComposerPeer = targetPeer
            },
            onSendClipboard = {
                sendSourcePeer = null
                scope.launch {
                    val item = resolveClipboardTransferItem(context)
                    if (item != null) {
                        onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = listOf(item)))
                    } else {
                        onShowMessage("Clipboard is empty. Copy text, a link, or an image first.")
                    }
                }
            },
        )
    }

    textComposerPeer?.let { targetPeer ->
        TextComposerSheet(
            peer = targetPeer,
            onDismiss = { textComposerPeer = null },
            onPasteFromClipboard = { readClipboardPlainText(context) },
            onSend = { rawText ->
                textComposerPeer = null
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

@Composable
internal fun NearbyDevicesContent(
    peers: List<PeerDevice>,
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    isAutoDiscoveryPaused: Boolean,
    isTransferActive: Boolean,
    onRefresh: () -> Unit,
    onToggleDiscovery: () -> Unit,
    onStartDiscovery: () -> Unit,
    onOpenSendSheet: (PeerDevice) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        DiscoveryHeaderCard(
            discoveryStatus = discoveryStatus,
            isDiscovering = isDiscovering,
            isAutoDiscoveryPaused = isAutoDiscoveryPaused,
            peerCount = peers.size,
            onRefresh = onRefresh,
            onToggleDiscovery = onToggleDiscovery,
        )

        Spacer(Modifier.height(14.dp))

        if (peers.isEmpty()) {
            EmptyDiscoveryState(
                discoveryStatus = discoveryStatus,
                isDiscovering = isDiscovering,
                onStartDiscovery = onStartDiscovery,
            )
        } else {
            Text(
                text = "NEARBY PEERS (${peers.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(4.dp))
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .testTag("nearby_peers_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    items = peers,
                    key = { it.id },
                    contentType = { "peer_device" },
                ) { peer ->
                    PeerDeviceCard(
                        peer = peer,
                        isTransferActive = isTransferActive,
                        onOpenSendSheet = { onOpenSendSheet(peer) },
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun NearbyDevicesContentPreview() {
    val previewPeers =
        listOf(
            PeerDevice(
                id = "peer-1",
                name = "Pixel 9 Pro",
                host = "192.168.1.42",
                port = 52891,
                os = DeviceOS.ANDROID,
                isTrusted = true,
            ),
            PeerDevice(
                id = "peer-2",
                name = "MacBook Pro",
                host = "192.168.1.18",
                port = 52891,
                os = DeviceOS.MACOS,
            ),
        )
    SendriftTheme {
        NearbyDevicesContent(
            peers = previewPeers,
            discoveryStatus = DiscoveryStatus.Scanning(peers = previewPeers),
            isDiscovering = true,
            isAutoDiscoveryPaused = false,
            isTransferActive = false,
            onRefresh = {},
            onToggleDiscovery = {},
            onStartDiscovery = {},
            onOpenSendSheet = {},
        )
    }
}
