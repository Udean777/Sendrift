package id.sendrift.com.ui.screens.nearby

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.detectTextTransferKind
import id.sendrift.com.features.transfer.presentation.formatBytes
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusTag
import id.sendrift.com.ui.rememberTransientState
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextComposerSheet(
    peer: PeerDevice,
    onDismiss: () -> Unit,
    onPasteFromClipboard: suspend () -> String?,
    onSend: (String) -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val scope = rememberCoroutineScope()
    var draftField by remember { mutableStateOf(TextFieldValue("")) }
    var pasteFeedback by rememberTransientState<String?>(resetValue = null, duration = 2_000.milliseconds)
    val trimmed = draftField.text.trim()
    val detectedKind = remember(trimmed) { detectTextTransferKind(trimmed) }
    val byteSize = remember(trimmed) { trimmed.encodeToByteArray().size.toLong() }

    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Text or Link to ${peer.name}",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (trimmed.isNotEmpty()) {
                    val isLink = detectedKind == TransferItemKind.LINK
                    StatusTag(
                        label = if (isLink) "LINK DETECTED" else "PLAIN TEXT",
                        containerColor = if (isLink) palette.cobaltContainer else palette.tonalSurface,
                        contentColor = if (isLink) palette.onCobaltContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = draftField,
                onValueChange = { draftField = it },
                placeholder = { Text("Type or paste a message or https:// link...") },
                minLines = 4,
                maxLines = 8,
                shape = MaterialTheme.shapes.medium,
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = palette.cobaltBlue,
                        unfocusedBorderColor = palette.border,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag("text_composer_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val pasted = onPasteFromClipboard()
                                if (pasted != null) {
                                    draftField =
                                        TextFieldValue(
                                            text = pasted,
                                            selection = TextRange(pasted.length),
                                        )
                                    pasteFeedback = "Pasted from clipboard"
                                } else {
                                    pasteFeedback = "Clipboard has no text"
                                }
                            }
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier =
                            Modifier
                                .height(44.dp)
                                .testTag("text_composer_paste_button"),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.Clipboard,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Paste")
                    }

                    if (draftField.text.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { draftField = TextFieldValue("") },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Text("Clear")
                        }
                    }
                }

                Text(
                    text = if (trimmed.isEmpty()) "0 B" else "${trimmed.length} chars · ${formatBytes(byteSize)}",
                    style = SendriftThemeExtras.monoDigitStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            pasteFeedback?.let { feedback ->
                Text(
                    text = feedback,
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (feedback.startsWith("Pasted")) {
                            palette.emeraldGreen
                        } else {
                            palette.signalRed
                        },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = MaterialTheme.shapes.small,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onSend(trimmed) },
                    enabled = trimmed.isNotEmpty(),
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
                            .testTag("text_composer_send_button"),
                ) {
                    Icon(
                        imageVector = SendriftIcons.SendArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Continue")
                }
            }
        }
    }
}
