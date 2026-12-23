@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package id.sendrift.com.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import id.sendrift.com.core.di.ensureKoinStartedForWeb
import id.sendrift.com.features.transfer.data.BrowserFileHandle
import id.sendrift.com.features.transfer.data.WebPickedFileRegistry
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind
import id.sendrift.com.features.transfer.domain.isSafeHttpLink
import id.sendrift.com.features.transfer.domain.sanitizeRelativePath
import id.sendrift.com.features.transfer.presentation.SendriftAction
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import id.sendrift.com.features.update.UpdatePlatform
import id.sendrift.com.ui.platform.ClipboardBridge
import id.sendrift.com.ui.platform.ExternalActionBridge
import id.sendrift.com.ui.platform.FilePickerBridge
import id.sendrift.com.ui.platform.PlatformBridges
import id.sendrift.com.ui.platform.PlatformCapabilities
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.random.Random

@JsFun("() => window.__SENDRIFT_SIGNALING_URL__ || 'ws://localhost:8787/ws'")
private external fun jsReadSignalingUrl(): String

@JsFun("() => window.__SENDRIFT_APP_VERSION__ || '1.0.0'")
private external fun jsReadAppVersion(): String

@JsFun("(key) => { try { return localStorage.getItem(key) || ''; } catch (_) { return ''; } }")
private external fun jsLocalStorageGet(key: String): String

@JsFun("(key, value) => { try { localStorage.setItem(key, value); } catch (_) {} }")
private external fun jsLocalStorageSet(
    key: String,
    value: String,
)

@JsFun("() => navigator.userAgent || ''")
private external fun jsUserAgent(): String

@JsFun("() => window.location.href || ''")
private external fun jsLocationHref(): String

@JsFun(
    "(accept, directory, onFiles) => {" +
        " const input = document.createElement('input');" +
        " input.type = 'file';" +
        " input.multiple = true;" +
        " if (accept) input.accept = accept;" +
        " if (directory) { input.webkitdirectory = true; input.directory = true; }" +
        " let settled = false;" +
        " const finish = (list) => { if (settled) return; settled = true; onFiles(list); };" +
        " input.onchange = () => finish(Array.from(input.files || []));" +
        " input.oncancel = () => finish([]);" +
        " window.addEventListener('focus', () => setTimeout(() => {" +
        " if (!settled && (!input.files || input.files.length === 0)) finish([]);" +
        " }, 400), { once: true });" +
        " input.click();" +
        " }",
)
private external fun jsPickBrowserFiles(
    accept: String,
    directory: Boolean,
    onFiles: (JsArray<BrowserFileHandle>) -> Unit,
)

@JsFun("(file) => file.webkitRelativePath || ''")
private external fun jsFileRelativePath(file: BrowserFileHandle): String

@JsFun("(text) => { try { navigator.clipboard?.writeText(text); return true; } catch (_) { return false; } }")
private external fun jsCopyText(text: String): Boolean

@JsFun("(url) => { window.open(url, '_blank', 'noopener,noreferrer'); }")
private external fun jsOpenExternalUrl(url: String)

@JsFun(
    "(url, fileName) => {" +
        " const a = document.createElement('a');" +
        " a.href = url;" +
        " if (fileName) a.download = fileName;" +
        " a.rel = 'noopener noreferrer';" +
        " document.body.appendChild(a);" +
        " a.click();" +
        " a.remove();" +
        " }",
)
private external fun jsDownloadBlobUrl(
    url: String,
    fileName: String,
)

@JsFun(
    "(elementId, onDrop) => {" +
        " const el = document.getElementById(elementId);" +
        " if (!el) return;" +
        " el.addEventListener('dragover', (e) => { e.preventDefault(); });" +
        " el.addEventListener('drop', (e) => {" +
        "  e.preventDefault();" +
        "  const files = Array.from(e.dataTransfer?.files || []);" +
        "  if (files.length > 0) onDrop(files);" +
        " });" +
        " }",
)
private external fun jsAttachDropListener(
    elementId: String,
    onDrop: (JsArray<BrowserFileHandle>) -> Unit,
)

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val savedId =
        jsLocalStorageGet("sendrift.peerId").ifBlank {
            val generated = "web-${Random.nextInt(100_000, 999_999)}"
            jsLocalStorageSet("sendrift.peerId", generated)
            generated
        }
    val initialDeviceName =
        jsLocalStorageGet("sendrift.deviceName").ifBlank {
            detectFriendlyBrowserName(jsUserAgent())
        }
    val signalingUrl = jsReadSignalingUrl()
    val koin =
        ensureKoinStartedForWeb(
            webSignalingUrl = signalingUrl,
            localDeviceId = savedId,
            localDeviceName = initialDeviceName,
        )
    val store = koin.get<SendriftTransferStore>()
    val updateChecker = koin.get<UpdateChecker>()
    store.dispatch(SendriftAction.OnForeground)

    extractRoomFromUrl(jsLocationHref())?.let { roomInput ->
        store.dispatch(SendriftAction.SetRelayRoom(roomInput))
    }

    val droppedItemsFlow = MutableSharedFlow<List<TransferItem>>(extraBufferCapacity = 4)
    jsAttachDropListener("sendrift-app-root") { files ->
        val items = convertBrowserFiles(files, TransferItemKind.FILE)
        if (items.isNotEmpty()) {
            droppedItemsFlow.tryEmit(items)
        }
    }

    val bridges =
        createWebPlatformBridges(
            appVersion = jsReadAppVersion(),
        )

    ComposeViewport(viewportContainerId = "sendrift-app-root") {
        SendriftApp(
            store = store,
            bridges = bridges,
            updatePlatform = UpdatePlatform.WEB,
            initialDeviceName = initialDeviceName,
            onSaveDeviceName = { updated ->
                jsLocalStorageSet("sendrift.deviceName", updated)
            },
            updateChecker = updateChecker,
            externalStagedItemsFlow = droppedItemsFlow,
        )
    }
}

private fun createWebPlatformBridges(appVersion: String): PlatformBridges {
    val filePicker =
        object : FilePickerBridge {
            override val supportsMediaPicker: Boolean = true
            override val supportsFolderPicker: Boolean = true

            override suspend fun pickFiles(): List<TransferItem> =
                pickViaBrowser(accept = "", directory = false, kind = TransferItemKind.FILE)

            override suspend fun pickMedia(): List<TransferItem> =
                pickViaBrowser(accept = "image/*,video/*", directory = false, kind = TransferItemKind.MEDIA)

            override suspend fun pickFolder(): List<TransferItem> =
                pickViaBrowser(accept = "", directory = true, kind = TransferItemKind.FILE)
        }

    val clipboard =
        object : ClipboardBridge {
            override fun copyText(
                label: String,
                text: String,
            ): Boolean = jsCopyText(text)
        }

    val externalAction =
        object : ExternalActionBridge {
            override val supportsOpenFile: Boolean = true
            override val supportsShare: Boolean = false

            override fun openFile(item: TransferItem): Boolean {
                val uri = item.localUri ?: return false
                if (uri.startsWith("blob:")) {
                    jsDownloadBlobUrl(uri, item.fileName)
                    return true
                }
                return openExternalUrl(uri)
            }

            override fun openUri(
                uri: String,
                mimeType: String,
            ): Boolean {
                if (uri.startsWith("blob:")) {
                    jsDownloadBlobUrl(uri, "sendrift-download")
                    return true
                }
                return openExternalUrl(uri)
            }

            override fun openExternalUrl(url: String): Boolean {
                if (!isSafeHttpLink(url)) return false
                jsOpenExternalUrl(url)
                return true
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

private suspend fun pickViaBrowser(
    accept: String,
    directory: Boolean,
    kind: TransferItemKind,
): List<TransferItem> {
    val deferred = CompletableDeferred<List<TransferItem>>()
    jsPickBrowserFiles(accept, directory) { files ->
        deferred.complete(convertBrowserFiles(files, kind))
    }
    return deferred.await()
}

private fun convertBrowserFiles(
    files: JsArray<BrowserFileHandle>,
    kind: TransferItemKind,
): List<TransferItem> {
    val items = mutableListOf<TransferItem>()
    for (i in 0 until files.length) {
        val file = files[i] ?: continue
        val uri = WebPickedFileRegistry.register(file)
        val relPath = sanitizeRelativePath(jsFileRelativePath(file))
        items +=
            TransferItem(
                id = "web-item-$i-${file.name.hashCode()}",
                fileName = file.name.ifBlank { "file" },
                mimeType = file.type.ifBlank { "application/octet-stream" },
                sizeBytes = file.size.toLong().coerceAtLeast(0L),
                localUri = uri,
                kind = kind,
                relativePath = relPath,
            )
    }
    return items
}

private fun extractRoomFromUrl(href: String): String? {
    if (href.contains("#invite=")) return href
    val hashRoom = href.substringAfter("#room=", "").substringBefore('&')
    if (hashRoom.isNotBlank()) return hashRoom
    val queryRoom = href.substringAfter("?room=", "").substringBefore('&').substringBefore('#')
    return queryRoom.takeIf { it.isNotBlank() }
}

private fun detectFriendlyBrowserName(ua: String): String =
    when {
        "Edg/" in ua -> "Edge Browser"
        "Chrome/" in ua -> "Chrome Browser"
        "Firefox/" in ua -> "Firefox Browser"
        "Safari/" in ua -> "Safari Browser"
        else -> "Web Browser"
    }
