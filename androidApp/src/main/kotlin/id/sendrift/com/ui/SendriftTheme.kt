package id.sendrift.com.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF0F6D66),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCFF2EE),
        onPrimaryContainer = Color(0xFF063834),
        secondary = Color(0xFF335C67),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCEBF0),
        onSecondaryContainer = Color(0xFF132D34),
        background = Color(0xFFF6F8F9),
        onBackground = Color(0xFF131A1C),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF131A1C),
        surfaceVariant = Color(0xFFE7ECEE),
        onSurfaceVariant = Color(0xFF475459),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF6CD6CB),
        onPrimary = Color(0xFF003733),
        primaryContainer = Color(0xFF0A4F4A),
        onPrimaryContainer = Color(0xFFCFF2EE),
        secondary = Color(0xFF9AC5D2),
        onSecondary = Color(0xFF0D2E37),
        secondaryContainer = Color(0xFF20454F),
        onSecondaryContainer = Color(0xFFDCEBF0),
        background = Color(0xFF0E1416),
        onBackground = Color(0xFFE5ECEE),
        surface = Color(0xFF161E21),
        onSurface = Color(0xFFE5ECEE),
        surfaceVariant = Color(0xFF232D31),
        onSurfaceVariant = Color(0xFFA9B7BC),
        error = Color(0xFFF2B8B5),
        onError = Color(0xFF601410),
    )

@Composable
fun SendriftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
