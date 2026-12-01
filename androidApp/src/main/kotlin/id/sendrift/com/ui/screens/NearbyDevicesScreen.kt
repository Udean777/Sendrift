package id.sendrift.com.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.domain.detectTextTransferKind
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.BeaconDot
import id.sendrift.com.ui.OsTag
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag
import id.sendrift.com.ui.formatBytes
import kotlinx.coroutines.delay
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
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
                val items =
                    uris.mapIndexed { index, uri ->
                        resolveTransferItem(context, uri, index, TransferItemKind.FILE)
                    }
                onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = items))
            }
        }

    val mediaPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia(),
        ) { uris ->
            val targetPeer = pendingPickerPeer
            pendingPickerPeer = null
            if (targetPeer != null && uris.isNotEmpty()) {
                val items =
                    uris.mapIndexed { index, uri ->
                        resolveTransferItem(context, uri, index, TransferItemKind.MEDIA)
                    }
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
                        onOpenSendSheet = { sendSourcePeer = peer },
                    )
                }
            }
        }
    }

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
                val item = resolveClipboardTransferItem(context)
                if (item != null) {
                    onAction(SendriftAction.PrepareSendFiles(peer = targetPeer, items = listOf(item)))
                } else {
                    onShowMessage("Clipboard is empty. Copy text, a link, or an image first.")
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendSourceSheet(
    peer: PeerDevice,
    onDismiss: () -> Unit,
    onPickFiles: () -> Unit,
    onPickMedia: () -> Unit,
    onComposeText: () -> Unit,
    onSendClipboard: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Send to ${peer.name}",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Choose what you want to share over local Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                OsTag(os = peer.os)
            }

            Spacer(Modifier.height(4.dp))

            SendOptionRow(
                title = "Photos & Videos",
                subtitle = "Select images or video clips from gallery",
                icon = SendriftIcons.Photo,
                iconContainerColor = palette.cobaltContainer,
                iconTint = palette.onCobaltContainer,
                onClick = onPickMedia,
                modifier = Modifier.testTag("send_option_media"),
            )

            SendOptionRow(
                title = "Files & Documents",
                subtitle = "PDFs, archives, APKs, or any file",
                icon = SendriftIcons.File,
                iconContainerColor = palette.emeraldContainer,
                iconTint = palette.onEmeraldContainer,
                onClick = onPickFiles,
                modifier = Modifier.testTag("send_option_files"),
            )

            SendOptionRow(
                title = "Text or Link",
                subtitle = "Send a note, snippet, or URL directly",
                icon = SendriftIcons.TextNote,
                iconContainerColor = palette.amberContainer,
                iconTint = palette.onAmberContainer,
                onClick = onComposeText,
                modifier = Modifier.testTag("send_option_text"),
            )

            SendOptionRow(
                title = "Clipboard",
                subtitle = "Send copied text, link, or image right away",
                icon = SendriftIcons.Clipboard,
                iconContainerColor = palette.signalRedContainer,
                iconTint = palette.onSignalRedContainer,
                onClick = onSendClipboard,
                modifier = Modifier.testTag("send_option_clipboard"),
            )
        }
    }
}

@Composable
private fun SendOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconContainerColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = palette.tonalSurface,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(iconContainerColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = SendriftIcons.SendArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextComposerSheet(
    peer: PeerDevice,
    onDismiss: () -> Unit,
    onPasteFromClipboard: () -> String?,
    onSend: (String) -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    var draftField by remember { mutableStateOf(TextFieldValue("")) }
    var pasteFeedback by remember { mutableStateOf<String?>(null) }
    val trimmed = draftField.text.trim()
    val detectedKind = remember(trimmed) { detectTextTransferKind(trimmed) }
    val byteSize = remember(trimmed) { trimmed.encodeToByteArray().size.toLong() }

    LaunchedEffect(pasteFeedback) {
        if (pasteFeedback != null) {
            delay(2_000.milliseconds)
            pasteFeedback = null
        }
    }

    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Text or Link to ${peer.name}",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (trimmed.isNotEmpty()) {
                    val isLink = detectedKind == TransferItemKind.LINK
                    StatusTag(
                        label = if (isLink) "LINK DETECTED" else "PLAIN TEXT",
                        containerColor = if (isLink) palette.cobaltContainer else palette.tonalSurface,
                        contentColor = if (isLink) palette.onCobaltContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = draftField,
                onValueChange = { draftField = it },
                placeholder = { Text("Type or paste a message or https:// link...") },
                minLines = 4,
                maxLines = 8,
                shape = MaterialTheme.shapes.medium,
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
                        .testTag("text_composer_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            val pasted = onPasteFromClipboard()
                            if (pasted != null) {
                                draftField =
                                    TextFieldValue(
                                        text = pasted,
                                        selection = TextRange(pasted.length),
                                    )
                                pasteFeedback = "Pasted from clipboard"
                            } else {
                                pasteFeedback = "Clipboard has no text"
                            }
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier =
                            Modifier
                                .height(44.dp)
                                .testTag("text_composer_paste_button"),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.Clipboard,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Paste")
                    }

                    if (draftField.text.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { draftField = TextFieldValue("") },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Text("Clear")
                        }
                    }
                }

                Text(
                    text = if (trimmed.isEmpty()) "0 B" else "${trimmed.length} chars · ${formatBytes(byteSize)}",
                    style = SendriftThemeExtras.monoDigitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            pasteFeedback?.let { feedback ->
                Text(
                    text = feedback,
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (feedback.startsWith("Pasted")) {
                            palette.emeraldGreen
                        } else {
                            palette.signalRed
                        },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = MaterialTheme.shapes.small,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onSend(trimmed) },
                    enabled = trimmed.isNotEmpty(),
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.cobaltBlue,
                            contentColor = palette.onCobaltBlue,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("text_composer_send_button"),
                ) {
                    Icon(
                        imageVector = SendriftIcons.SendArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Continue")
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
    onOpenSendSheet: () -> Unit,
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
                onClick = onOpenSendSheet,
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
                Text("Send Content")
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

private fun readClipboardPlainText(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = manager.primaryClip ?: return null
    for (index in 0 until clip.itemCount) {
        val clipItem = clip.getItemAt(index)
        val uri = clipItem.uri
        if (uri != null && clipItem.text == null && clipItem.htmlText == null) {
            val mime = context.contentResolver.getType(uri)?.lowercase()
            if (mime != null && mime.startsWith("image/")) {
                continue
            }
        }
        val text =
            clipItem.text?.toString()
                ?: clipItem.coerceToText(context)?.toString()
        if (!text.isNullOrBlank()) {
            return text
        }
    }
    return null
}

private fun resolveClipboardTransferItem(context: Context): TransferItem? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val clipItem = clip.getItemAt(0)

    val clipUri = clipItem.uri
    if (clipUri != null) {
        val mime = context.contentResolver.getType(clipUri)?.lowercase()
        if (mime != null && mime.startsWith("image/")) {
            val cached = copyUriToCache(context, clipUri, mime)
            if (cached != null) {
                return TransferItem(
                    id = "clip-img-${System.currentTimeMillis()}",
                    fileName = cached.name,
                    mimeType = mime,
                    sizeBytes = cached.length().coerceAtLeast(1L),
                    localUri = Uri.fromFile(cached).toString(),
                    kind = TransferItemKind.MEDIA,
                )
            }
        }
    }

    val text =
        clipItem
            .coerceToText(context)
            ?.toString()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null

    return createTextTransferItem(
        id = "clip-txt-${System.currentTimeMillis()}",
        rawText = text,
    )
}

private fun copyUriToCache(
    context: Context,
    uri: Uri,
    mimeType: String,
): File? =
    runCatching {
        val ext =
            MimeTypeMap
                .getSingleton()
                .getExtensionFromMimeType(mimeType)
                ?.takeIf { it.isNotBlank() }
                ?: "png"
        val outFile = File(context.cacheDir, "clipboard_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: return null
        outFile.takeIf { it.exists() && it.length() > 0L }
    }.getOrNull()

private fun resolveTransferItem(
    context: Context,
    uri: Uri,
    index: Int,
    kind: TransferItemKind,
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
        kind = kind,
    )
}
