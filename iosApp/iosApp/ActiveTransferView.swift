import SwiftUI
import UIKit
import Shared

struct TransferStripView: View {
    let state: TransferState
    let onOpen: () -> Void

    private var stripInfo: (title: String, subtitle: String, isIncoming: Bool, progress: Double?, trailingLabel: String?) {
        switch onEnum(of: state) {
        case .transferring(let t):
            let total = t.session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
            let done = t.session.items.reduce(Int64(0)) { $0 + $1.bytesTransferred }
            let pct = total > 0 ? min(1.0, max(0.0, Double(done) / Double(total))) : 0.0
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
            return ("\(prefix) \(p.session.peer.name)", "Paused · Tap to resume", p.session.isIncoming, nil, "Paused")
        case .waitingForPeerApproval(let w):
            return ("Waiting for \(w.session.peer.name)", "Code \(w.verificationCode)", w.session.isIncoming, nil, "Waiting")
        case .completed(let c):
            let prefix = c.session.isIncoming ? "Received from" : "Sent to"
            return ("\(prefix) \(c.session.peer.name)", "Transfer complete", c.session.isIncoming, nil, "Done")
        case .error(let e):
            return ("Transfer interrupted", e.message, false, nil, "Error")
        default:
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

struct ActiveTransferView: View {
    let transferState: TransferState
    let recent: TransferHistoryRecord?
    var inline: Bool = false
    var scrollable: Bool = true
    var horizontalPadding: CGFloat = 20
    var bottomPadding: CGFloat = 20
    let onAction: (SendriftAction) -> Void
    let onNavigateToNearby: () -> Void
    let onNavigateToHistory: () -> Void

    private var hasActiveSession: Bool {
        switch onEnum(of: transferState) {
        case .waitingForPeerApproval, .transferring, .paused, .completed:
            return true
        default:
            return false
        }
    }

    private var isCompletedState: Bool {
        if case .completed = onEnum(of: transferState) { return true }
        return false
    }

    var body: some View {
        Group {
            if scrollable {
                ScrollView {
                    contentStack
                }
            } else {
                contentStack
            }
        }
    }

    private var contentStack: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Text(isCompletedState ? "Transfer complete" : (inline ? "Active transfers" : "Active transfer"))
                    .font(inline ? .title3.weight(.semibold) : .headline)
                    .foregroundStyle(SendriftColors.inkPrimary)
                Spacer()
                if hasActiveSession {
                    StatusPillView(
                        label: "LAN · P2P",
                        background: SendriftColors.sageContainer,
                        foreground: SendriftColors.onSageContainer
                    )
                }
            }

            switch onEnum(of: transferState) {
            case .idle, .discovering, .confirmingSend, .awaitingApproval:
                idleCard

            case .waitingForPeerApproval(let waiting):
                waitingForApprovalCard(
                    session: waiting.session,
                    code: waiting.verificationCode,
                    expiresAtMs: waiting.expiresAtMs
                )

            case .transferring(let transferring):
                activeSessionCard(
                    session: transferring.session,
                    completed: false,
                    paused: false,
                    canPause: transferring.canPause,
                    throughput: transferring.throughputBytesPerSecond,
                    durationMs: 0
                )

            case .paused(let paused):
                activeSessionCard(
                    session: paused.session,
                    completed: false,
                    paused: true,
                    canPause: false,
                    throughput: 0,
                    durationMs: 0
                )

            case .completed(let completed):
                activeSessionCard(
                    session: completed.session,
                    completed: true,
                    paused: false,
                    canPause: false,
                    throughput: 0,
                    durationMs: completed.durationMs
                )

            case .error(let error):
                errorCard(message: error.message, retryable: error.retryable)
            }

            if let recent, !isCompletedState {
                recentCard(recent)
            }
        }
        .padding(.horizontal, horizontalPadding)
        .padding(.top, 4)
        .padding(.bottom, bottomPadding)
    }

    private var idleCard: some View {
        VStack(spacing: 8) {
            Text("No active transfer")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(SendriftColors.inkPrimary)
            Text(
                inline
                    ? "Pick a nearby device and choose an item from the send tray."
                    : "Pick a nearby device to send files, notes, or links."
            )
            .font(.caption)
            .foregroundStyle(SendriftColors.inkSecondary)
            .multilineTextAlignment(.center)

            if !inline {
                Button(action: onNavigateToNearby) {
                    Text("Browse devices")
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 18)
                        .frame(height: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(Capsule().fill(SendriftColors.tonalSurface))
                }
                .buttonStyle(.plain)
                .padding(.top, 4)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(20)
        .sendriftCard(cornerRadius: 20)
    }

    private func waitingForApprovalCard(session: TransferSession, code: String, expiresAtMs: Int64) -> some View {
        VStack(spacing: 14) {
            StatusPillView(
                label: "Awaiting approval",
                background: SendriftColors.amberContainer,
                foreground: SendriftColors.onAmberContainer
            )
            Text("Ask \(session.peer.name) to confirm this code")
                .font(.headline)
                .foregroundStyle(SendriftColors.inkPrimary)
                .multilineTextAlignment(.center)
            if !code.isEmpty {
                SegmentedVerificationCodeView(code: code, expiresAtMs: expiresAtMs)
            }
            Button {
                onAction(SendriftActionCancelTransfer(sessionId: session.sessionId))
            } label: {
                Label("Cancel offer", systemImage: "xmark")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .foregroundStyle(SendriftColors.onDangerContainer)
                    .background(Capsule().fill(SendriftColors.dangerContainer))
            }
            .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity)
        .padding(20)
        .sendriftCard(cornerRadius: 20)
    }

    private func activeSessionCard(
        session: TransferSession,
        completed: Bool,
        paused: Bool,
        canPause: Bool,
        throughput: Int64,
        durationMs: Int64
    ) -> some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
        let transferredBytes = completed
            ? totalBytes
            : session.items.reduce(Int64(0)) { $0 + min(max(0, $1.bytesTransferred), max(0, $1.sizeBytes)) }
        let progress = completed ? 1.0 : (totalBytes > 0 ? min(1.0, Double(transferredBytes) / Double(totalBytes)) : 0.0)
        let prefix: String = {
            if completed { return session.isIncoming ? "Received from" : "Sent to" }
            return session.isIncoming ? "Receiving from" : "Sending to"
        }()

        return VStack(alignment: .leading, spacing: 16) {
            // Peer & percentage header
            HStack(alignment: .top, spacing: 12) {
                Circle()
                    .fill(SendriftColors.terracottaContainer)
                    .frame(width: 40, height: 40)
                    .overlay(
                        Image(systemName: session.isIncoming ? "arrow.down" : "arrow.up")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(SendriftColors.onTerracottaContainer)
                    )

                VStack(alignment: .leading, spacing: 2) {
                    Text("\(prefix) \(session.peer.name)")
                        .font(.headline)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Text("\(session.items.count) \(session.items.count == 1 ? "item" : "items") · \(displayOSName(session.peer.os))")
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }

                Spacer(minLength: 8)

                Text("\(Int(progress * 100))%")
                    .font(.title3.weight(.semibold).monospacedDigit())
                    .foregroundStyle(SendriftColors.terracotta)
            }

            // Progress bar & metric wells
            VStack(spacing: 10) {
                TransferProgressBarView(progress: progress, height: 10)

                HStack(spacing: 8) {
                    metricWell(
                        label: "Transferred",
                        value: "\(formatBytes(transferredBytes)) / \(formatBytes(totalBytes))",
                        valueColor: SendriftColors.inkPrimary
                    )
                    metricWell(
                        label: completed ? "Duration" : (paused ? "Status" : "Speed"),
                        value: completed
                            ? String(format: "%.1fs", Double(durationMs) / 1000.0)
                            : (paused ? "Paused" : "\(formatBytes(throughput))/s"),
                        valueColor: SendriftColors.onTerracottaContainer
                    )
                }
            }

            Divider().overlay(SendriftColors.border)

            // Per-file status breakdown
            VStack(alignment: .leading, spacing: 8) {
                Text("Files in this transfer")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(SendriftColors.inkSecondary)

                ForEach(session.items, id: \.id) { item in
                    itemRow(item, isIncoming: session.isIncoming, isCompleted: completed)
                }
            }

            // Action footer
            HStack(spacing: 8) {
                if completed {
                    Button {
                        SendriftHaptics.notify(.success)
                        onAction(SendriftActionDismissCompletedOrError.shared)
                    } label: {
                        Label("Done", systemImage: "checkmark.circle")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.onTerracotta)
                            .background(Capsule().fill(SendriftColors.terracotta))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
                } else if paused {
                    Button {
                        SendriftHaptics.impact(.light)
                        onAction(SendriftActionResumeTransfer(sessionId: session.sessionId))
                    } label: {
                        Label("Resume", systemImage: "play.fill")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.onTerracotta)
                            .background(Capsule().fill(SendriftColors.terracotta))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))

                    Button {
                        SendriftHaptics.impact(.medium)
                        onAction(SendriftActionCancelTransfer(sessionId: session.sessionId))
                    } label: {
                        Label("Cancel", systemImage: "xmark")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.onDangerContainer)
                            .background(Capsule().fill(SendriftColors.dangerContainer))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
                } else {
                    Button {
                        SendriftHaptics.impact(.light)
                        onAction(SendriftActionPauseTransfer(sessionId: session.sessionId))
                    } label: {
                        Label("Pause", systemImage: "pause.fill")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().fill(SendriftColors.tonalSurface))
                            .opacity(canPause ? 1.0 : 0.5)
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
                    .disabled(!canPause)

                    Button {
                        SendriftHaptics.impact(.medium)
                        onAction(SendriftActionCancelTransfer(sessionId: session.sessionId))
                    } label: {
                        Label("Cancel", systemImage: "xmark")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.onDangerContainer)
                            .background(Capsule().fill(SendriftColors.dangerContainer))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
                }
            }
        }
        .padding(16)
        .sendriftCard(cornerRadius: 20)
    }

    private func metricWell(label: String, value: String, valueColor: Color) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.caption2.weight(.medium))
                .foregroundStyle(SendriftColors.inkSecondary)
            Text(value)
                .font(.caption.weight(.medium).monospacedDigit())
                .foregroundStyle(valueColor)
                .lineLimit(1)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(SendriftColors.tonalSurface)
        )
    }

    private func itemRow(_ item: TransferItem, isIncoming: Bool, isCompleted: Bool) -> some View {
        let pct = max(0, min(100, Int(item.progress * 100)))
        let isDone = isCompleted || pct >= 100
        let isMoving = !isDone && pct > 0

        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: isDone ? "checkmark.circle.fill" : (isMoving ? "arrow.down.circle" : "clock"))
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(isDone ? SendriftColors.sage : (isMoving ? SendriftColors.onTerracottaContainer : SendriftColors.inkSecondary))

                VStack(alignment: .leading, spacing: 1) {
                    Text(item.fileName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Text(
                        isMoving
                            ? "\(formatBytes(item.bytesTransferred)) / \(formatBytes(item.sizeBytes))"
                            : formatBytes(item.sizeBytes)
                    )
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
                }

                Spacer(minLength: 8)

                if isMoving {
                    Text("\(pct)%")
                        .font(.caption.weight(.semibold).monospacedDigit())
                        .foregroundStyle(SendriftColors.onTerracottaContainer)
                } else if isDone {
                    StatusPillView(
                        label: "Done",
                        background: SendriftColors.sageContainer,
                        foreground: SendriftColors.onSageContainer
                    )
                } else {
                    StatusPillView(
                        label: "Queued",
                        background: SendriftColors.insetHigh,
                        foreground: SendriftColors.inkSecondary
                    )
                }
            }

            if let textContent = item.textContent, !textContent.isEmpty {
                InlineTextContentCardView(text: textContent, isLink: item.kind == .link)
            }

            if isCompleted, isIncoming, let uriString = item.localUri, let fileURL = URL(string: uriString) {
                HStack {
                    Text("Saved to Files · Sendrift")
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(1)
                    Spacer()
                    ShareLink(item: fileURL) {
                        Label("Open / Save", systemImage: "square.and.arrow.up")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().stroke(SendriftColors.border, lineWidth: 1))
                    }
                }
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(isMoving ? SendriftColors.terracottaContainer : SendriftColors.tonalSurface)
        )
    }

    private func errorCard(message: String, retryable: Bool) -> some View {
        VStack(spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(SendriftColors.onDangerContainer)
                .accessibilityHidden(true)
            Text("Transfer interrupted")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(SendriftColors.onDangerContainer)
            Text(message)
                .font(.caption)
                .foregroundStyle(SendriftColors.onDangerContainer)
                .multilineTextAlignment(.center)
            Button {
                SendriftHaptics.impact(.light)
                onAction(SendriftActionDismissCompletedOrError.shared)
            } label: {
                Text(retryable ? "Back to ready" : "Dismiss")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 18)
                    .frame(minHeight: 44)
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .background(Capsule().fill(SendriftColors.surface))
            }
            .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
            .padding(.top, 4)
        }
        .frame(maxWidth: .infinity)
        .padding(20)
        .sendriftCard(
            background: SendriftColors.dangerContainer,
            borderColor: SendriftColors.danger.opacity(0.35),
            cornerRadius: 20
        )
    }

    @ViewBuilder
    private func recentCard(_ recent: TransferHistoryRecord) -> some View {
        let dir = recent.isIncoming ? "From" : "To"
        if inline {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Last transfer · \(dir) \(recent.peerName)")
                        .font(.caption)
                        .foregroundStyle(SendriftColors.onInverseSurface.opacity(0.82))
                        .lineLimit(1)
                    Text("\(recent.fileName) · \(formatBytes(recent.sizeBytes))")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.onInverseSurface)
                        .lineLimit(1)
                }
                Spacer(minLength: 8)
                Button(action: onNavigateToHistory) {
                    Text("History")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 14)
                        .frame(height: 36)
                        .foregroundStyle(SendriftColors.onTerracotta)
                        .background(Capsule().fill(SendriftColors.terracotta))
                }
                .buttonStyle(.plain)
            }
            .padding(16)
            .background(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(SendriftColors.inverseSurface)
            )
        } else {
            VStack(alignment: .leading, spacing: 8) {
                Text("Just finished")
                    .font(.headline)
                    .foregroundStyle(SendriftColors.inkPrimary)
                HStack(spacing: 12) {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 18))
                        .foregroundStyle(SendriftColors.sage)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(dir) \(recent.peerName)")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .lineLimit(1)
                        Text("\(recent.fileName) · \(formatBytes(recent.sizeBytes))")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(SendriftColors.inkSecondary)
                            .lineLimit(1)
                    }
                    Spacer()
                    StatusPillView(
                        label: "Completed",
                        background: SendriftColors.sageContainer,
                        foreground: SendriftColors.onSageContainer
                    )
                }
                .padding(12)
                .sendriftCard(cornerRadius: 20)
            }
        }
    }
}

struct InlineTextContentCardView: View {
    let text: String
    let isLink: Bool

    @Environment(\.openURL) private var openURL
    @State private var copiedRecently = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(text)
                .font(isLink ? .caption.monospaced() : .subheadline)
                .foregroundStyle(isLink ? SendriftColors.terracotta : SendriftColors.inkPrimary)
                .textSelection(.enabled)

            HStack(spacing: 8) {
                Button {
                    SendriftHaptics.impact(.light)
                    UIPasteboard.general.string = text
                    copiedRecently = true
                    Task {
                        try? await Task.sleep(for: .seconds(1.8))
                        copiedRecently = false
                    }
                } label: {
                    Label(copiedRecently ? "Copied" : "Copy", systemImage: copiedRecently ? "checkmark" : "doc.on.doc")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(Capsule().stroke(SendriftColors.outline, lineWidth: 1))
                        .contentTransition(.symbolEffect(.replace))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))

                if isLink, let url = URL(string: text) {
                    Button {
                        openURL(url)
                    } label: {
                        Label("Open link", systemImage: "arrow.up.right")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.onTerracotta)
                            .background(Capsule().fill(SendriftColors.terracotta))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
                }
            }
        }
        .padding(12)
        .sendriftCard(background: SendriftColors.surface, cornerRadius: 16)
    }
}
