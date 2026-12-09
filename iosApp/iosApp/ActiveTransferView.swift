import SwiftUI
import UIKit
import Shared

struct ActiveTransferView: View {
    let transferState: TransferState
    let onAction: (SendriftAction) -> Void
    let onNavigateToNearby: () -> Void

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 12) {
                    switch onEnum(of: transferState) {
                    case .idle, .discovering:
                        idleCard

                    case .confirmingSend(let confirming):
                        confirmSendCard(session: confirming.session)
                        itemsList(
                            items: confirming.session.items,
                            isIncoming: confirming.session.isIncoming,
                            isCompleted: false
                        )

                    case .waitingForPeerApproval(let waiting):
                        waitingForApprovalCard(session: waiting.session)
                        itemsList(
                            items: waiting.session.items,
                            isIncoming: waiting.session.isIncoming,
                            isCompleted: false
                        )

                    case .awaitingApproval(let awaiting):
                        awaitingApprovalCard(session: awaiting.session)

                    case .transferring(let transferring):
                        sessionHeroCard(
                            session: transferring.session,
                            badgeLabel: "LIVE TRANSFER",
                            badgeBg: SendriftColors.cobaltContainer,
                            badgeFg: SendriftColors.onCobaltContainer,
                            accentColor: SendriftColors.cobaltBlue,
                            isLive: true,
                            metricText: "\(formatBytes(transferring.throughputBytesPerSecond))/s"
                        ) {
                            HStack(spacing: 10) {
                                if transferring.canPause {
                                    Button {
                                        onAction(SendriftActionPauseTransfer(sessionId: transferring.session.sessionId))
                                    } label: {
                                        Label("Pause", systemImage: "pause.fill")
                                            .font(.subheadline.weight(.semibold))
                                            .frame(maxWidth: .infinity)
                                            .frame(height: 44)
                                            .foregroundStyle(SendriftColors.inkPrimary)
                                            .background(
                                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                    .stroke(SendriftColors.border, lineWidth: 1)
                                            )
                                    }
                                }

                                Button {
                                    onAction(SendriftActionCancelTransfer(sessionId: transferring.session.sessionId))
                                } label: {
                                    Label("Cancel", systemImage: "xmark")
                                        .font(.subheadline.weight(.semibold))
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 44)
                                        .foregroundStyle(SendriftColors.onSignalRed)
                                        .background(
                                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                .fill(SendriftColors.signalRed)
                                        )
                                }
                            }
                        }
                        itemsList(
                            items: transferring.session.items,
                            isIncoming: transferring.session.isIncoming,
                            isCompleted: false
                        )

                    case .paused(let paused):
                        sessionHeroCard(
                            session: paused.session,
                            badgeLabel: "PAUSED",
                            badgeBg: SendriftColors.amberContainer,
                            badgeFg: SendriftColors.onAmberContainer,
                            accentColor: SendriftColors.amberGold,
                            isLive: false,
                            metricText: "Transfer paused"
                        ) {
                            HStack(spacing: 10) {
                                Button {
                                    onAction(SendriftActionResumeTransfer(sessionId: paused.session.sessionId))
                                } label: {
                                    Label("Resume", systemImage: "play.fill")
                                        .font(.subheadline.weight(.semibold))
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 44)
                                        .foregroundStyle(SendriftColors.onEmeraldGreen)
                                        .background(
                                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                .fill(SendriftColors.emeraldGreen)
                                        )
                                }

                                Button {
                                    onAction(SendriftActionCancelTransfer(sessionId: paused.session.sessionId))
                                } label: {
                                    Text("Cancel")
                                        .font(.subheadline.weight(.semibold))
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 44)
                                        .foregroundStyle(SendriftColors.inkPrimary)
                                        .background(
                                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                .stroke(SendriftColors.border, lineWidth: 1)
                                        )
                                }
                            }
                        }
                        itemsList(
                            items: paused.session.items,
                            isIncoming: paused.session.isIncoming,
                            isCompleted: false
                        )

                    case .completed(let completed):
                        let totalBytes = completed.session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
                        sessionHeroCard(
                            session: completed.session,
                            badgeLabel: "COMPLETED",
                            badgeBg: SendriftColors.emeraldContainer,
                            badgeFg: SendriftColors.onEmeraldContainer,
                            accentColor: SendriftColors.emeraldGreen,
                            isLive: false,
                            metricText: "\(formatBytes(totalBytes)) in \(completed.durationMs) ms"
                        ) {
                            Button {
                                onAction(SendriftActionDismissCompletedOrError.shared)
                            } label: {
                                Label("Done", systemImage: "checkmark")
                                    .font(.subheadline.weight(.semibold))
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 44)
                                    .foregroundStyle(SendriftColors.onEmeraldGreen)
                                    .background(
                                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                                            .fill(SendriftColors.emeraldGreen)
                                    )
                            }
                        }
                        itemsList(
                            items: completed.session.items,
                            isIncoming: completed.session.isIncoming,
                            isCompleted: true
                        )

                    case .error(let error):
                        errorCard(message: error.message, retryable: error.retryable)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
            .background(SendriftColors.canvas.ignoresSafeArea())
            .navigationTitle("Active Queue")
        }
    }

    private var idleCard: some View {
        VStack(spacing: 12) {
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(SendriftColors.cobaltContainer)
                .frame(width: 56, height: 56)
                .overlay(
                    Image(systemName: "arrow.up.arrow.down")
                        .font(.system(size: 24, weight: .semibold))
                        .foregroundStyle(SendriftColors.cobaltBlue)
                )

            Text("No Active Transfers")
                .font(.headline)
                .foregroundStyle(SendriftColors.inkPrimary)

            Text("Pick a nearby device to stream files, media, or text over local Wi-Fi.")
                .font(.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
                .multilineTextAlignment(.center)

            Button(action: onNavigateToNearby) {
                Label("Browse Nearby Devices", systemImage: "antenna.radiowaves.left.and.right")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 16)
                    .frame(height: 44)
                    .foregroundStyle(SendriftColors.onCobaltBlue)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(SendriftColors.cobaltBlue)
                    )
            }
        }
        .frame(maxWidth: .infinity)
        .padding(24)
        .sendriftPanel(cornerRadius: 18)
    }

    private func confirmSendCard(session: TransferSession) -> some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                StatusTagView(
                    label: "READY TO SEND",
                    background: SendriftColors.cobaltContainer,
                    foreground: SendriftColors.onCobaltContainer
                )
                Spacer()
                OsBadgeView(os: session.peer.os)
            }

            Text("To \(session.peer.name)")
                .font(.title3.weight(.bold))
                .foregroundStyle(SendriftColors.inkPrimary)

            Text("\(session.items.count) item(s) · \(formatBytes(totalBytes))")
                .font(.subheadline)
                .foregroundStyle(SendriftColors.inkSecondary)

            HStack(spacing: 10) {
                Button {
                    onAction(SendriftActionCancelSendConfirmation(sessionId: session.sessionId))
                } label: {
                    Text("Cancel")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(SendriftColors.border, lineWidth: 1)
                        )
                }

                Button {
                    onAction(SendriftActionConfirmSend(sessionId: session.sessionId))
                } label: {
                    Text("Send")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .foregroundStyle(SendriftColors.onCobaltBlue)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(SendriftColors.cobaltBlue)
                        )
                }
            }
        }
        .padding(16)
        .sendriftPanel(borderColor: SendriftColors.cobaltBlue.opacity(0.45), cornerRadius: 20)
    }

    private func waitingForApprovalCard(session: TransferSession) -> some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                StatusTagView(
                    label: "WAITING FOR APPROVAL",
                    background: SendriftColors.amberContainer,
                    foreground: SendriftColors.onAmberContainer
                )
                Spacer()
                OsBadgeView(os: session.peer.os)
            }

            Text("Waiting for \(session.peer.name)...")
                .font(.title3.weight(.bold))
                .foregroundStyle(SendriftColors.inkPrimary)

            Text("\(session.items.count) item(s) · \(formatBytes(totalBytes)) queued for transfer")
                .font(.caption)
                .foregroundStyle(SendriftColors.inkSecondary)

            ScanningLineView(color: SendriftColors.amberGold)

            Button {
                onAction(SendriftActionCancelTransfer(sessionId: session.sessionId))
            } label: {
                Text("Cancel Request")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .foregroundStyle(SendriftColors.signalRed)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .stroke(SendriftColors.signalRed.opacity(0.45), lineWidth: 1)
                    )
            }
        }
        .padding(16)
        .sendriftPanel(borderColor: SendriftColors.amberGold.opacity(0.55), cornerRadius: 20)
    }

    private func awaitingApprovalCard(session: TransferSession) -> some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                StatusTagView(
                    label: "INCOMING REQUEST",
                    background: SendriftColors.signalRedContainer,
                    foreground: SendriftColors.onSignalRedContainer
                )
                Spacer()
                OsBadgeView(os: session.peer.os)
            }

            Text(session.peer.name)
                .font(.title3.weight(.bold))
                .foregroundStyle(SendriftColors.inkPrimary)

            Text("Wants to send \(session.items.count) item(s) · \(formatBytes(totalBytes))")
                .font(.subheadline)
                .foregroundStyle(SendriftColors.inkSecondary)

            Text("Session #\(String(session.sessionId.prefix(16)))")
                .font(.caption2.monospaced())
                .foregroundStyle(SendriftColors.inkSecondary)

            HStack(spacing: 10) {
                Button {
                    onAction(SendriftActionDeclineTransfer(sessionId: session.sessionId))
                } label: {
                    Text("Decline")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .foregroundStyle(SendriftColors.signalRed)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(SendriftColors.signalRed.opacity(0.45), lineWidth: 1)
                        )
                }

                Button {
                    onAction(SendriftActionAcceptTransfer(sessionId: session.sessionId))
                } label: {
                    Text("Accept")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .foregroundStyle(SendriftColors.onEmeraldGreen)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(SendriftColors.emeraldGreen)
                        )
                }
            }
        }
        .padding(16)
        .sendriftPanel(borderColor: SendriftColors.signalRed.opacity(0.55), cornerRadius: 20)
    }

    private func sessionHeroCard<Actions: View>(
        session: TransferSession,
        badgeLabel: String,
        badgeBg: Color,
        badgeFg: Color,
        accentColor: Color,
        isLive: Bool,
        metricText: String,
        @ViewBuilder actions: () -> Actions
    ) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                HStack(spacing: 8) {
                    BeaconDotView(isActive: isLive, color: accentColor)
                    StatusTagView(label: badgeLabel, background: badgeBg, foreground: badgeFg)
                }
                Spacer()
                OsBadgeView(os: session.peer.os)
            }

            VStack(alignment: .leading, spacing: 2) {
                Text(session.isIncoming ? "From \(session.peer.name)" : "To \(session.peer.name)")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .lineLimit(1)
                Text("Session #\(String(session.sessionId.prefix(12)))")
                    .font(.caption.monospaced())
                    .foregroundStyle(SendriftColors.inkSecondary)
            }

            Text(metricText)
                .font(.system(size: 26, weight: .bold).monospacedDigit())
                .foregroundStyle(accentColor)
                .lineLimit(1)
                .minimumScaleFactor(0.75)

            actions()
        }
        .padding(16)
        .sendriftPanel(borderColor: accentColor.opacity(0.5), cornerRadius: 20)
    }

    private func errorCard(message: String, retryable: Bool) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            StatusTagView(
                label: "TRANSFER FAILED",
                background: SendriftColors.signalRed,
                foreground: SendriftColors.onSignalRed
            )
            Text(message)
                .font(.subheadline)
                .foregroundStyle(SendriftColors.onSignalRedContainer)
            Button {
                onAction(SendriftActionDismissCompletedOrError.shared)
            } label: {
                Text(retryable ? "Dismiss & Retry Later" : "Dismiss")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 16)
                    .frame(height: 44)
                    .foregroundStyle(SendriftColors.onSignalRed)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(SendriftColors.signalRed)
                    )
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .sendriftPanel(
            background: SendriftColors.signalRedContainer,
            borderColor: SendriftColors.signalRed.opacity(0.5),
            cornerRadius: 20
        )
    }

    private func itemsList(items: [TransferItem], isIncoming: Bool, isCompleted: Bool) -> some View {
        ForEach(items, id: \.id) { item in
            let badgeText = itemBadgeLabel(item)
            let pct = max(0, min(100, Int(item.progress * 100)))
            let isDone = pct >= 100
            let barColor = isDone ? SendriftColors.emeraldGreen : SendriftColors.cobaltBlue
            let badgeBg = isDone ? SendriftColors.emeraldContainer : SendriftColors.cobaltContainer
            let badgeFg = isDone ? SendriftColors.onEmeraldContainer : SendriftColors.onCobaltContainer

            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(badgeBg)
                        .frame(width: 38, height: 38)
                        .overlay(
                            Text(badgeText)
                                .font(.system(size: 11, weight: .bold))
                                .foregroundStyle(badgeFg)
                        )

                    VStack(alignment: .leading, spacing: 2) {
                        Text(item.fileName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .lineLimit(1)
                        Text("\(formatBytes(item.bytesTransferred)) / \(formatBytes(item.sizeBytes))")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(SendriftColors.inkSecondary)
                    }

                    Spacer()

                    Text("\(pct)%")
                        .font(.subheadline.weight(.bold).monospacedDigit())
                        .foregroundStyle(barColor)
                }

                TransferProgressBarView(progress: Double(item.progress), color: barColor)

                if let textContent = item.textContent, !textContent.isEmpty {
                    InlineTextContentCardView(
                        text: textContent,
                        isLink: item.kind == .link
                    )
                }

                if isCompleted,
                   isIncoming,
                   let uriString = item.localUri,
                   let fileURL = URL(string: uriString) {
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
                                .frame(height: 36)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(
                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        .stroke(SendriftColors.border, lineWidth: 1)
                                )
                        }
                    }
                }
            }
            .padding(14)
            .sendriftPanel(cornerRadius: 12)
        }
    }

    private func itemBadgeLabel(_ item: TransferItem) -> String {
        switch item.kind {
        case .link:
            return "LINK"
        case .text:
            return "TEXT"
        case .media:
            let mime = item.mimeType.lowercased()
            if mime.hasPrefix("image/") { return "IMG" }
            if mime.hasPrefix("video/") { return "VID" }
            return "MED"
        case .file:
            let rawExt = item.fileName.contains(".") ? item.fileName.split(separator: ".").last.map(String.init) : nil
            return (rawExt?.isEmpty == false ? String(rawExt!.uppercased().prefix(4)) : "FILE")
        }
    }
}

private struct InlineTextContentCardView: View {
    let text: String
    let isLink: Bool

    @Environment(\.openURL) private var openURL
    @State private var copiedRecently = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(text)
                .font(isLink ? .caption.monospaced() : .subheadline)
                .foregroundStyle(isLink ? SendriftColors.cobaltBlue : SendriftColors.inkPrimary)
                .textSelection(.enabled)

            HStack(spacing: 8) {
                Button {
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
                        .frame(height: 40)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(SendriftColors.border, lineWidth: 1)
                        )
                }

                if isLink, let url = URL(string: text) {
                    Button {
                        openURL(url)
                    } label: {
                        Label("Open Link", systemImage: "arrow.up.right.square")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(height: 40)
                            .foregroundStyle(SendriftColors.onCobaltBlue)
                            .background(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .fill(SendriftColors.cobaltBlue)
                            )
                    }
                }
            }
        }
        .padding(12)
        .sendriftPanel(
            background: SendriftColors.tonalSurface,
            borderColor: SendriftColors.border,
            cornerRadius: 10
        )
    }
}
