package id.sendrift.com.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import id.sendrift.com.core.di.DesktopSendrift
import id.sendrift.com.features.transfer.data.TransferHistoryRecord
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Dimension
import java.awt.FileDialog
import java.io.File
import java.nio.file.Files
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

fun main() {
    val startup = runCatching { DesktopSendrift() }
    val desktop = startup.getOrNull()
    application {
        val scope = rememberCoroutineScope()
        var closing by remember { mutableStateOf(false) }
        Window(
            title = "Sendrift",
            state = rememberWindowState(width = 920.dp, height = 650.dp),
            onCloseRequest = {
                if (!closing) {
                    closing = true
                    scope.launch {
                        try {
                            desktop?.close()
                        } finally {
                            exitApplication()
                        }
                    }
                }
            },
        ) {
            LaunchedEffect(window) {
                window.minimumSize = Dimension(640, 440)
            }
            DesktopTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (desktop != null) {
                        DesktopWindow(desktop.store, closing) {
                            FileDialog(window, "Choose files to send", FileDialog.LOAD).let { picker ->
                                try {
                                    picker.isMultipleMode = true
                                    picker.isVisible = true
                                    picker.files.toList()
                                } finally {
                                    picker.dispose()
                                }
                            }
                        }
                    } else {
                        Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionTitle("Sendrift could not open")
                            Text(startup.exceptionOrNull()?.cause?.message ?: startup.exceptionOrNull()?.message.orEmpty())
                            Button(onClick = ::exitApplication) { Text("Close") }
                        }
                    }
                }
            }
        }
    }
}

private enum class Page(
    val label: String,
) {
    DEVICES("Devices"),
    TRANSFER("Transfer"),
    HISTORY("History"),
}

@Composable
private fun DesktopWindow(
    store: SendriftTransferStore,
    closing: Boolean,
    chooseFiles: () -> List<File>,
) {
    val state by store.uiState.collectAsState()
    var page by remember { mutableStateOf(Page.DEVICES) }
    var choosing by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(store) {
        store.dispatch(SendriftAction.OnForeground)
        store.events.collect { event ->
            when (event) {
                is SendriftUiEvent.Message -> {
                    launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(event.text)
                    }
                }
            }
        }
    }
    LaunchedEffect(state.transferState::class) {
        if (state.transferState is TransferState.WaitingForPeerApproval ||
            state.transferState is TransferState.Transferring
        ) {
            page = Page.TRANSFER
        }
    }

    if (closing) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Closing Sendrift…") }
        return
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        DesktopContent(
            state = state,
            page = page,
            choosing = choosing,
            modifier = Modifier.padding(padding),
            navigate = { page = it },
            dispatch = store::dispatch,
            chooseFor = { peer ->
                choosing = true
                scope.launch {
                    try {
                        val files = chooseFiles()
                        if (files.isNotEmpty()) {
                            val items = withContext(Dispatchers.IO) { files.map { it.transferItem() } }
                            store.dispatch(SendriftAction.PrepareSendFiles(peer, items))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        launch { snackbar.showSnackbar(failure.message ?: "Unable to open selected files") }
                    } finally {
                        choosing = false
                    }
                }
            },
        )
    }
}

@Composable
private fun DesktopContent(
    state: SendriftUiState,
    page: Page,
    choosing: Boolean,
    modifier: Modifier,
    navigate: (Page) -> Unit,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice) -> Unit,
) {
    Row(modifier.fillMaxSize()) {
        Surface(Modifier.width(170.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sendrift", Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                Page.entries.forEach { destination ->
                    if (destination == page) {
                        Button(onClick = { navigate(destination) }, modifier = Modifier.fillMaxWidth()) { Text(destination.label) }
                    } else {
                        TextButton(onClick = { navigate(destination) }, modifier = Modifier.fillMaxWidth()) { Text(destination.label) }
                    }
                }
            }
        }
        Column(Modifier.weight(1f).padding(26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionTitle(page.label)
            when (page) {
                Page.DEVICES -> Devices(state, choosing, { dispatch(SendriftAction.RefreshDiscovery) }, chooseFor)
                Page.TRANSFER -> Transfer(state.transferState, dispatch)
                Page.HISTORY -> History(state.historyRecords)
            }
        }
    }
    ApprovalDialog(state.transferState, dispatch)
}

@Composable
private fun Devices(
    state: SendriftUiState,
    choosing: Boolean,
    retry: () -> Unit,
    chooseFor: (PeerDevice) -> Unit,
) {
    val status = state.discoveryStatus
    when (status) {
        is DiscoveryStatus.Error, is DiscoveryStatus.PermissionDenied -> {
            val message = if (status is DiscoveryStatus.Error) status.message else (status as DiscoveryStatus.PermissionDenied).message
            Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = retry) { Text("Retry discovery") }
        }

        DiscoveryStatus.Idle, is DiscoveryStatus.Scanning -> {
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
                Text("Open Sendrift on another device connected to the same network.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn {
                items(state.discoveredPeers, key = { it.id }) { peer ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(peer.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Text(peer.os.name.platformLabel(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val active = state.transferState
                        val canSend =
                            active is TransferState.Idle ||
                                active is TransferState.Discovering ||
                                active is TransferState.Completed ||
                                active is TransferState.Error
                        Button(onClick = { chooseFor(peer) }, enabled = canSend && !choosing) { Text("Choose files…") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun Transfer(
    state: TransferState,
    dispatch: (SendriftAction) -> Unit,
) {
    when (state) {
        is TransferState.WaitingForPeerApproval -> {
            Text("Waiting for ${state.session.peer.name} to accept")
            Text(state.verificationCode, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace))
            Countdown(state.expiresAtMs)
            OutlinedButton(onClick = { dispatch(SendriftAction.CancelTransfer(state.session.sessionId)) }) {
                Text("Cancel transfer")
            }
            FileList(state.session.items)
        }

        is TransferState.Transferring -> {
            Text(if (state.session.isIncoming) "Receiving from ${state.session.peer.name}" else "Sending to ${state.session.peer.name}")
            val total = state.session.items.sumOf { it.sizeBytes.toDouble() }
            val done = state.session.items.sumOf { it.bytesTransferred.toDouble() }
            val progress = if (total > 0) (done / total).toFloat().coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text("${(progress * 100).toInt()}% · ${"%.1f".format(state.throughputMbps)} Mbps")
            OutlinedButton(onClick = { dispatch(SendriftAction.CancelTransfer(state.session.sessionId)) }) {
                Text("Cancel transfer")
            }
            FileList(state.session.items, showProgress = true)
        }

        is TransferState.Completed -> {
            Text(if (state.session.isIncoming) "Files saved to Downloads/Sendrift." else "Files delivered to ${state.session.peer.name}.")
            TextButton(onClick = { dispatch(SendriftAction.DismissCompletedOrError) }) { Text("Done") }
            FileList(state.session.items)
        }

        is TransferState.Error -> {
            Text(state.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { dispatch(SendriftAction.DismissCompletedOrError) }) { Text("Dismiss") }
        }

        is TransferState.ConfirmingSend -> Text("Review the files to send.")
        is TransferState.AwaitingApproval -> Text("Review the incoming files.")
        is TransferState.Paused -> Text("Transfer paused.")
        TransferState.Idle, is TransferState.Discovering -> Text("No active transfer.")
    }
}

@Composable
private fun ApprovalDialog(
    state: TransferState,
    dispatch: (SendriftAction) -> Unit,
) {
    val session: TransferSession
    val title: String
    val confirm: String
    val accept: SendriftAction
    val decline: SendriftAction
    when (state) {
        is TransferState.ConfirmingSend -> {
            session = state.session
            title = "Send files to ${session.peer.name}?"
            confirm = "Send files"
            accept = SendriftAction.ConfirmSend(session.sessionId)
            decline = SendriftAction.CancelSendConfirmation(session.sessionId)
        }

        is TransferState.AwaitingApproval -> {
            session = state.session
            title = "Receive files from ${session.peer.name}?"
            confirm = "Accept files"
            accept = SendriftAction.AcceptTransfer(session.sessionId)
            decline = SendriftAction.DeclineTransfer(session.sessionId)
        }

        else -> return
    }

    AlertDialog(
        onDismissRequest = { dispatch(decline) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state is TransferState.AwaitingApproval) {
                    Text("Check that this code matches the sender’s device.")
                    Text(state.verificationCode, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace))
                    Countdown(state.expiresAtMs)
                }
                Text("${session.items.size} file(s) · ${bytesLabel(session.items.sumOf { it.sizeBytes })}")
                FileList(session.items, modifier = Modifier.widthIn(max = 440.dp).weight(1f, fill = false))
            }
        },
        confirmButton = { Button(onClick = { dispatch(accept) }) { Text(confirm) } },
        dismissButton = {
            TextButton(onClick = { dispatch(decline) }) { Text(if (session.isIncoming) "Decline" else "Cancel") }
        },
    )
}

@Composable
private fun Countdown(expiresAtMs: Long) {
    if (expiresAtMs <= 0L) return
    var seconds by remember(expiresAtMs) { mutableStateOf(0L) }
    LaunchedEffect(expiresAtMs) {
        do {
            seconds = ((expiresAtMs - System.currentTimeMillis() + 999L) / 1_000L).coerceAtLeast(0L)
            if (seconds > 0L) delay(250L)
        } while (seconds > 0L)
    }
    Text("Expires in ${seconds}s")
}

@Composable
private fun FileList(
    items: List<TransferItem>,
    modifier: Modifier = Modifier,
    showProgress: Boolean = false,
) {
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it.id }) { file ->
            Column {
                Text(file.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val size = bytesLabel(file.sizeBytes)
                Text(
                    if (showProgress) "${bytesLabel(file.bytesTransferred)} / $size" else size,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun History(records: List<TransferHistoryRecord>) {
    if (records.isEmpty()) Text("Sent and received files will appear here.")
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    LazyColumn {
        items(records, key = { it.id }) { record ->
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(record.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val direction = if (record.isIncoming) "From" else "To"
                Text(
                    "$direction ${record.peerName} · ${record.status.name.lowercase().replaceFirstChar { it.titlecase() }} · " +
                        "${bytesLabel(record.sizeBytes)} · ${formatter.format(Date(record.createdAt))}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}

@Composable
private fun DesktopTheme(content: @Composable () -> Unit) {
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

private fun File.transferItem(): TransferItem {
    val path = toPath()
    require(Files.isRegularFile(path) && Files.isReadable(path)) { "Unable to read $name" }
    return TransferItem(
        id = UUID.randomUUID().toString(),
        fileName = name,
        mimeType = Files.probeContentType(path) ?: "application/octet-stream",
        sizeBytes = Files.size(path),
        localUri = path.toUri().toString(),
    )
}

private fun String.platformLabel(): String =
    when (this) {
        "MACOS" -> "macOS"
        "IOS" -> "iOS"
        else -> lowercase().replaceFirstChar { it.titlecase() }
    }

private fun bytesLabel(bytes: Long): String =
    when {
        bytes >= 1_073_741_824 -> String.format(Locale.getDefault(), "%.1f GiB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576 -> String.format(Locale.getDefault(), "%.1f MiB", bytes / 1_048_576.0)
        bytes >= 1_024 -> String.format(Locale.getDefault(), "%.1f KiB", bytes / 1_024.0)
        else -> "$bytes B"
    }
