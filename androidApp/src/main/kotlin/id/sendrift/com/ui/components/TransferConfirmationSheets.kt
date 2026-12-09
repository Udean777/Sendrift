package id.sendrift.com.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.OsTag
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftPanel
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConfirmSendSheet(
    session: TransferSession,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val sizeLabel = formatBytes(session.items.sumOf { it.sizeBytes })
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Confirm Send",
                    style = MaterialTheme.typography.titleLarge,
                )
                OsTag(os = session.peer.os)
            }

            Text(
                text = "Send ${session.items.size} item(s) ($sizeLabel) to ${session.peer.name}?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SessionFilePreview(session = session)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    shape = MaterialTheme.shapes.small,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cancel_send_button"),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = onConfirm,
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.cobaltBlue,
                            contentColor = palette.onCobaltBlue,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("confirm_send_button"),
                ) {
                    Icon(
                        imageVector = SendriftIcons.SendArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Send")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IncomingApprovalSheet(
    session: TransferSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val sizeLabel = formatBytes(session.items.sumOf { it.sizeBytes })
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = onDecline,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    StatusTag(
                        label = "INCOMING REQUEST",
                        containerColor = palette.signalRedContainer,
                        contentColor = palette.onSignalRedContainer,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = session.peer.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OsTag(os = session.peer.os)
            }

            Text(
                text = "Wants to send ${session.items.size} item(s) ($sizeLabel) over local Wi-Fi.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SessionFilePreview(session = session)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = palette.signalRed,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("decline_incoming_button"),
                ) {
                    Text("Decline")
                }
                Button(
                    onClick = onAccept,
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.emeraldGreen,
                            contentColor = palette.onEmeraldGreen,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("accept_incoming_button"),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Accept")
                }
            }
        }
    }
}

@Composable
private fun SessionFilePreview(
    session: TransferSession,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SendriftPanel(
        modifier = modifier.fillMaxWidth(),
        containerColor = palette.tonalSurface,
        borderColor = palette.border,
        cornerRadius = 12.dp,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val previewItems = session.items.take(4)
            for (item in previewItems) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val kindLabel =
                            when (item.kind) {
                                TransferItemKind.LINK -> "LINK"
                                TransferItemKind.TEXT -> "TEXT"
                                TransferItemKind.MEDIA -> "MEDIA"
                                TransferItemKind.FILE -> null
                            }
                        if (kindLabel != null) {
                            StatusTag(
                                label = kindLabel,
                                containerColor =
                                    if (item.kind == TransferItemKind.LINK) {
                                        palette.cobaltContainer
                                    } else {
                                        palette.emeraldContainer
                                    },
                                contentColor =
                                    if (item.kind == TransferItemKind.LINK) {
                                        palette.onCobaltContainer
                                    } else {
                                        palette.onEmeraldContainer
                                    },
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = item.fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatBytes(item.sizeBytes),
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
            val extraCount = session.items.size - previewItems.size
            if (extraCount > 0) {
                Text(
                    text = "+$extraCount more item(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.cobaltBlue,
                )
            }
        }
    }
}
