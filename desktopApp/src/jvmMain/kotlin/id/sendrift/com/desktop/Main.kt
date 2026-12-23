package id.sendrift.com.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import id.sendrift.com.core.di.DesktopSendrift
import id.sendrift.com.desktop.ui.DesktopLifecycleScreen
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.ui.SendriftApp
import id.sendrift.com.ui.theme.SendriftTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.SystemTray
import java.awt.datatransfer.DataFlavor
import java.awt.desktop.AppReopenedListener
import java.awt.desktop.QuitResponse
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import java.io.FilenameFilter
import java.net.InetAddress
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import javax.swing.JFileChooser

private const val PREF_DEVICE_NAME = "device_name"

private val MEDIA_EXTENSIONS =
    setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "mp4", "mov", "mkv", "avi", "webm")

fun main() {
    val desktop = runCatching { DesktopSendrift() }.getOrNull()
    val localDeviceName =
        runCatching {
            InetAddress
                .getLocalHost()
                .hostName
                .substringBefore('.')
                .ifBlank { null }
        }.getOrNull() ?: System.getProperty("os.name", "Desktop")

    application {
        val scope = rememberCoroutineScope()
        var closing by remember { mutableStateOf(false) }
        var windowVisible by remember { mutableStateOf(true) }
        var updateDialogOpen by remember { mutableStateOf(false) }
        val systemDark = isSystemInDarkTheme()
        var darkTheme by remember { mutableStateOf(systemDark) }
        val windowIcon =
            remember {
                runCatching {
                    Thread
                        .currentThread()
                        .contextClassLoader
                        ?.getResourceAsStream("icons/window-icon.png")
                        ?.use { stream -> BitmapPainter(ImageIO.read(stream).toComposeImageBitmap()) }
                }.getOrNull()
            }

        val desktopIntegration = remember { if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null }
        val canReopen = desktopIntegration?.isSupported(Desktop.Action.APP_EVENT_REOPENED) == true
        val isMac = System.getProperty("os.name").startsWith("Mac", ignoreCase = true)
        val hasTray = isMac && desktop != null && windowIcon != null && SystemTray.isSupported()
        val canKeepRunning = desktop != null && (canReopen || hasTray)

        fun quit(response: QuitResponse? = null) {
            if (closing) {
                response?.cancelQuit()
                return
            }
            closing = true
            scope.launch {
                try {
                    desktop?.close()
                } finally {
                    if (response == null) exitApplication() else response.performQuit()
                }
            }
        }

        DisposableEffect(desktopIntegration) {
            val reopenListener = AppReopenedListener { if (!closing) windowVisible = true }
            val canHandleQuit = desktopIntegration?.isSupported(Desktop.Action.APP_QUIT_HANDLER) == true
            if (canReopen) desktopIntegration.addAppEventListener(reopenListener)
            if (canHandleQuit) desktopIntegration.setQuitHandler { _, response -> quit(response) }
            onDispose {
                if (canReopen) desktopIntegration.removeAppEventListener(reopenListener)
                if (canHandleQuit) desktopIntegration.setQuitHandler(null)
            }
        }

        LaunchedEffect(desktop) {
            desktop?.store?.let { store ->
                store.dispatch(SendriftAction.OnForeground)
                store.uiState.collect { state ->
                    if (!closing && state.transferState is TransferState.AwaitingApproval) windowVisible = true
                }
            }
        }

        if (hasTray) {
            Tray(
                icon = windowIcon,
                tooltip = "Sendrift",
                onAction = { if (!closing) windowVisible = true },
                menu = {
                    Item("Open Sendrift", enabled = !closing, onClick = { windowVisible = true })
                    Item(
                        "Check for updates",
                        enabled = !closing,
                        onClick = {
                            windowVisible = true
                            updateDialogOpen = true
                        },
                    )
                    Item("Quit Sendrift", enabled = !closing, onClick = { quit() })
                },
            )
        }

        Window(
            title = "Sendrift",
            icon = windowIcon,
            state = rememberWindowState(width = 1120.dp, height = 740.dp),
            visible = windowVisible,
            onCloseRequest = {
                if (canKeepRunning) windowVisible = false else quit()
            },
        ) {
            val droppedFilesFlow = remember { MutableSharedFlow<List<Pair<File, String?>>>(extraBufferCapacity = 4) }
            LaunchedEffect(window) {
                window.minimumSize = Dimension(360, 560)
                DropTarget(
                    window,
                    object : DropTargetAdapter() {
                        override fun drop(event: DropTargetDropEvent) {
                            runCatching {
                                event.acceptDrop(DnDConstants.ACTION_COPY)
                                val transferable = event.transferable
                                if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                                    @Suppress("UNCHECKED_CAST")
                                    val dropped = transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
                                    val expanded =
                                        dropped
                                            ?.flatMap { root ->
                                                if (root.isDirectory) {
                                                    root
                                                        .walkTopDown()
                                                        .filter { it.isFile }
                                                        .map { file ->
                                                            val rel =
                                                                "${root.name}/${file.relativeTo(
                                                                    root,
                                                                ).path.replace(File.separatorChar, '/')}"
                                                            file to rel
                                                        }.toList()
                                                } else {
                                                    listOf(root to null)
                                                }
                                            }.orEmpty()
                                    if (expanded.isNotEmpty()) {
                                        droppedFilesFlow.tryEmit(expanded)
                                    }
                                    event.dropComplete(true)
                                } else {
                                    event.dropComplete(false)
                                }
                            }.onFailure {
                                runCatching { event.dropComplete(false) }
                            }
                        }
                    },
                )
            }
            LaunchedEffect(windowVisible) {
                if (windowVisible) window.toFront()
            }
            SendriftTheme(darkTheme = darkTheme) {
                Surface(Modifier.fillMaxSize()) {
                    if (closing || desktop == null) {
                        DesktopLifecycleScreen(closing = closing, onClose = ::exitApplication)
                    } else {
                        val prefs = remember { Preferences.userNodeForPackage(BuildVersion::class.java) }
                        val initialDeviceName =
                            remember(localDeviceName) {
                                prefs.get(PREF_DEVICE_NAME, "").takeIf { it.isNotBlank() } ?: localDeviceName
                            }
                        val updatePlatform = remember { detectDesktopUpdatePlatform() }
                        val bridges =
                            remember(window) {
                                createDesktopPlatformBridges(
                                    appVersion = BuildVersion.current,
                                    chooseFiles = { photosOnly ->
                                        val title = if (photosOnly) "Choose photos or videos" else "Choose files to send"
                                        FileDialog(window, title, FileDialog.LOAD).let { picker ->
                                            try {
                                                picker.isMultipleMode = true
                                                if (photosOnly) {
                                                    picker.filenameFilter =
                                                        FilenameFilter { _, name ->
                                                            val ext = name.substringAfterLast('.', "").lowercase()
                                                            ext in MEDIA_EXTENSIONS
                                                        }
                                                }
                                                picker.isVisible = true
                                                picker.files.toList()
                                            } finally {
                                                picker.dispose()
                                            }
                                        }
                                    },
                                    chooseFolder = {
                                        val root: File? =
                                            if (isMac) {
                                                val prev = System.getProperty("apple.awt.fileDialogForDirectories")
                                                System.setProperty("apple.awt.fileDialogForDirectories", "true")
                                                try {
                                                    FileDialog(window, "Choose folder to send", FileDialog.LOAD).let { picker ->
                                                        try {
                                                            picker.isVisible = true
                                                            picker.files.firstOrNull()
                                                        } finally {
                                                            picker.dispose()
                                                        }
                                                    }
                                                } finally {
                                                    if (prev == null) {
                                                        System.clearProperty("apple.awt.fileDialogForDirectories")
                                                    } else {
                                                        System.setProperty("apple.awt.fileDialogForDirectories", prev)
                                                    }
                                                }
                                            } else {
                                                val chooser =
                                                    JFileChooser().apply {
                                                        dialogTitle = "Choose folder to send"
                                                        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                                                        isAcceptAllFileFilterUsed = false
                                                    }
                                                if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                                                    chooser.selectedFile
                                                } else {
                                                    null
                                                }
                                            }
                                        if (root != null && root.isDirectory) {
                                            root
                                                .walkTopDown()
                                                .filter { it.isFile }
                                                .map { file ->
                                                    val rel =
                                                        "${root.name}/${file.relativeTo(
                                                            root,
                                                        ).path.replace(File.separatorChar, '/')}"
                                                    file to rel
                                                }.toList()
                                        } else {
                                            emptyList()
                                        }
                                    },
                                )
                            }
                        val droppedItemsFlow =
                            remember(droppedFilesFlow) {
                                droppedFilesFlow.map { files ->
                                    withContext(Dispatchers.IO) {
                                        files.mapNotNull { (file, rel) ->
                                            runCatching { file.toTransferItem(rel) }.getOrNull()
                                        }
                                    }
                                }
                            }

                        SendriftApp(
                            store = desktop.store,
                            bridges = bridges,
                            updatePlatform = updatePlatform,
                            initialDeviceName = initialDeviceName,
                            onSaveDeviceName = { updated ->
                                prefs.put(PREF_DEVICE_NAME, updated)
                            },
                            updateChecker = desktop.updateChecker,
                            darkTheme = darkTheme,
                            onToggleTheme = { darkTheme = !darkTheme },
                            updateSheetOpen = updateDialogOpen,
                            onUpdateSheetOpenChange = { updateDialogOpen = it },
                            externalStagedItemsFlow = droppedItemsFlow,
                        )
                    }
                }
            }
        }
    }
}
