import SwiftUI
import UIKit
import Shared

struct HistoryView: View {
    let historyRecords: [TransferHistoryRecord]
    let searchQuery: String
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let selectedStatusFilter: TransferRecordStatus?
    var horizontalPadding: CGFloat = 20
    var bottomPadding: CGFloat = 24
    let onAction: (SendriftAction) -> Void

    @Environment(\.openURL) private var openURL
    @State private var copiedRecordId: String?
    @State private var showClearAllConfirm = false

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
                                .frame(width: 44, height: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.92))
                        .accessibilityLabel("Clear search")
                    }
                }
                .padding(.leading, 14)
                .padding(.trailing, searchQuery.isEmpty ? 14 : 2)
                .frame(minHeight: 44)
                .background(Capsule().fill(SendriftColors.surface))
                .overlay(Capsule().stroke(SendriftColors.outline, lineWidth: 1))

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
                        if !searchQuery.isEmpty || selectedStatusFilter != nil {
                            Button {
                                SendriftHaptics.selection()
                                onAction(SendriftActionUpdateSearchQuery(query: ""))
                                onAction(SendriftActionSelectStatusFilter(status: nil))
                            } label: {
                                Text("Clear filters")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 16)
                                    .frame(minHeight: 44)
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                    .background(Capsule().fill(SendriftColors.tonalSurface))
                            }
                            .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                            .padding(.top, 4)
                        }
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
        .overlay {
            SendriftAlertModal(
                isPresented: showClearAllConfirm,
                title: "Clear transfer history?",
                description: "This removes all locally stored transfer records on this device. This action cannot be undone.",
                confirmLabel: "Clear all",
                destructive: true,
                onDismiss: { showClearAllConfirm = false },
                onConfirm: {
                    showClearAllConfirm = false
                    onAction(SendriftActionClearAllHistory.shared)
                }
            ) {
                EmptyView()
            }
        }
    }

    private func filterChip(title: String, status: TransferRecordStatus?) -> some View {
        let selected = selectedStatusFilter == status
        return Button {
            SendriftHaptics.selection()
            onAction(SendriftActionSelectStatusFilter(status: status))
        } label: {
            HStack(spacing: 4) {
                if selected {
                    Image(systemName: "checkmark")
                        .font(.system(size: 11, weight: .bold))
                        .accessibilityHidden(true)
                }
                Text(title)
                    .font(.caption.weight(.medium))
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .foregroundStyle(selected ? SendriftColors.onTerracotta : SendriftColors.inkSecondary)
            .background(Capsule().fill(selected ? SendriftColors.terracotta : SendriftColors.surface))
            .overlay(Capsule().stroke(selected ? Color.clear : SendriftColors.outline, lineWidth: 1))
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
        .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: SendriftMotion.colorDuration), value: selected)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private var localSummaryRow: some View {
        HStack {
            Text("\(historyRecords.count) \(historyRecords.count == 1 ? "transfer" : "transfers")")
                .font(.caption.weight(.semibold))
                .foregroundStyle(SendriftColors.inkPrimary)
            Spacer(minLength: 8)
            Text("Stored locally")
                .font(.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
                .lineLimit(1)
            if !historyRecords.isEmpty {
                Button {
                    SendriftHaptics.selection()
                    showClearAllConfirm = true
                } label: {
                    Text("Clear all")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .foregroundStyle(SendriftColors.onDangerContainer)
                        .background(Capsule().fill(SendriftColors.dangerContainer))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
            }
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
        } else if record.itemKind == .link {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkSecondary
            avatarIcon = "link"
        } else if record.mimeType.lowercased().hasPrefix("image/") {
            avatarBg = SendriftColors.sageContainer
            avatarFg = SendriftColors.onSageContainer
            avatarIcon = "photo"
        } else if record.itemKind == .file || record.itemKind == .media {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkSecondary
            avatarIcon = "doc"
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
                        .foregroundStyle(isLink ? SendriftColors.onTerracottaContainer : SendriftColors.inkPrimary)
                        .lineLimit(4)
                        .textSelection(.enabled)

                    HStack(spacing: 8) {
                        Button {
                            SendriftHaptics.impact(.light)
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
                                .frame(minHeight: 44)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(Capsule().stroke(SendriftColors.outline, lineWidth: 1))
                                .contentTransition(.symbolEffect(.replace))
                        }
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))

                        if isLink, let url = URL(string: textContent) {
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
                    SendriftHaptics.impact(.light)
                    onAction(SendriftActionDeleteHistoryRecord(recordId: record.id))
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 14))
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.92))
                .accessibilityLabel("Delete \(record.fileName)")
            }
        }
        .padding(12)
        .sendriftCard(cornerRadius: 20)
    }
}
