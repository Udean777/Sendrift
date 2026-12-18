package id.sendrift.com.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SchibstedGroteskFontFamily =
    FontFamily(
        Font(resource = "fonts/schibsted_grotesk_variable.ttf", weight = FontWeight.Normal),
        Font(resource = "fonts/schibsted_grotesk_variable.ttf", weight = FontWeight.Medium),
        Font(resource = "fonts/schibsted_grotesk_variable.ttf", weight = FontWeight.SemiBold),
        Font(resource = "fonts/schibsted_grotesk_variable.ttf", weight = FontWeight.Bold),
        Font(resource = "fonts/schibsted_grotesk_variable.ttf", weight = FontWeight.ExtraBold),
    )

private val FragmentMonoFontFamily =
    FontFamily(
        Font(resource = "fonts/fragment_mono_regular.ttf", weight = FontWeight.Normal),
        Font(resource = "fonts/fragment_mono_regular.ttf", weight = FontWeight.Medium),
        Font(resource = "fonts/fragment_mono_regular.ttf", weight = FontWeight.Bold),
    )

@Immutable
internal data class SendriftDesktopPalette(
    val border: Color,
    val controlBorder: Color,
    val inset: Color,
    val insetHover: Color,
    val insetHigh: Color,
    val inverseSurface: Color,
    val onInverseSurface: Color,
    val inverseAccent: Color,
    val terracotta: Color,
    val onTerracotta: Color,
    val terracottaContainer: Color,
    val onTerracottaContainer: Color,
    val sage: Color,
    val onSage: Color,
    val sageContainer: Color,
    val onSageContainer: Color,
    val danger: Color,
    val onDanger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val amber: Color,
    val amberContainer: Color,
    val onAmberContainer: Color,
)

private val LightExtendedPalette =
    SendriftDesktopPalette(
        border = Color(0xFFD6D5E1),
        controlBorder = Color(0xFF606A8A),
        inset = Color(0xFFEEF0FB),
        insetHover = Color(0xFFE3E7F7),
        insetHigh = Color(0xFFD8DEF2),
        inverseSurface = Color(0xFF191833),
        onInverseSurface = Color(0xFFF6F6EE),
        inverseAccent = Color(0xFF76F7DB),
        terracotta = Color(0xFF5036CA),
        onTerracotta = Color(0xFFFFFFFF),
        terracottaContainer = Color(0xFFE5E7FF),
        onTerracottaContainer = Color(0xFF30278C),
        sage = Color(0xFF006B56),
        onSage = Color(0xFFFFFFFF),
        sageContainer = Color(0xFFD5F8ED),
        onSageContainer = Color(0xFF006B56),
        danger = Color(0xFFB91C1C),
        onDanger = Color(0xFFFFFFFF),
        dangerContainer = Color(0xFFFFF1F2),
        onDangerContainer = Color(0xFFB91C1C),
        amber = Color(0xFFB45309),
        amberContainer = Color(0xFFFEF3C7),
        onAmberContainer = Color(0xFF78350F),
    )

private val DarkExtendedPalette =
    SendriftDesktopPalette(
        border = Color(0x29BAC6EC),
        controlBorder = Color(0xFF6E7CA6),
        inset = Color(0xFF262443),
        insetHover = Color(0xFF222B4A),
        insetHigh = Color(0xFF2A355A),
        inverseSurface = Color(0xFFF5F7FF),
        onInverseSurface = Color(0xFF101023),
        inverseAccent = Color(0xFF76F7DB),
        terracotta = Color(0xFF76F7DB),
        onTerracotta = Color(0xFF101023),
        terracottaContainer = Color(0x29A194FF),
        onTerracottaContainer = Color(0xFFDDD9FF),
        sage = Color(0xFF55E5BB),
        onSage = Color(0xFF101023),
        sageContainer = Color(0x2955E5BB),
        onSageContainer = Color(0xFF83F4D1),
        danger = Color(0xFFFCA5A5),
        onDanger = Color(0xFF450A0A),
        dangerContainer = Color(0xFF331B26),
        onDangerContainer = Color(0xFFFCA5A5),
        amber = Color(0xFFFBBF24),
        amberContainer = Color(0xFF47320F),
        onAmberContainer = Color(0xFFFEF3C7),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF5036CA),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE5E7FF),
        onPrimaryContainer = Color(0xFF30278C),
        secondary = Color(0xFF006B56),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD5F8ED),
        onSecondaryContainer = Color(0xFF006B56),
        tertiary = Color(0xFF5036CA),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE5E7FF),
        onTertiaryContainer = Color(0xFF30278C),
        background = Color(0xFFF6F6EE),
        onBackground = Color(0xFF191833),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF191833),
        surfaceVariant = Color(0xFFEEF0FB),
        onSurfaceVariant = Color(0xFF4B5470),
        outline = Color(0xFF606A8A),
        outlineVariant = Color(0xFFD6D5E1),
        error = Color(0xFFB91C1C),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFF1F2),
        onErrorContainer = Color(0xFFB91C1C),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF76F7DB),
        onPrimary = Color(0xFF101023),
        primaryContainer = Color(0x29A194FF),
        onPrimaryContainer = Color(0xFFDDD9FF),
        secondary = Color(0xFF55E5BB),
        onSecondary = Color(0xFF101023),
        secondaryContainer = Color(0x2955E5BB),
        onSecondaryContainer = Color(0xFF83F4D1),
        tertiary = Color(0xFF76F7DB),
        onTertiary = Color(0xFF101023),
        tertiaryContainer = Color(0x29A194FF),
        onTertiaryContainer = Color(0xFFDDD9FF),
        background = Color(0xFF101023),
        onBackground = Color(0xFFF5F7FF),
        surface = Color(0xFF1B1A35),
        onSurface = Color(0xFFF5F7FF),
        surfaceVariant = Color(0xFF262443),
        onSurfaceVariant = Color(0xFFB9B9D4),
        outline = Color(0xFF6E7CA6),
        outlineVariant = Color(0x29BAC6EC),
        error = Color(0xFFFCA5A5),
        onError = Color(0xFF450A0A),
        errorContainer = Color(0xFF331B26),
        onErrorContainer = Color(0xFFFCA5A5),
    )

private val SendriftShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

private val SendriftTypography =
    Typography(
        headlineLarge =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.5).sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.4).sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.3).sp,
                fontFeatureSettings = "tnum",
            ),
        titleMedium =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                letterSpacing = (-0.1).sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
        labelLarge =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
        labelSmall =
            TextStyle(
                fontFamily = SchibstedGroteskFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
    )

private val SendriftTabularMetricStyle =
    TextStyle(
        fontFamily = FragmentMonoFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )

private val SendriftVerificationDigitStyle =
    TextStyle(
        fontFamily = FragmentMonoFontFamily,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    )

private val LocalDesktopPalette = staticCompositionLocalOf { LightExtendedPalette }

internal object DesktopThemeExtras {
    val palette: SendriftDesktopPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalDesktopPalette.current

    val metricStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = SendriftTabularMetricStyle

    val verificationDigitStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = SendriftVerificationDigitStyle
}

@Composable
internal fun DesktopTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val extended = if (darkTheme) DarkExtendedPalette else LightExtendedPalette
    CompositionLocalProvider(LocalDesktopPalette provides extended) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            shapes = SendriftShapes,
            typography = SendriftTypography,
            content = content,
        )
    }
}

@Composable
internal fun SendriftLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sx = w / 100f
        val sy = h / 100f
        val outlineColor = Color(0xFF1A1238)
        val mintColor = Color(0xFF64F7DE)
        val lavenderColor = Color(0xFFA68BFF)

        drawRoundRect(
            brush =
                Brush.verticalGradient(
                    0f to Color(0xFF6044E5),
                    0.58f to Color(0xFF302085),
                    1f to Color(0xFF171338),
                ),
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
        val earFill = Color(0xFFE6E0FF)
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
        drawOval(
            brush =
                Brush.verticalGradient(
                    0f to Color(0xFFFFFFFF),
                    0.68f to Color(0xFFE4DEFF),
                    1f to Color(0xFFC0B5F2),
                    startY = 32f * sy,
                    endY = 79f * sy,
                ),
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
        drawRoundRect(
            brush =
                Brush.linearGradient(
                    0f to Color(0xFF359A9B),
                    0.48f to Color(0xFF1D3354),
                    1f to Color(0xFF281852),
                    start = Offset(34f * sx, 40f * sy),
                    end = Offset(66f * sx, 70f * sy),
                ),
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
internal fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
}

@Composable
internal fun SendriftCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = DesktopThemeExtras.palette.border,
    cornerRadius: Dp = 12.dp,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
internal fun StatusPill(
    label: String,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(8.dp))
                .background(background)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        leading?.invoke()
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            maxLines = 1,
        )
    }
}

@Composable
internal fun DesktopPillButton(
    label: String,
    background: Color,
    foreground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    borderColor: Color? = null,
    hoverBackground: Color? = null,
    enabled: Boolean = true,
) {
    val palette = DesktopThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val alpha = if (enabled) 1f else 0.56f

    val isPrimary = background == MaterialTheme.colorScheme.primary || background == palette.terracotta
    val isDanger = background == palette.dangerContainer || background == palette.danger
    val isHoveredActive = enabled && hovered
    val liftDp by animateDpAsState(
        targetValue = if (isHoveredActive && !pressed && !isDanger) (-1).dp else 0.dp,
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopPillBtnLift",
    )
    val shadowDp by animateDpAsState(
        targetValue = if (isPrimary && isHoveredActive && !pressed) 10.dp else 0.dp,
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopPillBtnShadow",
    )

    val resolvedHoverBg =
        hoverBackground ?: when {
            isDanger -> palette.danger
            isPrimary -> lerp(background, Color.Black, 0.07f)
            else -> lerp(palette.insetHover, Color.Black, 0.04f)
        }
    val targetBg =
        when {
            !enabled -> background.copy(alpha = alpha)
            pressed && isDanger -> lerp(palette.danger, MaterialTheme.colorScheme.onSurface, 0.15f)
            pressed && !isPrimary -> palette.insetHover
            hovered -> resolvedHoverBg
            else -> background
        }
    val animatedBg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopPillBtnBg",
    )

    val targetFg =
        when {
            !enabled -> foreground.copy(alpha = alpha)
            isDanger && (hovered || pressed) -> palette.onDanger
            else -> foreground
        }
    val animatedFg by animateColorAsState(
        targetValue = targetFg,
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopPillBtnFg",
    )

    val baseBorder =
        borderColor ?: when {
            isDanger -> palette.danger.copy(alpha = 0.35f)
            else -> null
        }
    val targetBorder =
        when {
            !enabled -> baseBorder?.copy(alpha = alpha)
            isDanger && (hovered || pressed) -> palette.danger
            isPrimary && hovered -> lerp(background, Color.White, 0.24f)
            !isPrimary && !isDanger && hovered ->
                lerp(baseBorder ?: palette.controlBorder, MaterialTheme.colorScheme.onSurface, 0.32f)
            else -> baseBorder
        }
    val animatedBorder by animateColorAsState(
        targetValue = targetBorder ?: Color.Transparent,
        animationSpec = DesktopMotion.colorSpec(),
        label = "desktopPillBtnBorder",
    )

    val shape = RoundedCornerShape(28.dp)
    val hoverGradient =
        if (isPrimary && isHoveredActive) {
            Brush.verticalGradient(
                0f to lerp(lerp(background, Color.White, 0.18f), Color.Black, 0.07f),
                0.52f to lerp(background, Color.Black, 0.07f),
                1f to lerp(lerp(background, Color.Black, 0.16f), Color.Black, 0.07f),
            )
        } else if (!isPrimary && !isDanger && isHoveredActive && !pressed) {
            Brush.verticalGradient(
                0f to lerp(lerp(palette.insetHover, MaterialTheme.colorScheme.onSurface, 0.09f), Color.Black, 0.04f),
                1f to lerp(palette.insetHover, Color.Black, 0.04f),
            )
        } else {
            null
        }

    Surface(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .graphicsLayer {
                    translationY = liftDp.toPx()
                }.then(
                    if (shadowDp > 0.dp) {
                        Modifier.shadow(
                            elevation = shadowDp,
                            shape = shape,
                            ambientColor = background.copy(alpha = 0.65f),
                            spotColor = background.copy(alpha = 0.65f),
                        )
                    } else {
                        Modifier
                    },
                ).hoverable(interactionSource = interactionSource, enabled = enabled)
                .desktopInteractive(
                    interactionSource,
                    shape,
                    enabled = enabled,
                    pressedScale = if (isDanger) 0.97f else 0.98f,
                ).clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = shape,
        color = if (hoverGradient != null) Color.Transparent else animatedBg,
        border = if (targetBorder != null) BorderStroke(1.dp, animatedBorder) else null,
    ) {
        Row(
            modifier =
                Modifier
                    .then(if (hoverGradient != null) Modifier.background(hoverGradient) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = animatedFg,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = animatedFg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
