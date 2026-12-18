package id.sendrift.com.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.sendrift.com.R

enum class SendriftMessageTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

@Immutable
data class SendriftMessage(
    override val message: String,
    val tone: SendriftMessageTone = SendriftMessageTone.INFO,
) : SnackbarVisuals {
    override val actionLabel: String? get() = null
    override val withDismissAction: Boolean get() = true
    override val duration: SnackbarDuration
        get() =
            when (tone) {
                SendriftMessageTone.INFO, SendriftMessageTone.SUCCESS -> SnackbarDuration.Short
                SendriftMessageTone.WARNING, SendriftMessageTone.ERROR -> SnackbarDuration.Long
            }
}

@Composable
internal fun SendriftSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    SnackbarHost(hostState = hostState, modifier = modifier.fillMaxWidth()) { data ->
        val (accentColor, icon) =
            when ((data.visuals as? SendriftMessage)?.tone ?: SendriftMessageTone.INFO) {
                SendriftMessageTone.INFO -> MaterialTheme.colorScheme.primary to SendriftIcons.Radar
                SendriftMessageTone.SUCCESS -> palette.sage to SendriftIcons.CheckCircle
                SendriftMessageTone.WARNING -> palette.amber to SendriftIcons.Warning
                SendriftMessageTone.ERROR -> palette.danger to SendriftIcons.Warning
            }
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                shadowElevation = 6.dp,
                modifier = Modifier.widthIn(max = 480.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    IconButton(onClick = data::dismiss) {
                        Icon(
                            imageVector = SendriftIcons.Close,
                            contentDescription = stringResource(R.string.dismiss_snackbar),
                        )
                    }
                }
            }
        }
    }
}
