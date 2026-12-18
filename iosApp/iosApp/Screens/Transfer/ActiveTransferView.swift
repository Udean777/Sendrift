import SwiftUI
import Shared

struct ActiveTransferView: View {
    let transferState: TransferState
    let endNotice: TransferEndNotice?
    let recentRecords: [TransferHistoryRecord]
    let peers: [PeerDevice]
    var horizontalPadding: CGFloat = SendriftMetrics.compactInset
    let onAction: (SendriftAction) -> Void
    let onNavigateToNearby: () -> Void
    let onNavigateToHistory: () -> Void

    @Environment(WorkspacePresentation.self) private var workspace

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Active transfer")
                    .font(SendriftTypography.brand)
                    .accessibilityAddTraits(.isHeader)
                currentTransfer
                recentTransfers
            }
            .foregroundStyle(SendriftColors.inkPrimary)
            .frame(maxWidth: 740)
            .padding(.horizontal, horizontalPadding)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .top)
        }
    }

    @ViewBuilder private var currentTransfer: some View {
        switch onEnum(of: transferState) {
        case .idle, .discovering:
            if let endNotice {
                noticeCard(
                    title: endTitle(endNotice.kind),
                    message: endNotice.message,
                    symbol: "info.circle",
                    tint: SendriftColors.amberContainer
                ) {
                    TransferActionButton(title: "Dismiss") { onAction(SendriftActionDismissCompletedOrError.shared) }
                }
            } else {
                idleCard
            }
        case .confirmingSend(let review):
            noticeCard(title: "Review transfer", message: "To \(review.session.peer.name)", symbol: "arrow.up.circle") {
                EmptyView()
            }
        case .awaitingApproval(let offer):
            noticeCard(title: "Incoming transfer", message: "From \(offer.session.peer.name)", symbol: "arrow.down.circle") {
                EmptyView()
            }
        case .waitingForPeerApproval(let waiting):
            noticeCard(
                title: "Waiting for approval",
                message: "Waiting for \(waiting.session.peer.name) to accept",
                symbol: "clock",
                tint: SendriftColors.amberContainer
            ) {
                if !waiting.verificationCode.isEmpty {
                    SegmentedVerificationCodeView(
                        code: waiting.verificationCode,
                        expiresAtMs: waiting.expiresAtMs,
                        connectionLabel: TransferDisplayHelpers.connectionLabel(waiting.session.peer)
                    )
                }
                Text(TransferDisplayHelpers.itemSummary(waiting.session.items))
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                TransferActionButton(title: "Cancel request", style: .destructive) {
                    onAction(SendriftActionCancelTransfer(sessionId: waiting.session.sessionId))
                }
            }
        case .transferring(let transfer):
            sessionCard(transfer.session, phase: .transferring(transfer.throughputBytesPerSecond, transfer.canPause))
        case .paused(let transfer):
            sessionCard(transfer.session, phase: .paused)
        case .completed(let transfer):
            sessionCard(transfer.session, phase: .completed(transfer.durationMs))
        case .error(let failure):
            errorCard(failure)
        }
    }

    private var idleCard: some View {
        noticeCard(
            title: "No active transfer",
            message: "Start a share to send files, notes, or links.",
            symbol: "arrow.left.arrow.right"
        ) {
            TransferActionButton(title: "Start sharing", action: onNavigateToNearby)
        }
    }

    private enum SessionPhase {
        case transferring(Int64, Bool)
        case paused
        case completed(Int64)

        var label: String {
            switch self {
            case .transferring: "Transferring"
            case .paused: "Paused"
            case .completed: "Completed"
            }
        }

        var completed: Bool {
            if case .completed = self { return true }
            return false
        }

        var paused: Bool {
            if case .paused = self { return true }
            return false
        }
    }

    private func sessionCard(_ session: TransferSession, phase: SessionPhase) -> some View {
        let total = TransferDisplayHelpers.totalBytes(session.items)
        let transferred = phase.completed ? total : TransferDisplayHelpers.transferredBytes(session.items)
        let progress = phase.completed ? 1 : TransferDisplayHelpers.progress(session.items)
        let direction = phase.completed
            ? (session.isIncoming ? "Received from" : "Sent to")
            : (session.isIncoming ? "Receiving from" : "Sending to")

        return VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: session.isIncoming ? "arrow.down.circle.fill" : "arrow.up.circle.fill")
                    .font(.system(size: 30))
                    .foregroundStyle(SendriftColors.primary)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text("\(direction) \(session.peer.name)")
                        .font(SendriftTypography.navigation)
                    Text("\(TransferDisplayHelpers.itemSummary(session.items)) · \(TransferDisplayHelpers.connectionLabel(session.peer))")
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                Spacer(minLength: 4)
                StatusPillView(
                    label: phase.label,
                    background: phase.paused ? SendriftColors.amberContainer : SendriftColors.secondaryContainer,
                    foreground: phase.paused ? SendriftColors.onAmberContainer : SendriftColors.onSecondaryContainer
                )
            }

            TransferProgressBarView(progress: progress)
            HStack(spacing: 8) {
                metric("Transferred", "\(formatBytes(transferred)) / \(formatBytes(total))")
                switch phase {
                case .transferring(let speed, _):
                    metric("Speed", "\(formatBytes(speed))/s")
                case .paused:
                    metric("Status", "Paused")
                case .completed(let duration):
                    metric("Duration", String(format: "%.1f s", Double(duration) / 1_000))
                }
            }

            Text("Items in this transfer").font(SendriftTypography.navigation)
            LazyVStack(spacing: 8) {
                ForEach(session.items, id: \.id) { item in
                    itemRow(item, incoming: session.isIncoming, phase: phase)
                }
            }

            HStack(spacing: 8) {
                switch phase {
                case .completed:
                    TransferActionButton(title: "Done", style: .primary) {
                        onAction(SendriftActionDismissCompletedOrError.shared)
                    }
                case .paused:
                    TransferActionButton(title: "Resume", style: .primary) {
                        onAction(SendriftActionResumeTransfer(sessionId: session.sessionId))
                    }
                    cancelButton(session)
                case .transferring(_, let canPause):
                    if canPause {
                        TransferActionButton(title: "Pause") {
                            onAction(SendriftActionPauseTransfer(sessionId: session.sessionId))
                        }
                    }
                    cancelButton(session)
                }
            }
        }
        .padding(16)
        .sendriftCard()
    }

    private func cancelButton(_ session: TransferSession) -> some View {
        TransferActionButton(title: "Cancel transfer", style: .destructive) {
            workspace.cancelTransferSessionID = session.sessionId
        }
    }

    private func metric(_ title: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(SendriftTypography.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
            Text(value).font(SendriftTypography.compactCode)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 10)
    }

    private func itemRow(_ item: TransferItem, incoming: Bool, phase: SessionPhase) -> some View {
        let progress = phase.completed ? 1 : TransferDisplayHelpers.progress([item])
        let done = phase.completed || progress >= 1
        let moving = !done && item.bytesTransferred > 0
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                Image(systemName: itemSymbolName(for: item))
                    .foregroundStyle(SendriftColors.primary)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text(item.relativePath ?? item.fileName)
                        .font(SendriftTypography.navigation)
                        .lineLimit(1)
                        .truncationMode(.middle)
                    Text(moving ? "\(formatBytes(item.bytesTransferred)) / \(formatBytes(item.sizeBytes))" : formatBytes(item.sizeBytes))
                        .font(SendriftTypography.compactCode)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                Spacer(minLength: 4)
                StatusPillView(
                    label: done ? "Done" : phase.paused && moving ? "Paused" : moving ? "\(Int(progress * 100))%" : "Queued",
                    background: done ? SendriftColors.secondaryContainer : SendriftColors.insetHigh,
                    foreground: done ? SendriftColors.onSecondaryContainer : SendriftColors.inkSecondary
                )
            }
            if moving { TransferProgressBarView(progress: progress, height: 5) }
            if let text = item.textContent, !text.isEmpty {
                if done && incoming {
                    InlineTextContentCardView(text: text, isLink: item.kind == .link)
                } else {
                    Text(text)
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(3)
                }
            }
            if phase.completed, incoming, let uri = item.localUri, let url = URL(string: uri), url.isFileURL {
                if FileManager.default.isReadableFile(atPath: url.path) {
                    ShareLink(item: url) {
                        Label("Open / Save", systemImage: "square.and.arrow.up")
                            .font(SendriftTypography.navigation)
                            .frame(minHeight: SendriftMetrics.minimumControlSize)
                    }
                } else {
                    Text("File unavailable").font(SendriftTypography.caption)
                }
            }
        }
        .padding(10)
        .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 12)
    }

    private func errorCard(_ failure: TransferStateError) -> some View {
        let session = failure.retryable ? failure.session : nil
        let peer = session.flatMap { failed in peers.first { $0.id == failed.peer.id } }
        let canRetry = session.map { !$0.isIncoming && !$0.items.isEmpty && $0.items.allSatisfy(sourceAvailable) } ?? false
        return noticeCard(
            title: failure.session == nil ? "Connection issue" : "Transfer failed",
            message: failure.message,
            symbol: "exclamationmark.triangle.fill",
            tint: SendriftColors.dangerContainer
        ) {
            if canRetry, peer == nil {
                Text("Reconnect the recipient to retry.")
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
            }
            HStack(spacing: 8) {
                TransferActionButton(title: "Dismiss") { onAction(SendriftActionDismissCompletedOrError.shared) }
                if canRetry, let session, let peer {
                    TransferActionButton(title: "Retry", style: .primary) {
                        onAction(SendriftActionRetrySend(sessionId: session.sessionId, peer: peer))
                    }
                }
            }
        }
    }

    private func sourceAvailable(_ item: TransferItem) -> Bool {
        if item.kind == .text || item.kind == .link { return item.textContent?.isEmpty == false }
        guard let uri = item.localUri, let url = URL(string: uri), url.isFileURL else { return false }
        return FileManager.default.isReadableFile(atPath: url.path)
    }

    private func endTitle(_ kind: TransferEndKind) -> String {
        switch kind {
        case .declined: "Transfer declined"
        case .cancelled: "Transfer cancelled"
        case .expired: "Request expired"
        }
    }

    private func noticeCard<Content: View>(
        title: String,
        message: String,
        symbol: String,
        tint: Color = SendriftColors.surface,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(spacing: 10) {
            Image(systemName: symbol)
                .font(.system(size: 21, weight: .semibold))
                .foregroundStyle(SendriftColors.primary)
                .accessibilityHidden(true)
            Text(title).font(SendriftTypography.navigation)
            Text(message)
                .font(SendriftTypography.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
                .multilineTextAlignment(.center)
            content()
        }
        .frame(maxWidth: .infinity)
        .padding(16)
        .sendriftCard(background: tint)
    }

    private var recentTransfers: some View {
        let groups = Dictionary(grouping: recentRecords, by: \.sessionId)
        let recent = groups.values.sorted { ($0.first?.createdAt ?? 0) > ($1.first?.createdAt ?? 0) }.prefix(5)
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Recent transfers")
                    .font(SendriftTypography.brand)
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                Button("View history", action: onNavigateToHistory)
                    .font(SendriftTypography.navigation)
                    .frame(minHeight: SendriftMetrics.minimumControlSize)
            }
            if recent.isEmpty {
                Text("No recent transfers")
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(16)
                    .sendriftCard()
            } else {
                VStack(spacing: 0) {
                    ForEach(recent.compactMap(\.first), id: \.sessionId) { first in
                        recentRow(first, items: groups[first.sessionId] ?? [])
                    }
                }
                .sendriftCard()
            }
        }
    }

    private func recentRow(_ record: TransferHistoryRecord, items: [TransferHistoryRecord]) -> some View {
        let label: String
        let background: Color
        let foreground: Color
        switch record.status {
        case .completed:
            label = "Completed"
            background = SendriftColors.secondaryContainer
            foreground = SendriftColors.onSecondaryContainer
        case .failed:
            label = "Failed"
            background = SendriftColors.dangerContainer
            foreground = SendriftColors.onDangerContainer
        case .cancelled:
            label = "Cancelled"
            background = SendriftColors.amberContainer
            foreground = SendriftColors.onAmberContainer
        }
        return HStack(spacing: 10) {
            Image(systemName: record.isIncoming ? "arrow.down.circle" : "arrow.up.circle")
                .foregroundStyle(SendriftColors.primary)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(items.count == 1 ? record.fileName : "\(items.count) items")
                    .font(SendriftTypography.navigation)
                    .lineLimit(1)
                Text("\(record.isIncoming ? "From" : "To") \(record.peerName) · \(formatBytes(items.reduce(0) { $0 + $1.sizeBytes }))")
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 4)
            StatusPillView(label: label, background: background, foreground: foreground)
        }
        .padding(12)
    }
}
