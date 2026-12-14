package id.sendrift.com.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt

@Composable
fun SendriftModalOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    dismissible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reducedMotion = rememberReducedMotion()

    BackHandler(enabled = visible) {
        if (dismissible) {
            onDismiss()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val dialogOuterPadding = if (maxWidth >= 600.dp) 20.dp else 16.dp

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(if (reducedMotion) 1 else 200)),
            exit = fadeOut(tween(if (reducedMotion) 1 else 160)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1F2421).copy(alpha = 0.44f))
                        .pointerInput(dismissible) {
                            detectTapGestures {
                                if (dismissible) onDismiss()
                            }
                        },
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter =
                if (reducedMotion) {
                    fadeIn(tween(1))
                } else {
                    fadeIn(tween(SendriftMotion.DIALOG_ENTER_MS, easing = FastOutSlowInEasing)) +
                        scaleIn(
                            initialScale = 0.95f,
                            animationSpec = tween(SendriftMotion.DIALOG_ENTER_MS, easing = FastOutSlowInEasing),
                        )
                },
            exit =
                if (reducedMotion) {
                    fadeOut(tween(1))
                } else {
                    fadeOut(tween(SendriftMotion.DIALOG_EXIT_MS)) +
                        scaleOut(
                            targetScale = 0.96f,
                            animationSpec = tween(SendriftMotion.DIALOG_EXIT_MS),
                        )
                },
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .systemBarsPadding()
                    .imePadding()
                    .padding(dialogOuterPadding),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, SendriftThemeExtras.palette.border),
                shadowElevation = 12.dp,
                modifier =
                    Modifier
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .pointerInput(Unit) { detectTapGestures { } },
            ) {
                Column(content = content)
            }
        }
    }
}

// A native dialog window would otherwise cover the root transfer prompt.
internal val LocalTransferPromptVisible = compositionLocalOf { false }

@Composable
fun SendriftAlertModal(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    cancelLabel: String = "Cancel",
    destructive: Boolean = false,
    description: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (!visible || LocalTransferPromptVisible.current) return
    val palette = SendriftThemeExtras.palette
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                if (description != null) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                content?.invoke(this)
                PillActionButton(
                    label = confirmLabel,
                    background = if (destructive) palette.danger else palette.terracotta,
                    foreground = if (destructive) palette.onDanger else palette.onTerracotta,
                    onClick = onConfirm,
                    modifier = Modifier.fillMaxWidth(),
                )
                PillActionButton(
                    label = cancelLabel,
                    background = palette.tonalSurface,
                    foreground = MaterialTheme.colorScheme.onSurface,
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
