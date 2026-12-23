package id.sendrift.com.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.ui.platform.ClipboardBridge
import id.sendrift.com.ui.theme.SendriftCircleIconButton
import id.sendrift.com.ui.theme.SendriftIcons
import id.sendrift.com.ui.theme.SendriftMessage
import id.sendrift.com.ui.theme.SendriftMessageTone
import id.sendrift.com.ui.theme.SendriftPillButton
import id.sendrift.com.ui.theme.SendriftThemeExtras
import id.sendrift.com.ui.theme.StatusPill
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = SendriftThemeExtras.palette.tonalSurface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 44.dp,
    iconSize: Dp = 18.dp,
    enabled: Boolean = true,
) {
    SendriftCircleIconButton(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        size = size,
        iconSize = iconSize,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
    )
}

@Composable
fun PillActionButton(
    label: String,
    background: Color,
    foreground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    borderColor: Color? = null,
    enabled: Boolean = true,
) {
    SendriftPillButton(
        label = label,
        background = background,
        foreground = foreground,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        borderColor = borderColor,
        enabled = enabled,
    )
}

@Composable
fun StatusBadgePill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    StatusPill(
        label = label,
        containerColor = containerColor,
        contentColor = contentColor,
        modifier = modifier,
        leading = leading,
    )
}

@Composable
fun NavCountBadge(
    count: String,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    Box(
        modifier =
            modifier
                .clip(CircleShape)
                .background(palette.terracotta)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = count,
            style = SendriftThemeExtras.monoDigitStyle,
            fontWeight = FontWeight.SemiBold,
            color = palette.onTerracotta,
        )
    }
}

@Composable
fun <T> rememberTransientState(
    resetValue: T,
    duration: Duration = 1_800.milliseconds,
    key1: Any? = Unit,
): MutableState<T> {
    val state = remember(key1) { mutableStateOf(resetValue) }
    val current = state.value
    LaunchedEffect(current) {
        if (current != resetValue) {
            delay(duration)
            state.value = resetValue
        }
    }
    return state
}

@Composable
fun InlineTextContentCard(
    text: String,
    isLink: Boolean,
    onCopy: () -> Unit,
    onOpenLink: () -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    val palette = SendriftThemeExtras.palette

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.tonalSurface,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SelectionContainer {
                Text(
                    text = text,
                    style =
                        if (isLink) {
                            SendriftThemeExtras.monoDigitStyle.copy(color = palette.onTerracottaContainer)
                        } else {
                            textStyle
                        },
                    maxLines = maxLines,
                    overflow = if (maxLines < Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onCopy,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = SendriftIcons.Copy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }

                if (isLink && isSafeHttpLink(text)) {
                    Button(
                        onClick = onOpenLink,
                        shape = CircleShape,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = palette.terracotta,
                                contentColor = palette.onTerracotta,
                            ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier =
                            Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.ExternalLink,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open link")
                    }
                }
            }
        }
    }
}

fun copyTextWithFeedback(
    clipboard: ClipboardBridge,
    text: String,
    onShowMessage: (SendriftMessage) -> Unit,
    label: String = "Sendrift",
    successMessage: String = "Copied to clipboard",
) {
    if (clipboard.copyText(label, text)) {
        onShowMessage(SendriftMessage(successMessage, SendriftMessageTone.SUCCESS))
    } else {
        onShowMessage(SendriftMessage("Unable to copy to clipboard", SendriftMessageTone.WARNING))
    }
}
