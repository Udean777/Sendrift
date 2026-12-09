package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.domain.DeviceOS
import kotlin.test.Test
import kotlin.test.assertEquals

class TransferFormattersTest {
    @Test
    fun `formatBytes formats bytes kilobytes megabytes and gigabytes`() {
        assertEquals("0 B", formatBytes(0L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("1.0 KB", formatBytes(1_024L))
        assertEquals("1.5 KB", formatBytes(1_536L))
        assertEquals("1.0 MB", formatBytes(1_048_576L))
        assertEquals("1.0 GB", formatBytes(1_073_741_824L))
    }

    @Test
    fun `formatThroughput appends per-second suffix`() {
        assertEquals("0 B/s", formatThroughput(0L))
        assertEquals("2.0 MB/s", formatThroughput(2_097_152L))
    }

    @Test
    fun `displayLabel returns canonical OS names`() {
        assertEquals("Android", DeviceOS.ANDROID.displayLabel())
        assertEquals("iOS", DeviceOS.IOS.displayLabel())
        assertEquals("macOS", DeviceOS.MACOS.displayLabel())
        assertEquals("Windows", DeviceOS.WINDOWS.displayLabel())
        assertEquals("Linux", DeviceOS.LINUX.displayLabel())
    }
}
