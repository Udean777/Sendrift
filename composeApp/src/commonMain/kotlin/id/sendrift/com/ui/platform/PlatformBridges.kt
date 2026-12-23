package id.sendrift.com.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferSession
import id.sendrift.com.features.transfer.domain.isSafeHttpLink

/**
 * Picks files, media, or folders from the host platform and converts them into
 * [TransferItem] drafts ready for [id.sendrift.com.features.transfer.presentation.SendriftTransferStore].
 */
interface FilePickerBridge {
    val supportsMediaPicker: Boolean
    val supportsFolderPicker: Boolean

    suspend fun pickFiles(): List<TransferItem>

    suspend fun pickMedia(): List<TransferItem> = pickFiles()

    suspend fun pickFolder(): List<TransferItem> = emptyList()
}

/**
 * Copies text snippets, room codes, or invite links to the host clipboard.
 */
interface ClipboardBridge {
    fun copyText(
        label: String,
        text: String,
    ): Boolean
}

/**
 * Launches host-native actions for received items or external links.
 */
interface ExternalActionBridge {
    val supportsOpenFile: Boolean
    val supportsShare: Boolean

    fun openFile(item: TransferItem): Boolean = false

    fun openUri(
        uri: String,
        mimeType: String,
    ): Boolean = false

    fun shareItem(item: TransferItem): Boolean = false

    fun openExternalUrl(url: String): Boolean
}

/**
 * Guard wrapper ensuring [ExternalActionBridge.openExternalUrl] only opens validated HTTP(S) URLs.
 */
fun ExternalActionBridge.openSafeExternalUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (!isSafeHttpLink(trimmed)) return false
    return openExternalUrl(trimmed)
}

/**
 * Host camera/QR scanner integration. Platforms without camera scanning (e.g. Desktop)
 * report [isSupported] = false and render manual invite input instead.
 */
interface QrScannerBridge {
    val isSupported: Boolean

    @Composable
    fun ScannerOverlay(
        visible: Boolean,
        onCodeScanned: (String) -> Unit,
        onDismiss: () -> Unit,
    )
}

/**
 * Synchronizes active transfer session state with OS-level surfaces such as Android
 * foreground notifications, iOS Live Activity, or desktop/web status indicators.
 */
interface NotificationBridge {
    fun syncActiveSession(
        session: TransferSession?,
        isForeground: Boolean,
    )
}

/**
 * Optional back-navigation interception for platforms with hardware/gesture back (Android).
 */
interface BackNavigationBridge {
    @Composable
    fun HandleBack(
        enabled: Boolean,
        onBack: () -> Unit,
    )
}

@Immutable
data class PlatformCapabilities(
    val appVersion: String,
    val isDragAndDropSupported: Boolean = false,
    val isWindowControlInsetNeeded: Boolean = false,
)

@Immutable
data class PlatformBridges(
    val filePicker: FilePickerBridge,
    val clipboard: ClipboardBridge,
    val externalAction: ExternalActionBridge,
    val qrScanner: QrScannerBridge = NoOpQrScannerBridge,
    val notification: NotificationBridge = NoOpNotificationBridge,
    val backNavigation: BackNavigationBridge = NoOpBackNavigationBridge,
    val capabilities: PlatformCapabilities = PlatformCapabilities(appVersion = "1.0.0"),
)

object NoOpQrScannerBridge : QrScannerBridge {
    override val isSupported: Boolean = false

    @Composable
    override fun ScannerOverlay(
        visible: Boolean,
        onCodeScanned: (String) -> Unit,
        onDismiss: () -> Unit,
    ) = Unit
}

object NoOpNotificationBridge : NotificationBridge {
    override fun syncActiveSession(
        session: TransferSession?,
        isForeground: Boolean,
    ) = Unit
}

object NoOpBackNavigationBridge : BackNavigationBridge {
    @Composable
    override fun HandleBack(
        enabled: Boolean,
        onBack: () -> Unit,
    ) = Unit
}

val LocalPlatformBridges =
    staticCompositionLocalOf<PlatformBridges> {
        error("PlatformBridges must be provided via CompositionLocalProvider at the app root.")
    }
