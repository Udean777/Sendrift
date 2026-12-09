package id.sendrift.com.ui.screens.nearby

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.ui.OsTag
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftThemeExtras

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SendSourceSheet(
    peer: PeerDevice,
    onDismiss: () -> Unit,
    onPickFiles: () -> Unit,
    onPickMedia: () -> Unit,
    onComposeText: () -> Unit,
    onSendClipboard: () -> Unit,
) {
    val palette = SendriftThemeExtras.palette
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Send to ${peer.name}",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Choose what you want to share over local Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                OsTag(os = peer.os)
            }

            Spacer(Modifier.height(4.dp))

            SendOptionRow(
                title = "Photos & Videos",
                subtitle = "Select images or video clips from gallery",
                icon = SendriftIcons.Photo,
                iconContainerColor = palette.cobaltContainer,
                iconTint = palette.onCobaltContainer,
                onClick = onPickMedia,
                modifier = Modifier.testTag("send_option_media"),
            )

            SendOptionRow(
                title = "Files & Documents",
                subtitle = "PDFs, archives, APKs, or any file",
                icon = SendriftIcons.File,
                iconContainerColor = palette.emeraldContainer,
                iconTint = palette.onEmeraldContainer,
                onClick = onPickFiles,
                modifier = Modifier.testTag("send_option_files"),
            )

            SendOptionRow(
                title = "Text or Link",
                subtitle = "Send a note, snippet, or URL directly",
                icon = SendriftIcons.TextNote,
                iconContainerColor = palette.amberContainer,
                iconTint = palette.onAmberContainer,
                onClick = onComposeText,
                modifier = Modifier.testTag("send_option_text"),
            )

            SendOptionRow(
                title = "Clipboard",
                subtitle = "Send copied text, link, or image right away",
                icon = SendriftIcons.Clipboard,
                iconContainerColor = palette.signalRedContainer,
                iconTint = palette.onSignalRedContainer,
                onClick = onSendClipboard,
                modifier = Modifier.testTag("send_option_clipboard"),
            )
        }
    }
}

@Composable
private fun SendOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconContainerColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = palette.tonalSurface,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(iconContainerColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = SendriftIcons.SendArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
