package id.sendrift.com.desktop.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopAlertModal
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.SendriftCard

internal enum class ComposerKind {
    NOTE,
    LINK,
}

@Composable
internal fun TextComposerDialog(
    visible: Boolean,
    kind: ComposerKind,
    peerName: String,
    text: String,
    error: String?,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    DesktopAlertModal(
        visible = visible,
        title = if (kind == ComposerKind.LINK) "Share link" else "Quick note",
        description = "To $peerName",
        confirmLabel = "Review transfer",
        onDismiss = onDismiss,
        onConfirm = onSubmit,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            label = {
                Text(if (kind == ComposerKind.LINK) "Link URL" else "Note text")
            },
            placeholder = {
                Text(if (kind == ComposerKind.LINK) "https://" else "Write a note")
            },
            isError = error != null,
            singleLine = kind == ComposerKind.LINK,
            minLines = if (kind == ComposerKind.LINK) 1 else 3,
            maxLines = if (kind == ComposerKind.LINK) 1 else 6,
            shape = RoundedCornerShape(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            event.key == Key.Enter &&
                            (kind == ComposerKind.LINK || event.isMetaPressed || event.isCtrlPressed)
                        ) {
                            onSubmit()
                            true
                        } else {
                            false
                        }
                    },
        )
        if (error != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(
                    imageVector = DesktopIcons.Warning,
                    contentDescription = null,
                    tint = palette.danger,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.danger,
                )
            }
        }
    }
}

@Composable
internal fun DiscoveryFailureBanner(
    message: String,
    retry: () -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    SendriftCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = palette.dangerContainer,
        borderColor = palette.danger.copy(alpha = 0.35f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = DesktopIcons.Warning,
                contentDescription = null,
                tint = palette.onDangerContainer,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onDangerContainer,
            )
            OutlinedButton(
                onClick = retry,
                shape = CircleShape,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Retry")
            }
        }
    }
}
