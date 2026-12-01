import SwiftUI
import Shared

struct HistoryView: View {
    let historyRecords: [TransferHistoryRecord]
    let searchQuery: String
    let selectedStatusFilter: TransferRecordStatus?
    let pendingSyncCount: Int64
    let syncState: SyncUiState
    let onAction: (SendriftAction) -> Void

    var body: some View {
        NavigationStack {
            VStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(historyRecords.count) transfers · \(pendingSyncCount) pending sync")
                                .font(.subheadline.weight(.semibold))
                            Text(syncLabel(syncState))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                        Spacer()
                        Button(isSyncing(syncState) ? "Syncing..." : "Sync Now") {
                            onAction(SendriftActionSyncNow.shared)
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(isSyncing(syncState))
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            filterButton(title: "All", status: nil)
                            filterButton(title: "Completed", status: .completed)
                            filterButton(title: "Failed", status: .failed)
                            filterButton(title: "Cancelled", status: .cancelled)
                        }
                    }
                }
                .padding(.horizontal)

                if historyRecords.isEmpty {
                    ContentUnavailableView(
                        "No transfers yet",
                        systemImage: "clock.arrow.circlepath",
                        description: Text("Sent and received files will appear here.")
                    )
                    .frame(maxHeight: .infinity)
                } else {
                    List {
                        ForEach(historyRecords, id: \.id) { record in
                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(record.fileName)
                                        .font(.subheadline.weight(.semibold))
                                        .lineLimit(1)
                                    Text(
                                        "\(record.isIncoming ? "From" : "To") \(record.peerName) (\(displayOSName(record.peerOs))) · \(formatBytes(record.sizeBytes)) · \(record.durationMs) ms"
                                    )
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                                }
                                Spacer()
                                Text(record.status.name)
                                    .font(.caption2.weight(.semibold))
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 3)
                                    .background(statusColor(record.status).opacity(0.15), in: Capsule())
                                    .foregroundStyle(statusColor(record.status))
                            }
                            .swipeActions(edge: .trailing) {
                                Button("Delete", role: .destructive) {
                                    onAction(SendriftActionDeleteHistoryRecord(recordId: record.id))
                                }
                            }
                        }
                    }
                    .listStyle(.plain)
                }
            }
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

    private func filterButton(title: String, status: TransferRecordStatus?) -> some View {
        let isSelected = selectedStatusFilter == status
        return Button(title) {
            onAction(SendriftActionSelectStatusFilter(status: status))
        }
        .font(.caption.weight(.medium))
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .background(isSelected ? Color.accentColor : Color.secondary.opacity(0.15), in: Capsule())
        .foregroundStyle(isSelected ? Color.white : Color.primary)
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
            return "Synced ↑\(synced.pushedCount) ↓\(synced.pulledCount) (\(synced.resolvedConflicts) conflicts)"
        case .failed(let failed):
            return "Sync failed (\(failed.pendingCount) pending): \(failed.message)"
        }
    }

    private func statusColor(_ status: TransferRecordStatus) -> Color {
        switch status {
        case .completed: return .teal
        case .failed: return .red
        case .cancelled: return .gray
        }
    }
}
