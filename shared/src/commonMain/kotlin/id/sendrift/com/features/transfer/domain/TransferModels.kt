package id.sendrift.com.features.transfer.domain

import io.ktor.http.Url
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
enum class DeviceOS {
    ANDROID,
    IOS,
    MACOS,
    WINDOWS,
    LINUX,
    WEB,
}

@Serializable
data class PeerDevice(
    val id: String,
    val name: String,
    val os: DeviceOS,
    val host: String,
    val port: Int,
    val isTrusted: Boolean = false,
    @Transient val isRelay: Boolean = false,
)

@Serializable
enum class TransferItemKind {
    FILE,
    MEDIA,
    TEXT,
    LINK,
}

@Serializable
data class TransferItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bytesTransferred: Long = 0L,
    val localUri: String? = null,
    val kind: TransferItemKind = TransferItemKind.FILE,
    val textContent: String? = null,
    val relativePath: String? = null,
) {
    val progress: Float
        get() =
            when {
                sizeBytes <= 0L && bytesTransferred > 0L -> 1f
                sizeBytes <= 0L -> 0f
                else -> (bytesTransferred.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
            }
}

fun isSafeHttpLink(rawText: String): Boolean {
    if (rawText.any { it.isWhitespace() || it.code < 32 || it.code == 127 || it == '\\' }) return false
    if (!rawText.startsWith("http://", ignoreCase = true) && !rawText.startsWith("https://", ignoreCase = true)) return false
    if (rawText
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .isBlank()
    ) {
        return false
    }
    return runCatching {
        val url = Url(rawText)
        url.host.isNotBlank() && url.user == null && url.password == null && url.port in 1..65535
    }.getOrDefault(false)
}

fun detectTextTransferKind(rawText: String): TransferItemKind {
    val trimmed = rawText.trim()
    if (!isSafeHttpLink(trimmed)) {
        return TransferItemKind.TEXT
    }
    val lower = trimmed.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
        return TransferItemKind.TEXT
    }
    val hostPart =
        trimmed
            .substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
    val hostOnly = hostPart.substringBefore(':')
    return if (hostOnly.isNotBlank() && ('.' in hostOnly || hostOnly.equals("localhost", ignoreCase = true))) {
        TransferItemKind.LINK
    } else {
        TransferItemKind.TEXT
    }
}

internal fun protectReservedFileName(name: String): String {
    val stem = name.substringBefore('.').trimEnd().uppercase()
    val reserved =
        stem in setOf("CON", "PRN", "AUX", "NUL") ||
            stem.matches(Regex("(COM|LPT)[1-9¹²³]"))
    return if (reserved) "_$name" else name
}

fun sanitizeRelativePath(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val parts =
        raw
            .replace('\\', '/')
            .split('/')
            .map { segment ->
                buildString(segment.length) {
                    for (ch in segment.trim()) {
                        if (ch != '\u0000' && ch.code >= 32 && ch.code != 127 && ch !in setOf(':', '*', '?', '"', '<', '>', '|')) {
                            append(ch)
                        }
                    }
                }.trim('.', ' ').let(::protectReservedFileName)
            }.filter { it.isNotBlank() && it != "." && it != ".." }
    if (parts.size < 2) return null
    return parts.joinToString("/").take(512)
}

fun extractRootFolderName(items: List<TransferItem>): String? {
    if (items.isEmpty()) return null
    val roots =
        items
            .mapNotNull { item ->
                sanitizeRelativePath(item.relativePath)?.substringBefore('/')?.takeIf { it.isNotBlank() }
            }.toSet()
    return if (roots.size == 1 && items.all { sanitizeRelativePath(it.relativePath) != null }) {
        roots.first()
    } else {
        null
    }
}

fun createTextTransferItem(
    id: String,
    rawText: String,
): TransferItem {
    val normalized = rawText.trim()
    val kind = detectTextTransferKind(normalized)
    val byteCount =
        normalized
            .encodeToByteArray()
            .size
            .toLong()
            .coerceAtLeast(1L)
    val fileName =
        when (kind) {
            TransferItemKind.LINK -> {
                val host =
                    normalized
                        .substringAfter("://", "")
                        .substringBefore('/')
                        .substringBefore('?')
                        .substringBefore('#')
                        .substringBefore(':')
                        .trim()
                if (host.isNotBlank()) "Link ($host)" else "Shared link"
            }

            TransferItemKind.TEXT,
            TransferItemKind.FILE,
            TransferItemKind.MEDIA,
            -> {
                val firstLine =
                    normalized
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        ?.trim()
                        .orEmpty()
                val snippet =
                    if (firstLine.length > 32) {
                        firstLine.take(32).trimEnd()
                    } else {
                        firstLine
                    }
                if (snippet.isNotBlank()) "Note - $snippet" else "Shared note"
            }
        }
    return TransferItem(
        id = id,
        fileName = fileName,
        mimeType = "text/plain; charset=utf-8",
        sizeBytes = byteCount,
        bytesTransferred = 0L,
        localUri = null,
        kind = kind,
        textContent = normalized,
    )
}

const val MAX_TEXT_PREVIEW_BYTES = 64 * 1024L

private val TEXT_LIKE_EXTENSIONS =
    setOf("txt", "md", "markdown", "json", "csv", "log", "xml", "yaml", "yml", "url")

fun isTextLikeFile(
    fileName: String,
    mimeType: String,
): Boolean {
    val normalizedMime = mimeType.substringBefore(';').trim().lowercase()
    if (
        normalizedMime.startsWith("text/") ||
        normalizedMime == "application/json" ||
        normalizedMime == "application/xml" ||
        normalizedMime == "application/x-yaml"
    ) {
        return true
    }
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return ext in TEXT_LIKE_EXTENSIONS
}

@Serializable
data class TransferSession(
    val sessionId: String,
    val peer: PeerDevice,
    val items: List<TransferItem>,
    val isIncoming: Boolean,
)

sealed interface DiscoveryStatus {
    data object Idle : DiscoveryStatus

    data class Scanning(
        val peers: List<PeerDevice>,
    ) : DiscoveryStatus

    data class PermissionDenied(
        val message: String,
    ) : DiscoveryStatus

    data class Error(
        val message: String,
        val retryable: Boolean,
    ) : DiscoveryStatus
}

enum class TransferEndKind {
    DECLINED,
    CANCELLED,
    EXPIRED,
}

data class TransferEndNotice(
    val kind: TransferEndKind,
    val message: String,
)

sealed interface TransferState {
    data object Idle : TransferState

    data class Discovering(
        val peers: List<PeerDevice>,
    ) : TransferState

    data class ConfirmingSend(
        val session: TransferSession,
    ) : TransferState

    data class WaitingForPeerApproval(
        val session: TransferSession,
        val verificationCode: String = "",
        val expiresAtMs: Long = 0L,
    ) : TransferState

    data class AwaitingApproval(
        val session: TransferSession,
        val verificationCode: String = "",
        val expiresAtMs: Long = 0L,
    ) : TransferState

    data class Transferring(
        val session: TransferSession,
        val throughputBytesPerSecond: Long,
        val canPause: Boolean = true,
    ) : TransferState

    data class Paused(
        val session: TransferSession,
    ) : TransferState

    data class Completed(
        val session: TransferSession,
        val durationMs: Long,
    ) : TransferState

    data class Error(
        val message: String,
        val retryable: Boolean,
        val session: TransferSession? = null,
    ) : TransferState
}

sealed interface TransferIntent {
    data object StartDiscovery : TransferIntent

    data object StopDiscovery : TransferIntent

    data object RefreshDiscovery : TransferIntent

    data class UpdateDeviceName(
        val name: String,
    ) : TransferIntent

    data object CreateRelayInvite : TransferIntent

    data class SetRelayRoom(
        val code: String?,
    ) : TransferIntent

    data class SetForeground(
        val isForeground: Boolean,
    ) : TransferIntent

    data class PrepareOutgoingTransfer(
        val peer: PeerDevice,
        val items: List<TransferItem>,
    ) : TransferIntent

    data class RetryOutgoingTransfer(
        val sessionId: String,
        val peer: PeerDevice,
    ) : TransferIntent

    data class ConfirmOutgoingTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class CancelOutgoingConfirmation(
        val sessionId: String,
    ) : TransferIntent

    data class SelectPeerAndSend(
        val peer: PeerDevice,
        val items: List<TransferItem>,
    ) : TransferIntent

    data class ReceiveIncomingRequest(
        val session: TransferSession,
        val verificationCode: String = "",
        val expiresAtMs: Long = 0L,
    ) : TransferIntent

    data class AcceptTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class DeclineTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class PauseTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class ResumeTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class CancelTransfer(
        val sessionId: String,
    ) : TransferIntent

    data class InterruptTransfer(
        val sessionId: String,
        val reason: String,
    ) : TransferIntent

    data object ResetToIdle : TransferIntent
}
