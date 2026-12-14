package id.sendrift.com.desktop.ui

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

enum class DesktopToastTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

@Immutable
data class DesktopToastData(
    val id: Long,
    val message: String,
    val tone: DesktopToastTone = DesktopToastTone.INFO,
)

@Stable
class DesktopToastController {
    private var nextId by mutableLongStateOf(0L)
    var currentToast by mutableStateOf<DesktopToastData?>(null)
        private set

    fun show(
        message: String,
        tone: DesktopToastTone = DesktopToastTone.INFO,
    ) {
        nextId += 1L
        currentToast = DesktopToastData(id = nextId, message = message, tone = tone)
    }

    fun dismiss() {
        currentToast = null
    }
}

@Composable
fun rememberDesktopToastController(): DesktopToastController = remember { DesktopToastController() }

@Composable
fun DesktopToastOverlay(
    controller: DesktopToastController,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val toast = controller.currentToast
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()

    LaunchedEffect(toast?.id, hovered) {
        if (toast != null && !hovered) {
            delay(4_000L)
            if (controller.currentToast?.id == toast.id) {
                controller.dismiss()
            }
        }
    }

    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = toast != null,
            enter =
                fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
        ) {
            if (toast != null) {
                val (containerColor, contentColor, icon) =
                    when (toast.tone) {
                        DesktopToastTone.INFO ->
                            Triple(
                                palette.terracottaContainer,
                                palette.onTerracottaContainer,
                                DesktopIcons.Broadcast,
                            )

                        DesktopToastTone.SUCCESS ->
                            Triple(
                                palette.sageContainer,
                                palette.onSageContainer,
                                DesktopIcons.CheckCircle,
                            )

                        DesktopToastTone.WARNING ->
                            Triple(
                                palette.amberContainer,
                                palette.onAmberContainer,
                                DesktopIcons.Warning,
                            )

                        DesktopToastTone.ERROR ->
                            Triple(
                                palette.dangerContainer,
                                palette.onDangerContainer,
                                DesktopIcons.Warning,
                            )
                    }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = containerColor,
                    contentColor = contentColor,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shadowElevation = 6.dp,
                    modifier =
                        Modifier
                            .widthIn(max = 480.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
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
                            modifier = Modifier.size(36.dp).pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                imageVector = DesktopIcons.Close,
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
fun DesktopModalOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    dismissible: Boolean = true,
    maxWidth: androidx.compose.ui.unit.Dp = 440.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val focusRequester = remember { FocusRequester() }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .focusProperties {
                    onExit = {
                        if (visible && requestedFocusDirection in listOf(FocusDirection.Next, FocusDirection.Previous)) {
                            cancelFocusChange()
                        }
                    }
                }.focusGroup()
                .onPreviewKeyEvent { event ->
                    if (visible && dismissible && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(160)),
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
                fadeIn(tween(DesktopMotion.DIALOG_ENTER_MS, easing = FastOutSlowInEasing)) +
                    scaleIn(
                        initialScale = 0.95f,
                        animationSpec = tween(DesktopMotion.DIALOG_ENTER_MS, easing = FastOutSlowInEasing),
                    ),
            exit =
                fadeOut(tween(160)) +
                    scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(160),
                    ),
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
        ) {
            LaunchedEffect(visible) {
                if (visible) focusRequester.requestFocus()
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, DesktopThemeExtras.palette.border),
                shadowElevation = 12.dp,
                modifier =
                    Modifier
                        .widthIn(min = 340.dp, max = maxWidth)
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .focusable()
                        .pointerInput(Unit) { detectTapGestures { } },
            ) {
                Column(content = content)
            }
        }
    }
}

@Composable
fun DesktopAlertModal(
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
    val palette = DesktopThemeExtras.palette
    DesktopModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        dismissible = true,
        maxWidth = 420.dp,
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
                    icon = DesktopIcons.Close,
                    contentDescription = "Close dialog",
                    size = 36.dp,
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
                DesktopModalButton(
                    label = cancelLabel,
                    background = palette.inset,
                    foreground = MaterialTheme.colorScheme.onSurface,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                DesktopModalButton(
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

@Composable
fun DesktopModalButton(
    label: String,
    background: Color,
    foreground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg = if (hovered) background.copy(alpha = 0.88f) else background
    Row(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .desktopInteractive(interactionSource, CircleShape, pressedScale = 0.97f)
                .clip(CircleShape)
                .background(bg)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = foreground,
            maxLines = 1,
        )
    }
}
