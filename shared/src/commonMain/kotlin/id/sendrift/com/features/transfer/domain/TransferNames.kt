package id.sendrift.com.features.transfer.domain

internal const val MAX_TRANSFER_INLINE_TEXT_BYTES = 256 * 1024L

internal fun sanitizePeerDisplayName(raw: String): String =
    raw
        .filter { it.code >= 32 && it.code != 127 }
        .trim()
        .take(48)
        .ifBlank { "Nearby Device" }

internal fun sanitizeReceivedFileName(rawName: String): String {
    val leaf = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
    val cleaned =
        buildString(leaf.length) {
            for (ch in leaf) {
                when {
                    ch == '\u0000' || ch.code < 32 || ch.code == 127 -> append('_')
                    ch in setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|') -> append('_')
                    else -> append(ch)
                }
            }
        }.trim('.', ' ')
    return cleaned.takeIf { it.isNotBlank() && it != ".." && it != "." }?.take(180)?.let(::protectReservedFileName) ?: "sendrift_file"
}
