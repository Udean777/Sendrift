package id.sendrift.com.ui.screens.nearby

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.ui.BeaconDot
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras

@Composable
internal fun DiscoveryHeaderCard(
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    isAutoDiscoveryPaused: Boolean,
    peerCount: Int,
    onRefresh: () -> Unit,
    onToggleDiscovery: () -> Unit,
    modifier: Modifier = Modifier,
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
        modifier = modifier.fillMaxWidth(),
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
