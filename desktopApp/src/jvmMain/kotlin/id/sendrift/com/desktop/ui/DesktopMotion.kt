package id.sendrift.com.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

object DesktopMotion {
    const val COLOR_MS = 100
    const val SCREEN_MS = 200
    const val DIALOG_ENTER_MS = 220
    const val PROGRESS_MS = 150

    fun <T> colorSpec() = tween<T>(durationMillis = COLOR_MS, easing = FastOutSlowInEasing)

    fun <T> progressSpec() = tween<T>(durationMillis = PROGRESS_MS, easing = FastOutSlowInEasing)
}

fun Modifier.desktopInteractive(
    interactionSource: InteractionSource,
    shape: Shape,
    enabled: Boolean = true,
    pressedScale: Float = 0.98f,
    focusColor: Color? = null,
): Modifier =
    composed {
        val pressed by interactionSource.collectIsPressedAsState()
        val focused by interactionSource.collectIsFocusedAsState()
        val scale by animateFloatAsState(
            targetValue = if (enabled && pressed) pressedScale else 1f,
            animationSpec =
                spring(
                    dampingRatio = 0.8f,
                    stiffness = Spring.StiffnessHigh,
                ),
            label = "desktopPressScale",
        )
        val ringColor = focusColor ?: MaterialTheme.colorScheme.primary
        this
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.then(
                if (focused) {
                    Modifier.border(width = 2.dp, color = ringColor, shape = shape)
                } else {
                    Modifier
                },
            )
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DesktopTooltip(
    text: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    TooltipArea(
        tooltip = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.inverseSurface,
                contentColor = palette.onInverseSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                shadowElevation = 4.dp,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.onInverseSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        },
        delayMillis = 450,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp)),
        modifier = modifier,
        content = content,
    )
}

@Composable
fun DesktopToastHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    SnackbarHost(
        hostState = hostState,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp),
    ) { data ->
        AnimatedVisibility(
            visible = true,
            enter =
                fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.terracottaContainer,
                    contentColor = palette.onTerracottaContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shadowElevation = 4.dp,
                    modifier = Modifier.widthIn(max = 480.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = DesktopIcons.Warning,
                            contentDescription = null,
                            tint = palette.onTerracottaContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onTerracottaContainer,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(
                            onClick = { data.dismiss() },
                            modifier = Modifier.size(36.dp).pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                imageVector = DesktopIcons.Close,
                                contentDescription = "Dismiss message",
                                tint = palette.onTerracottaContainer,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
