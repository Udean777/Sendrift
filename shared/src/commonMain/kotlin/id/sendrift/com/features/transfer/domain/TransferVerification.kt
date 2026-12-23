package id.sendrift.com.features.transfer.domain

internal fun generateVerificationCode(sessionId: String): String {
    val hash = sessionId.hashCode().toUInt().toInt()
    val positive = kotlin.math.abs(hash % 10_000)
    return positive.toString().padStart(4, '0')
}
