package id.sendrift.com.ui.screens.nearby

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.presentation.displayLabel
import id.sendrift.com.ui.PillActionButton
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.deviceOsIcon
import id.sendrift.com.ui.focusRing
import id.sendrift.com.ui.rememberReducedMotion
import id.sendrift.com.ui.tactilePress

@Composable
internal fun PeerDeviceTile(
    peer: PeerDevice,
    selected: Boolean,
    showSelectedTag: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val containerColor by animateColorAsState(
        targetValue = if (selected) palette.terracotta else MaterialTheme.colorScheme.surface,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "peerTileBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) palette.onTerracotta else MaterialTheme.colorScheme.onSurface,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "peerTileFg",
    )
    val secondaryColor =
        if (selected) {
            palette.onTerracotta.copy(alpha = 0.9f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    val badgeBg = if (selected) MaterialTheme.colorScheme.surface else palette.tonalSurface
    val badgeFg = if (selected) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(16.dp)

    Surface(
        modifier =
            modifier
                .heightIn(min = if (compact) 98.dp else 108.dp)
                .tactilePress(interactionSource, pressedScale = 0.98f)
                .focusRing(interactionSource, shape)
                .clip(shape)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.RadioButton,
                    onClick = onClick,
                ).testTag("pick_files_${peer.id}"),
        shape = shape,
        color = containerColor,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 12.dp else 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = deviceOsIcon(peer.os),
                        contentDescription = null,
                        tint = if (selected) palette.onTerracotta else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    if (selected) {
                        Icon(
                            imageVector = SendriftIcons.CheckCircle,
                            contentDescription = null,
                            tint = palette.onTerracotta,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                StatusPill(
                    label = "LAN",
                    containerColor = badgeBg,
                    contentColor = badgeFg,
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = peer.name,
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val osSubtitle =
                    if (selected && showSelectedTag) {
                        "${peer.os.displayLabel()} · Selected"
                    } else {
                        peer.os.displayLabel()
                    }
                Text(
                    text = osSubtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun SendActionTile(
    icon: ImageVector,
    label: String,
    description: String,
    containerColor: Color,
    iconTint: Color,
    horizontal: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    secondaryContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val alpha = if (enabled) 1f else 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier =
            modifier
                .heightIn(min = if (horizontal) 56.dp else 88.dp)
                .tactilePress(interactionSource, enabled = enabled, pressedScale = 0.97f)
                .focusRing(interactionSource, shape)
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = shape,
        color = containerColor.copy(alpha = alpha),
    ) {
        if (horizontal) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = alpha),
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor.copy(alpha = alpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = alpha),
                    modifier = Modifier.size(22.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor.copy(alpha = alpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor.copy(alpha = alpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun EmptyDiscoveryState(
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    isAutoDiscoveryPaused: Boolean,
    onStartDiscovery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val needsPermission = discoveryStatus is DiscoveryStatus.PermissionDenied
    val failed = discoveryStatus is DiscoveryStatus.Error
    val container = if (needsPermission || failed) palette.dangerContainer else MaterialTheme.colorScheme.surface
    val border = if (needsPermission || failed) palette.danger.copy(alpha = 0.35f) else palette.border
    val titleColor = if (needsPermission || failed) palette.onDangerContainer else MaterialTheme.colorScheme.onSurface
    val bodyColor =
        if (needsPermission || failed) {
            palette.onDangerContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    SendriftCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = container,
        borderColor = border,
        contentPadding = 20.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (needsPermission || failed) {
                Icon(
                    imageVector = SendriftIcons.Warning,
                    contentDescription = null,
                    tint = titleColor,
                    modifier = Modifier.size(22.dp),
                )
            } else if (!isAutoDiscoveryPaused && isDiscovering && !rememberReducedMotion()) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = palette.sage,
                )
            }
            Text(
                text =
                    when {
                        needsPermission -> "Local network access is off"
                        failed -> "Could not find devices"
                        isAutoDiscoveryPaused -> "Discovery paused"
                        isDiscovering -> "Waiting for nearby devices"
                        else -> "Starting discovery"
                    },
                style = MaterialTheme.typography.titleSmall,
                color = titleColor,
                textAlign = TextAlign.Center,
            )
            Text(
                text =
                    when (discoveryStatus) {
                        is DiscoveryStatus.PermissionDenied -> discoveryStatus.message
                        is DiscoveryStatus.Error -> discoveryStatus.message
                        else ->
                            if (isAutoDiscoveryPaused) {
                                "Resume discovery to see available devices on your Wi-Fi."
                            } else {
                                "Open Sendrift on another device connected to the same Wi-Fi."
                            }
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = bodyColor,
                textAlign = TextAlign.Center,
            )
            if (isAutoDiscoveryPaused || needsPermission || failed) {
                Spacer(Modifier.height(4.dp))
                PillActionButton(
                    label = if (needsPermission || failed) "Try again" else "Resume discovery",
                    background = palette.tonalSurface,
                    foreground = MaterialTheme.colorScheme.onSurface,
                    onClick = onStartDiscovery,
                )
            }
        }
    }
}
