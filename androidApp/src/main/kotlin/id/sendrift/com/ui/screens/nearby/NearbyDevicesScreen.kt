package id.sendrift.com.ui.screens.nearby

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.CircleIconButton
import id.sendrift.com.ui.PillActionButton
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftMessage
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.components.SettingsTab
import id.sendrift.com.ui.deviceOsIcon
import id.sendrift.com.ui.focusRing
import id.sendrift.com.ui.rememberReducedMotion
import id.sendrift.com.ui.resolveFolderTransferItems
import id.sendrift.com.ui.resolveTransferItems
import id.sendrift.com.ui.shell.StationIdentityBar
import id.sendrift.com.ui.tactilePress
import kotlinx.coroutines.launch

private const val MAX_INLINE_TEXT_BYTES = 256 * 1024

private enum class DispatchMode(
    val label: String,
) {
    FILES("Send files"),
    TEXT("Text or link"),
    RECEIVE("Receive"),
}

@Composable
internal fun NearbyDevicesScreen(
    state: SendriftUiState,
    draftResetKey: Int,
    isTransferActive: Boolean,
    isWide: Boolean,
    deviceName: String,
    networkLabel: String,
    onOpenSettings: (SettingsTab) -> Unit,
    onAction: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
    onShowMessage: (SendriftMessage) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(DispatchMode.FILES) }
    var stagedItems by remember { mutableStateOf<List<TransferItem>>(emptyList()) }
    var draftText by rememberSaveable { mutableStateOf("") }
    var reading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }

    LaunchedEffect(draftResetKey) {
        if (draftResetKey > 0) {
            stagedItems = emptyList()
            draftText = ""
            errorMessage = ""
        }
    }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            if (uris.isNotEmpty()) {
                reading = true
                errorMessage = ""
                scope.launch {
                    val resolved = resolveTransferItems(context, uris, TransferItemKind.FILE)
                    reading = false
                    if (resolved.isNotEmpty()) {
                        stagedItems = stagedItems + resolved
                    } else {
                        errorMessage = "No readable files found."
                    }
                }
            }
        }

    val folderPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { treeUri ->
            if (treeUri != null) {
                reading = true
                errorMessage = ""
                scope.launch {
                    val resolved = resolveFolderTransferItems(context, treeUri)
                    reading = false
                    if (resolved.isNotEmpty()) {
                        stagedItems = stagedItems + resolved
                    } else {
                        errorMessage = "No readable files found in that folder."
                    }
                }
            }
        }

    val mediaPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia(),
        ) { uris ->
            if (uris.isNotEmpty()) {
                reading = true
                errorMessage = ""
                scope.launch {
                    val resolved = resolveTransferItems(context, uris, TransferItemKind.MEDIA)
                    reading = false
                    if (resolved.isNotEmpty()) {
                        stagedItems = stagedItems + resolved
                    } else {
                        errorMessage = "No readable photos or videos found."
                    }
                }
            }
        }

    val online =
        !state.isAutoDiscoveryPaused &&
            (state.isDiscovering || state.relayConnectionStatus == RelayConnectionStatus.CONNECTED)
    val ready =
        when (mode) {
            DispatchMode.FILES -> stagedItems.isNotEmpty() && !reading
            DispatchMode.TEXT -> draftText.trim().isNotEmpty()
            DispatchMode.RECEIVE -> false
        }

    fun reviewWithPeer(peer: PeerDevice) {
        if (!ready || isTransferActive || !online) return
        if (mode == DispatchMode.TEXT) {
            val trimmed = draftText.trim()
            if (trimmed.encodeToByteArray().size > MAX_INLINE_TEXT_BYTES) {
                errorMessage = "Shorten your text to 256 KB or less."
                return
            }
            val item = createTextTransferItem(id = "text-${System.currentTimeMillis()}", rawText = trimmed)
            onAction(SendriftAction.PrepareSendFiles(peer = peer, items = listOf(item)))
        } else {
            onAction(SendriftAction.PrepareSendFiles(peer = peer, items = stagedItems))
        }
    }

    val palette = SendriftThemeExtras.palette
    val horizontalPad = if (isWide) 24.dp else 14.dp
    val verticalPad = if (isWide) 24.dp else 14.dp

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPad, vertical = verticalPad),
        verticalArrangement = Arrangement.spacedBy(if (isWide) 18.dp else 12.dp),
    ) {
        val discoveryLabel =
            when {
                state.isAutoDiscoveryPaused -> "Paused"
                state.isDiscovering || state.relayConnectionStatus == RelayConnectionStatus.CONNECTED ->
                    "Connected · ${state.discoveredPeers.size} nearby"
                state.relayConnectionStatus == RelayConnectionStatus.RECONNECTING -> "Reconnecting"
                else -> "Connecting"
            }
        val onToggleDiscovery = {
            if (state.isDiscovering && !state.isAutoDiscoveryPaused) {
                onAction(SendriftAction.StopDiscovery)
            } else {
                onAction(SendriftAction.StartDiscovery)
            }
        }
        val onRefreshDiscovery = { onAction(SendriftAction.RefreshDiscovery) }

        StationIdentityBar(
            deviceName = deviceName,
            networkLabel = networkLabel,
            isWide = isWide,
            onOpenDeviceSettings = { onOpenSettings(SettingsTab.DEVICE) },
            onOpenConnectionSettings = { onOpenSettings(SettingsTab.CONNECTION) },
        )

        // Dispatch Card (.dispatch)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                DispatchModeBar(
                    selectedMode = mode,
                    isWide = isWide,
                    onSelectMode = { next ->
                        mode = next
                        errorMessage = ""
                    },
                )
                HorizontalDivider(color = palette.border)

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .weight(1.7f)
                                    .padding(28.dp),
                        ) {
                            DispatchStageContent(
                                mode = mode,
                                isWide = true,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                reading = reading,
                                stagedItems = stagedItems,
                                draftText = draftText,
                                errorMessage = errorMessage,
                                onChooseFiles = { filePickerLauncher.launch(arrayOf("*/*")) },
                                onAddFolder = { folderPickerLauncher.launch(null) },
                                onChoosePhotos = {
                                    mediaPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                    )
                                },
                                onRemoveItem = { id -> stagedItems = stagedItems.filterNot { it.id == id } },
                                onDraftTextChange = {
                                    draftText = it
                                    errorMessage = ""
                                },
                            )
                        }
                        VerticalDivider(
                            modifier = Modifier.fillMaxHeight(),
                            color = palette.border,
                        )
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .padding(28.dp),
                        ) {
                            DispatchRecipientsAside(
                                mode = mode,
                                peers = state.discoveredPeers,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                discoveryLabel = discoveryLabel,
                                ready = ready,
                                busy = isTransferActive,
                                onToggleDiscovery = onToggleDiscovery,
                                onRefreshDiscovery = onRefreshDiscovery,
                                onSelectPeer = ::reviewWithPeer,
                                onOpenRoomSettings = { onOpenSettings(SettingsTab.CONNECTION) },
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                            DispatchStageContent(
                                mode = mode,
                                isWide = false,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                reading = reading,
                                stagedItems = stagedItems,
                                draftText = draftText,
                                errorMessage = errorMessage,
                                onChooseFiles = { filePickerLauncher.launch(arrayOf("*/*")) },
                                onAddFolder = { folderPickerLauncher.launch(null) },
                                onChoosePhotos = {
                                    mediaPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                    )
                                },
                                onRemoveItem = { id -> stagedItems = stagedItems.filterNot { it.id == id } },
                                onDraftTextChange = {
                                    draftText = it
                                    errorMessage = ""
                                },
                            )
                        }
                        HorizontalDivider(color = palette.border)
                        Box(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                            DispatchRecipientsAside(
                                mode = mode,
                                peers = state.discoveredPeers,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                discoveryLabel = discoveryLabel,
                                ready = ready,
                                busy = isTransferActive,
                                onToggleDiscovery = onToggleDiscovery,
                                onRefreshDiscovery = onRefreshDiscovery,
                                onSelectPeer = ::reviewWithPeer,
                                onOpenRoomSettings = { onOpenSettings(SettingsTab.CONNECTION) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DispatchModeBar(
    selectedMode: DispatchMode,
    isWide: Boolean,
    onSelectMode: (DispatchMode) -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(
                    horizontal = if (isWide) 28.dp else 8.dp,
                    vertical = if (isWide) 18.dp else 12.dp,
                ),
        horizontalArrangement = Arrangement.spacedBy(if (isWide) 10.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (mode in DispatchMode.entries) {
            val selected = mode == selectedMode
            val bg by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                animationSpec = SendriftMotion.colorSpec(reducedMotion),
                label = "dispatchModeBg",
            )
            val fg by animateColorAsState(
                targetValue =
                    if (selected) {
                        MaterialTheme.colorScheme.background
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                animationSpec = SendriftMotion.colorSpec(reducedMotion),
                label = "dispatchModeFg",
            )
            val interactionSource = remember { MutableInteractionSource() }

            Box(
                modifier =
                    Modifier
                        .then(if (isWide) Modifier else Modifier.weight(1f))
                        .heightIn(min = 44.dp)
                        .tactilePress(interactionSource = interactionSource, pressedScale = 0.96f)
                        .focusRing(interactionSource = interactionSource, shape = CircleShape)
                        .clip(CircleShape)
                        .background(bg)
                        .selectable(
                            selected = selected,
                            interactionSource = interactionSource,
                            indication = androidx.compose.material3.ripple(),
                            role = Role.Tab,
                            onClick = { onSelectMode(mode) },
                        ).padding(horizontal = if (isWide) 16.dp else 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mode.label,
                    style =
                        MaterialTheme.typography.labelLarge.copy(
                            fontSize = if (isWide) 15.sp else 13.5.sp,
                        ),
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DispatchStageContent(
    mode: DispatchMode,
    isWide: Boolean,
    online: Boolean,
    paused: Boolean,
    reading: Boolean,
    stagedItems: List<TransferItem>,
    draftText: String,
    errorMessage: String,
    onChooseFiles: () -> Unit,
    onAddFolder: () -> Unit,
    onChoosePhotos: () -> Unit,
    onRemoveItem: (String) -> Unit,
    onDraftTextChange: (String) -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val reducedMotion = rememberReducedMotion()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                } else {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val delta = { size: Int -> if (forward) size / 14 else -size / 14 }
                    (
                        fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(220, easing = FastOutSlowInEasing), delta)
                    ) togetherWith fadeOut(tween(140)) + slideOutHorizontally(tween(140)) { -delta(it) }
                }
            },
            label = "dispatchStageMode",
        ) { activeMode ->
            when (activeMode) {
                DispatchMode.FILES -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val dashColor = palette.controlBorder
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = if (isWide) 320.dp else 230.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(palette.tonalSurface)
                                    .drawBehind {
                                        val strokePx = 2.dp.toPx()
                                        val radiusPx = 22.dp.toPx()
                                        drawRoundRect(
                                            color = dashColor,
                                            style =
                                                Stroke(
                                                    width = strokePx,
                                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f)),
                                                ),
                                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                                        )
                                    }.padding(horizontal = 16.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        ) {
                            DraftFolderIllustration(
                                count = stagedItems.size,
                                open = reading,
                            )
                            Text(
                                text =
                                    when {
                                        reading -> "Reading files…"
                                        stagedItems.isNotEmpty() -> "${stagedItems.size} selected"
                                        else -> "Drop files here"
                                    },
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                PillActionButton(
                                    label = "Choose files",
                                    background = MaterialTheme.colorScheme.primary,
                                    foreground = MaterialTheme.colorScheme.onPrimary,
                                    enabled = !reading,
                                    onClick = onChooseFiles,
                                )
                                PillActionButton(
                                    label = "Add folder",
                                    background = MaterialTheme.colorScheme.surface,
                                    foreground = MaterialTheme.colorScheme.onSurface,
                                    borderColor = palette.controlBorder,
                                    enabled = !reading,
                                    onClick = onAddFolder,
                                )
                                PillActionButton(
                                    label = "Photos",
                                    background = MaterialTheme.colorScheme.surface,
                                    foreground = MaterialTheme.colorScheme.onSurface,
                                    borderColor = palette.controlBorder,
                                    enabled = !reading,
                                    onClick = onChoosePhotos,
                                )
                            }
                        }

                        if (stagedItems.isNotEmpty()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                stagedItems.forEach { item ->
                                    Row(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = item.relativePath ?: item.fileName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = formatBytes(item.sizeBytes),
                                            style = SendriftThemeExtras.monoDigitStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Box(
                                            modifier =
                                                Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .clickable(role = Role.Button) { onRemoveItem(item.id) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = SendriftIcons.Close,
                                                contentDescription = "Remove ${item.fileName}",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = palette.border)
                                }
                            }
                        }
                    }
                }

                DispatchMode.TEXT -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "What are you sharing?",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        OutlinedTextField(
                            value = draftText,
                            onValueChange = onDraftTextChange,
                            placeholder = {
                                Text(
                                    text = "Write a note or paste a URL",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            minLines = 6,
                            maxLines = 10,
                            shape = RoundedCornerShape(16.dp),
                            colors =
                                OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = palette.controlBorder,
                                ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                DispatchMode.RECEIVE -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = if (isWide) 320.dp else 230.dp)
                                .padding(horizontal = 12.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    ) {
                        CourierAstronautIllustration(
                            size = if (isWide) 200.dp else 135.dp,
                        )
                        Text(
                            text =
                                when {
                                    online -> "Ready to receive"
                                    paused -> "Discovery paused"
                                    else -> "Waiting for connection"
                                },
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Choose this device on the sender’s screen. Check the request here before accepting.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        if (errorMessage.isNotEmpty()) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.danger,
            )
        }
    }
}

@Composable
private fun DispatchRecipientsAside(
    mode: DispatchMode,
    peers: List<PeerDevice>,
    online: Boolean,
    paused: Boolean,
    discoveryLabel: String,
    ready: Boolean,
    busy: Boolean,
    onToggleDiscovery: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onSelectPeer: (PeerDevice) -> Unit,
    onOpenRoomSettings: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val statusInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("nearby_peers_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (mode == DispatchMode.RECEIVE) "Nearby devices" else "Choose a recipient",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                label = discoveryLabel,
                containerColor = if (online) palette.sageContainer else palette.amberContainer,
                contentColor = if (online) palette.onSageContainer else palette.onAmberContainer,
                modifier =
                    Modifier
                        .testTag("toggle_discovery_button")
                        .heightIn(min = 36.dp)
                        .tactilePress(interactionSource = statusInteraction, enabled = !busy, pressedScale = 0.96f)
                        .focusRing(interactionSource = statusInteraction, shape = CircleShape)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = statusInteraction,
                            indication = androidx.compose.material3.ripple(),
                            enabled = !busy,
                            role = Role.Button,
                            onClick = onToggleDiscovery,
                        ),
                leading = {
                    Icon(
                        imageVector = if (paused || !online) SendriftIcons.Play else SendriftIcons.Pause,
                        contentDescription = null,
                        tint = if (online) palette.onSageContainer else palette.onAmberContainer,
                        modifier = Modifier.size(14.dp),
                    )
                },
            )
            CircleIconButton(
                icon = SendriftIcons.Refresh,
                contentDescription = "Refresh discovery",
                size = 38.dp,
                iconSize = 16.dp,
                enabled = !busy,
                onClick = onRefreshDiscovery,
            )
        }
        Text(
            text =
                when {
                    paused -> "Resume discovery above to find devices."
                    !online -> "Check your connection or refresh discovery."
                    peers.isEmpty() -> "Open Sendrift on another device on this network, or invite someone to a room."
                    mode == DispatchMode.RECEIVE -> "These devices can find you."
                    ready -> "Select a device to review before sending."
                    else -> "Add content first, then select a device."
                },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (online && peers.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                peers.forEach { peer ->
                    val isReceive = mode == DispatchMode.RECEIVE
                    val isReady = !isReceive && !busy && ready
                    val interactionSource = remember { MutableInteractionSource() }
                    val transportLabel =
                        if (peer.host.startsWith("ws-peer:")) "Relay" else "LAN"
                    val cardShape = RoundedCornerShape(14.dp)

                    val containerColor =
                        when {
                            isReady -> MaterialTheme.colorScheme.surface
                            else -> palette.tonalSurface
                        }
                    val cardAlpha = if (!isReady && !isReceive) 0.62f else 1f
                    val dashBorderColor = palette.border

                    Surface(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .tactilePress(interactionSource = interactionSource, enabled = isReady, pressedScale = 0.98f)
                                .focusRing(interactionSource = interactionSource, shape = cardShape)
                                .clip(cardShape)
                                .then(
                                    if (!isReady && !isReceive) {
                                        Modifier.drawBehind {
                                            drawRoundRect(
                                                color = dashBorderColor,
                                                style =
                                                    Stroke(
                                                        width = 1.dp.toPx(),
                                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                                                    ),
                                                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                            )
                                        }
                                    } else {
                                        Modifier
                                    },
                                ).clickable(
                                    interactionSource = interactionSource,
                                    indication = androidx.compose.material3.ripple(),
                                    enabled = isReady,
                                    role = Role.Button,
                                    onClick = { onSelectPeer(peer) },
                                ),
                        shape = cardShape,
                        color = containerColor.copy(alpha = cardAlpha),
                        border =
                            when {
                                isReady -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                isReceive -> BorderStroke(1.dp, palette.border)
                                else -> null
                            },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isReady -> MaterialTheme.colorScheme.primaryContainer
                                                isReceive -> MaterialTheme.colorScheme.surface
                                                else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                            },
                                        ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = deviceOsIcon(peer.os),
                                    contentDescription = null,
                                    tint =
                                        when {
                                            isReady -> MaterialTheme.colorScheme.onPrimaryContainer
                                            isReceive -> MaterialTheme.colorScheme.onSurface
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color =
                                        MaterialTheme.colorScheme.onSurface.copy(
                                            alpha = if (isReady || isReceive) 1f else 0.65f,
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${peer.os.displayName()} · $transportLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                            alpha = if (isReady || isReceive) 1f else 0.75f,
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            when {
                                isReady -> {
                                    Row(
                                        modifier =
                                            Modifier
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "Send",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                        Icon(
                                            imageVector = SendriftIcons.ArrowForward,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }

                                isReceive -> {
                                    StatusPill(
                                        label = "Online",
                                        containerColor = palette.sageContainer,
                                        contentColor = palette.onSageContainer,
                                        leading = {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(palette.sage),
                                            )
                                        },
                                    )
                                }

                                else -> {
                                    Text(
                                        text = if (busy) "Busy" else "Add items",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        PillActionButton(
            label = "Create or join a room",
            background = palette.tonalSurface,
            foreground = MaterialTheme.colorScheme.onSurface,
            borderColor = palette.controlBorder,
            enabled = !busy,
            onClick = onOpenRoomSettings,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun id.sendrift.com.features.transfer.domain.DeviceOS.displayName(): String =
    when (this) {
        id.sendrift.com.features.transfer.domain.DeviceOS.ANDROID -> "Android"
        id.sendrift.com.features.transfer.domain.DeviceOS.IOS -> "iOS"
        id.sendrift.com.features.transfer.domain.DeviceOS.MACOS -> "macOS"
        id.sendrift.com.features.transfer.domain.DeviceOS.WINDOWS -> "Windows"
        id.sendrift.com.features.transfer.domain.DeviceOS.LINUX -> "Linux"
        id.sendrift.com.features.transfer.domain.DeviceOS.WEB -> "Web"
    }
