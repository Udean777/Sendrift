import SwiftUI
import Shared

struct TransferStripView: View {
    let state: TransferState
    let notice: TransferEndNotice?
    let onOpen: () -> Void

    private var stripInfo: (title: String, subtitle: String, isIncoming: Bool, progress: Double?, trailingLabel: String?) {
        switch onEnum(of: state) {
        case .transferring(let t):
            let total = TransferDisplayHelpers.totalBytes(t.session.items)
            let done = TransferDisplayHelpers.transferredBytes(t.session.items)
            let pct = TransferDisplayHelpers.progress(t.session.items)
            let prefix = t.session.isIncoming ? "Receiving from" : "Sending to"
            return (
                "\(prefix) \(t.session.peer.name)",
                "\(formatBytes(done)) / \(formatBytes(total)) · \(formatBytes(t.throughputBytesPerSecond))/s",
                t.session.isIncoming,
                pct,
                "\(Int(pct * 100))%"
            )
        case .paused(let p):
            let prefix = p.session.isIncoming ? "Receiving from" : "Sending to"
            return ("\(prefix) \(p.session.peer.name)", "View transfer to resume", p.session.isIncoming,
                    TransferDisplayHelpers.progress(p.session.items), "Paused")
        case .waitingForPeerApproval(let w):
            return ("Waiting for \(w.session.peer.name)",
                    w.verificationCode.isEmpty ? "Pending approval" : "Code \(w.verificationCode)",
                    w.session.isIncoming, nil, "Waiting")
        case .awaitingApproval(let offer):
            return ("Incoming transfer", "From \(offer.session.peer.name)", true, nil, "Review")
        case .confirmingSend(let review):
            return ("Confirm transfer", "To \(review.session.peer.name)", false, nil, "Review")
        case .completed(let c):
            let prefix = c.session.isIncoming ? "Received from" : "Sent to"
            return ("\(prefix) \(c.session.peer.name)", "Transfer complete", c.session.isIncoming, nil, "Done")
        case .error(let e):
            return (e.session == nil ? "Connection issue" : "Transfer failed", e.message, e.session?.isIncoming ?? false, nil, "Error")
        case .idle, .discovering:
            if let notice {
                let title: String
                switch notice.kind {
                case .declined: title = "Transfer declined"
                case .cancelled: title = "Transfer cancelled"
                case .expired: title = "Request expired"
                }
                return (title, notice.message, false, nil, nil)
            }
            return ("No active transfer", "View transfers", false, nil, nil)
        }
    }

    var body: some View {
        let info = stripInfo
        Button {
            SendriftHaptics.selection()
            onOpen()
        } label: {
            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    Image(systemName: info.isIncoming ? "arrow.down.circle" : "arrow.up.circle")
                        .font(.system(size: 20, weight: .medium))
                        .foregroundStyle(SendriftColors.inverseAccent)
                        .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(info.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.onInverseSurface)
                            .lineLimit(1)
                        Text(info.subtitle)
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(SendriftColors.onInverseSurface.opacity(0.8))
                            .lineLimit(1)
                    }

                    Spacer(minLength: 8)

                    if let trailing = info.trailingLabel {
                        Text(trailing)
                            .font(.title3.weight(.semibold).monospacedDigit())
                            .foregroundStyle(SendriftColors.onInverseSurface)
                            .contentTransition(.numericText())
                    } else {
                        Image(systemName: "arrow.up.right")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(SendriftColors.inverseAccent)
                            .accessibilityHidden(true)
                    }
                }

                if let progress = info.progress {
                    TransferProgressBarView(
                        progress: progress,
                        color: SendriftColors.inverseAccent,
                        trackColor: Color(red: 87 / 255, green: 93 / 255, blue: 89 / 255),
                        height: 6
                    )
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(SendriftColors.inverseSurface)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .stroke(SendriftColors.outline.opacity(0.35), lineWidth: 1)
            )
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.985))
    }
}
