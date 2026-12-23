package id.sendrift.com.ui.theme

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sendrift.com.composeapp.generated.resources.Res
import id.sendrift.com.composeapp.generated.resources.fragment_mono_regular
import id.sendrift.com.composeapp.generated.resources.schibsted_grotesk_variable
import org.jetbrains.compose.resources.Font

@Immutable
data class SendriftPalette(
    val border: Color,
    val controlBorder: Color,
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
) {
    /** Alias matching desktop naming for inset surfaces. */
    val inset: Color
        get() = tonalSurface
}

private val LightExtendedPalette =
    SendriftPalette(
        border = Color(0xFFD6D5E1),
        controlBorder = Color(0xFF606A8A),
        tonalSurface = Color(0xFFEEF0FB),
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
    SendriftPalette(
        border = Color(0x29BAC6EC),
        controlBorder = Color(0xFF6E7CA6),
        tonalSurface = Color(0xFF262443),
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

@Immutable
data class SendriftMonoStyles(
    val metric: TextStyle,
    val verificationDigit: TextStyle,
)

@Composable
private fun rememberSchibstedGroteskFontFamily(): FontFamily {
    val regular =
        Font(
            resource = Res.font.schibsted_grotesk_variable,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400)),
        )
    val medium =
        Font(
            resource = Res.font.schibsted_grotesk_variable,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        )
    val semiBold =
        Font(
            resource = Res.font.schibsted_grotesk_variable,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600)),
        )
    val bold =
        Font(
            resource = Res.font.schibsted_grotesk_variable,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        )
    val extraBold =
        Font(
            resource = Res.font.schibsted_grotesk_variable,
            weight = FontWeight.ExtraBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(800)),
        )
    return remember(regular, medium, semiBold, bold, extraBold) {
        FontFamily(regular, medium, semiBold, bold, extraBold)
    }
}

@Composable
private fun rememberFragmentMonoFontFamily(): FontFamily {
    val regular = Font(resource = Res.font.fragment_mono_regular, weight = FontWeight.Normal)
    val medium = Font(resource = Res.font.fragment_mono_regular, weight = FontWeight.Medium)
    val bold = Font(resource = Res.font.fragment_mono_regular, weight = FontWeight.Bold)
    return remember(regular, medium, bold) {
        FontFamily(regular, medium, bold)
    }
}

private fun buildSendriftTypography(displayFont: FontFamily): Typography =
    Typography(
        headlineLarge =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.5).sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.4).sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.3).sp,
                fontFeatureSettings = "tnum",
            ),
        titleMedium =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                letterSpacing = (-0.1).sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
        labelLarge =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
        labelSmall =
            TextStyle(
                fontFamily = displayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
                fontFeatureSettings = "tnum",
            ),
    )

val LocalSendriftPalette = staticCompositionLocalOf { LightExtendedPalette }
val LocalSendriftMonoStyles =
    staticCompositionLocalOf {
        SendriftMonoStyles(
            metric =
                TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
            verificationDigit =
                TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
        )
    }

object SendriftThemeExtras {
    val palette: SendriftPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalSendriftPalette.current

    val monoDigitStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalSendriftMonoStyles.current.metric

    val verificationDigitStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalSendriftMonoStyles.current.verificationDigit
}

@Composable
fun SendriftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val extended = if (darkTheme) DarkExtendedPalette else LightExtendedPalette
    val displayFont = rememberSchibstedGroteskFontFamily()
    val monoFont = rememberFragmentMonoFontFamily()
    val typography = remember(displayFont) { buildSendriftTypography(displayFont) }
    val monoStyles =
        remember(monoFont) {
            SendriftMonoStyles(
                metric =
                    TextStyle(
                        fontFamily = monoFont,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                verificationDigit =
                    TextStyle(
                        fontFamily = monoFont,
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
            )
        }
    CompositionLocalProvider(
        LocalSendriftPalette provides extended,
        LocalSendriftMonoStyles provides monoStyles,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            shapes = SendriftShapes,
            typography = typography,
            content = content,
        )
    }
}
