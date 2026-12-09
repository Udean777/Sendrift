package id.sendrift.com.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class SendriftPalette(
    val border: Color,
    val tonalSurface: Color,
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
    SendriftPalette(
        border = Color(0xFFD8CFC0),
        tonalSurface = Color(0xFFEAE3D5),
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
    SendriftPalette(
        border = Color(0xFF59413C),
        tonalSurface = Color(0xFF2B2A24),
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
        bodyLarge =
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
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

private val SendriftTabularDigitStyle =
    TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )

val LocalSendriftPalette = staticCompositionLocalOf { LightExtendedPalette }

object SendriftThemeExtras {
    val palette: SendriftPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalSendriftPalette.current

    val monoDigitStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = SendriftTabularDigitStyle
}

@Composable
fun SendriftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val extended = if (darkTheme) DarkExtendedPalette else LightExtendedPalette
    CompositionLocalProvider(LocalSendriftPalette provides extended) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            shapes = SendriftShapes,
            typography = SendriftTypography,
            content = content,
        )
    }
}
