package id.sendrift.com.desktop.ui.transfer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.displayLabel
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.features.transfer.presentation.formatThroughput
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun WaitingApprovalCard(
    state: TransferState.WaitingForPeerApproval,
    dispatch: (SendriftAction) -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StatusPill(
                label = "Waiting for approval",
                background = palette.amberContainer,
                foreground = palette.onAmberContainer,
            )
            Text(
                text = "Ask ${state.session.peer.name} to confirm this code",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            SegmentedVerificationCode(code = state.verificationCode)
            Countdown(state.expiresAtMs)
            PillButton(
                label = "Cancel request",
                icon = DesktopIcons.Close,
                background = palette.dangerContainer,
                foreground = palette.onDangerContainer,
                onClick = { dispatch(SendriftAction.CancelTransfer(state.session.sessionId)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun TransferProgressCard(
    session: TransferSession,
    state: TransferState,
    dispatch: (SendriftAction) -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    val completed = state is TransferState.Completed
    val paused = state is TransferState.Paused
    val transferring = state as? TransferState.Transferring
    val totalBytes = session.items.sumOf { it.sizeBytes }
    val transferredBytes = if (completed) totalBytes else session.items.sumOf { it.bytesTransferred }
    val progress =
        when {
            completed -> 1f
            totalBytes > 0L -> (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(palette.terracottaContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (session.isIncoming) DesktopIcons.Download else DesktopIcons.Upload,
                            contentDescription = null,
                            tint = palette.onTerracottaContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val prefix =
                            when {
                                completed && session.isIncoming -> "Received from"
                                completed -> "Sent to"
                                session.isIncoming -> "Receiving from"
                                else -> "Sending to"
                            }
                        Text(
                            text = "$prefix ${session.peer.name}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val itemCount = session.items.size
                        Text(
                            text = "$itemCount ${if (itemCount == 1) "item" else "items"} · ${session.peer.os.displayLabel()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.terracotta,
                )
            }

            val animatedSessionProgress by animateFloatAsState(
                targetValue = progress,
                animationSpec = DesktopMotion.progressSpec(),
                label = "desktopSessionProgress",
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { animatedSessionProgress },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                    color = palette.terracotta,
                    trackColor = palette.inset,
                    strokeCap = StrokeCap.Round,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricWell(
                        label = "Transferred",
                        value = "${formatBytes(transferredBytes)} / ${formatBytes(totalBytes)}",
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        label =
                            when {
                                transferring != null -> "Speed"
                                paused -> "Status"
                                else -> "Destination"
                            },
                        value =
                            when {
                                transferring != null -> formatThroughput(transferring.throughputBytesPerSecond)
                                paused -> "Paused"
                                completed && session.isIncoming && session.items.all { it.localUri == null } -> "History"
                                session.isIncoming -> "Downloads/Sendrift"
                                else -> "Delivered"
                            },
                        valueColor = palette.onTerracottaContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalDivider(color = palette.border)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Items in this transfer",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                session.items.forEach { item ->
                    TransferItemRow(item = item, sessionCompleted = completed)
                    if (completed && session.isIncoming) {
                        ReceivedTextField(item.kind, item.textContent)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    transferring != null -> {
                        PillButton(
                            label = "Pause",
                            icon = DesktopIcons.Pause,
                            background = palette.inset,
                            foreground = MaterialTheme.colorScheme.onSurface,
                            onClick = { dispatch(SendriftAction.PauseTransfer(session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            label = "Cancel",
                            icon = DesktopIcons.Close,
                            background = palette.dangerContainer,
                            foreground = palette.onDangerContainer,
                            onClick = { dispatch(SendriftAction.CancelTransfer(session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    paused -> {
                        PillButton(
                            label = "Resume",
                            icon = DesktopIcons.Play,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = { dispatch(SendriftAction.ResumeTransfer(session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            label = "Cancel",
                            icon = DesktopIcons.Close,
                            background = palette.dangerContainer,
                            foreground = palette.onDangerContainer,
                            onClick = { dispatch(SendriftAction.CancelTransfer(session.sessionId)) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    else -> {
                        PillButton(
                            label = "Done",
                            icon = DesktopIcons.CheckCircle,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = { dispatch(SendriftAction.DismissCompletedOrError) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReceivedTextField(
    kind: TransferItemKind,
    content: String?,
) {
    if (content == null) return
    val label =
        when (kind) {
            TransferItemKind.TEXT -> "Received text"
            TransferItemKind.LINK -> "Received link"
            else -> return
        }
    OutlinedTextField(
        value = content,
        onValueChange = {},
        modifier = Modifier.fillMaxWidth(),
        readOnly = true,
        label = { Text(label) },
        maxLines = 4,
    )
}

@Composable
internal fun TransferItemRow(
    item: TransferItem,
    sessionCompleted: Boolean,
) {
    val palette = DesktopThemeExtras.palette
    val itemDone = sessionCompleted || item.progress >= 1f
    val itemMoving = !itemDone && item.progress > 0f
    val itemBg by animateColorAsState(
        targetValue = if (itemMoving) palette.terracottaContainer else palette.inset,
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopTransferItemBg",
    )
    val itemTitleColor = if (itemMoving) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurface
    val itemSubColor =
        if (itemMoving) {
            palette.onTerracottaContainer.copy(alpha = 0.88f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(itemBg)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector =
                    when {
                        itemDone -> DesktopIcons.CheckCircle
                        itemMoving -> DesktopIcons.Downloading
                        else -> DesktopIcons.Clock
                    },
                contentDescription = null,
                tint =
                    when {
                        itemDone -> palette.sage
                        itemMoving -> palette.onTerracottaContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.labelLarge,
                    color = itemTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        if (itemMoving) {
                            "${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}"
                        } else {
                            formatBytes(item.sizeBytes)
                        },
                    style = DesktopThemeExtras.metricStyle,
                    color = itemSubColor,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            itemMoving -> {
                Text(
                    text = "${(item.progress * 100).toInt()}%",
                    style = DesktopThemeExtras.metricStyle,
                    color = palette.onTerracottaContainer,
                )
            }

            itemDone -> {
                StatusPill(
                    label = "Done",
                    background = palette.sageContainer,
                    foreground = palette.onSageContainer,
                )
            }

            else -> {
                StatusPill(
                    label = "Queued",
                    background = palette.insetHigh,
                    foreground = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun MetricWell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(16.dp))
                .background(palette.inset)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = DesktopThemeExtras.metricStyle,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun PillButton(
    label: String,
    icon: ImageVector?,
    background: Color,
    foreground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val alpha = if (enabled) 1f else 0.5f
    val bg by animateColorAsState(
        targetValue =
            if (enabled && hovered) {
                background.copy(alpha = 0.88f)
            } else {
                background.copy(alpha = alpha)
            },
        animationSpec = DesktopMotion.colorSpec(),
        label = "pillBtnBg",
    )
    Row(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .desktopInteractive(interactionSource, CircleShape, enabled = enabled, pressedScale = 0.97f)
                .clip(CircleShape)
                .background(bg)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = foreground,
            maxLines = 1,
        )
    }
}

@Composable
internal fun SegmentedVerificationCode(code: String) {
    val palette = DesktopThemeExtras.palette
    val digits = code.padEnd(4, ' ').take(4).toList()
    Row(
        modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        digits.forEach { digit ->
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.terracottaContainer)
                        .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = digit.toString(),
                    style =
                        MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 32.sp,
                            lineHeight = 38.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                    color = palette.onTerracottaContainer,
                )
            }
        }
    }
}

@Composable
internal fun Countdown(expiresAtMs: Long) {
    if (expiresAtMs <= 0L) return
    var seconds by remember(expiresAtMs) { mutableStateOf(0L) }
    LaunchedEffect(expiresAtMs) {
        do {
            seconds = ((expiresAtMs - System.currentTimeMillis() + 999L) / 1_000L).coerceAtLeast(0L)
            if (seconds > 0L) delay(250.milliseconds)
        } while (seconds > 0L)
    }
    Text(
        text = "${seconds}s left",
        style = DesktopThemeExtras.metricStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
