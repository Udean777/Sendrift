package id.sendrift.com.ui.theme

import androidx.compose.ui.graphics.vector.ImageVector
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.bold.ArrowsLeftRight
import com.adamglin.phosphoricons.bold.ClockCounterClockwise
import com.adamglin.phosphoricons.fill.Broadcast
import com.adamglin.phosphoricons.regular.ArrowCircleDown
import com.adamglin.phosphoricons.regular.ArrowDown
import com.adamglin.phosphoricons.regular.ArrowLeft
import com.adamglin.phosphoricons.regular.ArrowRight
import com.adamglin.phosphoricons.regular.ArrowUpRight
import com.adamglin.phosphoricons.regular.ArrowsClockwise
import com.adamglin.phosphoricons.regular.ArrowsLeftRight
import com.adamglin.phosphoricons.regular.Broadcast
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.ClipboardText
import com.adamglin.phosphoricons.regular.Clock
import com.adamglin.phosphoricons.regular.ClockCounterClockwise
import com.adamglin.phosphoricons.regular.CloudCheck
import com.adamglin.phosphoricons.regular.Copy
import com.adamglin.phosphoricons.regular.Desktop
import com.adamglin.phosphoricons.regular.DeviceMobile
import com.adamglin.phosphoricons.regular.DownloadSimple
import com.adamglin.phosphoricons.regular.FileAudio
import com.adamglin.phosphoricons.regular.FilePdf
import com.adamglin.phosphoricons.regular.FileText
import com.adamglin.phosphoricons.regular.FilmStrip
import com.adamglin.phosphoricons.regular.FolderOpen
import com.adamglin.phosphoricons.regular.Gear
import com.adamglin.phosphoricons.regular.Globe
import com.adamglin.phosphoricons.regular.Image
import com.adamglin.phosphoricons.regular.Images
import com.adamglin.phosphoricons.regular.Laptop
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.LockSimple
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import com.adamglin.phosphoricons.regular.Moon
import com.adamglin.phosphoricons.regular.NotePencil
import com.adamglin.phosphoricons.regular.Pause
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.QrCode
import com.adamglin.phosphoricons.regular.SidebarSimple
import com.adamglin.phosphoricons.regular.SlidersHorizontal
import com.adamglin.phosphoricons.regular.Sun
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.UploadSimple
import com.adamglin.phosphoricons.regular.WarningCircle
import com.adamglin.phosphoricons.regular.WifiHigh
import com.adamglin.phosphoricons.regular.X
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.TransferItem
import id.sendrift.com.features.transfer.domain.TransferItemKind

object SendriftIcons {
    val ArrowBack: ImageVector get() = PhosphorIcons.Regular.ArrowLeft
    val ArrowDown: ImageVector get() = PhosphorIcons.Regular.ArrowDown
    val ArrowForward: ImageVector get() = PhosphorIcons.Regular.ArrowRight
    val ArrowOutward: ImageVector get() = PhosphorIcons.Regular.ArrowUpRight
    val Check: ImageVector get() = PhosphorIcons.Regular.Check
    val ChevronRight: ImageVector get() = PhosphorIcons.Regular.CaretRight
    val CheckCircle: ImageVector get() = PhosphorIcons.Regular.CheckCircle
    val Clipboard: ImageVector get() = PhosphorIcons.Regular.ClipboardText
    val Clock: ImageVector get() = PhosphorIcons.Regular.Clock
    val Close: ImageVector get() = PhosphorIcons.Regular.X
    val CloudCheck: ImageVector get() = PhosphorIcons.Regular.CloudCheck
    val Copy: ImageVector get() = PhosphorIcons.Regular.Copy
    val DarkMode: ImageVector get() = PhosphorIcons.Regular.Moon
    val Desktop: ImageVector get() = PhosphorIcons.Regular.Desktop
    val Downloading: ImageVector get() = PhosphorIcons.Regular.ArrowCircleDown
    val ExternalLink: ImageVector get() = PhosphorIcons.Regular.ArrowUpRight
    val File: ImageVector get() = PhosphorIcons.Regular.FolderOpen
    val FileAudio: ImageVector get() = PhosphorIcons.Regular.FileAudio
    val FilePdf: ImageVector get() = PhosphorIcons.Regular.FilePdf
    val FileText: ImageVector get() = PhosphorIcons.Regular.FileText
    val FilmStrip: ImageVector get() = PhosphorIcons.Regular.FilmStrip
    val Filter: ImageVector get() = PhosphorIcons.Regular.SlidersHorizontal
    val Globe: ImageVector get() = PhosphorIcons.Regular.Globe
    val History: ImageVector get() = PhosphorIcons.Regular.ClockCounterClockwise
    val HistoryActive: ImageVector get() = PhosphorIcons.Bold.ClockCounterClockwise
    val Image: ImageVector get() = PhosphorIcons.Regular.Image
    val Laptop: ImageVector get() = PhosphorIcons.Regular.Laptop
    val LightMode: ImageVector get() = PhosphorIcons.Regular.Sun
    val Link: ImageVector get() = PhosphorIcons.Regular.LinkSimple
    val Lock: ImageVector get() = PhosphorIcons.Regular.LockSimple
    val Pause: ImageVector get() = PhosphorIcons.Regular.Pause
    val Phone: ImageVector get() = PhosphorIcons.Regular.DeviceMobile
    val Photo: ImageVector get() = PhosphorIcons.Regular.Images
    val Play: ImageVector get() = PhosphorIcons.Regular.Play
    val QrCode: ImageVector get() = PhosphorIcons.Regular.QrCode
    val Radar: ImageVector get() = PhosphorIcons.Regular.Broadcast
    val RadarActive: ImageVector get() = PhosphorIcons.Fill.Broadcast
    val ReceiveArrow: ImageVector get() = PhosphorIcons.Regular.DownloadSimple
    val Refresh: ImageVector get() = PhosphorIcons.Regular.ArrowsClockwise
    val Search: ImageVector get() = PhosphorIcons.Regular.MagnifyingGlass
    val SendArrow: ImageVector get() = PhosphorIcons.Regular.UploadSimple
    val Settings: ImageVector get() = PhosphorIcons.Regular.Gear
    val Sidebar: ImageVector get() = PhosphorIcons.Regular.SidebarSimple
    val TextNote: ImageVector get() = PhosphorIcons.Regular.NotePencil
    val Transfer: ImageVector get() = PhosphorIcons.Regular.ArrowsLeftRight
    val TransferActive: ImageVector get() = PhosphorIcons.Bold.ArrowsLeftRight
    val Trash: ImageVector get() = PhosphorIcons.Regular.Trash
    val Warning: ImageVector get() = PhosphorIcons.Regular.WarningCircle
    val Wifi: ImageVector get() = PhosphorIcons.Regular.WifiHigh
}

fun deviceOsIcon(os: DeviceOS): ImageVector =
    when (os) {
        DeviceOS.ANDROID, DeviceOS.IOS -> SendriftIcons.Phone
        DeviceOS.MACOS -> SendriftIcons.Laptop
        DeviceOS.WINDOWS, DeviceOS.LINUX -> SendriftIcons.Desktop
        DeviceOS.WEB -> SendriftIcons.Globe
    }

fun transferItemIcon(item: TransferItem): ImageVector =
    when {
        item.kind == TransferItemKind.LINK -> SendriftIcons.Link
        item.kind == TransferItemKind.TEXT -> SendriftIcons.TextNote
        item.mimeType.startsWith("image/") -> SendriftIcons.Image
        item.mimeType.startsWith("video/") -> SendriftIcons.FilmStrip
        item.mimeType.startsWith("audio/") -> SendriftIcons.FileAudio
        item.mimeType == "application/pdf" -> SendriftIcons.FilePdf
        else -> SendriftIcons.FileText
    }
