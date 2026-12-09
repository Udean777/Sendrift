package id.sendrift.com.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.displayLabel

@Composable
internal fun DevicesPane(
    state: SendriftUiState,
    choosing: Boolean,
    retry: () -> Unit,
    chooseFor: (PeerDevice) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (val status = state.discoveryStatus) {
            is DiscoveryStatus.Error -> {
                DiscoveryFailureBanner(message = status.message, retry = retry)
            }

            is DiscoveryStatus.PermissionDenied -> {
                DiscoveryFailureBanner(message = status.message, retry = retry)
            }

            DiscoveryStatus.Idle,
            is DiscoveryStatus.Scanning,
            -> {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val discoveryLabel =
                        if (state.discoveredPeers.isEmpty()) {
                            "Looking for devices on your local network…"
                        } else {
                            "Available on your local network"
                        }
                    Text(discoveryLabel, Modifier.weight(1f))
                    TextButton(onClick = retry) { Text("Refresh") }
                }
                if (state.discoveredPeers.isEmpty()) {
                    Text(
                        text = "Open Sendrift on another device connected to the same network.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val active = state.transferState
                val canSend =
                    !choosing &&
                        (
                            active is TransferState.Idle ||
                                active is TransferState.Discovering ||
                                active is TransferState.Completed ||
                                active is TransferState.Error
                        )
                LazyColumn {
                    items(state.discoveredPeers, key = { it.id }) { peer ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = peer.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = peer.os.displayLabel(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = { chooseFor(peer) },
                                enabled = canSend,
                            ) {
                                Text("Choose files…")
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryFailureBanner(
    message: String,
    retry: () -> Unit,
) {
    Text(
        text = message,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
    )
    OutlinedButton(onClick = retry) { Text("Retry discovery") }
}
