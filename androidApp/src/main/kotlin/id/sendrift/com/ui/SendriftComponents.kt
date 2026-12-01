package id.sendrift.com.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DeviceOS

@Composable
fun SendriftPanel(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = SendriftThemeExtras.palette.border,
    cornerRadius: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = RoundedCornerShape(cornerRadius),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(content = content)
    }
}

@Composable
fun StatusTag(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun OsTag(
    os: DeviceOS,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val (bg, fg) =
        when (os) {
            DeviceOS.ANDROID -> palette.emeraldContainer to palette.onEmeraldContainer
            DeviceOS.IOS, DeviceOS.MACOS -> palette.cobaltContainer to palette.onCobaltContainer
            DeviceOS.WINDOWS, DeviceOS.LINUX -> palette.amberContainer to palette.onAmberContainer
        }
    StatusTag(
        label = os.displayLabel().uppercase(),
        containerColor = bg,
        contentColor = fg,
        modifier = modifier,
    )
}

@Composable
fun BeaconDot(
    isActive: Boolean,
    activeColor: Color,
    idleColor: Color,
    modifier: Modifier = Modifier,
) {
    val alpha =
        if (isActive) {
            val transition = rememberInfiniteTransition(label = "beacon_dot")
            val animated by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 850),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "beacon_alpha",
            )
            animated
        } else {
            1f
        }

    Box(
        modifier = modifier.size(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isActive) {
            Box(
                modifier =
                    Modifier
                        .size(14.dp)
                        .alpha(alpha * 0.35f)
                        .clip(CircleShape)
                        .background(activeColor),
            )
        }
        Box(
            modifier =
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isActive) activeColor else idleColor),
        )
    }
}
