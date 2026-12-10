package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.domain.TransferState

data class DockSatelliteInfo(
    val isIncoming: Boolean,
    val label: String,
)

fun TransferState.toDockSatelliteInfo(): DockSatelliteInfo? =
    when (this) {
        is TransferState.Transferring -> {
            val total = session.items.sumOf { it.sizeBytes }
            val done = session.items.sumOf { it.bytesTransferred }
            val pct = if (total > 0L) ((done.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100) else 0
            DockSatelliteInfo(isIncoming = session.isIncoming, label = "$pct%")
        }

        is TransferState.Paused ->
            DockSatelliteInfo(isIncoming = session.isIncoming, label = "Paused")

        is TransferState.WaitingForPeerApproval ->
            DockSatelliteInfo(isIncoming = session.isIncoming, label = "Waiting")

        is TransferState.AwaitingApproval ->
            DockSatelliteInfo(isIncoming = true, label = "Review")

        is TransferState.ConfirmingSend ->
            DockSatelliteInfo(isIncoming = false, label = "Review")

        else -> null
    }

fun TransferState.isActiveTransferSession(): Boolean =
    this is TransferState.ConfirmingSend ||
        this is TransferState.WaitingForPeerApproval ||
        this is TransferState.AwaitingApproval ||
        this is TransferState.Transferring ||
        this is TransferState.Paused

fun formatDiscoveryStatusLabel(
    isAutoDiscoveryPaused: Boolean,
    peerCount: Int,
): String =
    if (isAutoDiscoveryPaused) {
        "Paused"
    } else {
        "Live · $peerCount nearby"
    }

fun formatSidebarDiscoveryLabel(
    isAutoDiscoveryPaused: Boolean,
    isDiscovering: Boolean,
): String =
    when {
        isAutoDiscoveryPaused -> "Paused"
        isDiscovering -> "Discovering"
        else -> "Idle"
    }
