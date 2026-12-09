package id.sendrift.com.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.presentation.displayLabel
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SendriftPanel(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = SendriftThemeExtras.palette.border,
    cornerRadius: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(cornerRadius),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(content = content)
    }
}

@Composable
fun StatusTag(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun OsTag(
    os: DeviceOS,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val (bg, fg) =
        when (os) {
            DeviceOS.ANDROID -> palette.emeraldContainer to palette.onEmeraldContainer
            DeviceOS.IOS, DeviceOS.MACOS -> palette.cobaltContainer to palette.onCobaltContainer
            DeviceOS.WINDOWS, DeviceOS.LINUX -> palette.amberContainer to palette.onAmberContainer
        }
    StatusTag(
        label = os.displayLabel().uppercase(),
        containerColor = bg,
        contentColor = fg,
        modifier = modifier,
    )
}

@Composable
fun BeaconDot(
    isActive: Boolean,
    activeColor: Color,
    idleColor: Color,
    modifier: Modifier = Modifier,
) {
    val animatedAlpha =
        if (isActive) {
            val transition = rememberInfiniteTransition(label = "beacon_dot")
            transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 850),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "beacon_alpha",
            )
        } else {
            null
        }

    Box(
        modifier = modifier.size(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (animatedAlpha != null) {
            Box(
                modifier =
                    Modifier
                        .size(14.dp)
                        .graphicsLayer { alpha = animatedAlpha.value * 0.35f }
                        .clip(CircleShape)
                        .background(activeColor),
            )
        }
        Box(
            modifier =
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isActive) activeColor else idleColor),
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
    val copiedState = rememberTransientState(resetValue = false, duration = 1_800.milliseconds, key1 = text)

    Surface(
        shape = RoundedCornerShape(10.dp),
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
                            SendriftThemeExtras.monoDigitStyle.copy(color = palette.cobaltBlue)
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
                    onClick = {
                        copiedState.value = true
                        onCopy()
                    },
                    shape = MaterialTheme.shapes.small,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(40.dp),
                ) {
                    Icon(
                        imageVector = if (copiedState.value) SendriftIcons.Check else SendriftIcons.Copy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (copiedState.value) "Copied" else "Copy")
                }

                if (isLink) {
                    Button(
                        onClick = onOpenLink,
                        shape = MaterialTheme.shapes.small,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = palette.cobaltBlue,
                                contentColor = palette.onCobaltBlue,
                            ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(40.dp),
                    ) {
                        Icon(
                            imageVector = SendriftIcons.ExternalLink,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open Link")
                    }
                }
            }
        }
    }
}
