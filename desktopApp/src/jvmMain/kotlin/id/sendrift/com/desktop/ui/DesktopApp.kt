package id.sendrift.com.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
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
import androidx.compose.runtime.mutableIntStateOf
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
import id.sendrift.com.desktop.ui.shell.DesktopStationShell
import id.sendrift.com.desktop.ui.transfer.ApprovalDialog
import id.sendrift.com.features.transfer.data.TransferRecordStatus
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.SendriftUiEvent
import id.sendrift.com.features.transfer.presentation.isActiveTransferSession
import id.sendrift.com.features.update.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import javax.swing.SwingUtilities

internal enum class DesktopViewport {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

internal enum class DesktopPage(
    val label: String,
    val icon: ImageVector,
) {
    NEARBY("Share", DesktopIcons.Broadcast),
    TRANSFER("Transfers", DesktopIcons.Transfer),
    HISTORY("History", DesktopIcons.History),
}

private const val PREF_DEVICE_NAME = "device_name"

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
    chooseFolder: () -> List<Pair<File, String?>>,
) {
    val state by store.uiState.collectAsState()
    var page by remember { mutableStateOf(DesktopPage.NEARBY) }
    var draftResetKey by remember { mutableIntStateOf(0) }
    var stagedItems by remember { mutableStateOf<List<TransferItem>>(emptyList()) }
    var settingsOpen by remember { mutableStateOf(false) }
    var settingsTab by remember { mutableStateOf(DesktopSettingsTab.DEVICE) }
    var choosing by remember { mutableStateOf(false) }
    val prefs = remember { Preferences.userNodeForPackage(BuildVersion::class.java) }
    var deviceName by remember(localDeviceName) {
        mutableStateOf(prefs.get(PREF_DEVICE_NAME, "").takeIf { it.isNotBlank() } ?: localDeviceName)
    }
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
            val items =
                withContext(Dispatchers.IO) {
                    files.mapNotNull { (file, relativePath) ->
                        runCatching { file.toTransferItem(relativePath) }.getOrNull()
                    }
                }
            if (items.isNotEmpty()) {
                stagedItems = stagedItems + items
                page = DesktopPage.NEARBY
            }
        }
    }

    LaunchedEffect(state.transferState::class) {
        val isActiveOrDone =
            state.transferState is TransferState.WaitingForPeerApproval ||
                state.transferState is TransferState.Transferring ||
                state.transferState is TransferState.Completed
        if (isActiveOrDone) {
            page = DesktopPage.TRANSFER
        }
    }

    val isTransferActive = state.transferState.isActiveTransferSession()
    val recentCompleted = state.historyRecords.firstOrNull { it.status == TransferRecordStatus.COMPLETED }
    val networkLabel =
        remember(state.relayInvite, state.relayRoomCode) {
            when {
                state.relayInvite != null -> "Private room"
                !state.relayRoomCode.isNullOrBlank() -> "Room ${state.relayRoomCode}"
                else -> "Local network"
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
                    maxWidth < 800.dp -> DesktopViewport.COMPACT
                    maxWidth < 1024.dp -> DesktopViewport.MEDIUM
                    else -> DesktopViewport.EXPANDED
                }
            val isWide = maxWidth >= 800.dp

            DesktopStationShell(
                state = state,
                viewport = viewport,
                isWide = isWide,
                page = page,
                draftResetKey = draftResetKey,
                stagedItems = stagedItems,
                onStagedItemsChange = { stagedItems = it },
                localDeviceName = deviceName,
                networkLabel = networkLabel,
                darkTheme = darkTheme,
                choosing = choosing,
                isTransferActive = isTransferActive,
                recentCompleted = recentCompleted,
                onSelectPage = { page = it },
                onToggleTheme = onToggleTheme,
                onOpenSettings = { tab ->
                    settingsTab = tab
                    settingsOpen = true
                },
                onCheckUpdates = onOpenUpdateDialog,
                onPickFiles = { photosOnly ->
                    if (choosing) return@DesktopStationShell
                    choosing = true
                    scope.launch {
                        try {
                            val files = runOnSwingLater { chooseFiles(photosOnly) }
                            if (files.isNotEmpty()) {
                                val items = withContext(Dispatchers.IO) { files.map { it.toTransferItem() } }
                                stagedItems = stagedItems + items
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            toastController.show(
                                failure.message ?: "Unable to open selected files",
                                DesktopToastTone.ERROR,
                            )
                        } finally {
                            choosing = false
                        }
                    }
                },
                onPickFolder = {
                    if (choosing) return@DesktopStationShell
                    choosing = true
                    scope.launch {
                        try {
                            val files = runOnSwingLater { chooseFolder() }
                            if (files.isNotEmpty()) {
                                val items =
                                    withContext(Dispatchers.IO) {
                                        files.mapNotNull { (file, rel) ->
                                            runCatching { file.toTransferItem(rel) }.getOrNull()
                                        }
                                    }
                                stagedItems = stagedItems + items
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            toastController.show(
                                failure.message ?: "Unable to read selected folder",
                                DesktopToastTone.ERROR,
                            )
                        } finally {
                            choosing = false
                        }
                    }
                },
                dispatch = store::dispatch,
            )

            DesktopToastOverlay(
                controller = toastController,
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            DesktopSettingsDialog(
                visible =
                    settingsOpen &&
                        state.transferState !is TransferState.ConfirmingSend &&
                        state.transferState !is TransferState.AwaitingApproval,
                initialTab = settingsTab,
                state = state,
                deviceName = deviceName,
                networkLabel = networkLabel,
                darkTheme = darkTheme,
                busy = isTransferActive,
                onDismiss = { settingsOpen = false },
                onSaveDeviceName = { updated ->
                    deviceName = updated
                    prefs.put(PREF_DEVICE_NAME, updated)
                    toastController.show("Device name saved.", DesktopToastTone.SUCCESS)
                },
                onToggleTheme = onToggleTheme,
                onCheckUpdates = onOpenUpdateDialog,
                onShowToast = toastController::show,
                dispatch = store::dispatch,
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
                localDeviceName = deviceName,
                dispatch = store::dispatch,
                onConfirmedSend = {
                    settingsOpen = false
                    draftResetKey += 1
                    page = DesktopPage.TRANSFER
                },
            )
        }
    }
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
                .hoverable(interactionSource = interactionSource, enabled = enabled)
                .desktopInteractive(interactionSource, CircleShape, enabled = enabled, pressedScale = 0.94f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, palette.controlBorder),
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

private suspend fun <T> runOnSwingLater(block: () -> T): T {
    val result = CompletableDeferred<T>()
    SwingUtilities.invokeLater {
        try {
            result.complete(block())
        } catch (t: Throwable) {
            result.completeExceptionally(t)
        }
    }
    return result.await()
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
