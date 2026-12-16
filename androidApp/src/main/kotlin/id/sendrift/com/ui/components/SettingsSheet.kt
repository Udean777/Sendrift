package id.sendrift.com.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.ui.CircleIconButton
import id.sendrift.com.ui.PillActionButton
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftMessage
import id.sendrift.com.ui.SendriftModalOverlay
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.copyTextWithFeedback
import id.sendrift.com.ui.focusRing
import id.sendrift.com.ui.rememberReducedMotion
import id.sendrift.com.ui.rememberTransientState
import id.sendrift.com.ui.tactilePress

internal enum class SettingsTab {
    CONNECTION,
    DEVICE,
}

private enum class ConnectionStep {
    OVERVIEW,
    JOIN,
}

@Composable
internal fun SettingsSheet(
    visible: Boolean,
    initialTab: SettingsTab,
    uiState: SendriftUiState,
    deviceName: String,
    networkLabel: String,
    darkTheme: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSaveDeviceName: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onCheckUpdates: () -> Unit,
    onAction: (SendriftAction) -> Unit,
    onShowMessage: (SendriftMessage) -> Unit,
) {
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(initialTab) }
    var connectionStep by rememberSaveable { mutableStateOf(ConnectionStep.OVERVIEW) }
    var editingName by rememberSaveable(deviceName) { mutableStateOf(deviceName) }
    var roomCodeInput by rememberSaveable { mutableStateOf("") }
    var showQrScanner by rememberSaveable { mutableStateOf(false) }
    var inviteCopied by rememberTransientState(resetValue = false)
    var codeCopied by rememberTransientState(resetValue = false)

    LaunchedEffect(visible, initialTab) {
        if (visible) {
            activeTab = initialTab
            connectionStep = ConnectionStep.OVERVIEW
            editingName = deviceName
        }
    }

    val inCustomRoom = uiState.relayRoomCode != null || uiState.relayInvite != null

    SendriftModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        dismissible = true,
    ) {
        val palette = SendriftThemeExtras.palette
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeTab == SettingsTab.CONNECTION) "Connection" else "Device settings",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = networkLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                CircleIconButton(
                    icon = SendriftIcons.Close,
                    contentDescription = "Close settings",
                    size = 40.dp,
                    onClick = onDismiss,
                )
            }

            HorizontalDivider(color = palette.border)

            // Segmented Tabs
            SettingsSegmentedTabs(
                activeTab = activeTab,
                onSelectTab = { next ->
                    activeTab = next
                    if (next == SettingsTab.CONNECTION) {
                        connectionStep = ConnectionStep.OVERVIEW
                    }
                },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )

            // Body
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (activeTab) {
                    SettingsTab.CONNECTION -> {
                        if (connectionStep == ConnectionStep.JOIN) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = { connectionStep = ConnectionStep.OVERVIEW }) {
                                    Icon(
                                        imageVector = SendriftIcons.ArrowBack,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Back")
                                }
                                Text(
                                    text = "Join a room",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            PillActionButton(
                                label = "Scan QR code",
                                icon = SendriftIcons.QrCode,
                                background = MaterialTheme.colorScheme.primary,
                                foreground = MaterialTheme.colorScheme.onPrimary,
                                enabled = !busy,
                                onClick = { showQrScanner = true },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                HorizontalDivider(modifier = Modifier.weight(1f), color = palette.border)
                                Text(
                                    text = "or paste invitation",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                HorizontalDivider(modifier = Modifier.weight(1f), color = palette.border)
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Invitation link or room code",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedTextField(
                                        value = roomCodeInput,
                                        onValueChange = { roomCodeInput = it },
                                        placeholder = { Text("Paste link or code") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        colors =
                                            OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                                unfocusedBorderColor = palette.controlBorder,
                                            ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    PillActionButton(
                                        label = "Join",
                                        background = palette.tonalSurface,
                                        foreground = MaterialTheme.colorScheme.onSurface,
                                        borderColor = palette.controlBorder,
                                        enabled = !busy && roomCodeInput.trim().isNotEmpty(),
                                        onClick = {
                                            val value = roomCodeInput.trim()
                                            if (value.isNotEmpty()) {
                                                onAction(SendriftAction.SetRelayRoom(value))
                                                roomCodeInput = ""
                                                connectionStep = ConnectionStep.OVERVIEW
                                            }
                                        },
                                    )
                                }
                            }
                        } else {
                            // Status Banner
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = palette.tonalSurface,
                                border = BorderStroke(1.dp, palette.border),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusPill(
                                        label = networkLabel,
                                        containerColor = if (inCustomRoom) palette.amberContainer else palette.sageContainer,
                                        contentColor = if (inCustomRoom) palette.onAmberContainer else palette.onSageContainer,
                                        leading = {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(if (inCustomRoom) palette.amber else palette.sage),
                                            )
                                        },
                                    )
                                    Text(
                                        text =
                                            if (inCustomRoom) {
                                                "Share this room to connect across different networks."
                                            } else {
                                                "Nearby devices on the same Wi-Fi appear automatically."
                                            },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (uiState.isRelayRoomChangePending) {
                                        Text(
                                            text = "Sendrift will switch rooms when this transfer ends.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.amber,
                                        )
                                    }
                                }
                            }

                            if (inCustomRoom) {
                                val invite = uiState.relayInvite
                                val codeToDisplay = invite ?: uiState.relayRoomCode
                                val inviteLink = invite?.let { "https://sendrift.pages.dev/app#invite=$it" }

                                if (inviteLink != null || codeToDisplay != null) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        color = palette.tonalSurface,
                                        border = BorderStroke(1.dp, palette.border),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            if (inviteLink != null) {
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = Color.White,
                                                ) {
                                                    QrCodeImage(
                                                        content = inviteLink,
                                                        modifier = Modifier.padding(10.dp),
                                                    )
                                                }
                                            }
                                            if (codeToDisplay != null) {
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.surface,
                                                    border = BorderStroke(1.dp, palette.border),
                                                ) {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Text(
                                                            text = "Invitation code",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                        SelectionContainer {
                                                            Text(
                                                                text = codeToDisplay,
                                                                style = SendriftThemeExtras.monoDigitStyle,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Text(
                                                text =
                                                    if (inviteLink != null) {
                                                        "Scan with another device or share the code above to join"
                                                    } else {
                                                        "Share this code to join"
                                                    },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (inviteLink != null) {
                                        PillActionButton(
                                            label = if (inviteCopied) "Link copied" else "Copy invite link",
                                            icon = SendriftIcons.Link,
                                            background = MaterialTheme.colorScheme.primary,
                                            foreground = MaterialTheme.colorScheme.onPrimary,
                                            onClick = {
                                                copyTextWithFeedback(context, inviteLink, onShowMessage)
                                                inviteCopied = true
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (codeToDisplay != null) {
                                        PillActionButton(
                                            label = if (codeCopied) "Code copied" else "Copy code",
                                            icon = SendriftIcons.Copy,
                                            background = palette.tonalSurface,
                                            foreground = MaterialTheme.colorScheme.onSurface,
                                            borderColor = palette.controlBorder,
                                            onClick = {
                                                copyTextWithFeedback(context, codeToDisplay, onShowMessage)
                                                codeCopied = true
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SettingsActionRow(
                                        icon = SendriftIcons.Wifi,
                                        title = "Switch to Local Wi-Fi",
                                        subtitle = "Leave room and discover nearby devices",
                                        enabled = !busy,
                                        onClick = { onAction(SendriftAction.SetRelayRoom(null)) },
                                    )
                                    SettingsActionRow(
                                        icon = SendriftIcons.QrCode,
                                        title = "Join another room",
                                        subtitle = "Scan a QR code or paste an invite",
                                        enabled = !busy,
                                        onClick = { connectionStep = ConnectionStep.JOIN },
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Connect on a different network",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (uiState.privateRelayEnabled) {
                                        SettingsActionRow(
                                            icon = SendriftIcons.Link,
                                            title = "Create private invitation",
                                            subtitle = "Generate a QR code or link to share",
                                            emphasizedIcon = true,
                                            enabled = !busy,
                                            showChevron = true,
                                            onClick = { onAction(SendriftAction.CreateRelayInvite) },
                                        )
                                    }
                                    SettingsActionRow(
                                        icon = SendriftIcons.QrCode,
                                        title = "Join with QR or code",
                                        subtitle = "Scan a QR code or paste an invite link",
                                        enabled = !busy,
                                        showChevron = true,
                                        onClick = { connectionStep = ConnectionStep.JOIN },
                                    )
                                }
                            }
                        }
                    }

                    SettingsTab.DEVICE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Device name",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Shown to nearby devices when discovering or sending.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = editingName,
                                    onValueChange = { if (it.length <= 48) editingName = it },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors =
                                        OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = palette.controlBorder,
                                        ),
                                    modifier = Modifier.weight(1f),
                                )
                                PillActionButton(
                                    label = "Save",
                                    background = MaterialTheme.colorScheme.primary,
                                    foreground = MaterialTheme.colorScheme.onPrimary,
                                    enabled = editingName.trim().isNotEmpty(),
                                    onClick = { onSaveDeviceName(editingName.trim()) },
                                )
                            }
                        }

                        HorizontalDivider(color = palette.border)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Appearance",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (darkTheme) "Dark theme" else "Light theme",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            PillActionButton(
                                label = if (darkTheme) "Light" else "Dark",
                                icon = if (darkTheme) SendriftIcons.LightMode else SendriftIcons.DarkMode,
                                background = palette.tonalSurface,
                                foreground = MaterialTheme.colorScheme.onSurface,
                                borderColor = palette.controlBorder,
                                onClick = onToggleTheme,
                            )
                        }

                        HorizontalDivider(color = palette.border)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "App updates",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Check for a newer Android release",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            PillActionButton(
                                label = "Check",
                                icon = SendriftIcons.Downloading,
                                background = palette.tonalSurface,
                                foreground = MaterialTheme.colorScheme.onSurface,
                                borderColor = palette.controlBorder,
                                onClick = {
                                    onDismiss()
                                    onCheckUpdates()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    QrScannerDialog(
        visible = showQrScanner,
        onDismiss = { showQrScanner = false },
        onScanned = { scanned ->
            showQrScanner = false
            onAction(SendriftAction.SetRelayRoom(scanned))
            connectionStep = ConnectionStep.OVERVIEW
        },
    )
}

@Composable
private fun SettingsSegmentedTabs(
    activeTab: SettingsTab,
    onSelectTab: (SettingsTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val reducedMotion = rememberReducedMotion()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.tonalSurface,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SettingsSegmentTabButton(
                label = "Connection",
                icon = SendriftIcons.Radar,
                selected = activeTab == SettingsTab.CONNECTION,
                reducedMotion = reducedMotion,
                onClick = { onSelectTab(SettingsTab.CONNECTION) },
                modifier = Modifier.weight(1f),
            )
            SettingsSegmentTabButton(
                label = "Device",
                icon = SendriftIcons.Settings,
                selected = activeTab == SettingsTab.DEVICE,
                reducedMotion = reducedMotion,
                onClick = { onSelectTab(SettingsTab.DEVICE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SettingsSegmentTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "settingsTabBg",
    )
    val fg by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "settingsTabFg",
    )
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier =
            modifier
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(bg)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Tab,
                    onClick = onClick,
                ).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasizedIcon: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = false,
) {
    val palette = SendriftThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .tactilePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.98f)
                .focusRing(interactionSource = interactionSource, shape = RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (emphasizedIcon) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                palette.tonalSurface
                            },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint =
                        if (emphasizedIcon) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showChevron) {
                Icon(
                    imageVector = SendriftIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
