package id.sendrift.com.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.BuildVersion
import id.sendrift.com.desktop.ui.devices.WorkspaceModals
import id.sendrift.com.desktop.ui.shell.CompactWorkspaceShell
import id.sendrift.com.desktop.ui.shell.WideWorkspaceShell
import id.sendrift.com.desktop.ui.transfer.ApprovalDialog
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.PeerDevice
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.domain.createTextTransferItem
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.SendriftUiState
import id.sendrift.com.features.transfer.presentation.isActiveTransferSession
import id.sendrift.com.features.update.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.UUID

internal enum class DesktopViewport {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

internal enum class DesktopPage(
    val mobileLabel: String,
    val sidebarLabel: String,
    val icon: ImageVector,
    val activeIcon: ImageVector,
) {
    NEARBY("Nearby", "Nearby & Send", DesktopIcons.Broadcast, DesktopIcons.BroadcastActive),
    TRANSFER("Transfers", "Transfers", DesktopIcons.Transfer, DesktopIcons.TransferActive),
    HISTORY("History", "History", DesktopIcons.History, DesktopIcons.HistoryActive),
}

@Composable
internal fun DesktopWindow(
    store: SendriftTransferStore,
    updateChecker: UpdateChecker,
    localDeviceName: String,
    darkTheme: Boolean,
    updateDialogOpen: Boolean,
    onOpenUpdateDialog: () -> Unit,
    onDismissUpdateDialog: () -> Unit,
    onToggleTheme: () -> Unit,
    droppedFilesFlow: kotlinx.coroutines.flow.Flow<List<Pair<File, String?>>>,
    chooseFiles: (photosOnly: Boolean) -> List<File>,
) {
    val state by store.uiState.collectAsState()
    var page by remember { mutableStateOf(DesktopPage.NEARBY) }
    var sidebarOpen by remember { mutableStateOf(true) }
    var choosing by remember { mutableStateOf(false) }
    var currentViewport by remember { mutableStateOf(DesktopViewport.EXPANDED) }
    val toastController = rememberDesktopToastController()
    val scope = rememberCoroutineScope()

    LaunchedEffect(store) {
        store.events.collect { event ->
            when (event) {
                is SendriftUiEvent.Message -> {
                    toastController.show(event.text, DesktopToastTone.INFO)
                }
            }
        }
    }

    LaunchedEffect(droppedFilesFlow) {
        droppedFilesFlow.collect { files ->
            val targetPeer = state.discoveredPeers.firstOrNull()
            if (targetPeer == null) {
                toastController.show("Choose or discover a nearby device first.", DesktopToastTone.INFO)
                return@collect
            }
            val items =
                withContext(Dispatchers.IO) {
                    files.map { (file, relativePath) -> file.toTransferItem(relativePath) }
                }
            if (items.isNotEmpty()) {
                store.dispatch(SendriftAction.PrepareSendFiles(targetPeer, items))
            }
        }
    }

    LaunchedEffect(state.transferState::class) {
        val isActiveOrDone =
            state.transferState is TransferState.WaitingForPeerApproval ||
                state.transferState is TransferState.Transferring ||
                state.transferState is TransferState.Completed
        if (isActiveOrDone && currentViewport == DesktopViewport.COMPACT) {
            page = DesktopPage.TRANSFER
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val viewport =
                when {
                    maxWidth < 768.dp -> DesktopViewport.COMPACT
                    maxWidth < 1024.dp -> DesktopViewport.MEDIUM
                    else -> DesktopViewport.EXPANDED
                }
            LaunchedEffect(viewport) {
                currentViewport = viewport
            }

            DesktopContent(
                state = state,
                viewport = viewport,
                page = page,
                sidebarOpen = sidebarOpen,
                localDeviceName = localDeviceName,
                darkTheme = darkTheme,
                choosing = choosing,
                onToggleSidebar = { sidebarOpen = it },
                onToggleTheme = onToggleTheme,
                onCheckUpdates = onOpenUpdateDialog,
                navigate = { page = it },
                dispatch = store::dispatch,
                chooseFor = { peer, photosOnly ->
                    choosing = true
                    scope.launch {
                        try {
                            val files = chooseFiles(photosOnly)
                            if (files.isNotEmpty()) {
                                val items = withContext(Dispatchers.IO) { files.map { it.toTransferItem() } }
                                store.dispatch(SendriftAction.PrepareSendFiles(peer, items))
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            toastController.show(failure.message ?: "Unable to open selected files", DesktopToastTone.ERROR)
                        } finally {
                            choosing = false
                        }
                    }
                },
                sendTextFor = { peer, rawText ->
                    val item = createTextTransferItem(UUID.randomUUID().toString(), rawText)
                    store.dispatch(SendriftAction.PrepareSendFiles(peer, listOf(item)))
                },
            )

            DesktopToastOverlay(
                controller = toastController,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (viewport == DesktopViewport.COMPACT) 82.dp else 0.dp),
            )

            UpdateDialog(
                visible = updateDialogOpen,
                installedVersion = BuildVersion.current,
                platform = remember { detectDesktopUpdatePlatform() },
                updateChecker = updateChecker,
                onDismiss = onDismissUpdateDialog,
                onShowToast = toastController::show,
            )

            ApprovalDialog(
                state = state.transferState,
                localDeviceName = localDeviceName,
                dispatch = store::dispatch,
            )
        }
    }
}

@Composable
internal fun DesktopContent(
    state: SendriftUiState,
    viewport: DesktopViewport,
    page: DesktopPage,
    sidebarOpen: Boolean,
    localDeviceName: String,
    darkTheme: Boolean,
    choosing: Boolean,
    onToggleSidebar: (Boolean) -> Unit,
    onToggleTheme: () -> Unit,
    onCheckUpdates: () -> Unit,
    navigate: (DesktopPage) -> Unit,
    dispatch: (SendriftAction) -> Unit,
    chooseFor: (PeerDevice, Boolean) -> Unit,
    sendTextFor: (PeerDevice, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTransferActive = state.transferState.isActiveTransferSession()
    val recentCompleted = state.historyRecords.firstOrNull { it.status == TransferRecordStatus.COMPLETED }

    val modals = remember { WorkspaceModals() }
    if (viewport == DesktopViewport.COMPACT) {
        CompactWorkspaceShell(
            modals = modals,
            state = state,
            page = page,
            localDeviceName = localDeviceName,
            darkTheme = darkTheme,
            choosing = choosing,
            isTransferActive = isTransferActive,
            recentCompleted = recentCompleted,
            onToggleTheme = onToggleTheme,
            onCheckUpdates = onCheckUpdates,
            navigate = navigate,
            dispatch = dispatch,
            chooseFor = chooseFor,
            sendTextFor = sendTextFor,
            modifier = modifier,
        )
    } else {
        WideWorkspaceShell(
            modals = modals,
            state = state,
            viewport = viewport,
            page = page,
            sidebarOpen = sidebarOpen,
            localDeviceName = localDeviceName,
            darkTheme = darkTheme,
            choosing = choosing,
            isTransferActive = isTransferActive,
            recentCompleted = recentCompleted,
            onToggleSidebar = onToggleSidebar,
            onToggleTheme = onToggleTheme,
            onCheckUpdates = onCheckUpdates,
            navigate = navigate,
            dispatch = dispatch,
            chooseFor = chooseFor,
            sendTextFor = sendTextFor,
            modifier = modifier,
        )
    }

    modals.Dialogs(dispatch, sendTextFor)
}

@Composable
internal fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 40.dp,
    enabled: Boolean = true,
) {
    val palette = DesktopThemeExtras.palette
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg by animateColorAsState(
        targetValue = if (enabled && hovered) palette.insetHover else containerColor,
        animationSpec = DesktopMotion.colorSpec(),
        label = "circleIconBg",
    )
    Surface(
        modifier =
            modifier
                .size(size)
                .desktopInteractive(interactionSource, CircleShape, enabled = enabled, pressedScale = 0.94f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) contentColor else contentColor.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun NavCountBadge(count: String) {
    val palette = DesktopThemeExtras.palette
    Box(
        modifier =
            Modifier
                .clip(CircleShape)
                .background(palette.terracotta)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = count,
            style = DesktopThemeExtras.metricStyle,
            fontWeight = FontWeight.SemiBold,
            color = palette.onTerracotta,
        )
    }
}

private fun File.toTransferItem(relativePath: String? = null): TransferItem {
    val path = toPath()
    require(Files.isRegularFile(path) && Files.isReadable(path)) { "Unable to read $name" }
    return TransferItem(
        id = UUID.randomUUID().toString(),
        fileName = name,
        mimeType = Files.probeContentType(path) ?: "application/octet-stream",
        sizeBytes = Files.size(path),
        localUri = path.toUri().toString(),
        relativePath =
            id.sendrift.com.features.transfer.domain
                .sanitizeRelativePath(relativePath),
    )
}
