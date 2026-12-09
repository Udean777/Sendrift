import SwiftUI
import UIKit
import Shared

struct HistoryView: View {
    let historyRecords: [TransferHistoryRecord]
    let searchQuery: String
    let selectedStatusFilter: TransferRecordStatus?
    let pendingSyncCount: Int64
    let syncState: SyncUiState
    let onAction: (SendriftAction) -> Void

    @Environment(\.openURL) private var openURL
    @State private var copiedRecordId: String?

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                syncHeaderCard
                    .padding(.horizontal, 16)
                    .padding(.top, 10)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        filterButton(
                            title: "All",
                            status: nil,
                            activeBg: SendriftColors.cobaltBlue,
                            activeFg: SendriftColors.onCobaltBlue
                        )
                        filterButton(
                            title: "Completed",
                            status: .completed,
                            activeBg: SendriftColors.emeraldGreen,
                            activeFg: SendriftColors.onEmeraldGreen
                        )
                        filterButton(
                            title: "Failed",
                            status: .failed,
                            activeBg: SendriftColors.signalRed,
                            activeFg: SendriftColors.onSignalRed
                        )
                        filterButton(
                            title: "Cancelled",
                            status: .cancelled,
                            activeBg: SendriftColors.amberGold,
                            activeFg: SendriftColors.onAmberContainer
                        )
                    }
                    .padding(.horizontal, 16)
                }

                if historyRecords.isEmpty {
                    VStack(spacing: 12) {
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(SendriftColors.tonalSurface)
                            .frame(width: 52, height: 52)
                            .overlay(
                                Image(systemName: "clock.arrow.circlepath")
                                    .font(.system(size: 22, weight: .semibold))
                                    .foregroundStyle(SendriftColors.inkSecondary)
                            )

                        Text(searchQuery.isEmpty && selectedStatusFilter == nil ? "No transfers yet" : "No matching transfers")
                            .font(.headline)
                            .foregroundStyle(SendriftColors.inkPrimary)

                        Text(
                            searchQuery.isEmpty && selectedStatusFilter == nil
                                ? "Sent and received files will be logged here."
                                : "Clear the filter or search query to view all transfers."
                        )
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(24)
                    .sendriftPanel(cornerRadius: 16)
                    .padding(.horizontal, 16)
                    .frame(maxHeight: .infinity, alignment: .top)
                } else {
                    List {
                        ForEach(historyRecords, id: \.id) { record in
                            historyRow(record)
                                .listRowInsets(EdgeInsets(top: 5, leading: 16, bottom: 5, trailing: 16))
                                .listRowSeparator(.hidden)
                                .listRowBackground(Color.clear)
                                .swipeActions(edge: .trailing) {
                                    Button("Delete", role: .destructive) {
                                        onAction(SendriftActionDeleteHistoryRecord(recordId: record.id))
                                    }
                                }
                        }
                    }
                    .listStyle(.plain)
                    .scrollContentBackground(.hidden)
                }
            }
            .background(SendriftColors.canvas.ignoresSafeArea())
            .navigationTitle("History")
            .searchable(
                text: Binding(
                    get: { searchQuery },
                    set: { onAction(SendriftActionUpdateSearchQuery(query: $0)) }
                ),
                prompt: "Search file or device..."
            )
        }
    }

    private var syncHeaderCard: some View {
        let hasPending = pendingSyncCount > 0
        let isFailed: Bool = {
            if case .failed = onEnum(of: syncState) { return true }
            return false
        }()

        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                HStack(spacing: 8) {
                    Text("\(historyRecords.count) transfers")
                        .font(.headline)
                        .foregroundStyle(SendriftColors.inkPrimary)
                    StatusTagView(
                        label: hasPending ? "\(pendingSyncCount) PENDING" : "SYNCED",
                        background: hasPending ? SendriftColors.amberContainer : SendriftColors.emeraldContainer,
                        foreground: hasPending ? SendriftColors.onAmberContainer : SendriftColors.onEmeraldContainer
                    )
                }

                Spacer(minLength: 8)

                Button {
                    onAction(SendriftActionSyncNow.shared)
                } label: {
                    Label(isSyncing(syncState) ? "Syncing..." : "Sync Now", systemImage: "arrow.triangle.2.circlepath")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 12)
                        .frame(height: 40)
                        .foregroundStyle(isSyncing(syncState) ? SendriftColors.inkSecondary : SendriftColors.onCobaltBlue)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(isSyncing(syncState) ? SendriftColors.tonalSurface : SendriftColors.cobaltBlue)
                        )
                }
                .fixedSize()
                .disabled(isSyncing(syncState))
            }

            Text(syncLabel(syncState))
                .font(.caption)
                .foregroundStyle(isFailed ? SendriftColors.signalRed : SendriftColors.inkSecondary)
                .fixedSize(horizontal: false, vertical: true)
                .lineLimit(2)
        }
        .padding(14)
        .sendriftPanel(cornerRadius: 16)
    }

    private func historyRow(_ record: TransferHistoryRecord) -> some View {
        let dirBg = record.isIncoming ? SendriftColors.emeraldContainer : SendriftColors.cobaltContainer
        let dirFg = record.isIncoming ? SendriftColors.onEmeraldContainer : SendriftColors.onCobaltContainer
        let dirIcon = record.isIncoming ? "arrow.down.left" : "arrow.up.right"
        let statusColors = statusTagColors(record.status)

        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(dirBg)
                    .frame(width: 40, height: 40)
                    .overlay(
                        Image(systemName: dirIcon)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(dirFg)
                    )

                VStack(alignment: .leading, spacing: 3) {
                    Text(record.fileName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)

                    Text("\(record.isIncoming ? "From" : "To") \(record.peerName) (\(displayOSName(record.peerOs)))")
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(1)

                    Text("\(formatBytes(record.sizeBytes)) · \(record.durationMs) ms")
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(1)
                }

                Spacer(minLength: 6)

                StatusTagView(
                    label: record.status.name,
                    background: statusColors.0,
                    foreground: statusColors.1
                )
                .fixedSize()
            }

            if let textContent = record.textContent, !textContent.isEmpty {
                let isLink = record.itemKind == .link
                let isCopied = copiedRecordId == record.id

                VStack(alignment: .leading, spacing: 8) {
                    Text(textContent)
                        .font(isLink ? .caption.monospaced() : .caption)
                        .foregroundStyle(isLink ? SendriftColors.cobaltBlue : SendriftColors.inkPrimary)
                        .lineLimit(4)
                        .textSelection(.enabled)

                    HStack(spacing: 8) {
                        Button {
                            UIPasteboard.general.string = textContent
                            copiedRecordId = record.id
                            Task {
                                try? await Task.sleep(for: .seconds(1.8))
                                if copiedRecordId == record.id {
                                    copiedRecordId = nil
                                }
                            }
                        } label: {
                            Label(isCopied ? "Copied" : "Copy", systemImage: isCopied ? "checkmark" : "doc.on.doc")
                                .font(.caption.weight(.semibold))
                                .frame(maxWidth: .infinity)
                                .frame(height: 36)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(
                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                        .stroke(SendriftColors.border, lineWidth: 1)
                                )
                        }
                        .buttonStyle(.borderless)

                        if isLink, let url = URL(string: textContent) {
                            Button {
                                openURL(url)
                            } label: {
                                Label("Open Link", systemImage: "arrow.up.right.square")
                                    .font(.caption.weight(.semibold))
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 36)
                                    .foregroundStyle(SendriftColors.onCobaltBlue)
                                    .background(
                                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                                            .fill(SendriftColors.cobaltBlue)
                                    )
                            }
                            .buttonStyle(.borderless)
                        }
                    }
                }
                .padding(10)
                .sendriftPanel(
                    background: SendriftColors.tonalSurface,
                    borderColor: SendriftColors.border,
                    cornerRadius: 10
                )
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .sendriftPanel(cornerRadius: 12)
    }

    private func filterButton(
        title: String,
        status: TransferRecordStatus?,
        activeBg: Color,
        activeFg: Color
    ) -> some View {
        let isSelected = selectedStatusFilter == status
        return Button {
            onAction(SendriftActionSelectStatusFilter(status: status))
        } label: {
            Text(title)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 14)
                .frame(height: 34)
                .background(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(isSelected ? activeBg : SendriftColors.surface)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .stroke(isSelected ? activeBg : SendriftColors.border, lineWidth: 1)
                )
                .foregroundStyle(isSelected ? activeFg : SendriftColors.inkPrimary)
        }
    }

    private func isSyncing(_ state: SyncUiState) -> Bool {
        if case .syncing = onEnum(of: state) {
            return true
        }
        return false
    }

    private func syncLabel(_ state: SyncUiState) -> String {
        switch onEnum(of: state) {
        case .idle:
            return "Offline-first queue ready"
        case .syncing:
            return "Pushing & pulling history..."
        case .synced(let synced):
            return "Synced up:\(synced.pushedCount) down:\(synced.pulledCount) (\(synced.resolvedConflicts) conflicts)"
        case .failed(let failed):
            return "Sync failed (\(failed.pendingCount) pending): \(failed.message)"
        }
    }

    private func statusTagColors(_ status: TransferRecordStatus) -> (Color, Color) {
        switch status {
        case .completed:
            return (SendriftColors.emeraldContainer, SendriftColors.onEmeraldContainer)
        case .failed:
            return (SendriftColors.signalRedContainer, SendriftColors.onSignalRedContainer)
        case .cancelled:
            return (SendriftColors.amberContainer, SendriftColors.onAmberContainer)
        }
    }
}
