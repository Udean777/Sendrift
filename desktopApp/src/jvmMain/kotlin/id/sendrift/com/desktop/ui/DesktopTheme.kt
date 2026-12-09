package id.sendrift.com.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

@Composable
internal fun DesktopTheme(content: @Composable () -> Unit) {
    val colors =
        if (isSystemInDarkTheme()) {
            darkColorScheme(
                primary = Color(0xFF8BB3FF),
                onPrimary = Color(0xFF071B45),
                surface = Color(0xFF161922),
                onSurface = Color(0xFFF3F5F9),
                surfaceVariant = Color(0xFF1E2330),
                onSurfaceVariant = Color(0xFFB8C1D1),
                background = Color(0xFF161922),
                onBackground = Color(0xFFF3F5F9),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF1553CF),
                onPrimary = Color.White,
                surface = Color.White,
                onSurface = Color(0xFF111318),
                surfaceVariant = Color(0xFFECEFF6),
                onSurfaceVariant = Color(0xFF4E5565),
                background = Color.White,
                onBackground = Color(0xFF111318),
            )
        }
    MaterialTheme(colorScheme = colors, content = content)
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
    )
}
