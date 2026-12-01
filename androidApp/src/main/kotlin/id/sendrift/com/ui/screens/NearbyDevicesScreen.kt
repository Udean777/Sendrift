package id.sendrift.com.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.displayLabel

@Composable
fun NearbyDevicesScreen(
    peers: List<PeerDevice>,
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    isAutoDiscoveryPaused: Boolean,
    isTransferActive: Boolean,
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pendingPickerPeer by remember { mutableStateOf<PeerDevice?>(null) }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            val targetPeer = pendingPickerPeer
            pendingPickerPeer = null
            if (targetPeer != null && uris.isNotEmpty()) {
                val items = uris.mapIndexed { index, uri -> resolveTransferItem(context, uri, index) }
                onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = items))
            }
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        DiscoveryHeaderCard(
            discoveryStatus = discoveryStatus,
            isDiscovering = isDiscovering,
            isAutoDiscoveryPaused = isAutoDiscoveryPaused,
            peerCount = peers.size,
            onRefresh = { onAction(SendriftAction.RefreshDiscovery) },
            onToggleDiscovery = {
                if (isDiscovering) {
                    onAction(SendriftAction.StopDiscovery)
                } else {
                    onAction(SendriftAction.StartDiscovery)
                }
            },
        )

        Spacer(Modifier.height(12.dp))

        if (peers.isEmpty()) {
            EmptyDiscoveryState(
                discoveryStatus = discoveryStatus,
                isDiscovering = isDiscovering,
                onStartDiscovery = { onAction(SendriftAction.StartDiscovery) },
            )
        } else {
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
                        onPickFiles = {
                            pendingPickerPeer = peer
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveryHeaderCard(
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    isAutoDiscoveryPaused: Boolean,
    peerCount: Int,
    onRefresh: () -> Unit,
    onToggleDiscovery: () -> Unit,
) {
    val subtitle =
        when (discoveryStatus) {
            is DiscoveryStatus.Scanning -> "Auto-discovery active · $peerCount peer(s) found"
            is DiscoveryStatus.PermissionDenied -> discoveryStatus.message
            is DiscoveryStatus.Error -> discoveryStatus.message
            DiscoveryStatus.Idle ->
                if (isAutoDiscoveryPaused) {
                    "Visibility paused ($peerCount cached)"
                } else {
                    "Starting auto-discovery ($peerCount cached)"
                }
        }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Local Network Discovery",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (discoveryStatus is DiscoveryStatus.Error ||
                                discoveryStatus is DiscoveryStatus.PermissionDenied
                            ) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onRefresh) {
                        Text("Refresh")
                    }
                    Button(
                        onClick = onToggleDiscovery,
                        modifier = Modifier.testTag("toggle_discovery_button"),
                    ) {
                        Text(if (isDiscovering) "Pause" else "Resume")
                    }
                }
            }
            if (isDiscovering) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PeerDeviceCard(
    peer: PeerDevice,
    isTransferActive: Boolean,
    onPickFiles: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = peer.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${peer.host}:${peer.port}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = peer.os.displayLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    if (peer.isTrusted) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = "Trusted",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = onPickFiles,
                enabled = !isTransferActive,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag("pick_files_${peer.id}"),
            ) {
                Text("Choose Files & Send")
            }
        }
    }
}

@Composable
private fun EmptyDiscoveryState(
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    onStartDiscovery: () -> Unit,
) {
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
                text =
                    when {
                        discoveryStatus is DiscoveryStatus.PermissionDenied -> "Network permission needed"
                        isDiscovering -> "Looking for nearby Sendrift peers..."
                        else -> "No nearby devices yet"
                    },
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text =
                    if (isDiscovering) {
                        "This device is visible to nearby peers on the same Wi-Fi network."
                    } else {
                        "Resume discovery to scan peers on your local network."
                    },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isDiscovering) {
                Spacer(Modifier.height(12.dp))
                AssistChip(
                    onClick = onStartDiscovery,
                    label = { Text("Resume Discovery") },
                )
            }
        }
    }
}

private fun resolveTransferItem(
    context: Context,
    uri: Uri,
    index: Int,
): TransferItem {
    val resolver = context.contentResolver
    var fileName = "sendrift_file_${index + 1}"
    var sizeBytes = 0L

    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0) {
                cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
            }
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
            }
        }
    }

    if (sizeBytes <= 0L) {
        sizeBytes =
            runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length.takeIf { it > 0L } ?: 0L
                } ?: 0L
            }.getOrDefault(0L)
    }

    val mimeType = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
    return TransferItem(
        id = "uri-${System.currentTimeMillis()}-$index",
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        localUri = uri.toString(),
    )
}
