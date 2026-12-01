package id.sendrift.com.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.BeaconDot
import id.sendrift.com.ui.OsTag
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag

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
        Spacer(Modifier.height(14.dp))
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

        Spacer(Modifier.height(14.dp))

        if (peers.isEmpty()) {
            EmptyDiscoveryState(
                discoveryStatus = discoveryStatus,
                isDiscovering = isDiscovering,
                onStartDiscovery = { onAction(SendriftAction.StartDiscovery) },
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
    val palette = SendriftThemeExtras.palette
    val isError = discoveryStatus is DiscoveryStatus.Error || discoveryStatus is DiscoveryStatus.PermissionDenied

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

    val accentColor =
        when {
            isError -> palette.signalRed
            isDiscovering -> palette.cobaltBlue
            else -> palette.amberGold
        }

    SendriftPanel(
        cornerRadius = 18.dp,
        borderColor = if (isDiscovering) accentColor.copy(alpha = 0.45f) else palette.border,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BeaconDot(
                        isActive = isDiscovering && !isError,
                        activeColor = accentColor,
                        idleColor = accentColor,
                    )
                    Column {
                        Text(
                            text = "Local Network Radar",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) palette.signalRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = onRefresh,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = palette.tonalSurface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.Refresh,
                            contentDescription = "Refresh discovery",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Button(
                        onClick = onToggleDiscovery,
                        shape = MaterialTheme.shapes.small,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = if (isDiscovering) palette.signalRed else palette.emeraldGreen,
                                contentColor = if (isDiscovering) palette.onSignalRed else palette.onEmeraldGreen,
                            ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier =
                            Modifier
                                .height(44.dp)
                                .testTag("toggle_discovery_button"),
                    ) {
                        Icon(
                            imageVector = if (isDiscovering) SendriftIcons.Pause else SendriftIcons.Play,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isDiscovering) "Pause" else "Resume")
                    }
                }
            }
            if (isDiscovering) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    color = palette.cobaltBlue,
                    trackColor = palette.cobaltContainer,
                )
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
    val palette = SendriftThemeExtras.palette
    val (avatarBg, avatarFg) =
        when (peer.os) {
            DeviceOS.ANDROID -> palette.emeraldContainer to palette.onEmeraldContainer
            DeviceOS.IOS, DeviceOS.MACOS -> palette.cobaltContainer to palette.onCobaltContainer
            DeviceOS.WINDOWS, DeviceOS.LINUX -> palette.amberContainer to palette.onAmberContainer
        }

    SendriftPanel(cornerRadius = 14.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(avatarBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SendriftIcons.Phone,
                        contentDescription = null,
                        tint = avatarFg,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = peer.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${peer.host}:${peer.port}",
                        style = SendriftThemeExtras.monoDigitStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OsTag(os = peer.os)
                    if (peer.isTrusted) {
                        StatusTag(
                            label = "TRUSTED",
                            containerColor = palette.emeraldContainer,
                            contentColor = palette.onEmeraldContainer,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = onPickFiles,
                enabled = !isTransferActive,
                shape = MaterialTheme.shapes.small,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.cobaltBlue,
                        contentColor = palette.onCobaltBlue,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("pick_files_${peer.id}"),
            ) {
                Icon(
                    imageVector = SendriftIcons.SendArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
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
    val palette = SendriftThemeExtras.palette
    val isDenied = discoveryStatus is DiscoveryStatus.PermissionDenied
    val isError = discoveryStatus is DiscoveryStatus.Error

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
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                isDenied || isError -> palette.signalRedContainer
                                isDiscovering -> palette.cobaltContainer
                                else -> palette.amberContainer
                            },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SendriftIcons.Radar,
                    contentDescription = null,
                    tint =
                        when {
                            isDenied || isError -> palette.signalRed
                            isDiscovering -> palette.cobaltBlue
                            else -> palette.amberGold
                        },
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text =
                    when {
                        isDenied -> "Network permission needed"
                        isError -> "Discovery encountered an error"
                        isDiscovering -> "Scanning for nearby Sendrift peers..."
                        else -> "Discovery is paused"
                    },
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text =
                    when {
                        isDenied -> "Allow local network access so Sendrift can locate nearby devices."
                        isError -> "Check your Wi-Fi connection and try resuming discovery."
                        isDiscovering -> "Open Sendrift on your Android or iPhone on the same Wi-Fi network."
                        else -> "Tap Resume Discovery to broadcast and find nearby devices."
                    },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isDiscovering) {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onStartDiscovery,
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.emeraldGreen,
                            contentColor = palette.onEmeraldGreen,
                        ),
                    modifier = Modifier.height(44.dp),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Play,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Resume Discovery")
                }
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
