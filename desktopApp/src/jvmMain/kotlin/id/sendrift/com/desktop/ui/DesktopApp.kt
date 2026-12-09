package id.sendrift.com.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.UUID

internal enum class DesktopPage(
    val label: String,
) {
    DEVICES("Devices"),
    TRANSFER("Transfer"),
    HISTORY("History"),
}

@Composable
internal fun DesktopWindow(
    store: SendriftTransferStore,
    closing: Boolean,
    chooseFiles: () -> List<File>,
) {
    val state by store.uiState.collectAsState()
    var page by remember { mutableStateOf(DesktopPage.DEVICES) }
    var choosing by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(store) {
        store.dispatch(SendriftAction.OnForeground)
        store.events.collect { event ->
            when (event) {
                is SendriftUiEvent.Message -> {
                    scope.launch {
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
            page = DesktopPage.TRANSFER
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
            navigate = { page = it },
            dispatch = store::dispatch,
            chooseFor = { peer ->
                choosing = true
                scope.launch {
                    try {
                        val files = chooseFiles()
                        if (files.isNotEmpty()) {
                            val items = withContext(Dispatchers.IO) { files.map { it.toTransferItem() } }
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
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
internal fun DesktopContent(
    state: SendriftUiState,
    page: DesktopPage,
    choosing: Boolean,
    navigate: (DesktopPage) -> Unit,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxSize()) {
        Surface(Modifier.width(170.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sendrift", Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                DesktopPage.entries.forEach { destination ->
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
                DesktopPage.DEVICES -> DevicesPane(state, choosing, { dispatch(SendriftAction.RefreshDiscovery) }, chooseFor)
                DesktopPage.TRANSFER -> TransferPane(state.transferState, dispatch)
                DesktopPage.HISTORY -> HistoryPane(state.historyRecords)
            }
        }
    }
    ApprovalDialog(state.transferState, dispatch)
}

private fun File.toTransferItem(): TransferItem {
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
