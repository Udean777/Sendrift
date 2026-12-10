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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

        drawRoundRect(
            color = Color(0xFF1A201E),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(24f * sx, 24f * sy),
        )
        drawRoundRect(
            color = Color(0xFFBD4120),
            topLeft = Offset(18f * sx, 16f * sy),
            size = Size(64f * sx, 32f * sy),
            cornerRadius = CornerRadius(16f * sx, 16f * sy),
        )
        drawRoundRect(
            color = Color(0xFF236246),
            topLeft = Offset(18f * sx, 52f * sy),
            size = Size(64f * sx, 32f * sy),
            cornerRadius = CornerRadius(16f * sx, 16f * sy),
        )
        drawRect(
            color = Color(0xFF183D2E),
            topLeft = Offset(27f * sx, 42f * sy),
            size = Size(46f * sx, 16f * sy),
        )

        val ivory = Color(0xFFFEFBF5)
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
        drawPath(topArrow, color = ivory)
        drawPath(bottomArrow, color = ivory)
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
