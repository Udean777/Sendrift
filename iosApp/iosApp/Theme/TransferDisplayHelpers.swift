import Foundation
import Shared

enum TransferDisplayHelpers {
    static func isTransferActive(_ state: TransferState) -> Bool {
        switch onEnum(of: state) {
        case .confirmingSend, .waitingForPeerApproval, .awaitingApproval, .transferring, .paused:
            return true
        case .idle, .discovering, .completed, .error:
            return false
        }
    }

    static func itemSummary(_ items: [TransferItem]) -> String {
        "\(items.count) \(items.count == 1 ? "item" : "items") · \(formatBytes(totalBytes(items)))"
    }

    static func totalBytes(_ items: [TransferItem]) -> Int64 {
        items.reduce(0) { $0 + max(0, $1.sizeBytes) }
    }

    static func transferredBytes(_ items: [TransferItem]) -> Int64 {
        items.reduce(0) { $0 + min(max(0, $1.bytesTransferred), max(0, $1.sizeBytes)) }
    }

    static func progress(_ items: [TransferItem]) -> Double {
        let total = totalBytes(items)
        return total > 0 ? Double(transferredBytes(items)) / Double(total) : 0
    }

    static func connectionLabel(_ peer: PeerDevice) -> String {
        peer.host.hasPrefix("ws-peer:") ? "Via relay" : "Direct connection"
    }

    static func cancellableSessionID(_ state: TransferState) -> String? {
        switch onEnum(of: state) {
        case .transferring(let transfer): transfer.session.sessionId
        case .paused(let transfer): transfer.session.sessionId
        default: nil
        }
    }

    static func discoveryStatusLabel(isAutoDiscoveryPaused: Bool, peerCount: Int) -> String {
        isAutoDiscoveryPaused ? "Paused" : "Live · \(peerCount) nearby"
    }

    static func sidebarDiscoveryLabel(isAutoDiscoveryPaused: Bool, isDiscovering: Bool) -> String {
        if isAutoDiscoveryPaused {
            return "Paused"
        }
        return isDiscovering ? "Discovering" : "Idle"
    }
}
