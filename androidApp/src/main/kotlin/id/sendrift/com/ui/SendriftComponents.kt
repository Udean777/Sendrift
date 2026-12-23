package id.sendrift.com.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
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
        val outlineColor = monochromeTint ?: Color(0xFF1A1238)
        val mintColor = monochromeTint ?: Color(0xFF64F7DE)
        val lavenderColor = monochromeTint ?: Color(0xFFA68BFF)

        val bgBrush =
            if (monochromeTint != null) {
                Brush.verticalGradient(listOf(monochromeTint.copy(alpha = 0.16f), monochromeTint.copy(alpha = 0.28f)))
            } else {
                Brush.verticalGradient(
                    0f to Color(0xFF6044E5),
                    0.58f to Color(0xFF302085),
                    1f to Color(0xFF171338),
                )
            }

        drawRoundRect(
            brush = bgBrush,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(23f * sx, 23f * sy),
        )
        drawRoundRect(
            color = Color(0x47DDD2FF),
            topLeft = Offset(1.25f * sx, 1.25f * sy),
            size = Size(97.5f * sx, 97.5f * sy),
            cornerRadius = CornerRadius(21.75f * sx, 21.75f * sy),
            style = Stroke(width = 2.4f * sx),
        )

        // Pulse arcs
        drawArc(
            color = mintColor,
            startAngle = 142f,
            sweepAngle = 76f,
            useCenter = false,
            topLeft = Offset(12f * sx, 13f * sy),
            size = Size(76f * sx, 76f * sy),
            style = Stroke(width = 3.0f * sx, cap = StrokeCap.Round),
        )
        drawArc(
            color = mintColor,
            startAngle = -38f,
            sweepAngle = 76f,
            useCenter = false,
            topLeft = Offset(12f * sx, 13f * sy),
            size = Size(76f * sx, 76f * sy),
            style = Stroke(width = 3.0f * sx, cap = StrokeCap.Round),
        )
        drawArc(
            color = lavenderColor,
            startAngle = 144f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(19f * sx, 20f * sy),
            size = Size(62f * sx, 62f * sy),
            style = Stroke(width = 2.6f * sx, cap = StrokeCap.Round),
        )
        drawArc(
            color = lavenderColor,
            startAngle = -36f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(19f * sx, 20f * sy),
            size = Size(62f * sx, 62f * sy),
            style = Stroke(width = 2.6f * sx, cap = StrokeCap.Round),
        )

        // Antenna
        drawLine(
            color = outlineColor,
            start = Offset(50f * sx, 22f * sy),
            end = Offset(50f * sx, 33f * sy),
            strokeWidth = 3.8f * sx,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = mintColor,
            radius = 4.4f * sx,
            center = Offset(50f * sx, 19.5f * sy),
        )
        drawCircle(
            color = outlineColor,
            radius = 4.4f * sx,
            center = Offset(50f * sx, 19.5f * sy),
            style = Stroke(width = 2.0f * sx),
        )

        // Ear pods
        val earFill = monochromeTint?.copy(alpha = 0.25f) ?: Color(0xFFE6E0FF)
        drawRoundRect(
            color = earFill,
            topLeft = Offset(23f * sx, 48.5f * sy),
            size = Size(7.2f * sx, 14.5f * sy),
            cornerRadius = CornerRadius(3.6f * sx, 3.6f * sy),
        )
        drawRoundRect(
            color = outlineColor,
            topLeft = Offset(23f * sx, 48.5f * sy),
            size = Size(7.2f * sx, 14.5f * sy),
            cornerRadius = CornerRadius(3.6f * sx, 3.6f * sy),
            style = Stroke(width = 2.2f * sx),
        )
        drawRoundRect(
            color = earFill,
            topLeft = Offset(69.8f * sx, 48.5f * sy),
            size = Size(7.2f * sx, 14.5f * sy),
            cornerRadius = CornerRadius(3.6f * sx, 3.6f * sy),
        )
        drawRoundRect(
            color = outlineColor,
            topLeft = Offset(69.8f * sx, 48.5f * sy),
            size = Size(7.2f * sx, 14.5f * sy),
            cornerRadius = CornerRadius(3.6f * sx, 3.6f * sy),
            style = Stroke(width = 2.2f * sx),
        )

        // Helmet shell
        val helmetBrush =
            if (monochromeTint != null) {
                Brush.verticalGradient(listOf(Color.White, Color.White))
            } else {
                Brush.verticalGradient(
                    0f to Color(0xFFFFFFFF),
                    0.68f to Color(0xFFE4DEFF),
                    1f to Color(0xFFC0B5F2),
                    startY = 32f * sy,
                    endY = 79f * sy,
                )
            }
        drawOval(
            brush = helmetBrush,
            topLeft = Offset(26.5f * sx, 33f * sy),
            size = Size(47f * sx, 45f * sy),
        )
        drawOval(
            color = outlineColor,
            topLeft = Offset(26.5f * sx, 33f * sy),
            size = Size(47f * sx, 45f * sy),
            style = Stroke(width = 2.6f * sx),
        )

        // Visor
        val visorBrush =
            if (monochromeTint != null) {
                Brush.linearGradient(listOf(monochromeTint.copy(alpha = 0.22f), monochromeTint.copy(alpha = 0.36f)))
            } else {
                Brush.linearGradient(
                    0f to Color(0xFF359A9B),
                    0.48f to Color(0xFF1D3354),
                    1f to Color(0xFF281852),
                    start = Offset(34f * sx, 40f * sy),
                    end = Offset(66f * sx, 70f * sy),
                )
            }
        drawRoundRect(
            brush = visorBrush,
            topLeft = Offset(31.5f * sx, 40.5f * sy),
            size = Size(37f * sx, 29.5f * sy),
            cornerRadius = CornerRadius(14.5f * sx, 14.5f * sy),
        )
        drawRoundRect(
            color = outlineColor,
            topLeft = Offset(31.5f * sx, 40.5f * sy),
            size = Size(37f * sx, 29.5f * sy),
            cornerRadius = CornerRadius(14.5f * sx, 14.5f * sy),
            style = Stroke(width = 2.4f * sx),
        )

        // Visor gloss
        val glossPath =
            Path().apply {
                moveTo(35.8f * sx, 52.8f * sy)
                cubicTo(36f * sx, 46.2f * sy, 39.8f * sx, 43.7f * sy, 44.2f * sx, 43.3f * sy)
            }
        drawPath(
            path = glossPath,
            color = Color(0xB8D8FFFA),
            style = Stroke(width = 2.5f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Neon eyes & smile
        drawOval(
            color = mintColor,
            topLeft = Offset(39.3f * sx, 51.3f * sy),
            size = Size(5.4f * sx, 7.4f * sy),
        )
        drawOval(
            color = mintColor,
            topLeft = Offset(55.3f * sx, 51.3f * sy),
            size = Size(5.4f * sx, 7.4f * sy),
        )
        val smilePath =
            Path().apply {
                moveTo(45.2f * sx, 61.6f * sy)
                cubicTo(46.8f * sx, 65.4f * sy, 53.2f * sx, 65.4f * sy, 54.8f * sx, 61.6f * sy)
                cubicTo(51.8f * sx, 62.6f * sy, 48.2f * sx, 62.6f * sy, 45.2f * sx, 61.6f * sy)
                close()
            }
        drawPath(smilePath, color = mintColor)
    }
}

@Composable
fun SendriftCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = SendriftThemeExtras.palette.border,
    cornerRadius: Dp = 12.dp,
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
                .clip(RoundedCornerShape(8.dp))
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
    borderColor: Color? = null,
    enabled: Boolean = true,
) {
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val alpha = if (enabled) 1f else 0.56f
    val animatedBg by animateColorAsState(
        targetValue = background.copy(alpha = alpha),
        animationSpec = SendriftMotion.colorSpec(reducedMotion),
        label = "pillBtnBg",
    )
    Surface(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .tactilePress(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.97f)
                .focusRing(interactionSource = interactionSource, shape = RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = RoundedCornerShape(28.dp),
        color = animatedBg,
        border = borderColor?.let { BorderStroke(1.dp, it.copy(alpha = alpha)) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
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
                overflow = TextOverflow.Ellipsis,
            )
        }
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
