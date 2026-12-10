package id.sendrift.com.ui.screens.nearby

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import id.sendrift.com.ui.PillActionButton
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.StatusPill
import id.sendrift.com.ui.rememberTransientState
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

internal enum class ComposerMode {
    NOTE,
    LINK,
}

@Composable
internal fun TextComposerSheet(
    peer: PeerDevice,
    mode: ComposerMode,
    onDismiss: () -> Unit,
    onPasteFromClipboard: suspend () -> String?,
    onSend: (String) -> Unit,
) {
    val palette = SendriftThemeExtras.palette
    val scope = rememberCoroutineScope()
    var draftField by remember { mutableStateOf(TextFieldValue("")) }
    var pasteFeedback by rememberTransientState<String?>(resetValue = null, duration = 2_000.milliseconds)
    var validationError by remember { mutableStateOf<String?>(null) }
    val trimmed = draftField.text.trim()
    val detectedKind = remember(trimmed) { detectTextTransferKind(trimmed) }
    val byteSize = remember(trimmed) { trimmed.encodeToByteArray().size.toLong() }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (mode == ComposerMode.LINK) "Share link" else "Quick note",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "To ${peer.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            AnimatedVisibility(
                visible = trimmed.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                val isLink = detectedKind == TransferItemKind.LINK
                StatusPill(
                    label = if (isLink) "Web link" else "Note",
                    containerColor = if (isLink) palette.terracottaContainer else palette.tonalSurface,
                    contentColor = if (isLink) palette.onTerracottaContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        OutlinedTextField(
            value = draftField,
            onValueChange = {
                draftField = it
                validationError = null
            },
            label = {
                Text(if (mode == ComposerMode.LINK) "Link URL" else "Note text")
            },
            placeholder = {
                Text(
                    if (mode == ComposerMode.LINK) {
                        "https://"
                    } else {
                        "Write a short note or paste a link"
                    },
                )
            },
            isError = validationError != null,
            minLines = if (mode == ComposerMode.LINK) 1 else 4,
            maxLines = if (mode == ComposerMode.LINK) 2 else 8,
            shape = RoundedCornerShape(16.dp),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = palette.terracotta,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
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
                                validationError = null
                                pasteFeedback = "Pasted from clipboard"
                            } else {
                                pasteFeedback = "Clipboard has no text"
                            }
                        }
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier =
                        Modifier
                            .heightIn(min = 48.dp)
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

                AnimatedVisibility(visible = draftField.text.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            draftField = TextFieldValue("")
                            validationError = null
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.heightIn(min = 48.dp),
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

        AnimatedVisibility(
            visible = validationError != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            validationError?.let { errorMsg ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Warning,
                        contentDescription = null,
                        tint = palette.danger,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.danger,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = pasteFeedback != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            pasteFeedback?.let { feedback ->
                val success = feedback.startsWith("Pasted")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (success) SendriftIcons.Check else SendriftIcons.Warning,
                        contentDescription = null,
                        tint = if (success) palette.sage else palette.danger,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (success) palette.sage else palette.danger,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillActionButton(
                label = "Cancel",
                background = palette.tonalSurface,
                foreground = MaterialTheme.colorScheme.onSurface,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            PillActionButton(
                label = "Review transfer",
                background = palette.terracotta,
                foreground = palette.onTerracotta,
                enabled = trimmed.isNotEmpty(),
                onClick = {
                    if (mode == ComposerMode.LINK && detectedKind != TransferItemKind.LINK) {
                        validationError = "Enter a complete URL starting with https:// or http://."
                    } else {
                        onSend(trimmed)
                    }
                },
                modifier = Modifier.weight(1f).testTag("text_composer_send_button"),
            )
        }
    }
}
