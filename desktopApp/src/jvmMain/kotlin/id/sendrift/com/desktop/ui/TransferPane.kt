package id.sendrift.com.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.data.TransferRecordStatus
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

@Composable
internal fun TransferPane(
    state: TransferState,
    recent: TransferHistoryRecord?,
    inline: Boolean,
    dispatch: (SendriftAction) -> Unit,
    onNavigateDevices: () -> Unit,
    onNavigateHistory: () -> Unit,
    modifier: Modifier = Modifier,
    recentRecords: List<TransferHistoryRecord> = emptyList(),
    showRecent: Boolean = true,
) {
    val palette = DesktopThemeExtras.palette
    val activeSession =
        when (state) {
            is TransferState.Transferring -> state.session
            is TransferState.Paused -> state.session
            is TransferState.Completed -> state.session
            else -> null
        }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    when {
                        state is TransferState.Completed -> "Transfer complete"
                        inline -> "Active transfers"
                        else -> "Active transfer"
                    },
                style = if (inline) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (activeSession != null || state is TransferState.WaitingForPeerApproval) {
                StatusPill(
                    label = "LAN · P2P",
                    background = palette.sageContainer,
                    foreground = palette.onSageContainer,
                )
            }
        }

        when (state) {
            is TransferState.WaitingForPeerApproval -> {
                SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        StatusPill(
                            label = "Awaiting approval",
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
                            label = "Cancel offer",
                            icon = DesktopIcons.Close,
                            background = palette.dangerContainer,
                            foreground = palette.onDangerContainer,
                            onClick = { dispatch(SendriftAction.CancelTransfer(state.session.sessionId)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            is TransferState.Transferring,
            is TransferState.Paused,
            is TransferState.Completed,
            -> {
                val session = activeSession!!
                val completed = state is TransferState.Completed
                val paused = state is TransferState.Paused
                val transferring = state as? TransferState.Transferring
                val totalBytes = session.items.sumOf { it.sizeBytes }
                val transferredBytes =
                    if (completed) {
                        totalBytes
                    } else {
                        session.items.sumOf { it.bytesTransferred }
                    }
                val progress =
                    when {
                        completed -> 1f
                        totalBytes > 0L -> (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        else -> 0f
                    }

                SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        // Header row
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
                                        imageVector =
                                            if (session.isIncoming) {
                                                DesktopIcons.Download
                                            } else {
                                                DesktopIcons.Upload
                                            },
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

                        // Progress track & 2-col metrics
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
                                            session.isIncoming -> "Downloads/Sendrift"
                                            else -> "Delivered"
                                        },
                                    valueColor = palette.onTerracottaContainer,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // Per-file breakdown
                        HorizontalDivider(color = palette.border)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Files in this transfer",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            session.items.forEach { item ->
                                val itemDone = completed || item.progress >= 1f
                                val itemMoving = !itemDone && item.progress > 0f
                                val itemBg by animateColorAsState(
                                    targetValue = if (itemMoving) palette.terracottaContainer else palette.inset,
                                    animationSpec = DesktopMotion.colorSpec(),
                                    label = "desktopTransferItemBg",
                                )
                                val itemTitleColor =
                                    if (itemMoving) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurface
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
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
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
                        }

                        // Action Footer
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

            is TransferState.Error -> {
                SendriftCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = palette.dangerContainer,
                    borderColor = palette.danger.copy(alpha = 0.35f),
                    contentPadding = 20.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Transfer interrupted",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.onDangerContainer,
                        )
                        Text(
                            text = state.message,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onDangerContainer,
                            textAlign = TextAlign.Center,
                        )
                        PillButton(
                            label = "Back to ready",
                            icon = null,
                            background = MaterialTheme.colorScheme.surface,
                            foreground = MaterialTheme.colorScheme.onSurface,
                            onClick = { dispatch(SendriftAction.DismissCompletedOrError) },
                        )
                    }
                }
            }

            is TransferState.ConfirmingSend,
            is TransferState.AwaitingApproval,
            TransferState.Idle,
            is TransferState.Discovering,
            -> {
                SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "No active transfer",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text =
                                if (inline) {
                                    "Pick a nearby device and choose an item from the send tray."
                                } else {
                                    "Pick a nearby device to send files, notes, or links."
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (!inline) {
                            Spacer(Modifier.height(4.dp))
                            PillButton(
                                label = "Browse devices",
                                icon = null,
                                background = palette.inset,
                                foreground = MaterialTheme.colorScheme.onSurface,
                                onClick = onNavigateDevices,
                            )
                        }
                    }
                }
            }
        }

        if (showRecent) {
            val effectiveRecent =
                if (recentRecords.isNotEmpty()) {
                    recentRecords
                } else {
                    listOfNotNull(recent)
                }
            RecentTransfersPanel(
                records = effectiveRecent,
                onViewAll = onNavigateHistory,
            )
        }
    }
}

@Composable
internal fun RecentTransfersPanel(
    records: List<TransferHistoryRecord>,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val visible = records.take(5)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Recent transfers",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = if (records.isNotEmpty()) "View all (${records.size})" else "History",
                style = MaterialTheme.typography.labelLarge,
                color = palette.terracotta,
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(role = Role.Button, onClick = onViewAll)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        if (visible.isEmpty()) {
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "No transfers yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Completed transfers are stored locally on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                visible.forEachIndexed { index, record ->
                    if (index > 0) {
                        HorizontalDivider(color = palette.border)
                    }
                    val (statusLabel, statusBg, statusFg) =
                        when (record.status) {
                            TransferRecordStatus.COMPLETED ->
                                Triple("Completed", palette.sageContainer, palette.onSageContainer)

                            TransferRecordStatus.FAILED ->
                                Triple("Failed", palette.dangerContainer, palette.onDangerContainer)

                            TransferRecordStatus.CANCELLED ->
                                Triple("Cancelled", palette.inset, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    val (avatarBg, avatarFg, avatarIcon) =
                        when {
                            record.status == TransferRecordStatus.FAILED ->
                                Triple(palette.dangerContainer, palette.onDangerContainer, DesktopIcons.Warning)

                            record.isIncoming && record.status == TransferRecordStatus.COMPLETED ->
                                Triple(palette.terracottaContainer, palette.onTerracottaContainer, DesktopIcons.Download)

                            record.isIncoming ->
                                Triple(palette.inset, MaterialTheme.colorScheme.onSurfaceVariant, DesktopIcons.Download)

                            else ->
                                Triple(palette.inset, MaterialTheme.colorScheme.onSurface, DesktopIcons.Upload)
                        }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(avatarBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = avatarIcon,
                                contentDescription = null,
                                tint = avatarFg,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = record.fileName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val dir = if (record.isIncoming) "From" else "To"
                            Text(
                                text = "$dir ${record.peerName} · ${formatBytes(record.sizeBytes)}",
                                style = DesktopThemeExtras.metricStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusPill(
                            label = statusLabel,
                            background = statusBg,
                            foreground = statusFg,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricWell(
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
private fun PillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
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
private fun SegmentedVerificationCode(code: String) {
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

private data class ApprovalPrompt(
    val session: TransferSession,
    val badgeLabel: String,
    val confirmLabel: String,
    val acceptAction: SendriftAction,
    val declineAction: SendriftAction,
    val verificationCode: String?,
    val expiresAtMs: Long,
)

@Composable
internal fun ApprovalDialog(
    state: TransferState,
    localDeviceName: String,
    dispatch: (SendriftAction) -> Unit,
) {
    val prompt =
        when (state) {
            is TransferState.ConfirmingSend ->
                ApprovalPrompt(
                    session = state.session,
                    badgeLabel = "Review items",
                    confirmLabel = "Send offer",
                    acceptAction = SendriftAction.ConfirmSend(state.session.sessionId),
                    declineAction = SendriftAction.CancelSendConfirmation(state.session.sessionId),
                    verificationCode = null,
                    expiresAtMs = 0L,
                )

            is TransferState.AwaitingApproval ->
                ApprovalPrompt(
                    session = state.session,
                    badgeLabel = "Awaiting code",
                    confirmLabel = "Accept transfer",
                    acceptAction = SendriftAction.AcceptTransfer(state.session.sessionId),
                    declineAction = SendriftAction.DeclineTransfer(state.session.sessionId),
                    verificationCode = state.verificationCode,
                    expiresAtMs = state.expiresAtMs,
                )

            else -> null
        }
    var lastPrompt by remember { mutableStateOf<ApprovalPrompt?>(null) }
    if (prompt != null) {
        lastPrompt = prompt
    }
    val activePrompt = lastPrompt

    val palette = DesktopThemeExtras.palette
    val incoming = activePrompt?.session?.isIncoming == true

    DesktopModalOverlay(
        visible = prompt != null,
        onDismiss = {
            activePrompt?.let { dispatch(it.declineAction) }
        },
        dismissible = !incoming,
        maxWidth = 420.dp,
    ) {
        if (activePrompt != null) {
            val fromName = if (incoming) activePrompt.session.peer.name else localDeviceName
            val toName = if (incoming) localDeviceName else activePrompt.session.peer.name

            @Suppress("NAME_SHADOWING")
            val prompt = activePrompt
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircleIconButton(
                            icon = DesktopIcons.ArrowBack,
                            contentDescription = "Go back",
                            size = 40.dp,
                            onClick = { dispatch(prompt.declineAction) },
                        )
                        Text(
                            text = if (incoming) "Incoming transfer" else "Confirm transfer",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    StatusPill(
                        label = prompt.badgeLabel,
                        background = palette.amberContainer,
                        foreground = palette.onAmberContainer,
                    )
                }

                // Scrollable Body
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Participants Row
                    SendriftCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = palette.inset,
                        contentPadding = 12.dp,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (incoming) "From" else "From (You)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = fromName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = DesktopIcons.ArrowForward,
                                contentDescription = null,
                                tint = palette.terracotta,
                                modifier = Modifier.padding(horizontal = 8.dp).size(18.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.End,
                            ) {
                                Text(
                                    text = if (incoming) "To (You)" else "To",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = toName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 4-Digit Verification Code Card
                    if (prompt.verificationCode != null) {
                        SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "4-digit verification code",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Verify that ${prompt.session.peer.name} shows this exact code before accepting.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                SegmentedVerificationCode(code = prompt.verificationCode)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    StatusPill(
                                        label = "Local LAN · Direct P2P",
                                        background = palette.sageContainer,
                                        foreground = palette.onSageContainer,
                                        leading = {
                                            Icon(
                                                imageVector = DesktopIcons.Lock,
                                                contentDescription = null,
                                                tint = palette.onSageContainer,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        },
                                    )
                                    Countdown(prompt.expiresAtMs)
                                }
                            }
                        }
                    }

                    // Payload Review List
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (incoming) "Items to receive" else "Items to send",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            val total = prompt.session.items.sumOf { it.sizeBytes }
                            val count = prompt.session.items.size
                            Text(
                                text = "$count ${if (count == 1) "item" else "items"} · ${formatBytes(total)}",
                                style = DesktopThemeExtras.metricStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                            prompt.session.items.forEachIndexed { index, item ->
                                if (index > 0) {
                                    HorizontalDivider(color = palette.border)
                                }
                                PayloadItemRow(item = item)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                // Footer
                HorizontalDivider(color = palette.border)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PillButton(
                            label = if (incoming) "Decline" else "Cancel",
                            icon = null,
                            background = if (incoming) palette.dangerContainer else palette.inset,
                            foreground = if (incoming) palette.onDangerContainer else MaterialTheme.colorScheme.onSurface,
                            onClick = { dispatch(prompt.declineAction) },
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            label = prompt.confirmLabel,
                            icon = null,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = { dispatch(prompt.acceptAction) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PayloadItemRow(item: TransferItem) {
    val palette = DesktopThemeExtras.palette
    val iconTint =
        when {
            item.kind == TransferItemKind.LINK || item.kind == TransferItemKind.TEXT -> {
                MaterialTheme.colorScheme.onSurface
            }

            item.mimeType.startsWith("image/") ||
                item.mimeType.startsWith("video/") ||
                item.mimeType.startsWith("audio/") -> palette.sage

            else -> palette.terracotta
        }
    val typeLabel =
        when {
            item.kind == TransferItemKind.LINK -> "Web link"
            item.kind == TransferItemKind.TEXT -> "Note"
            item.mimeType.startsWith("image/") -> "Photo"
            item.mimeType.startsWith("video/") -> "Video"
            item.mimeType.startsWith("audio/") -> "Audio"
            else -> "Document"
        }

    Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.inset),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = transferItemIcon(item),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (item.kind == TransferItemKind.LINK) "URL" else formatBytes(item.sizeBytes),
            style = DesktopThemeExtras.metricStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Countdown(expiresAtMs: Long) {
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
