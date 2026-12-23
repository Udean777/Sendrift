package id.sendrift.com.features.transfer.data

import id.sendrift.com.features.transfer.data.relay.PrivateRelayInvitation
import id.sendrift.com.features.transfer.data.relay.PrivateRelaySession
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PrivateRelaySessionTest {
    @Test
    fun agreesWithWebOnEncryptedFrameAndRejectsDuplicateSequence() =
        runTest {
            val pairId = "00000000-0000-0000-0000-000000000001"
            val key = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            val hostId = "h" + "01".repeat(16)
            val guestId = "g" + "02".repeat(16)
            val host = PrivateRelaySession(PrivateRelayInvitation(pairId, "", key, true), hostId)
            val guest = PrivateRelaySession(PrivateRelayInvitation(pairId, "", key, false), guestId)
            val message = "Sendrift v2".encodeToByteArray()

            val packet = host.seal(guestId, message)

            assertEquals("02000000004cca9509899fc461fcfe5a1fb1bbfee4b6c4c3962363362958ff98", packet.toHexString())
            assertContentEquals(message, guest.open(hostId, packet))
            assertFailsWith<IllegalArgumentException> { guest.open(hostId, packet) }
        }

    @Test
    fun rejectsUnexpectedInvitationLocations() {
        val pairId = "00000000-0000-0000-0000-000000000001"
        val key = "A".repeat(43)
        val invite = "SD2.$pairId.$key.$key"
        assertNotNull(PrivateRelayInvitation.parse(invite))
        assertNotNull(PrivateRelayInvitation.parse("https://custom.example/app#invite=$invite"))
        assertNotNull(PrivateRelayInvitation.parse("#invite=$invite"))
        assertNull(PrivateRelayInvitation.parse("javascript:foo#invite=$invite"))
        assertNull(PrivateRelayInvitation.parse("file:///app#invite=$invite"))
        assertNull(PrivateRelayInvitation.parse("https://custom.example/other#invite=$invite"))
        assertNull(PrivateRelayInvitation.parse("https://user@custom.example/app#invite=$invite"))
    }
}
