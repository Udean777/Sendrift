package id.sendrift.com.features.transfer.data.relay

import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.operations.IvAuthenticatedCipher
import dev.whyoleg.cryptography.random.CryptographyRandom
import id.sendrift.com.features.transfer.data.WsPeerSummaryDto
import io.ktor.http.Url
import io.ktor.http.encodedPath
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64

internal class PrivateRelayInvitation(
    val pairId: String,
    val token: String,
    val encodedKey: String,
    val isHost: Boolean,
) {
    fun format(): String = "${if (isHost) "SD2H" else "SD2"}.$pairId.$token.$encodedKey"

    companion object {
        private val format =
            Regex("(SD2H?)\\.([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})\\.([A-Za-z0-9_-]{43})\\.([A-Za-z0-9_-]{43})")

        fun parse(input: String): PrivateRelayInvitation? {
            if (input.length > 2048) return null
            val trimmed = input.trim()
            val candidate =
                if (trimmed.startsWith("#invite=")) {
                    trimmed.removePrefix("#invite=")
                } else if ("#invite=" in trimmed) {
                    val url = runCatching { Url(trimmed) }.getOrNull() ?: return null
                    val scheme = url.protocol.name
                    val validLocation =
                        (
                            (scheme == "http" || scheme == "https") &&
                                url.host.isNotBlank() &&
                                url.encodedPath.trimEnd('/') == "/app"
                        ) ||
                            (scheme == "sendrift" && url.host == "join" && url.encodedPath.trimEnd('/').isEmpty())
                    if (!validLocation || url.user != null || url.password != null || !url.fragment.startsWith("invite=")) return null
                    url.fragment.removePrefix("invite=")
                } else {
                    trimmed
                }
            val match = format.matchEntire(candidate) ?: return null
            val (prefix, pair, token, key) = match.destructured
            return PrivateRelayInvitation(pair, token, key, prefix == "SD2H")
        }
    }
}

internal fun privateRelayRandomKey(): String =
    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(CryptographyRandom.nextBytes(32))

// Each cipher direction uses fresh connection IDs and a strictly increasing nonce counter.
@OptIn(DelicateCryptographyApi::class)
internal class PrivateRelaySession(
    invitation: PrivateRelayInvitation,
    val localPeerId: String =
        (if (invitation.isHost) "h" else "g") +
            CryptographyRandom.nextBytes(16).toHexString(),
) {
    private val pair = invitation.pairId
    private val otherRole = if (invitation.isHost) 'g' else 'h'
    private val secret = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).decode(invitation.encodedKey)
    private val mutex = Mutex()
    private val channels = mutableMapOf<String, DirectionalChannel>()
    val announced = mutableMapOf<String, WsPeerSummaryDto>()
    val verified = mutableSetOf<String>()

    suspend fun seal(
        peerId: String,
        payload: ByteArray,
    ): ByteArray =
        mutex.withLock {
            val channel = channel(peerId)
            val sequence = channel.sent
            check(sequence <= MAX_SEQUENCE) { "Private relay message limit reached" }
            val header = header(sequence)
            val ciphertext = channel.sendCipher.encryptWithIv(nonce(header), payload, header)
            channel.sent++
            header + ciphertext
        }

    suspend fun open(
        peerId: String,
        packet: ByteArray,
    ): ByteArray =
        mutex.withLock {
            val channel = channel(peerId)
            require(packet.size >= 21 && packet[0] == VERSION)
            val header = packet.copyOfRange(0, HEADER_SIZE)
            require(header.contentEquals(header(channel.received))) { "Unexpected private relay sequence" }
            val plaintext = channel.receiveCipher.decryptWithIv(nonce(header), packet.copyOfRange(HEADER_SIZE, packet.size), header)
            channel.received++
            plaintext
        }

    private suspend fun channel(peerId: String): DirectionalChannel {
        channels[peerId]?.let { return it }
        require(peerId.firstOrNull() == otherRole && PEER_ID.matches(peerId))
        require(channels.size < 32) { "Too many private relay connections" }
        val provider = CryptographyProvider.Default
        val hkdf = provider.get(HKDF)
        val aes = provider.get(AES.GCM)

        suspend fun key(
            from: String,
            to: String,
        ) = aes
            .keyDecoder()
            .decodeFromByteArray(
                AES.Key.Format.RAW,
                hkdf
                    .secretDerivation(
                        digest = SHA256,
                        outputSize = 256.bits,
                        salt = pair.encodeToByteArray(),
                        info = "sendrift/relay/v2/$from/$to".encodeToByteArray(),
                    ).deriveSecretToByteArray(secret),
            ).cipher()
        return DirectionalChannel(key(localPeerId, peerId), key(peerId, localPeerId)).also { channels[peerId] = it }
    }

    private fun header(sequence: Long): ByteArray {
        require(sequence in 0L..MAX_SEQUENCE)
        return byteArrayOf(VERSION, (sequence shr 24).toByte(), (sequence shr 16).toByte(), (sequence shr 8).toByte(), sequence.toByte())
    }

    private fun nonce(header: ByteArray): ByteArray = ByteArray(12).also { header.copyInto(it, 8, 1) }

    private class DirectionalChannel(
        val sendCipher: IvAuthenticatedCipher,
        val receiveCipher: IvAuthenticatedCipher,
        var sent: Long = 0,
        var received: Long = 0,
    )

    companion object {
        private const val VERSION: Byte = 2
        private const val HEADER_SIZE = 5
        private const val MAX_SEQUENCE = 0xffff_ffffL
        private val PEER_ID = Regex("[hg][a-f0-9]{32}")

        fun isPrivatePeer(peerId: String): Boolean = PEER_ID.matches(peerId)
    }
}
