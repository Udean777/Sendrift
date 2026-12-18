package id.sendrift.com.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import kotlinx.coroutines.delay
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

internal enum class DesktopSettingsTab {
    CONNECTION,
    DEVICE,
}

private enum class DesktopConnectionStep {
    OVERVIEW,
    JOIN,
}

@Composable
internal fun DesktopSettingsDialog(
    visible: Boolean,
    initialTab: DesktopSettingsTab,
    state: SendriftUiState,
    deviceName: String,
    networkLabel: String,
    darkTheme: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSaveDeviceName: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onCheckUpdates: () -> Unit,
    onShowToast: (String, DesktopToastTone) -> Unit,
    dispatch: (SendriftAction) -> Unit,
) {
    var activeTab by remember { mutableStateOf(initialTab) }
    var connectionStep by remember { mutableStateOf(DesktopConnectionStep.OVERVIEW) }
    var editingName by remember(deviceName) { mutableStateOf(deviceName) }
    var roomCodeInput by remember { mutableStateOf("") }
    var inviteCopied by remember { mutableStateOf(false) }
    var codeCopied by remember { mutableStateOf(false) }

    LaunchedEffect(visible, initialTab) {
        if (visible) {
            activeTab = initialTab
            connectionStep = DesktopConnectionStep.OVERVIEW
            editingName = deviceName
        }
    }

    LaunchedEffect(inviteCopied) {
        if (inviteCopied) {
            delay(2000)
            inviteCopied = false
        }
    }
    LaunchedEffect(codeCopied) {
        if (codeCopied) {
            delay(2000)
            codeCopied = false
        }
    }

    val inCustomRoom = state.relayRoomCode != null || state.relayInvite != null

    DesktopModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        maxWidth = 480.dp,
    ) {
        val palette = DesktopThemeExtras.palette
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeTab == DesktopSettingsTab.CONNECTION) "Connection" else "Device settings",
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
                    icon = DesktopIcons.Close,
                    contentDescription = "Close settings",
                    size = 40.dp,
                    onClick = onDismiss,
                )
            }

            HorizontalDivider(color = palette.border)

            DesktopSettingsSegmentedTabs(
                activeTab = activeTab,
                onSelectTab = { next ->
                    activeTab = next
                    if (next == DesktopSettingsTab.CONNECTION) {
                        connectionStep = DesktopConnectionStep.OVERVIEW
                    }
                },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (activeTab) {
                    DesktopSettingsTab.CONNECTION -> {
                        if (connectionStep == DesktopConnectionStep.JOIN) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = { connectionStep = DesktopConnectionStep.OVERVIEW }) {
                                    Icon(
                                        imageVector = DesktopIcons.ArrowBack,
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
                                    DesktopPillButton(
                                        label = "Join",
                                        background = MaterialTheme.colorScheme.primary,
                                        foreground = MaterialTheme.colorScheme.onPrimary,
                                        enabled = !busy && roomCodeInput.trim().isNotEmpty(),
                                        onClick = {
                                            val value = roomCodeInput.trim()
                                            if (value.isNotEmpty()) {
                                                dispatch(SendriftAction.SetRelayRoom(value))
                                                roomCodeInput = ""
                                                connectionStep = DesktopConnectionStep.OVERVIEW
                                            }
                                        },
                                    )
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = palette.inset,
                                border = BorderStroke(1.dp, palette.border),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusPill(
                                        label = networkLabel,
                                        background = if (inCustomRoom) palette.amberContainer else palette.sageContainer,
                                        foreground = if (inCustomRoom) palette.onAmberContainer else palette.onSageContainer,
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
                                    if (state.isRelayRoomChangePending) {
                                        Text(
                                            text = "Sendrift will switch rooms when this transfer ends.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.amber,
                                        )
                                    }
                                }
                            }

                            if (inCustomRoom) {
                                val invite = state.relayInvite
                                val codeToDisplay = invite ?: state.relayRoomCode
                                val inviteLink = invite?.let { "https://sendrift.pages.dev/app#invite=$it" }

                                if (inviteLink != null || codeToDisplay != null) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        color = palette.inset,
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
                                                                style = DesktopThemeExtras.metricStyle,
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
                                        DesktopPillButton(
                                            label = if (inviteCopied) "Link copied" else "Copy invite link",
                                            icon = DesktopIcons.Link,
                                            background = MaterialTheme.colorScheme.primary,
                                            foreground = MaterialTheme.colorScheme.onPrimary,
                                            onClick = {
                                                copyToDesktopClipboard(inviteLink)
                                                inviteCopied = true
                                                onShowToast("Invite link copied.", DesktopToastTone.SUCCESS)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (codeToDisplay != null) {
                                        DesktopPillButton(
                                            label = if (codeCopied) "Code copied" else "Copy code",
                                            icon = DesktopIcons.Copy,
                                            background = palette.inset,
                                            foreground = MaterialTheme.colorScheme.onSurface,
                                            borderColor = palette.controlBorder,
                                            onClick = {
                                                copyToDesktopClipboard(codeToDisplay)
                                                codeCopied = true
                                                onShowToast("Invitation code copied.", DesktopToastTone.SUCCESS)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    DesktopSettingsActionRow(
                                        icon = DesktopIcons.Wifi,
                                        title = "Switch to Local Wi-Fi",
                                        subtitle = "Leave room and discover nearby devices",
                                        enabled = !busy,
                                        onClick = { dispatch(SendriftAction.SetRelayRoom(null)) },
                                    )
                                    DesktopSettingsActionRow(
                                        icon = DesktopIcons.QrCode,
                                        title = "Join another room",
                                        subtitle = "Paste an invite link or room code",
                                        enabled = !busy,
                                        onClick = { connectionStep = DesktopConnectionStep.JOIN },
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Connect on a different network",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (state.privateRelayEnabled) {
                                        DesktopSettingsActionRow(
                                            icon = DesktopIcons.Link,
                                            title = "Create private invitation",
                                            subtitle = "Generate a QR code or link to share",
                                            emphasizedIcon = true,
                                            enabled = !busy,
                                            showChevron = true,
                                            onClick = { dispatch(SendriftAction.CreateRelayInvite) },
                                        )
                                    }
                                    DesktopSettingsActionRow(
                                        icon = DesktopIcons.QrCode,
                                        title = "Join with link or code",
                                        subtitle = "Paste a private invitation or room code",
                                        enabled = !busy,
                                        showChevron = true,
                                        onClick = { connectionStep = DesktopConnectionStep.JOIN },
                                    )
                                }
                            }
                        }
                    }

                    DesktopSettingsTab.DEVICE -> {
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
                                DesktopPillButton(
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
                            DesktopPillButton(
                                label = if (darkTheme) "Light" else "Dark",
                                icon = if (darkTheme) DesktopIcons.LightMode else DesktopIcons.DarkMode,
                                background = palette.inset,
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
                                    text = "Check for a newer desktop release",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DesktopPillButton(
                                label = "Check",
                                icon = DesktopIcons.Downloading,
                                background = palette.inset,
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
}

@Composable
private fun DesktopSettingsSegmentedTabs(
    activeTab: DesktopSettingsTab,
    onSelectTab: (DesktopSettingsTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.inset,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            DesktopSettingsSegmentButton(
                label = "Connection",
                icon = DesktopIcons.Broadcast,
                selected = activeTab == DesktopSettingsTab.CONNECTION,
                onClick = { onSelectTab(DesktopSettingsTab.CONNECTION) },
                modifier = Modifier.weight(1f),
            )
            DesktopSettingsSegmentButton(
                label = "Device",
                icon = DesktopIcons.Settings,
                selected = activeTab == DesktopSettingsTab.DEVICE,
                onClick = { onSelectTab(DesktopSettingsTab.DEVICE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DesktopSettingsSegmentButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg by animateColorAsState(
        targetValue =
            when {
                selected -> MaterialTheme.colorScheme.surface
                hovered -> palette.insetHover
                else -> Color.Transparent
            },
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopSettingsTabBg",
    )
    val fg by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopSettingsTabFg",
    )

    Row(
        modifier =
            modifier
                .heightIn(min = 40.dp)
                .hoverable(interactionSource = interactionSource)
                .desktopInteractive(interactionSource, RoundedCornerShape(8.dp), pressedScale = 0.98f)
                .clip(RoundedCornerShape(8.dp))
                .background(bg)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = null,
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
private fun DesktopSettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasizedIcon: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = false,
) {
    val palette = DesktopThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val animatedRowBg by animateColorAsState(
        targetValue = if (enabled && hovered) palette.inset else MaterialTheme.colorScheme.surface,
        animationSpec = DesktopMotion.colorSpec(),
        label = "settingsActionRowBg",
    )

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .hoverable(interactionSource = interactionSource, enabled = enabled)
                .desktopInteractive(interactionSource, RoundedCornerShape(12.dp), enabled = enabled, pressedScale = 0.98f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = RoundedCornerShape(12.dp),
        color = animatedRowBg,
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
                                palette.inset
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
                    imageVector = DesktopIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun copyToDesktopClipboard(text: String) {
    runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}
