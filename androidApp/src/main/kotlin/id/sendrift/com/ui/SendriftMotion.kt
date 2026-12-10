package id.sendrift.com.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object SendriftMotion {
    const val COLOR_MS = 100
    const val SCREEN_MS = 200
    const val DIALOG_ENTER_MS = 220
    const val DIALOG_EXIT_MS = 160
    const val PROGRESS_MS = 150

    fun <T> colorSpec(reducedMotion: Boolean = false) =
        tween<T>(
            durationMillis = if (reducedMotion) 0 else COLOR_MS,
            easing = FastOutSlowInEasing,
        )

    fun <T> progressSpec(reducedMotion: Boolean = false) =
        tween<T>(
            durationMillis = if (reducedMotion) 0 else PROGRESS_MS,
            easing = FastOutSlowInEasing,
        )

    fun dialogEnter(reducedMotion: Boolean): EnterTransition =
        if (reducedMotion) {
            fadeIn(tween(1))
        } else {
            fadeIn(tween(DIALOG_ENTER_MS, easing = FastOutSlowInEasing)) +
                scaleIn(
                    initialScale = 0.96f,
                    animationSpec = tween(DIALOG_ENTER_MS, easing = FastOutSlowInEasing),
                )
        }

    fun dialogExit(reducedMotion: Boolean): ExitTransition =
        if (reducedMotion) {
            fadeOut(tween(1))
        } else {
            fadeOut(tween(DIALOG_EXIT_MS, easing = FastOutSlowInEasing)) +
                scaleOut(
                    targetScale = 0.96f,
                    animationSpec = tween(DIALOG_EXIT_MS, easing = FastOutSlowInEasing),
                )
        }
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

fun Modifier.tactilePress(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
): Modifier =
    composed {
        val reducedMotion = rememberReducedMotion()
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (enabled && pressed && !reducedMotion) pressedScale else 1f,
            animationSpec =
                spring(
                    dampingRatio = 0.8f,
                    stiffness = Spring.StiffnessHigh,
                ),
            label = "tactilePressScale",
        )
        graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }

fun Modifier.focusRing(
    interactionSource: InteractionSource,
    shape: Shape,
    color: Color? = null,
): Modifier =
    composed {
        val focused by interactionSource.collectIsFocusedAsState()
        val ringColor = color ?: MaterialTheme.colorScheme.primary
        if (focused) {
            border(width = 2.dp, color = ringColor, shape = shape)
        } else {
            this
        }
    }

@Composable
fun SendriftToastHost(
    hostState: SnackbarHostState,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val reducedMotion = rememberReducedMotion()

    SnackbarHost(
        hostState = hostState,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = bottomPadding),
    ) { data ->
        AnimatedVisibility(
            visible = true,
            enter =
                if (reducedMotion) {
                    fadeIn(tween(1))
                } else {
                    fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it / 2 }
                },
            exit =
                if (reducedMotion) {
                    fadeOut(tween(1))
                } else {
                    fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 }
                },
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
                            imageVector = SendriftIcons.Warning,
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
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = SendriftIcons.Close,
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
