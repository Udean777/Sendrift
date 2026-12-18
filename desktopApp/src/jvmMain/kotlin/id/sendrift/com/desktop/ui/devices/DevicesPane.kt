package id.sendrift.com.desktop.ui.devices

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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.desktop.ui.CircleIconButton
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopPillButton
import id.sendrift.com.desktop.ui.DesktopSettingsTab
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.desktop.ui.deviceOsIcon
import id.sendrift.com.desktop.ui.shell.DesktopStationIdentityBar
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.RelayConnectionStatus
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.formatBytes
import java.util.UUID

private const val MAX_INLINE_TEXT_BYTES = 256 * 1024

private enum class DesktopDispatchMode(
    val label: String,
) {
    FILES("Send files"),
    TEXT("Text or link"),
    RECEIVE("Receive"),
}

@Composable
internal fun DevicesPane(
    state: SendriftUiState,
    isWide: Boolean,
    draftResetKey: Int,
    stagedItems: List<TransferItem>,
    onStagedItemsChange: (List<TransferItem>) -> Unit,
    deviceName: String,
    networkLabel: String,
    choosing: Boolean,
    isTransferActive: Boolean,
    onOpenSettings: (DesktopSettingsTab) -> Unit,
    onPickFiles: (photosOnly: Boolean) -> Unit,
    onPickFolder: () -> Unit,
    dispatch: (SendriftAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by remember { mutableStateOf(DesktopDispatchMode.FILES) }
    var draftText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    LaunchedEffect(draftResetKey) {
        if (draftResetKey > 0) {
            onStagedItemsChange(emptyList())
            draftText = ""
            errorMessage = ""
        }
    }

    LaunchedEffect(stagedItems.size) {
        if (stagedItems.isNotEmpty() && mode != DesktopDispatchMode.FILES) {
            mode = DesktopDispatchMode.FILES
        }
    }

    val online =
        !state.isAutoDiscoveryPaused &&
            (state.isDiscovering || state.relayConnectionStatus == RelayConnectionStatus.CONNECTED)
    val ready =
        when (mode) {
            DesktopDispatchMode.FILES -> stagedItems.isNotEmpty() && !choosing
            DesktopDispatchMode.TEXT -> draftText.trim().isNotEmpty()
            DesktopDispatchMode.RECEIVE -> false
        }
    val discoveryLabel =
        when {
            state.isAutoDiscoveryPaused -> "Paused"
            state.isDiscovering || state.relayConnectionStatus == RelayConnectionStatus.CONNECTED ->
                "Connected · ${state.discoveredPeers.size} nearby"
            state.relayConnectionStatus == RelayConnectionStatus.RECONNECTING -> "Reconnecting"
            else -> "Connecting"
        }

    fun reviewWithPeer(peer: PeerDevice) {
        if (!ready || isTransferActive || !online) return
        if (mode == DesktopDispatchMode.TEXT) {
            val trimmed = draftText.trim()
            if (trimmed.encodeToByteArray().size > MAX_INLINE_TEXT_BYTES) {
                errorMessage = "Shorten your text to 256 KB or less."
                return
            }
            val item = createTextTransferItem(UUID.randomUUID().toString(), trimmed)
            dispatch(SendriftAction.PrepareSendFiles(peer = peer, items = listOf(item)))
        } else {
            dispatch(SendriftAction.PrepareSendFiles(peer = peer, items = stagedItems))
        }
    }

    val palette = DesktopThemeExtras.palette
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
        DesktopStationIdentityBar(
            deviceName = deviceName,
            networkLabel = networkLabel,
            isWide = isWide,
            onOpenDeviceSettings = { onOpenSettings(DesktopSettingsTab.DEVICE) },
            onOpenConnectionSettings = { onOpenSettings(DesktopSettingsTab.CONNECTION) },
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                DesktopDispatchModeBar(
                    selectedMode = mode,
                    isWide = isWide,
                    onSelectMode = { next ->
                        mode = next
                        errorMessage = ""
                    },
                )
                HorizontalDivider(color = palette.border)

                if (isWide) {
                    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Box(modifier = Modifier.weight(1.7f).padding(28.dp)) {
                            DesktopDispatchStageContent(
                                mode = mode,
                                isWide = true,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                reading = choosing,
                                stagedItems = stagedItems,
                                draftText = draftText,
                                errorMessage = errorMessage,
                                onChooseFiles = { onPickFiles(false) },
                                onAddFolder = onPickFolder,
                                onChoosePhotos = { onPickFiles(true) },
                                onRemoveItem = { id -> onStagedItemsChange(stagedItems.filterNot { it.id == id }) },
                                onDraftTextChange = {
                                    draftText = it
                                    errorMessage = ""
                                },
                            )
                        }
                        VerticalDivider(modifier = Modifier.fillMaxHeight(), color = palette.border)
                        Box(modifier = Modifier.weight(1f).padding(28.dp)) {
                            DesktopDispatchRecipientsAside(
                                mode = mode,
                                peers = state.discoveredPeers,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                discoveryLabel = discoveryLabel,
                                ready = ready,
                                busy = isTransferActive,
                                onToggleDiscovery = {
                                    if (state.isDiscovering && !state.isAutoDiscoveryPaused) {
                                        dispatch(SendriftAction.StopDiscovery)
                                    } else {
                                        dispatch(SendriftAction.StartDiscovery)
                                    }
                                },
                                onRefreshDiscovery = { dispatch(SendriftAction.RefreshDiscovery) },
                                onSelectPeer = ::reviewWithPeer,
                                onOpenRoomSettings = { onOpenSettings(DesktopSettingsTab.CONNECTION) },
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                            DesktopDispatchStageContent(
                                mode = mode,
                                isWide = false,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                reading = choosing,
                                stagedItems = stagedItems,
                                draftText = draftText,
                                errorMessage = errorMessage,
                                onChooseFiles = { onPickFiles(false) },
                                onAddFolder = onPickFolder,
                                onChoosePhotos = { onPickFiles(true) },
                                onRemoveItem = { id -> onStagedItemsChange(stagedItems.filterNot { it.id == id }) },
                                onDraftTextChange = {
                                    draftText = it
                                    errorMessage = ""
                                },
                            )
                        }
                        HorizontalDivider(color = palette.border)
                        Box(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                            DesktopDispatchRecipientsAside(
                                mode = mode,
                                peers = state.discoveredPeers,
                                online = online,
                                paused = state.isAutoDiscoveryPaused,
                                discoveryLabel = discoveryLabel,
                                ready = ready,
                                busy = isTransferActive,
                                onToggleDiscovery = {
                                    if (state.isDiscovering && !state.isAutoDiscoveryPaused) {
                                        dispatch(SendriftAction.StopDiscovery)
                                    } else {
                                        dispatch(SendriftAction.StartDiscovery)
                                    }
                                },
                                onRefreshDiscovery = { dispatch(SendriftAction.RefreshDiscovery) },
                                onSelectPeer = ::reviewWithPeer,
                                onOpenRoomSettings = { onOpenSettings(DesktopSettingsTab.CONNECTION) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopDispatchModeBar(
    selectedMode: DesktopDispatchMode,
    isWide: Boolean,
    onSelectMode: (DesktopDispatchMode) -> Unit,
) {
    val palette = DesktopThemeExtras.palette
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
        for (mode in DesktopDispatchMode.entries) {
            val selected = mode == selectedMode
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            val bg by animateColorAsState(
                targetValue =
                    when {
                        selected -> MaterialTheme.colorScheme.onBackground
                        hovered -> palette.inset
                        else -> Color.Transparent
                    },
                animationSpec = DesktopMotion.colorSpec(),
                label = "desktopDispatchModeBg",
            )
            val fg by animateColorAsState(
                targetValue =
                    if (selected) {
                        MaterialTheme.colorScheme.background
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                animationSpec = DesktopMotion.colorSpec(),
                label = "desktopDispatchModeFg",
            )

            Box(
                modifier =
                    Modifier
                        .then(if (isWide) Modifier else Modifier.weight(1f))
                        .heightIn(min = 44.dp)
                        .hoverable(interactionSource = interactionSource)
                        .desktopInteractive(interactionSource, CircleShape, pressedScale = 0.96f)
                        .clip(CircleShape)
                        .background(bg)
                        .selectable(
                            selected = selected,
                            interactionSource = interactionSource,
                            indication = null,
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
private fun DesktopDispatchStageContent(
    mode: DesktopDispatchMode,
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
    val palette = DesktopThemeExtras.palette

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                val delta = { size: Int -> if (forward) size / 14 else -size / 14 }
                (
                    fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(220, easing = FastOutSlowInEasing), delta)
                ) togetherWith fadeOut(tween(140)) + slideOutHorizontally(tween(140)) { -delta(it) }
            },
            label = "desktopDispatchStageMode",
        ) { activeMode ->
            when (activeMode) {
                DesktopDispatchMode.FILES -> {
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
                                    .background(palette.inset)
                                    .drawBehind {
                                        drawRoundRect(
                                            color = dashColor,
                                            style =
                                                Stroke(
                                                    width = 2.dp.toPx(),
                                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f)),
                                                ),
                                            cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                                        )
                                    }.padding(horizontal = 16.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        ) {
                            DesktopDraftFolderIllustration(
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
                                DesktopPillButton(
                                    label = "Choose files",
                                    background = MaterialTheme.colorScheme.primary,
                                    foreground = MaterialTheme.colorScheme.onPrimary,
                                    enabled = !reading,
                                    onClick = onChooseFiles,
                                )
                                DesktopPillButton(
                                    label = "Add folder",
                                    background = MaterialTheme.colorScheme.surface,
                                    foreground = MaterialTheme.colorScheme.onSurface,
                                    borderColor = palette.controlBorder,
                                    enabled = !reading,
                                    onClick = onAddFolder,
                                )
                                DesktopPillButton(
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
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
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
                                            style = DesktopThemeExtras.metricStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        val removeInteraction = remember { MutableInteractionSource() }
                                        val removeHovered by removeInteraction.collectIsHoveredAsState()
                                        val removeBg by animateColorAsState(
                                            targetValue = if (removeHovered) palette.inset else Color.Transparent,
                                            animationSpec = DesktopMotion.colorSpec(),
                                            label = "manifestRemoveBg",
                                        )
                                        Box(
                                            modifier =
                                                Modifier
                                                    .size(36.dp)
                                                    .hoverable(interactionSource = removeInteraction)
                                                    .desktopInteractive(removeInteraction, CircleShape, pressedScale = 0.94f)
                                                    .clip(CircleShape)
                                                    .background(removeBg)
                                                    .clickable(
                                                        interactionSource = removeInteraction,
                                                        indication = null,
                                                        role = Role.Button,
                                                        onClick = { onRemoveItem(item.id) },
                                                    ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = DesktopIcons.Close,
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

                DesktopDispatchMode.TEXT -> {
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

                DesktopDispatchMode.RECEIVE -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = if (isWide) 320.dp else 230.dp)
                                .padding(horizontal = 12.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    ) {
                        DesktopCourierAstronautIllustration(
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
private fun DesktopDispatchRecipientsAside(
    mode: DesktopDispatchMode,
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
    val palette = DesktopThemeExtras.palette
    val statusInteraction = remember { MutableInteractionSource() }
    val statusHovered by statusInteraction.collectIsHoveredAsState()
    val statusBaseBg = if (online) palette.sageContainer else palette.amberContainer
    val statusBg by animateColorAsState(
        targetValue = if (!busy && statusHovered) lerp(statusBaseBg, Color.Black, 0.07f) else statusBaseBg,
        animationSpec = DesktopMotion.colorSpec(),
        label = "discoveryStatusBg",
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (mode == DesktopDispatchMode.RECEIVE) "Nearby devices" else "Choose a recipient",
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
                background = statusBg,
                foreground = if (online) palette.onSageContainer else palette.onAmberContainer,
                modifier =
                    Modifier
                        .heightIn(min = 36.dp)
                        .hoverable(interactionSource = statusInteraction, enabled = !busy)
                        .desktopInteractive(statusInteraction, CircleShape, enabled = !busy, pressedScale = 0.96f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = statusInteraction,
                            indication = null,
                            enabled = !busy,
                            role = Role.Button,
                            onClick = onToggleDiscovery,
                        ),
                leading = {
                    Icon(
                        imageVector = if (paused || !online) DesktopIcons.Play else DesktopIcons.Pause,
                        contentDescription = null,
                        tint = if (online) palette.onSageContainer else palette.onAmberContainer,
                        modifier = Modifier.size(14.dp),
                    )
                },
            )
            CircleIconButton(
                icon = DesktopIcons.Refresh,
                contentDescription = "Refresh discovery",
                size = 36.dp,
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
                    mode == DesktopDispatchMode.RECEIVE -> "These devices can find you."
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
                    key(peer.id) {
                        val isReceive = mode == DesktopDispatchMode.RECEIVE
                        val isReady = !isReceive && !busy && ready
                        val interactionSource = remember { MutableInteractionSource() }
                        val hovered by interactionSource.collectIsHoveredAsState()
                        val transportLabel = if (peer.host.startsWith("ws-peer:")) "Relay" else "LAN"
                        val cardShape = RoundedCornerShape(14.dp)
                        val readyHoverBg =
                            MaterialTheme.colorScheme.primaryContainer.compositeOver(MaterialTheme.colorScheme.surface)
                        val targetContainerColor =
                            when {
                                isReady && hovered -> readyHoverBg
                                isReady -> MaterialTheme.colorScheme.surface
                                else -> palette.inset
                            }
                        val animatedContainerColor by animateColorAsState(
                            targetValue = targetContainerColor,
                            animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                            label = "recipientCardBg",
                        )
                        val cardAlpha = if (!isReady && !isReceive) 0.62f else 1f
                        val dashBorderColor = palette.border
                        val avatarBg by animateColorAsState(
                            targetValue =
                                when {
                                    isReady && hovered ->
                                        MaterialTheme.colorScheme.primaryContainer.compositeOver(readyHoverBg)
                                    isReady ->
                                        MaterialTheme.colorScheme.primaryContainer.compositeOver(
                                            MaterialTheme.colorScheme.surface,
                                        )
                                    isReceive -> MaterialTheme.colorScheme.surface
                                    else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                },
                            animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                            label = "recipientAvatarBg",
                        )

                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = cardAlpha }
                                    .hoverable(interactionSource = interactionSource, enabled = isReady)
                                    .desktopInteractive(interactionSource, cardShape, enabled = isReady, pressedScale = 0.98f)
                                    .clip(cardShape)
                                    .background(animatedContainerColor)
                                    .then(
                                        when {
                                            isReady ->
                                                Modifier.border(
                                                    width = 1.dp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    shape = cardShape,
                                                )

                                            isReceive ->
                                                Modifier.border(
                                                    width = 1.dp,
                                                    color = palette.border,
                                                    shape = cardShape,
                                                )

                                            else ->
                                                Modifier.drawBehind {
                                                    val strokePx = 1.dp.toPx()
                                                    val half = strokePx / 2f
                                                    drawRoundRect(
                                                        color = dashBorderColor,
                                                        topLeft =
                                                            androidx.compose.ui.geometry
                                                                .Offset(half, half),
                                                        size =
                                                            androidx.compose.ui.geometry.Size(
                                                                width = size.width - strokePx,
                                                                height = size.height - strokePx,
                                                            ),
                                                        style =
                                                            Stroke(
                                                                width = strokePx,
                                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                                                            ),
                                                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                                    )
                                                }
                                        },
                                    ).clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        enabled = isReady,
                                        role = Role.Button,
                                        onClick = { onSelectPeer(peer) },
                                    ),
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
                                            .background(avatarBg),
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
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${peer.os.displayName()} · $transportLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                                imageVector = DesktopIcons.ArrowForward,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }

                                    isReceive -> {
                                        StatusPill(
                                            label = "Online",
                                            background = palette.sageContainer,
                                            foreground = palette.onSageContainer,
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
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        DesktopPillButton(
            label = "Create or join a room",
            background = palette.inset,
            foreground = MaterialTheme.colorScheme.onSurface,
            borderColor = palette.controlBorder,
            enabled = !busy,
            onClick = onOpenRoomSettings,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun DeviceOS.displayName(): String =
    when (this) {
        DeviceOS.ANDROID -> "Android"
        DeviceOS.IOS -> "iOS"
        DeviceOS.MACOS -> "macOS"
        DeviceOS.WINDOWS -> "Windows"
        DeviceOS.LINUX -> "Linux"
        DeviceOS.WEB -> "Web"
    }
