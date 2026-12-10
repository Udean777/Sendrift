package id.sendrift.com.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.CircleIconButton
import id.sendrift.com.ui.PillActionButton
import id.sendrift.com.ui.SendriftCard
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.deviceOsIcon
import id.sendrift.com.ui.transferItemIcon
import kotlinx.coroutines.delay

@Composable
internal fun ConfirmSendSheet(
    session: TransferSession,
    localDeviceName: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    ConfirmationTransferPrompt(
        session = session,
        localDeviceName = localDeviceName,
        badgeLabel = "Review items",
        primaryLabel = "Send offer",
        secondaryLabel = "Cancel",
        primaryTestTag = "confirm_send_button",
        secondaryTestTag = "cancel_send_button",
        verificationCode = "",
        expiresAtMs = 0L,
        isIncoming = false,
        onPrimary = onConfirm,
        onSecondary = onCancel,
    )
}

@Composable
internal fun IncomingApprovalSheet(
    session: TransferSession,
    localDeviceName: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    verificationCode: String = "",
    expiresAtMs: Long = 0L,
) {
    ConfirmationTransferPrompt(
        session = session,
        localDeviceName = localDeviceName,
        badgeLabel = "Awaiting code",
        primaryLabel = "Accept transfer",
        secondaryLabel = "Decline",
        primaryTestTag = "accept_incoming_button",
        secondaryTestTag = "decline_incoming_button",
        verificationCode = verificationCode,
        expiresAtMs = expiresAtMs,
        isIncoming = true,
        onPrimary = onAccept,
        onSecondary = onDecline,
    )
}

@Composable
private fun ConfirmationTransferPrompt(
    session: TransferSession,
    localDeviceName: String,
    badgeLabel: String,
    primaryLabel: String,
    secondaryLabel: String,
    primaryTestTag: String,
    secondaryTestTag: String,
    verificationCode: String,
    expiresAtMs: Long,
    isIncoming: Boolean,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val fromName = if (isIncoming) session.peer.name else localDeviceName
    val toName = if (isIncoming) localDeviceName else session.peer.name
    val isWidePrompt =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width
                .toDp() >= 600.dp
        }

    TransferPrompt(onDismiss = onSecondary) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
        ) {
            // Contextual Task Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = SendriftIcons.ArrowBack,
                    contentDescription = "Go back",
                    size = 44.dp,
                    onClick = onSecondary,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (isIncoming) "Incoming transfer" else "Confirm transfer",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!isWidePrompt) {
                        StatusPill(
                            label = badgeLabel,
                            containerColor = palette.amberContainer,
                            contentColor = palette.onAmberContainer,
                        )
                    }
                }
                if (isWidePrompt) {
                    StatusPill(
                        label = badgeLabel,
                        containerColor = palette.amberContainer,
                        contentColor = palette.onAmberContainer,
                    )
                }
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Participants Card (stacked on compact mobile so icons & names never get squeezed)
                SendriftCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = palette.tonalSurface,
                    contentPadding = 14.dp,
                ) {
                    val fromIcon = if (isIncoming) deviceOsIcon(session.peer.os) else SendriftIcons.Phone
                    val toIcon = if (isIncoming) SendriftIcons.Phone else deviceOsIcon(session.peer.os)
                    if (isWidePrompt) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = fromIcon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isIncoming) "From" else "From (You)",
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
                            }
                            Icon(
                                imageVector = SendriftIcons.ArrowForward,
                                contentDescription = null,
                                tint = palette.terracotta,
                                modifier = Modifier.size(18.dp),
                            )
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f, fill = false),
                                    horizontalAlignment = Alignment.End,
                                ) {
                                    Text(
                                        text = if (isIncoming) "To (You)" else "To",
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
                                Box(
                                    modifier =
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(palette.terracottaContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = toIcon,
                                        contentDescription = null,
                                        tint = palette.onTerracottaContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = fromIcon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = if (isIncoming) "From" else "From (You)",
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
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier.width(40.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = SendriftIcons.ArrowDown,
                                        contentDescription = null,
                                        tint = palette.terracotta,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = palette.border,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                        imageVector = toIcon,
                                        contentDescription = null,
                                        tint = palette.onTerracottaContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = if (isIncoming) "To (You)" else "To",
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
                    }
                }

                // 4-Digit Verification Code Card
                if (verificationCode.isNotBlank()) {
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
                                text = "Verify that ${session.peer.name} shows this exact code before accepting.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            VerificationDetails(verificationCode, expiresAtMs)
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
                            text = if (isIncoming) "Items to receive" else "Items to send",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        val count = session.items.size
                        val total = formatBytes(session.items.sumOf { it.sizeBytes })
                        Text(
                            text = "$count ${if (count == 1) "item" else "items"} · $total",
                            style = SendriftThemeExtras.monoDigitStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                        session.items.forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(color = palette.border)
                            }
                            PayloadReviewRow(item = item)
                        }
                    }
                }
            }

            // Two-Way Decision Footer
            HorizontalDivider(color = palette.border)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PillActionButton(
                        label = secondaryLabel,
                        background = if (isIncoming) palette.dangerContainer else palette.tonalSurface,
                        foreground = if (isIncoming) palette.onDangerContainer else MaterialTheme.colorScheme.onSurface,
                        onClick = onSecondary,
                        modifier = Modifier.weight(1f).testTag(secondaryTestTag),
                    )
                    PillActionButton(
                        label = primaryLabel,
                        background = palette.terracotta,
                        foreground = palette.onTerracotta,
                        onClick = onPrimary,
                        modifier = Modifier.weight(1f).testTag(primaryTestTag),
                    )
                }
            }
        }
    }
}

@Composable
private fun PayloadReviewRow(item: TransferItem) {
    val palette = SendriftThemeExtras.palette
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

    Column(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                            .background(palette.tonalSurface),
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
                style = SendriftThemeExtras.monoDigitStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val snippet = item.textContent?.takeIf { it.isNotBlank() }
        if (snippet != null) {
            Text(
                text = snippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferPrompt(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val wideOrLandscape =
        with(LocalDensity.current) {
            val size = LocalWindowInfo.current.containerSize
            size.width.toDp() >= 600.dp
        }
    if (wideOrLandscape) {
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                modifier = Modifier.widthIn(min = 340.dp, max = 440.dp).fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.background,
            ) {
                content()
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState =
                rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VerificationDetails(
    code: String,
    expiresAtMs: Long,
) {
    if (code.isBlank()) return
    val palette = SendriftThemeExtras.palette
    val digits = code.padEnd(4, ' ').take(4).toList()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                label = "Local LAN · Direct P2P",
                containerColor = palette.sageContainer,
                contentColor = palette.onSageContainer,
                leading = {
                    Icon(
                        imageVector = SendriftIcons.Lock,
                        contentDescription = null,
                        tint = palette.onSageContainer,
                        modifier = Modifier.size(14.dp),
                    )
                },
            )
            if (expiresAtMs > 0L) {
                val remaining =
                    produceState(
                        ((expiresAtMs - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0),
                        expiresAtMs,
                    ) {
                        value = ((expiresAtMs - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
                        while (value > 0) {
                            delay(250)
                            value = ((expiresAtMs - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
                        }
                    }
                Text(
                    text = if (remaining.value > 0) "${remaining.value}s left" else "Expired",
                    style = SendriftThemeExtras.monoDigitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
