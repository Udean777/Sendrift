package id.sendrift.com.ui.screens.nearby

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.ui.OsTag
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag

@Composable
internal fun PeerDeviceCard(
    peer: PeerDevice,
    isTransferActive: Boolean,
    onOpenSendSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val (avatarBg, avatarFg) =
        when (peer.os) {
            DeviceOS.ANDROID -> palette.emeraldContainer to palette.onEmeraldContainer
            DeviceOS.IOS, DeviceOS.MACOS -> palette.cobaltContainer to palette.onCobaltContainer
            DeviceOS.WINDOWS, DeviceOS.LINUX -> palette.amberContainer to palette.onAmberContainer
        }

    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
    ) {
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
internal fun EmptyDiscoveryState(
    discoveryStatus: DiscoveryStatus,
    isDiscovering: Boolean,
    onStartDiscovery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val isDenied = discoveryStatus is DiscoveryStatus.PermissionDenied
    val isError = discoveryStatus is DiscoveryStatus.Error

    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
    ) {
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
