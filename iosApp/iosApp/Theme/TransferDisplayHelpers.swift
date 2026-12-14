import Foundation
import Shared

struct DockSatelliteDisplay {
    let isIncoming: Bool
    let label: String
}

enum TransferDisplayHelpers {
    static func isTransferActive(_ state: TransferState) -> Bool {
        switch onEnum(of: state) {
        case .confirmingSend, .waitingForPeerApproval, .awaitingApproval, .transferring, .paused:
            return true
        case .idle, .discovering, .completed, .error:
            return false
        }
    }

    static func dockSatellite(for state: TransferState) -> DockSatelliteDisplay? {
        switch onEnum(of: state) {
        case .transferring(let transferring):
            let total = transferring.session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
            let done = transferring.session.items.reduce(Int64(0)) { $0 + $1.bytesTransferred }
            let pct = total > 0 ? min(100, max(0, Int((Double(done) / Double(total)) * 100.0))) : 0
            return DockSatelliteDisplay(isIncoming: transferring.session.isIncoming, label: "\(pct)%")
        case .paused(let paused):
            return DockSatelliteDisplay(isIncoming: paused.session.isIncoming, label: "Paused")
        case .waitingForPeerApproval(let waiting):
            return DockSatelliteDisplay(isIncoming: waiting.session.isIncoming, label: "Waiting")
        case .awaitingApproval:
            return DockSatelliteDisplay(isIncoming: true, label: "Review")
        case .confirmingSend:
            return DockSatelliteDisplay(isIncoming: false, label: "Review")
        default:
            return nil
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
