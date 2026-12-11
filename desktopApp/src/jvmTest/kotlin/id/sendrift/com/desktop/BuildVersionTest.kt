package id.sendrift.com.desktop

import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class BuildVersionTest {
    @Test
    fun `reads generated sendrift-version properties resource`() {
        assertNotEquals(BuildVersion.UNKNOWN, BuildVersion.current)
        assertNotEquals("", BuildVersion.current.trim())
    }

    @Test
    fun `readFromStream falls back to unknown on missing or blank version`() {
        assertEquals(BuildVersion.UNKNOWN, BuildVersion.readFromStream(null))
        assertEquals(
            BuildVersion.UNKNOWN,
            BuildVersion.readFromStream(ByteArrayInputStream("version=  \n".toByteArray())),
        )
        assertEquals(
            "2.3.4",
            BuildVersion.readFromStream(ByteArrayInputStream("version=2.3.4\n".toByteArray())),
        )
    }
}
