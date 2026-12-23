package id.sendrift.com.desktop

import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import id.sendrift.com.features.update.UpdatePlatform
import id.sendrift.com.ui.platform.ClipboardBridge
import id.sendrift.com.ui.platform.ExternalActionBridge
import id.sendrift.com.ui.platform.FilePickerBridge
import id.sendrift.com.ui.platform.PlatformBridges
import id.sendrift.com.ui.platform.PlatformCapabilities
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.util.UUID
import javax.swing.SwingUtilities

internal fun createDesktopPlatformBridges(
    appVersion: String,
    chooseFiles: (photosOnly: Boolean) -> List<File>,
    chooseFolder: () -> List<Pair<File, String?>>,
): PlatformBridges {
    val filePicker =
        object : FilePickerBridge {
            override val supportsMediaPicker: Boolean = true
            override val supportsFolderPicker: Boolean = true

            override suspend fun pickFiles(): List<TransferItem> {
                val files = runOnSwingLater { chooseFiles(false) }
                return withContext(Dispatchers.IO) {
                    files.mapNotNull { file -> runCatching { file.toTransferItem() }.getOrNull() }
                }
            }

            override suspend fun pickMedia(): List<TransferItem> {
                val files = runOnSwingLater { chooseFiles(true) }
                return withContext(Dispatchers.IO) {
                    files.mapNotNull { file -> runCatching { file.toTransferItem() }.getOrNull() }
                }
            }

            override suspend fun pickFolder(): List<TransferItem> {
                val files = runOnSwingLater { chooseFolder() }
                return withContext(Dispatchers.IO) {
                    files.mapNotNull { (file, rel) -> runCatching { file.toTransferItem(rel) }.getOrNull() }
                }
            }
        }

    val clipboard =
        object : ClipboardBridge {
            override fun copyText(
                label: String,
                text: String,
            ): Boolean =
                runCatching {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                    true
                }.getOrDefault(false)
        }

    val externalAction =
        object : ExternalActionBridge {
            override val supportsOpenFile: Boolean = true
            override val supportsShare: Boolean = false

            override fun openFile(item: TransferItem): Boolean {
                val uri = item.localUri ?: return false
                return openUri(uri, item.mimeType)
            }

            override fun openUri(
                uri: String,
                mimeType: String,
            ): Boolean =
                runCatching {
                    check(Desktop.isDesktopSupported()) { "Desktop actions unsupported" }
                    val desktop = Desktop.getDesktop()
                    val parsed = runCatching { URI(uri) }.getOrNull()
                    val file =
                        when {
                            parsed?.scheme == "file" -> File(parsed)
                            else -> File(uri)
                        }
                    if (file.exists() && desktop.isSupported(Desktop.Action.OPEN)) {
                        desktop.open(file)
                        true
                    } else if (isSafeHttpLink(uri) && desktop.isSupported(Desktop.Action.BROWSE)) {
                        desktop.browse(URI(uri))
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)

            override fun openExternalUrl(url: String): Boolean {
                if (!isSafeHttpLink(url)) return false
                return runCatching {
                    check(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
                    Desktop.getDesktop().browse(URI(url))
                    true
                }.getOrDefault(false)
            }
        }

    return PlatformBridges(
        filePicker = filePicker,
        clipboard = clipboard,
        externalAction = externalAction,
        capabilities =
            PlatformCapabilities(
                appVersion = appVersion,
                isDragAndDropSupported = true,
            ),
    )
}

internal fun detectDesktopUpdatePlatform(): UpdatePlatform {
    val osName = System.getProperty("os.name", "").lowercase()
    return when {
        osName.contains("mac") || osName.contains("darwin") -> UpdatePlatform.MACOS
        osName.contains("win") -> UpdatePlatform.WINDOWS
        else -> UpdatePlatform.LINUX
    }
}

internal fun File.toTransferItem(relativePath: String? = null): TransferItem {
    val path = toPath()
    require(Files.isRegularFile(path) && Files.isReadable(path)) { "Unable to read $name" }
    return TransferItem(
        id = UUID.randomUUID().toString(),
        fileName = name,
        mimeType = Files.probeContentType(path) ?: "application/octet-stream",
        sizeBytes = Files.size(path),
        localUri = path.toUri().toString(),
        relativePath = sanitizeRelativePath(relativePath),
    )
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
