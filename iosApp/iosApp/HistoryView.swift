import SwiftUI
import UIKit
import Shared

struct HistoryView: View {
    let historyRecords: [TransferHistoryRecord]
    let searchQuery: String
    let selectedStatusFilter: TransferRecordStatus?
    var horizontalPadding: CGFloat = 20
    var bottomPadding: CGFloat = 24
    let onAction: (SendriftAction) -> Void

    @Environment(\.openURL) private var openURL
    @State private var copiedRecordId: String?

    private static let dateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter
    }()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                // Pill Search Field
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundStyle(SendriftColors.inkSecondary)
                    TextField(
                        "Search files, links, or devices",
                        text: Binding(
                            get: { searchQuery },
                            set: { onAction(SendriftActionUpdateSearchQuery(query: $0)) }
                        )
                    )
                    .font(.subheadline)
                    .foregroundStyle(SendriftColors.inkPrimary)
                    if !searchQuery.isEmpty {
                        Button {
                            onAction(SendriftActionUpdateSearchQuery(query: ""))
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Clear search")
                    }
                }
                .padding(.horizontal, 14)
                .frame(height: 44)
                .background(Capsule().fill(SendriftColors.surface))
                .overlay(Capsule().stroke(SendriftColors.border, lineWidth: 1))

                // Outcome Filter Chips
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        filterChip(title: "All", status: nil)
                        filterChip(title: "Completed", status: .completed)
                        filterChip(title: "Failed", status: .failed)
                        filterChip(title: "Cancelled", status: .cancelled)
                    }
                }

                // Local-only History Summary
                localSummaryRow

                if historyRecords.isEmpty {
                    VStack(spacing: 6) {
                        Text(searchQuery.isEmpty && selectedStatusFilter == nil ? "No transfers yet" : "No matching transfers")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.inkPrimary)
                        Text(
                            searchQuery.isEmpty && selectedStatusFilter == nil
                                ? "Transfer outcomes appear here automatically."
                                : "Try a different search or filter."
                        )
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(20)
                    .sendriftCard(cornerRadius: 20)
                } else {
                    LazyVStack(spacing: 12) {
                        ForEach(historyRecords, id: \.id) { record in
                            historyRow(record)
                        }
                    }
                }
            }
            .padding(.horizontal, horizontalPadding)
            .padding(.top, 4)
            .padding(.bottom, bottomPadding)
        }
    }

    private func filterChip(title: String, status: TransferRecordStatus?) -> some View {
        let selected = selectedStatusFilter == status
        return Button {
            onAction(SendriftActionSelectStatusFilter(status: status))
        } label: {
            Text(title)
                .font(.caption.weight(.medium))
                .padding(.horizontal, 14)
                .frame(height: 36)
                .foregroundStyle(selected ? SendriftColors.onTerracotta : SendriftColors.inkSecondary)
                .background(Capsule().fill(selected ? SendriftColors.terracotta : SendriftColors.surface))
                .overlay(Capsule().stroke(selected ? Color.clear : SendriftColors.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private var localSummaryRow: some View {
        HStack {
            Text("\(historyRecords.count) \(historyRecords.count == 1 ? "transfer" : "transfers")")
                .font(.caption.weight(.semibold))
                .foregroundStyle(SendriftColors.inkPrimary)
            Spacer(minLength: 8)
            Text("Stored locally on this device")
                .font(.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
        }
        .padding(.horizontal, 4)
    }

    private func historyRow(_ record: TransferHistoryRecord) -> some View {
        let avatarBg: Color
        let avatarFg: Color
        let avatarIcon: String
        if record.status == .failed {
            avatarBg = SendriftColors.dangerContainer
            avatarFg = SendriftColors.onDangerContainer
            avatarIcon = "exclamationmark.circle"
        } else if record.isIncoming && record.status == .completed {
            avatarBg = SendriftColors.terracottaContainer
            avatarFg = SendriftColors.onTerracottaContainer
            avatarIcon = "arrow.down"
        } else if record.isIncoming {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkSecondary
            avatarIcon = "arrow.down"
        } else {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkPrimary
            avatarIcon = "arrow.up"
        }

        let (statusLabel, statusBg, statusFg): (String, Color, Color) = {
            switch record.status {
            case .completed:
                return ("Completed", SendriftColors.sageContainer, SendriftColors.onSageContainer)
            case .failed:
                return ("Failed", SendriftColors.dangerContainer, SendriftColors.onDangerContainer)
            case .cancelled:
                return ("Cancelled", SendriftColors.tonalSurface, SendriftColors.inkSecondary)
            }
        }()

        let date = Date(timeIntervalSince1970: Double(record.createdAt) / 1000.0)

        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 12) {
                Circle()
                    .fill(avatarBg)
                    .frame(width: 36, height: 36)
                    .overlay(
                        Image(systemName: avatarIcon)
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(avatarFg)
                    )

                VStack(alignment: .leading, spacing: 2) {
                    Text(record.fileName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Text("\(record.isIncoming ? "From" : "To") \(record.peerName) · \(displayOSName(record.peerOs))")
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(1)
                }

                Spacer(minLength: 6)

                StatusPillView(label: statusLabel, background: statusBg, foreground: statusFg)
            }

            if let textContent = record.textContent, !textContent.isEmpty {
                let isLink = record.itemKind == .link
                let isCopied = copiedRecordId == record.id

                VStack(alignment: .leading, spacing: 8) {
                    Text(textContent)
                        .font(isLink ? .caption.monospaced() : .caption)
                        .foregroundStyle(isLink ? SendriftColors.terracotta : SendriftColors.inkPrimary)
                        .lineLimit(4)
                        .textSelection(.enabled)

                    HStack(spacing: 8) {
                        Button {
                            UIPasteboard.general.string = textContent
                            copiedRecordId = record.id
                            Task {
                                try? await Task.sleep(for: .seconds(1.8))
                                if copiedRecordId == record.id { copiedRecordId = nil }
                            }
                        } label: {
                            Label(isCopied ? "Copied" : "Copy", systemImage: isCopied ? "checkmark" : "doc.on.doc")
                                .font(.caption.weight(.semibold))
                                .frame(maxWidth: .infinity)
                                .frame(height: 36)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(Capsule().stroke(SendriftColors.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)

                        if isLink, let url = URL(string: textContent) {
                            Button {
                                openURL(url)
                            } label: {
                                Label("Open link", systemImage: "arrow.up.right")
                                    .font(.caption.weight(.semibold))
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 36)
                                    .foregroundStyle(SendriftColors.onTerracotta)
                                    .background(Capsule().fill(SendriftColors.terracotta))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(10)
                .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 16)
            }

            Divider().overlay(SendriftColors.border)

            HStack {
                Text("\(formatBytes(record.sizeBytes)) · LAN")
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
                Spacer()
                Text(Self.dateFormatter.string(from: date))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
                Button {
                    onAction(SendriftActionDeleteHistoryRecord(recordId: record.id))
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 13))
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .frame(width: 30, height: 30)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Delete \(record.fileName)")
            }
        }
        .padding(12)
        .sendriftCard(cornerRadius: 20)
    }
}
