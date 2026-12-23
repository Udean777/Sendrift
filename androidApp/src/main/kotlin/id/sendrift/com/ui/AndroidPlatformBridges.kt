package id.sendrift.com.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.ui.components.QrScannerDialog
import id.sendrift.com.ui.platform.BackNavigationBridge
import id.sendrift.com.ui.platform.ClipboardBridge
import id.sendrift.com.ui.platform.ExternalActionBridge
import id.sendrift.com.ui.platform.FilePickerBridge
import id.sendrift.com.ui.platform.PlatformBridges
import id.sendrift.com.ui.platform.PlatformCapabilities
import id.sendrift.com.ui.platform.QrScannerBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

@Composable
internal fun rememberAndroidPlatformBridges(appVersion: String): PlatformBridges {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val pendingPick = remember { arrayOfNulls<CompletableDeferred<List<TransferItem>>>(1) }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            val deferred = pendingPick[0]
            pendingPick[0] = null
            if (deferred == null) return@rememberLauncherForActivityResult
            if (uris.isEmpty()) {
                deferred.complete(emptyList())
            } else {
                scope.launch {
                    deferred.complete(resolveTransferItems(context, uris, TransferItemKind.FILE))
                }
            }
        }

    val mediaPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia(),
        ) { uris ->
            val deferred = pendingPick[0]
            pendingPick[0] = null
            if (deferred == null) return@rememberLauncherForActivityResult
            if (uris.isEmpty()) {
                deferred.complete(emptyList())
            } else {
                scope.launch {
                    deferred.complete(resolveTransferItems(context, uris, TransferItemKind.MEDIA))
                }
            }
        }

    val folderPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { treeUri ->
            val deferred = pendingPick[0]
            pendingPick[0] = null
            if (deferred == null) return@rememberLauncherForActivityResult
            if (treeUri == null) {
                deferred.complete(emptyList())
            } else {
                scope.launch {
                    deferred.complete(resolveFolderTransferItems(context, treeUri))
                }
            }
        }

    return remember(context, appVersion) {
        val filePicker =
            object : FilePickerBridge {
                override val supportsMediaPicker: Boolean = true
                override val supportsFolderPicker: Boolean = true

                override suspend fun pickFiles(): List<TransferItem> {
                    pendingPick[0]?.cancel()
                    val deferred = CompletableDeferred<List<TransferItem>>()
                    pendingPick[0] = deferred
                    filePickerLauncher.launch(arrayOf("*/*"))
                    return deferred.await()
                }

                override suspend fun pickMedia(): List<TransferItem> {
                    pendingPick[0]?.cancel()
                    val deferred = CompletableDeferred<List<TransferItem>>()
                    pendingPick[0] = deferred
                    mediaPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
                    return deferred.await()
                }

                override suspend fun pickFolder(): List<TransferItem> {
                    pendingPick[0]?.cancel()
                    val deferred = CompletableDeferred<List<TransferItem>>()
                    pendingPick[0] = deferred
                    folderPickerLauncher.launch(null)
                    return deferred.await()
                }
            }

        val clipboard =
            object : ClipboardBridge {
                override fun copyText(
                    label: String,
                    text: String,
                ): Boolean =
                    runCatching {
                        val manager =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                ?: return false
                        manager.setPrimaryClip(ClipData.newPlainText(label, text))
                        true
                    }.getOrDefault(false)
            }

        val externalAction =
            object : ExternalActionBridge {
                override val supportsOpenFile: Boolean = true
                override val supportsShare: Boolean = false

                override fun openFile(item: TransferItem): Boolean {
                    val uri = item.localUri ?: return false
                    return openUriExternal(context, uri, item.mimeType)
                }

                override fun openUri(
                    uri: String,
                    mimeType: String,
                ): Boolean = openUriExternal(context, uri, mimeType)

                override fun openExternalUrl(url: String): Boolean {
                    if (!isSafeHttpLink(url)) return false
                    return runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        true
                    }.getOrDefault(false)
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
                    QrScannerDialog(
                        visible = visible,
                        onDismiss = onDismiss,
                        onScanned = onCodeScanned,
                    )
                }
            }

        val backNavigation =
            object : BackNavigationBridge {
                @Composable
                override fun HandleBack(
                    enabled: Boolean,
                    onBack: () -> Unit,
                ) {
                    BackHandler(enabled = enabled, onBack = onBack)
                }
            }

        PlatformBridges(
            filePicker = filePicker,
            clipboard = clipboard,
            externalAction = externalAction,
            qrScanner = qrScanner,
            backNavigation = backNavigation,
            capabilities = PlatformCapabilities(appVersion = appVersion),
        )
    }
}

internal fun readInstalledVersionName(context: Context): String =
    runCatching {
        val pm = context.packageManager
        val packageInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
        packageInfo.versionName?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"
    }.getOrDefault("unknown")
