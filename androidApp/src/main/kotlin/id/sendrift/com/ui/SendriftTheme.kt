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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class SendriftPalette(
    val border: Color,
    val tonalSurface: Color,
    val cobaltBlue: Color,
    val onCobaltBlue: Color,
    val cobaltContainer: Color,
    val onCobaltContainer: Color,
    val signalRed: Color,
    val onSignalRed: Color,
    val signalRedContainer: Color,
    val onSignalRedContainer: Color,
    val emeraldGreen: Color,
    val onEmeraldGreen: Color,
    val emeraldContainer: Color,
    val onEmeraldContainer: Color,
    val amberGold: Color,
    val amberContainer: Color,
    val onAmberContainer: Color,
)

private val LightExtendedPalette =
    SendriftPalette(
        border = Color(0xFFDDE1EC),
        tonalSurface = Color(0xFFECEFF6),
        cobaltBlue = Color(0xFF1A66FF),
        onCobaltBlue = Color(0xFFFFFFFF),
        cobaltContainer = Color(0xFFDCE8FF),
        onCobaltContainer = Color(0xFF0B3799),
        signalRed = Color(0xFFE12D26),
        onSignalRed = Color(0xFFFFFFFF),
        signalRedContainer = Color(0xFFFFE2E0),
        onSignalRedContainer = Color(0xFF9E1510),
        emeraldGreen = Color(0xFF087D43),
        onEmeraldGreen = Color(0xFFFFFFFF),
        emeraldContainer = Color(0xFFD9F9E6),
        onEmeraldContainer = Color(0xFF06562E),
        amberGold = Color(0xFFD97706),
        amberContainer = Color(0xFFFEF0C7),
        onAmberContainer = Color(0xFF8A4B03),
    )

private val DarkExtendedPalette =
    SendriftPalette(
        border = Color(0xFF2B3242),
        tonalSurface = Color(0xFF1E2330),
        cobaltBlue = Color(0xFF5492FF),
        onCobaltBlue = Color(0xFF071B45),
        cobaltContainer = Color(0xFF162C59),
        onCobaltContainer = Color(0xFFBFD7FF),
        signalRed = Color(0xFFFF5C54),
        onSignalRed = Color(0xFF3E0806),
        signalRedContainer = Color(0xFF4B1918),
        onSignalRedContainer = Color(0xFFFFC7C4),
        emeraldGreen = Color(0xFF2AD17E),
        onEmeraldGreen = Color(0xFF062917),
        emeraldContainer = Color(0xFF113924),
        onEmeraldContainer = Color(0xFFA9F5C9),
        amberGold = Color(0xFFFBBF24),
        amberContainer = Color(0xFF423009),
        onAmberContainer = Color(0xFFFDE68A),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF1A66FF),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDCE8FF),
        onPrimaryContainer = Color(0xFF0B3799),
        secondary = Color(0xFF087D43),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD9F9E6),
        onSecondaryContainer = Color(0xFF06562E),
        tertiary = Color(0xFFE12D26),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFE2E0),
        onTertiaryContainer = Color(0xFF9E1510),
        background = Color(0xFFF5F6FA),
        onBackground = Color(0xFF111318),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF111318),
        surfaceVariant = Color(0xFFECEFF6),
        onSurfaceVariant = Color(0xFF4E5565),
        outline = Color(0xFFDDE1EC),
        error = Color(0xFFE12D26),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFE2E0),
        onErrorContainer = Color(0xFF9E1510),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF5492FF),
        onPrimary = Color(0xFF071B45),
        primaryContainer = Color(0xFF162C59),
        onPrimaryContainer = Color(0xFFBFD7FF),
        secondary = Color(0xFF2AD17E),
        onSecondary = Color(0xFF062917),
        secondaryContainer = Color(0xFF113924),
        onSecondaryContainer = Color(0xFFA9F5C9),
        tertiary = Color(0xFFFF5C54),
        onTertiary = Color(0xFF3E0806),
        tertiaryContainer = Color(0xFF4B1918),
        onTertiaryContainer = Color(0xFFFFC7C4),
        background = Color(0xFF0D0F14),
        onBackground = Color(0xFFF3F5F9),
        surface = Color(0xFF161922),
        onSurface = Color(0xFFF3F5F9),
        surfaceVariant = Color(0xFF1E2330),
        onSurfaceVariant = Color(0xFF9DA6B8),
        outline = Color(0xFF2B3242),
        error = Color(0xFFFF5C54),
        onError = Color(0xFF3E0806),
        errorContainer = Color(0xFF4B1918),
        onErrorContainer = Color(0xFFFFC7C4),
    )

private val SendriftShapes =
    Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )

private val SendriftTypography =
    Typography(
        headlineMedium =
            TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.4).sp,
                fontFeatureSettings = "tnum",
            ),
        titleLarge =
            TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.2).sp,
            ),
        titleMedium =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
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
                fontWeight = FontWeight.Normal,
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
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
        labelSmall =
            TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
    )

private val SendriftMonoDigitStyle =
    SendriftTypography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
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
        get() = SendriftMonoDigitStyle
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
