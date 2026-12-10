package id.sendrift.com.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SendriftLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    monochromeTint: Color? = null,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sx = w / 100f
        val sy = h / 100f

        drawRoundRect(
            color = Color(0xFF1A201E),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(24f * sx, 24f * sy),
        )

        val topColor = monochromeTint ?: Color(0xFFBD4120)
        val bottomColor = monochromeTint ?: Color(0xFF236246)
        val bridgeColor = monochromeTint ?: Color(0xFF183D2E)
        val arrowColor = Color(0xFFFEFBF5)

        drawRoundRect(
            color = topColor,
            topLeft = Offset(18f * sx, 16f * sy),
            size = Size(64f * sx, 32f * sy),
            cornerRadius = CornerRadius(16f * sx, 16f * sy),
        )
        drawRoundRect(
            color = bottomColor,
            topLeft = Offset(18f * sx, 52f * sy),
            size = Size(64f * sx, 32f * sy),
            cornerRadius = CornerRadius(16f * sx, 16f * sy),
        )
        drawRect(
            color = bridgeColor,
            topLeft = Offset(27f * sx, 42f * sy),
            size = Size(46f * sx, 16f * sy),
        )

        val topArrow =
            Path().apply {
                moveTo(28f * sx, 50f * sy)
                cubicTo(28f * sx, 39.5f * sy, 35.5f * sx, 34f * sy, 46f * sx, 34f * sy)
                lineTo(60f * sx, 34f * sy)
                lineTo(60f * sx, 28.5f * sy)
                lineTo(72f * sx, 38.5f * sy)
                lineTo(60f * sx, 48.5f * sy)
                lineTo(60f * sx, 42.5f * sy)
                lineTo(45.5f * sx, 42.5f * sy)
                cubicTo(40f * sx, 42.5f * sy, 36.5f * sx, 45.5f * sy, 35f * sx, 50f * sy)
                close()
            }
        drawPath(topArrow, color = arrowColor)

        val bottomArrow =
            Path().apply {
                moveTo(72f * sx, 50f * sy)
                cubicTo(72f * sx, 60.5f * sy, 64.5f * sx, 66f * sy, 54f * sx, 66f * sy)
                lineTo(40f * sx, 66f * sy)
                lineTo(40f * sx, 71.5f * sy)
                lineTo(28f * sx, 61.5f * sy)
                lineTo(40f * sx, 51.5f * sy)
                lineTo(40f * sx, 57.5f * sy)
                lineTo(54.5f * sx, 57.5f * sy)
                cubicTo(60f * sx, 57.5f * sy, 63.5f * sx, 54.5f * sy, 65f * sx, 50f * sy)
                close()
            }
        drawPath(bottomArrow, color = arrowColor)
    }
}

@Composable
fun SendriftCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = SendriftThemeExtras.palette.border,
    cornerRadius: Dp = 20.dp,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(cornerRadius),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun StatusPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val reducedMotion = rememberReducedMotion()
    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "statusPillBg",
    )
    val animatedContent by animateColorAsState(
        targetValue = contentColor,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "statusPillFg",
    )
    Row(
        modifier =
            modifier
                .clip(CircleShape)
                .background(animatedContainer)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        leading?.invoke()
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = animatedContent,
            maxLines = 1,
        )
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 44.dp,
    iconSize: Dp = 18.dp,
    enabled: Boolean = true,
) {
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "circleBtnBg",
    )
    Surface(
        modifier =
            modifier
                .size(size)
                .tactilePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.94f)
                .focusRing(interactionSource = interactionSource, shape = CircleShape)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = CircleShape,
        color = animatedContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) contentColor else contentColor.copy(alpha = 0.45f),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun PillActionButton(
    label: String,
    background: Color,
    foreground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val alpha = if (enabled) 1f else 0.5f
    val animatedBg by animateColorAsState(
        targetValue = background.copy(alpha = alpha),
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "pillBtnBg",
    )
    Row(
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .tactilePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.97f)
                .focusRing(interactionSource = interactionSource, shape = CircleShape)
                .clip(CircleShape)
                .background(animatedBg)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = foreground.copy(alpha = alpha),
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = foreground.copy(alpha = alpha),
            maxLines = 1,
        )
    }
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
    val copiedState = rememberTransientState(resetValue = false, duration = 1_800.milliseconds, key1 = text)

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
                    onClick = {
                        copiedState.value = true
                        onCopy()
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                ) {
                    AnimatedContent(
                        targetState = copiedState.value,
                        transitionSpec = {
                            fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                        },
                        label = "copyButtonContent",
                    ) { copied ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (copied) SendriftIcons.Check else SendriftIcons.Copy,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(if (copied) "Copied" else "Copy")
                        }
                    }
                }

                if (isLink) {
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
