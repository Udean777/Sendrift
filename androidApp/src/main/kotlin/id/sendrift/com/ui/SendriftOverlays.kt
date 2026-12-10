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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class SendriftToastTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

@Immutable
data class SendriftToastData(
    val id: Long,
    val message: String,
    val tone: SendriftToastTone = SendriftToastTone.INFO,
)

@Stable
class SendriftToastController {
    private var nextId by mutableLongStateOf(0L)
    var currentToast by mutableStateOf<SendriftToastData?>(null)
        private set

    fun show(
        message: String,
        tone: SendriftToastTone = SendriftToastTone.INFO,
    ) {
        nextId += 1L
        currentToast = SendriftToastData(id = nextId, message = message, tone = tone)
    }

    fun dismiss() {
        currentToast = null
    }
}

@Composable
fun rememberSendriftToastController(): SendriftToastController = remember { SendriftToastController() }

@Composable
fun SendriftToastOverlay(
    controller: SendriftToastController,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val reducedMotion = rememberReducedMotion()
    val toast = controller.currentToast

    LaunchedEffect(toast?.id) {
        if (toast != null) {
            delay(4_000L)
            if (controller.currentToast?.id == toast.id) {
                controller.dismiss()
            }
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = bottomPadding),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = toast != null,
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
            if (toast != null) {
                val (containerColor, contentColor, icon) =
                    when (toast.tone) {
                        SendriftToastTone.INFO ->
                            Triple(
                                palette.terracottaContainer,
                                palette.onTerracottaContainer,
                                SendriftIcons.Radar,
                            )

                        SendriftToastTone.SUCCESS ->
                            Triple(
                                palette.sageContainer,
                                palette.onSageContainer,
                                SendriftIcons.CheckCircle,
                            )

                        SendriftToastTone.WARNING ->
                            Triple(
                                palette.amberContainer,
                                palette.onAmberContainer,
                                SendriftIcons.Warning,
                            )

                        SendriftToastTone.ERROR ->
                            Triple(
                                palette.dangerContainer,
                                palette.onDangerContainer,
                                SendriftIcons.Warning,
                            )
                    }
                var dragOffsetY by remember(toast.id) { mutableFloatStateOf(0f) }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = containerColor,
                    contentColor = contentColor,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shadowElevation = 6.dp,
                    modifier =
                        Modifier
                            .widthIn(max = 480.dp)
                            .offset { IntOffset(0, dragOffsetY.roundToInt().coerceAtLeast(0)) }
                            .draggable(
                                orientation = Orientation.Vertical,
                                state =
                                    rememberDraggableState { delta ->
                                        dragOffsetY = (dragOffsetY + delta).coerceAtLeast(0f)
                                    },
                                onDragStopped = {
                                    if (dragOffsetY > 48f) {
                                        controller.dismiss()
                                    } else {
                                        dragOffsetY = 0f
                                    }
                                },
                            ).semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = toast.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(
                            onClick = { controller.dismiss() },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = SendriftIcons.Close,
                                contentDescription = "Dismiss message",
                                tint = contentColor,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SendriftModalOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    dismissible: Boolean = true,
    forceDialog: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reducedMotion = rememberReducedMotion()

    BackHandler(enabled = visible) {
        if (dismissible) {
            onDismiss()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useDialog = forceDialog || maxWidth >= 600.dp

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

        if (useDialog) {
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
                modifier = Modifier.align(Alignment.Center).padding(20.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, SendriftThemeExtras.palette.border),
                    shadowElevation = 12.dp,
                    modifier =
                        Modifier
                            .widthIn(min = 320.dp, max = 440.dp)
                            .fillMaxWidth()
                            .imePadding()
                            .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Column(content = content)
                }
            }
        } else {
            var sheetDragOffsetY by remember(visible) { mutableFloatStateOf(0f) }

            AnimatedVisibility(
                visible = visible,
                enter =
                    if (reducedMotion) {
                        fadeIn(tween(1))
                    } else {
                        fadeIn(tween(SendriftMotion.DIALOG_ENTER_MS)) +
                            slideInVertically(tween(SendriftMotion.DIALOG_ENTER_MS, easing = FastOutSlowInEasing)) { it }
                    },
                exit =
                    if (reducedMotion) {
                        fadeOut(tween(1))
                    } else {
                        fadeOut(tween(SendriftMotion.DIALOG_EXIT_MS)) +
                            slideOutVertically(tween(SendriftMotion.DIALOG_EXIT_MS, easing = FastOutSlowInEasing)) { it }
                    },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, SendriftThemeExtras.palette.border),
                    shadowElevation = 12.dp,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, sheetDragOffsetY.roundToInt().coerceAtLeast(0)) }
                            .draggable(
                                orientation = Orientation.Vertical,
                                enabled = dismissible,
                                state =
                                    rememberDraggableState { delta ->
                                        sheetDragOffsetY = (sheetDragOffsetY + delta).coerceAtLeast(0f)
                                    },
                                onDragStopped = {
                                    if (sheetDragOffsetY > 120f) {
                                        onDismiss()
                                    } else {
                                        sheetDragOffsetY = 0f
                                    }
                                },
                            ).imePadding()
                            .navigationBarsPadding()
                            .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .width(36.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            )
                        }
                        content()
                    }
                }
            }
        }
    }
}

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
    val palette = SendriftThemeExtras.palette
    SendriftModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        dismissible = true,
        forceDialog = true,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                CircleIconButton(
                    icon = SendriftIcons.Close,
                    contentDescription = "Close dialog",
                    size = 40.dp,
                    onClick = onDismiss,
                )
            }
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content?.invoke(this)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillActionButton(
                    label = cancelLabel,
                    background = palette.tonalSurface,
                    foreground = MaterialTheme.colorScheme.onSurface,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                PillActionButton(
                    label = confirmLabel,
                    background = if (destructive) palette.dangerContainer else palette.terracotta,
                    foreground = if (destructive) palette.onDangerContainer else palette.onTerracotta,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
