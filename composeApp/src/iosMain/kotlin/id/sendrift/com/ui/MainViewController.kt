package id.sendrift.com.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import id.sendrift.com.features.update.UpdatePlatform
import id.sendrift.com.ui.platform.ClipboardBridge
import id.sendrift.com.ui.platform.ExternalActionBridge
import id.sendrift.com.ui.platform.FilePickerBridge
import id.sendrift.com.ui.platform.PlatformBridges
import id.sendrift.com.ui.platform.PlatformCapabilities
import id.sendrift.com.ui.platform.QrScannerBridge
import kotlinx.coroutines.CompletableDeferred
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

interface IosHostDelegate {
    fun requestPickFiles(onResult: (List<TransferItem>) -> Unit)

    fun requestPickMedia(onResult: (List<TransferItem>) -> Unit)

    fun requestPickFolder(onResult: (List<TransferItem>) -> Unit)

    fun requestQrScanner(
        onScanned: (String) -> Unit,
        onDismiss: () -> Unit,
    )

    fun saveDeviceName(name: String)
}

fun makeSendriftViewController(
    store: SendriftTransferStore,
    updateChecker: UpdateChecker,
    appVersion: String,
    initialDeviceName: String,
    delegate: IosHostDelegate,
    onAction: (SendriftAction) -> Unit,
): UIViewController =
    ComposeUIViewController {
        val bridges =
            remember(appVersion, delegate) {
                createIosPlatformBridges(
                    appVersion = appVersion,
                    delegate = delegate,
                )
            }
        SendriftApp(
            store = store,
            bridges = bridges,
            updatePlatform = UpdatePlatform.IOS,
            initialDeviceName = initialDeviceName,
            onSaveDeviceName = delegate::saveDeviceName,
            updateChecker = updateChecker,
            onAction = onAction,
        )
    }

private fun createIosPlatformBridges(
    appVersion: String,
    delegate: IosHostDelegate,
): PlatformBridges {
    val filePicker =
        object : FilePickerBridge {
            override val supportsMediaPicker: Boolean = true
            override val supportsFolderPicker: Boolean = true

            override suspend fun pickFiles(): List<TransferItem> {
                val deferred = CompletableDeferred<List<TransferItem>>()
                delegate.requestPickFiles { items -> deferred.complete(items) }
                return deferred.await()
            }

            override suspend fun pickMedia(): List<TransferItem> {
                val deferred = CompletableDeferred<List<TransferItem>>()
                delegate.requestPickMedia { items -> deferred.complete(items) }
                return deferred.await()
            }

            override suspend fun pickFolder(): List<TransferItem> {
                val deferred = CompletableDeferred<List<TransferItem>>()
                delegate.requestPickFolder { items -> deferred.complete(items) }
                return deferred.await()
            }
        }

    val clipboard =
        object : ClipboardBridge {
            override fun copyText(
                label: String,
                text: String,
            ): Boolean {
                UIPasteboard.generalPasteboard.string = text
                return true
            }
        }

    val externalAction =
        object : ExternalActionBridge {
            override val supportsOpenFile: Boolean = true
            override val supportsShare: Boolean = true

            override fun openFile(item: TransferItem): Boolean {
                val uri = item.localUri ?: return false
                return openUri(uri, item.mimeType)
            }

            override fun openUri(
                uri: String,
                mimeType: String,
            ): Boolean {
                if (isSafeHttpLink(uri)) return openExternalUrl(uri)
                return shareUrl(uri)
            }

            override fun shareItem(item: TransferItem): Boolean {
                val uri = item.localUri ?: return false
                return shareUrl(uri)
            }

            override fun openExternalUrl(url: String): Boolean {
                if (!isSafeHttpLink(url)) return false
                val nsUrl = NSURL.URLWithString(url) ?: return false
                return UIApplication.sharedApplication.openURL(nsUrl)
            }
        }

    val qrScanner =
        object : QrScannerBridge {
            override val isSupported: Boolean = true

            @Composable
            override fun ScannerOverlay(
                visible: Boolean,
                onCodeScanned: (String) -> Unit,
                onDismiss: () -> Unit,
            ) {
                var active by remember { mutableStateOf(false) }
                LaunchedEffect(visible) {
                    if (visible && !active) {
                        active = true
                        delegate.requestQrScanner(
                            onScanned = { code ->
                                active = false
                                onCodeScanned(code)
                            },
                            onDismiss = {
                                active = false
                                onDismiss()
                            },
                        )
                    } else if (!visible) {
                        active = false
                    }
                }
            }
        }

    return PlatformBridges(
        filePicker = filePicker,
        clipboard = clipboard,
        externalAction = externalAction,
        qrScanner = qrScanner,
        capabilities = PlatformCapabilities(appVersion = appVersion),
    )
}

private fun shareUrl(rawUri: String): Boolean {
    val nsUrl =
        if (rawUri.contains("://")) {
            NSURL.URLWithString(rawUri)
        } else {
            NSURL.fileURLWithPath(rawUri)
        } ?: return false
    val rootController = topViewController() ?: return false
    val sheet = UIActivityViewController(activityItems = listOf(nsUrl), applicationActivities = null)
    sheet.popoverPresentationController?.sourceView = rootController.view
    rootController.presentViewController(sheet, animated = true, completion = null)
    return true
}

private fun topViewController(): UIViewController? {
    val keyWindow = UIApplication.sharedApplication.keyWindow ?: return null
    var top = keyWindow.rootViewController
    while (top?.presentedViewController != null) {
        top = top.presentedViewController
    }
    return top
}
