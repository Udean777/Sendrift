package id.sendrift.com.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
internal data class SendriftDesktopPalette(
    val border: Color,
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
        border = Color(0xFFD8CFC0),
        inset = Color(0xFFEAE3D5),
        insetHover = Color(0xFFE5DDD0),
        insetHigh = Color(0xFFDED5C6),
        inverseSurface = Color(0xFF1F2421),
        onInverseSurface = Color(0xFFFFFDF9),
        inverseAccent = Color(0xFFFFB4A4),
        terracotta = Color(0xFFB83A21),
        onTerracotta = Color(0xFFFFFFFF),
        terracottaContainer = Color(0xFFFCEAE6),
        onTerracottaContainer = Color(0xFF7A2110),
        sage = Color(0xFF245C43),
        onSage = Color(0xFFFFFFFF),
        sageContainer = Color(0xFFE0EFE7),
        onSageContainer = Color(0xFF245C43),
        danger = Color(0xFFBA1A1A),
        onDanger = Color(0xFFFFFFFF),
        dangerContainer = Color(0xFFFFDAD6),
        onDangerContainer = Color(0xFF93000A),
        amber = Color(0xFFB45309),
        amberContainer = Color(0xFFFEF3C7),
        onAmberContainer = Color(0xFF78350F),
    )

private val DarkExtendedPalette =
    SendriftDesktopPalette(
        border = Color(0xFF59413C),
        inset = Color(0xFF2B2A24),
        insetHover = Color(0xFF36352F),
        insetHigh = Color(0xFF3B3933),
        inverseSurface = Color(0xFF1F2421),
        onInverseSurface = Color(0xFFFFFDF9),
        inverseAccent = Color(0xFFFFB4A4),
        terracotta = Color(0xFFFFB4A4),
        onTerracotta = Color(0xFF640D00),
        terracottaContainer = Color(0xFFB83A21),
        onTerracottaContainer = Color(0xFFFFDED7),
        sage = Color(0xFF99D3B3),
        onSage = Color(0xFF003824),
        sageContainer = Color(0xFF19533A),
        onSageContainer = Color(0xFF8BC5A6),
        danger = Color(0xFFFFB4AB),
        onDanger = Color(0xFF690005),
        dangerContainer = Color(0xFF93000A),
        onDangerContainer = Color(0xFFFFDAD6),
        amber = Color(0xFFFBBF24),
        amberContainer = Color(0xFF47320F),
        onAmberContainer = Color(0xFFFEF3C7),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFFB83A21),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFCEAE6),
        onPrimaryContainer = Color(0xFF7A2110),
        secondary = Color(0xFF245C43),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE0EFE7),
        onSecondaryContainer = Color(0xFF245C43),
        tertiary = Color(0xFF00537D),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD0E8FF),
        onTertiaryContainer = Color(0xFF003450),
        background = Color(0xFFF4EFE6),
        onBackground = Color(0xFF1F2421),
        surface = Color(0xFFFFFDF9),
        onSurface = Color(0xFF1F2421),
        surfaceVariant = Color(0xFFEAE3D5),
        onSurfaceVariant = Color(0xFF575D59),
        outline = Color(0xFF8D716B),
        outlineVariant = Color(0xFFD8CFC0),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFFFFB4A4),
        onPrimary = Color(0xFF640D00),
        primaryContainer = Color(0xFFB83A21),
        onPrimaryContainer = Color(0xFFFFDED7),
        secondary = Color(0xFF99D3B3),
        onSecondary = Color(0xFF003824),
        secondaryContainer = Color(0xFF19533A),
        onSecondaryContainer = Color(0xFF8BC5A6),
        tertiary = Color(0xFF90CDFF),
        onTertiary = Color(0xFF003450),
        tertiaryContainer = Color(0xFF006CA1),
        onTertiaryContainer = Color(0xFFD0E8FF),
        background = Color(0xFF14130E),
        onBackground = Color(0xFFE7E2D9),
        surface = Color(0xFF1D1C16),
        onSurface = Color(0xFFE7E2D9),
        surfaceVariant = Color(0xFF2B2A24),
        onSurfaceVariant = Color(0xFFE1BFB8),
        outline = Color(0xFFA88A84),
        outlineVariant = Color(0xFF59413C),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
    )

private val SendriftShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )

private val SendriftTypography =
    Typography(
        headlineLarge =
            TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.4).sp,
            ),
        headlineMedium =
            TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.3).sp,
            ),
        titleLarge =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.2).sp,
                fontFeatureSettings = "tnum",
            ),
        titleMedium =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                letterSpacing = (-0.1).sp,
            ),
        titleSmall =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodyMedium =
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodySmall =
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
        labelLarge =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        labelMedium =
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
        labelSmall =
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
    )

private val SendriftTabularMetricStyle =
    SendriftTypography.bodySmall.copy(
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
    cornerRadius: Dp = 20.dp,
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
                .clip(CircleShape)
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
