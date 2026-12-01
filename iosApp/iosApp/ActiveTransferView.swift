import SwiftUI
import Shared

struct ActiveTransferView: View {
    let transferState: TransferState
    let onAction: (SendriftAction) -> Void
    let onNavigateToNearby: () -> Void

    var body: some View {
        NavigationStack {
            List {
                switch onEnum(of: transferState) {
                case .idle, .discovering:
                    Section {
                        ContentUnavailableView {
                            Label("No Active Transfers", systemImage: "arrow.up.arrow.down.circle")
                        } description: {
                            Text("Select a nearby peer to start chunked streaming.")
                        } actions: {
                            Button("Browse Nearby Devices", action: onNavigateToNearby)
                                .buttonStyle(.borderedProminent)
                        }
                    }

                case .confirmingSend(let confirming):
                    let session = confirming.session
                    let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
                    Section("Confirm Send") {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("To \(session.peer.name) (\(displayOSName(session.peer.os)))")
                                .font(.headline)
                            Text("Send \(session.items.count) file(s) · \(formatBytes(totalBytes))?")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                            HStack(spacing: 10) {
                                Button("Send") {
                                    onAction(SendriftActionConfirmSend(sessionId: session.sessionId))
                                }
                                .buttonStyle(.borderedProminent)
                                Button("Cancel", role: .cancel) {
                                    onAction(
                                        SendriftActionCancelSendConfirmation(sessionId: session.sessionId)
                                    )
                                }
                                .buttonStyle(.bordered)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                    itemsSection(items: session.items)

                case .waitingForPeerApproval(let waiting):
                    let session = waiting.session
                    let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
                    Section("Waiting for Confirmation") {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Waiting for \(session.peer.name)...")
                                .font(.headline)
                            Text("Sending \(session.items.count) file(s) · \(formatBytes(totalBytes)).")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                            if !waiting.verificationCode.isEmpty {
                                Text("Verification code: \(waiting.verificationCode)")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.tint)
                            }
                            ProgressView()
                            Button("Cancel Request", role: .destructive) {
                                onAction(SendriftActionCancelTransfer(sessionId: session.sessionId))
                            }
                            .buttonStyle(.bordered)
                        }
                        .padding(.vertical, 4)
                    }
                    itemsSection(items: session.items)

                case .awaitingApproval(let awaiting):
                    let session = awaiting.session
                    let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
                    Section("Incoming Request") {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("\(session.peer.name) (\(displayOSName(session.peer.os)))")
                                .font(.headline)
                            Text("Wants to send \(session.items.count) file(s) · \(formatBytes(totalBytes))")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                            if !awaiting.verificationCode.isEmpty {
                                Text("Verification code: \(awaiting.verificationCode)")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.tint)
                            }
                            Text("Session #\(session.sessionId)")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                            HStack(spacing: 10) {
                                Button("Accept") {
                                    onAction(SendriftActionAcceptTransfer(sessionId: session.sessionId))
                                }
                                .buttonStyle(.borderedProminent)
                                Button("Decline", role: .destructive) {
                                    onAction(SendriftActionDeclineTransfer(sessionId: session.sessionId))
                                }
                                .buttonStyle(.bordered)
                            }
                        }
                        .padding(.vertical, 4)
                    }

                case .transferring(let transferring):
                    let session = transferring.session
                    Section("Transferring · \(String(format: "%.1f", transferring.throughputMbps)) MB/s") {
                        sessionHeader(session: session)
                        HStack(spacing: 10) {
                            Button("Pause") {
                                onAction(SendriftActionPauseTransfer(sessionId: session.sessionId))
                            }
                            .buttonStyle(.bordered)
                            Button("Cancel", role: .destructive) {
                                onAction(SendriftActionCancelTransfer(sessionId: session.sessionId))
                            }
                            .buttonStyle(.bordered)
                        }
                    }
                    itemsSection(items: session.items)

                case .paused(let paused):
                    let session = paused.session
                    Section("Paused") {
                        sessionHeader(session: session)
                        HStack(spacing: 10) {
                            Button("Resume") {
                                onAction(SendriftActionResumeTransfer(sessionId: session.sessionId))
                            }
                            .buttonStyle(.borderedProminent)
                            Button("Cancel", role: .destructive) {
                                onAction(SendriftActionCancelTransfer(sessionId: session.sessionId))
                            }
                            .buttonStyle(.bordered)
                        }
                    }
                    itemsSection(items: session.items)

                case .completed(let completed):
                    let session = completed.session
                    let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
                    Section("Completed in \(completed.durationMs) ms · \(formatBytes(totalBytes))") {
                        sessionHeader(session: session)
                        Button("Done") {
                            onAction(SendriftActionDismissCompletedOrError.shared)
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    itemsSection(items: session.items)

                case .error(let error):
                    Section("Transfer Failed") {
                        Text(error.message)
                            .foregroundStyle(.red)
                        Button(error.retryable ? "Dismiss & Retry Later" : "Dismiss") {
                            onAction(SendriftActionDismissCompletedOrError.shared)
                        }
                        .buttonStyle(.borderedProminent)
                    }
                }
            }
            .navigationTitle("Active Queue")
        }
    }

    private func sessionHeader(session: TransferSession) -> some View {
        HStack {
            Text(session.isIncoming ? "From \(session.peer.name)" : "To \(session.peer.name)")
                .font(.headline)
            Spacer()
            Text(String(session.sessionId.prefix(16)))
                .font(.caption2)
                .foregroundStyle(.secondary)
        }
    }

    @ViewBuilder
    private func itemsSection(items: [TransferItem]) -> some View {
        Section("Files") {
            ForEach(items, id: \.id) { item in
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text(item.fileName)
                            .font(.subheadline.weight(.medium))
                        Spacer()
                        Text("\(Int(item.progress * 100))%")
                            .font(.caption.monospacedDigit())
                    }
                    ProgressView(value: Double(item.progress))
                    Text("\(formatBytes(item.bytesTransferred)) / \(formatBytes(item.sizeBytes))")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .padding(.vertical, 2)
            }
        }
    }
}
