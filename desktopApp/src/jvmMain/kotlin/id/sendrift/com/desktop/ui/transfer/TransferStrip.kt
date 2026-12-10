package id.sendrift.com.desktop.ui.transfer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.features.transfer.presentation.formatThroughput

@Composable
internal fun TransferStrip(
    state: TransferState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val transferring = state as? TransferState.Transferring
    val total = transferring?.session?.items?.sumOf { it.sizeBytes } ?: 0L
    val done = transferring?.session?.items?.sumOf { it.bytesTransferred } ?: 0L
    val progress = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = DesktopMotion.progressSpec(),
        label = "desktopStripProgress",
    )
    val stripInteraction = remember { MutableInteractionSource() }
    val stripShape = RoundedCornerShape(20.dp)

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .desktopInteractive(stripInteraction, stripShape, pressedScale = 0.985f)
                .clip(stripShape)
                .clickable(
                    interactionSource = stripInteraction,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClick = onOpen,
                ),
        shape = stripShape,
        color = palette.inverseSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                    Icon(
                        imageVector =
                            if (transferring?.session?.isIncoming == true) {
                                DesktopIcons.Download
                            } else {
                                DesktopIcons.Upload
                            },
                        contentDescription = null,
                        tint = palette.inverseAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text =
                                if (transferring != null) {
                                    val prefix = if (transferring.session.isIncoming) "Receiving from" else "Sending to"
                                    "$prefix ${transferring.session.peer.name}"
                                } else {
                                    "No active transfer"
                                },
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.onInverseSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                if (transferring != null) {
                                    "${formatBytes(done)} / ${formatBytes(total)} · " +
                                        formatThroughput(transferring.throughputBytesPerSecond)
                                } else {
                                    "View transfers"
                                },
                            style = DesktopThemeExtras.metricStyle,
                            color = palette.onInverseSurface.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (transferring != null) {
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.onInverseSurface,
                    )
                } else {
                    Icon(
                        imageVector = DesktopIcons.ArrowOutward,
                        contentDescription = null,
                        tint = palette.inverseAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (transferring != null) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = palette.inverseAccent,
                    trackColor = Color(0xFF575D59),
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}
