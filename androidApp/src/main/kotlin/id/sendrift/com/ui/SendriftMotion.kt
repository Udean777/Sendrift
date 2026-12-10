package id.sendrift.com.ui

import android.provider.Settings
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
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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
