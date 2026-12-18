package id.sendrift.com.desktop.ui.transfer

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.CircleIconButton
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopModalOverlay
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.SendriftCard
import id.sendrift.com.desktop.ui.StatusPill
import id.sendrift.com.desktop.ui.transferItemIcon
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.formatBytes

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
    onConfirmedSend: () -> Unit = {},
) {
    val prompt =
        when (state) {
            is TransferState.ConfirmingSend ->
                ApprovalPrompt(
                    session = state.session,
                    badgeLabel = "Review items",
                    confirmLabel = "Send request",
                    acceptAction = SendriftAction.ConfirmSend(state.session.sessionId),
                    declineAction = SendriftAction.CancelSendConfirmation(state.session.sessionId),
                    verificationCode = null,
                    expiresAtMs = 0L,
                )

            is TransferState.AwaitingApproval ->
                ApprovalPrompt(
                    session = state.session,
                    badgeLabel = "Check the code",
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

                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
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
                                    text = "Make sure the code matches the one on ${prompt.session.peer.name} before you accept.",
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
                            onClick = {
                                if (prompt.acceptAction is SendriftAction.ConfirmSend) {
                                    onConfirmedSend()
                                }
                                dispatch(prompt.acceptAction)
                            },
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
