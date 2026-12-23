package id.sendrift.com.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.ui.platform.LocalPlatformBridges

enum class SendriftMessageTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

@Immutable
data class SendriftMessage(
    override val message: String,
    val tone: SendriftMessageTone = SendriftMessageTone.INFO,
) : SnackbarVisuals {
    override val actionLabel: String? get() = null
    override val withDismissAction: Boolean get() = true
    override val duration: SnackbarDuration
        get() =
            when (tone) {
                SendriftMessageTone.INFO, SendriftMessageTone.SUCCESS -> SnackbarDuration.Short
                SendriftMessageTone.WARNING, SendriftMessageTone.ERROR -> SnackbarDuration.Long
            }
}

@Composable
fun SendriftSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val reducedMotion = rememberReducedMotion()
    SnackbarHost(hostState = hostState, modifier = modifier.fillMaxWidth()) { data ->
        val (accentColor, icon) =
            when ((data.visuals as? SendriftMessage)?.tone ?: SendriftMessageTone.INFO) {
                SendriftMessageTone.INFO -> MaterialTheme.colorScheme.primary to SendriftIcons.Radar
                SendriftMessageTone.SUCCESS -> palette.sage to SendriftIcons.CheckCircle
                SendriftMessageTone.WARNING -> palette.amber to SendriftIcons.Warning
                SendriftMessageTone.ERROR -> palette.danger to SendriftIcons.Warning
            }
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
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier.widthIn(max = 480.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(
                            onClick = data::dismiss,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                imageVector = SendriftIcons.Close,
                                contentDescription = "Dismiss message",
                            )
                        }
                    }
                }
            }
        }
    }
}

val LocalTransferPromptVisible = compositionLocalOf { false }

@Composable
fun SendriftModalOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    dismissible: Boolean = true,
    maxWidth: Dp = 440.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val focusRequester = remember { FocusRequester() }
    LocalPlatformBridges.current.backNavigation.HandleBack(enabled = visible) {
        if (dismissible) onDismiss()
    }

    BoxWithConstraints(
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
        val dialogOuterPadding = if (this.maxWidth >= 600.dp) 20.dp else 16.dp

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
            enter = SendriftMotion.dialogEnter(reducedMotion),
            exit = SendriftMotion.dialogExit(reducedMotion),
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .systemBarsPadding()
                    .imePadding()
                    .padding(dialogOuterPadding),
        ) {
            LaunchedEffect(visible) {
                if (visible) focusRequester.requestFocus()
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, SendriftThemeExtras.palette.border),
                shadowElevation = 12.dp,
                modifier =
                    Modifier
                        .widthIn(max = maxWidth)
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
    SendriftModalOverlay(
        visible = true,
        onDismiss = onDismiss,
        dismissible = true,
        maxWidth = 440.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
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
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                SendriftCircleIconButton(
                    icon = SendriftIcons.Close,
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
            SendriftPillButton(
                label = confirmLabel,
                background = if (destructive) palette.danger else palette.terracotta,
                foreground = if (destructive) palette.onDanger else palette.onTerracotta,
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth(),
            )
            SendriftPillButton(
                label = cancelLabel,
                background = palette.tonalSurface,
                foreground = MaterialTheme.colorScheme.onSurface,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                borderColor = palette.controlBorder,
            )
        }
    }
}
