import SwiftUI
import UIKit
import Shared

struct HistoryView: View {
    let historyRecords: [TransferHistoryRecord]
    let searchQuery: String
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let selectedStatusFilter: TransferRecordStatus?
    var isWide: Bool = false
    var horizontalPadding: CGFloat = 20
    var bottomPadding: CGFloat = 24
    let onAction: (SendriftAction) -> Void
    var onNavigateToNearby: () -> Void = {}

    @Environment(\.openURL) private var openURL
    @State private var copiedRecordId: String?
    @FocusState private var searchFocused: Bool

    private var allGroupedRecords: [HistoryEntryGroup] {
        TransferHistoryRepositoryKt.groupHistoryRecords(records: historyRecords)
    }

    private var groupedRecords: [HistoryEntryGroup] {
        switch workspace.historyDirectionFilter {
        case .all:
            return allGroupedRecords
        case .sent:
            return allGroupedRecords.filter { !$0.isIncoming }
        case .received:
            return allGroupedRecords.filter { $0.isIncoming }
        }
    }

    private var hasCancelled: Bool {
        historyRecords.contains { $0.status == .cancelled }
    }

    private var activeFilterCount: Int {
        (selectedStatusFilter != nil ? 1 : 0) + (workspace.historyDirectionFilter != .all ? 1 : 0)
    }

    private var isFiltered: Bool {
        !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
            selectedStatusFilter != nil ||
            workspace.historyDirectionFilter != .all
    }

    private static let dateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter
    }()

    @Environment(WorkspacePresentation.self) private var workspace

    var body: some View {
        Group {
            if let group = workspace.selectedHistoryGroup {
                HistoryDetailScreenView(
                    group: group,
                    dateFormatter: Self.dateFormatter,
                    horizontalPadding: horizontalPadding,
                    bottomPadding: bottomPadding,
                    onBack: { workspace.selectedHistoryGroup = nil },
                    onDelete: {
                        for item in group.items {
                            onAction(SendriftActionDeleteHistoryRecord(recordId: item.id))
                        }
                        workspace.selectedHistoryGroup = nil
                    },
                    onCopyText: { text in UIPasteboard.general.string = text }
                )
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        toolbarSection

                        localSummaryRow

                        if groupedRecords.isEmpty {
                            emptyStateCard
                        } else {
                            LazyVStack(spacing: 12) {
                                ForEach(groupedRecords, id: \.id) { group in
                                    historyGroupRow(group)
                                }
                            }
                        }
                    }
                    .padding(.horizontal, horizontalPadding)
                    .padding(.top, isWide ? 18 : 6)
                    .padding(.bottom, bottomPadding)
                }
            }
        }
        .onChange(of: historyRecords) { _, records in
            guard let selected = workspace.selectedHistoryGroup else { return }
            let remainingIds = Set(records.map(\.id))
            let stillExists = selected.items.contains { remainingIds.contains($0.id) }
            if !stillExists {
                workspace.selectedHistoryGroup = nil
            }
        }
    }

    @ViewBuilder
    private var toolbarSection: some View {
        if isWide {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    searchField
                        .frame(maxWidth: 420)

                    Spacer(minLength: 8)

                    directionMenu
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        filterChip(title: "All", status: nil)
                        filterChip(title: "Completed", status: .completed)
                        filterChip(title: "Failed", status: .failed)
                        if hasCancelled || selectedStatusFilter == .cancelled {
                            filterChip(title: "Cancelled", status: .cancelled)
                        }
                    }
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    searchField
                    filterTriggerButton
                }

                if activeFilterCount > 0 {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            if let status = selectedStatusFilter {
                                activeFilterChip(label: statusLabel(for: status)) {
                                    onAction(SendriftActionSelectStatusFilter(status: nil))
                                }
                            }
                            if workspace.historyDirectionFilter != .all {
                                activeFilterChip(label: workspace.historyDirectionFilter.label) {
                                    workspace.historyDirectionFilter = .all
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private var searchField: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(SendriftColors.inkSecondary)
                .accessibilityHidden(true)
            TextField(
                "Search files, links, or devices",
                text: Binding(
                    get: { searchQuery },
                    set: { onAction(SendriftActionUpdateSearchQuery(query: $0)) }
                )
            )
            .font(SendriftTypography.body)
            .focused($searchFocused)
            .foregroundStyle(SendriftColors.inkPrimary)
            .accessibilityIdentifier("history_search_field")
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
        .frame(minHeight: 48)
        .background(Capsule().fill(SendriftColors.surface))
        .overlay {
            Capsule()
                .strokeBorder(
                    searchFocused ? SendriftColors.primary : SendriftColors.outline,
                    lineWidth: searchFocused ? 2 : 1
                )
                .allowsHitTesting(false)
        }
    }

    private var filterTriggerButton: some View {
        let hasActive = activeFilterCount > 0
        return Button {
            SendriftHaptics.selection()
            workspace.showHistoryFilterSheet = true
        } label: {
            ZStack(alignment: .topTrailing) {
                Image(systemName: "slider.horizontal.3")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(hasActive ? SendriftColors.onPrimaryContainer : SendriftColors.inkPrimary)
                    .frame(width: 48, height: 48)
                    .background(
                        Circle().fill(hasActive ? SendriftColors.primaryContainer : SendriftColors.surface)
                    )
                    .overlay(
                        Circle().strokeBorder(
                            hasActive ? SendriftColors.primary : SendriftColors.border,
                            lineWidth: 1
                        )
                    )
                    .contentShape(Circle())

                if hasActive {
                    Text("\(activeFilterCount)")
                        .font(.system(size: 11, weight: .bold).monospacedDigit())
                        .foregroundStyle(SendriftColors.onPrimary)
                        .frame(width: 18, height: 18)
                        .background(Circle().fill(SendriftColors.primary))
                        .offset(x: 2, y: -2)
                        .accessibilityHidden(true)
                }
            }
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.94, highlightsOnHover: true))
        .accessibilityLabel(hasActive ? "Filter history (\(activeFilterCount) active)" : "Filter history")
        .accessibilityIdentifier("history_filter_button")
    }

    private var directionMenu: some View {
        Menu {
            ForEach(HistoryDirectionFilter.allCases, id: \.self) { direction in
                Button {
                    SendriftHaptics.selection()
                    workspace.historyDirectionFilter = direction
                } label: {
                    if workspace.historyDirectionFilter == direction {
                        Label(direction.label, systemImage: "checkmark")
                    } else {
                        Text(direction.label)
                    }
                }
            }
        } label: {
            HStack(spacing: 6) {
                Text(workspace.historyDirectionFilter.label)
                    .font(SendriftTypography.caption.weight(.semibold))
                    .lineLimit(1)
                Image(systemName: "chevron.up.chevron.down")
                    .font(.system(size: 10, weight: .semibold))
                    .accessibilityHidden(true)
            }
            .foregroundStyle(SendriftColors.inkPrimary)
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .background(Capsule().fill(SendriftColors.surface))
            .overlay(Capsule().strokeBorder(SendriftColors.border, lineWidth: 1))
        }
        .accessibilityLabel("Filter by direction: \(workspace.historyDirectionFilter.label)")
        .accessibilityIdentifier("history_direction_menu")
    }

    private func activeFilterChip(label: String, onRemove: @escaping () -> Void) -> some View {
        Button {
            SendriftHaptics.selection()
            onRemove()
        } label: {
            HStack(spacing: 6) {
                Text(label)
                    .font(SendriftTypography.caption.weight(.semibold))
                Image(systemName: "xmark")
                    .font(.system(size: 11, weight: .bold))
                    .accessibilityHidden(true)
            }
            .foregroundStyle(SendriftColors.onPrimaryContainer)
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(Capsule().fill(SendriftColors.primaryContainer))
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: true))
        .accessibilityLabel("Remove \(label) filter")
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
            .frame(minHeight: 40)
            .foregroundStyle(selected ? SendriftColors.onPrimary : SendriftColors.inkSecondary)
            .background(Capsule().fill(selected ? SendriftColors.primary : SendriftColors.surface))
            .overlay(Capsule().stroke(selected ? Color.clear : SendriftColors.outline, lineWidth: 1))
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: !selected))
        .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: SendriftMotion.colorDuration), value: selected)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private var localSummaryRow: some View {
        HStack(spacing: 8) {
            Text("\(groupedRecords.count) \(groupedRecords.count == 1 ? "transfer" : "transfers")")
                .font(.caption.weight(.semibold))
                .foregroundStyle(SendriftColors.inkPrimary)
            Spacer(minLength: 8)
            Text(isWide ? "Stored locally on this device" : "Stored locally")
                .font(.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
                .lineLimit(1)
            if !historyRecords.isEmpty {
                Button {
                    SendriftHaptics.selection()
                    workspace.showClearAllConfirm = true
                } label: {
                    Text("Clear all")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .frame(minHeight: 34)
                        .foregroundStyle(SendriftColors.onDangerContainer)
                        .background(Capsule().fill(SendriftColors.dangerContainer))
                        .overlay(
                            Capsule().strokeBorder(SendriftColors.danger.opacity(0.35), lineWidth: 1)
                        )
                        .contentShape(Capsule())
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: true))
                .accessibilityIdentifier("history_clear_all_button")
            }
        }
        .padding(.horizontal, 4)
    }

    private var emptyStateCard: some View {
        VStack(spacing: 8) {
            Text(isFiltered ? "No matching transfers" : "No transfers yet")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(SendriftColors.inkPrimary)
            Text(
                isFiltered
                    ? "Try a different search or filter."
                    : "Send or receive something to start your history."
            )
            .font(.caption)
            .foregroundStyle(SendriftColors.inkSecondary)
            .multilineTextAlignment(.center)

            if isFiltered {
                Button {
                    SendriftHaptics.selection()
                    onAction(SendriftActionUpdateSearchQuery(query: ""))
                    onAction(SendriftActionSelectStatusFilter(status: nil))
                    workspace.historyDirectionFilter = .all
                } label: {
                    Text("Clear filters")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(Capsule().fill(SendriftColors.tonalSurface))
                        .overlay(Capsule().strokeBorder(SendriftColors.border, lineWidth: 1))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: true))
                .padding(.top, 4)
            } else {
                Button {
                    SendriftHaptics.selection()
                    onNavigateToNearby()
                } label: {
                    Text("Start sharing")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(Capsule().fill(SendriftColors.tonalSurface))
                        .overlay(Capsule().strokeBorder(SendriftColors.border, lineWidth: 1))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: true))
                .padding(.top, 4)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(20)
        .sendriftCard(cornerRadius: 20)
    }

    private func historyGroupRow(_ group: HistoryEntryGroup) -> some View {
        let record = group.primaryItem
        let avatarBg: Color
        let avatarFg: Color
        let avatarIcon: String
        if group.status == .failed {
            avatarBg = SendriftColors.dangerContainer
            avatarFg = SendriftColors.onDangerContainer
            avatarIcon = "exclamationmark.circle"
        } else if group.isFolder {
            avatarBg = SendriftColors.primaryContainer
            avatarFg = SendriftColors.onPrimaryContainer
            avatarIcon = "folder"
        } else if record.itemKind == .link {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkSecondary
            avatarIcon = "link"
        } else if record.mimeType.lowercased().hasPrefix("image/") {
            avatarBg = SendriftColors.secondaryContainer
            avatarFg = SendriftColors.onSecondaryContainer
            avatarIcon = "photo"
        } else if record.itemKind == .file || record.itemKind == .media {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkSecondary
            avatarIcon = "doc"
        } else if group.isIncoming && group.status == .completed {
            avatarBg = SendriftColors.primaryContainer
            avatarFg = SendriftColors.onPrimaryContainer
            avatarIcon = "arrow.down"
        } else if group.isIncoming {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkSecondary
            avatarIcon = "arrow.down"
        } else {
            avatarBg = SendriftColors.tonalSurface
            avatarFg = SendriftColors.inkPrimary
            avatarIcon = "arrow.up"
        }

        let (statusLabel, statusBg, statusFg): (String, Color, Color) = {
            switch group.status {
            case .completed:
                return ("Completed", SendriftColors.secondaryContainer, SendriftColors.onSecondaryContainer)
            case .failed:
                return ("Failed", SendriftColors.dangerContainer, SendriftColors.onDangerContainer)
            case .cancelled:
                return ("Cancelled", SendriftColors.tonalSurface, SendriftColors.inkSecondary)
            }
        }()

        let date = Date(timeIntervalSince1970: Double(group.createdAt) / 1000.0)

        return VStack(alignment: .leading, spacing: 8) {
            Button {
                workspace.selectedHistoryGroup = group
            } label: {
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
                        Text(group.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .lineLimit(1)
                        Text("\(group.isIncoming ? "From" : "To") \(group.peerName) · \(displayOSName(group.peerOs))")
                            .font(.caption)
                            .foregroundStyle(SendriftColors.inkSecondary)
                            .lineLimit(1)
                    }

                    Spacer(minLength: 6)

                    StatusPillView(label: statusLabel, background: statusBg, foreground: statusFg)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("\(group.title), \(statusLabel), \(group.isIncoming ? "From" : "To") \(group.peerName)")

            if !group.isFolder, let textContent = record.textContent, !textContent.isEmpty {
                let isLink = record.itemKind == .link
                let isCopied = copiedRecordId == record.id

                VStack(alignment: .leading, spacing: 8) {
                    Text(textContent)
                        .font(isLink ? SendriftTypography.compactCode : SendriftTypography.caption)
                        .foregroundStyle(isLink ? SendriftColors.onPrimaryContainer : SendriftColors.inkPrimary)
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
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97, highlightsOnHover: true))

                        if isLink, TransferModelsKt.isSafeHttpLink(rawText: textContent), let url = URL(string: textContent) {
                            Button {
                                openURL(url)
                            } label: {
                                Label("Open link", systemImage: "arrow.up.right")
                                    .font(.caption.weight(.semibold))
                                    .frame(maxWidth: .infinity)
                                    .frame(minHeight: 44)
                                    .foregroundStyle(SendriftColors.onPrimary)
                                    .background(Capsule().fill(SendriftColors.primary))
                            }
                            .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97, highlightsOnHover: true))
                        }
                    }
                }
                .padding(10)
                .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 16)
            }

            Divider().overlay(SendriftColors.border)

            HStack {
                Button {
                    workspace.selectedHistoryGroup = group
                } label: {
                    HStack {
                        let countPrefix = group.isFolder ? "\(group.items.count) items · " : ""
                        Text("\(countPrefix)\(formatBytes(group.totalBytes)) · LAN")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(SendriftColors.inkSecondary)
                        Spacer()
                        Text(Self.dateFormatter.string(from: date))
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(SendriftColors.inkSecondary)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                Button {
                    SendriftHaptics.impact(.light)
                    for item in group.items {
                        onAction(SendriftActionDeleteHistoryRecord(recordId: item.id))
                    }
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 14))
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.92, highlightsOnHover: true))
                .accessibilityLabel("Delete \(group.title)")
            }
        }
        .padding(12)
        .sendriftCard(cornerRadius: 20)
    }

    private func statusLabel(for status: TransferRecordStatus) -> String {
        switch status {
        case .completed: return "Completed"
        case .failed: return "Failed"
        case .cancelled: return "Cancelled"
        }
    }
}

struct HistoryFilterSheetView: View {
    let historyRecords: [TransferHistoryRecord]
    let selectedStatusFilter: TransferRecordStatus?
    @Binding var directionFilter: HistoryDirectionFilter
    let onSelectStatus: (TransferRecordStatus?) -> Void
    let onDismiss: () -> Void

    private var allGrouped: [HistoryEntryGroup] {
        TransferHistoryRepositoryKt.groupHistoryRecords(records: historyRecords)
    }

    private var matchingCount: Int {
        switch directionFilter {
        case .all:
            return allGrouped.count
        case .sent:
            return allGrouped.filter { !$0.isIncoming }.count
        case .received:
            return allGrouped.filter { $0.isIncoming }.count
        }
    }

    private var hasCancelled: Bool {
        historyRecords.contains { $0.status == .cancelled }
    }

    private var activeFilterCount: Int {
        (selectedStatusFilter != nil ? 1 : 0) + (directionFilter != .all ? 1 : 0)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack {
                Text("Filter history")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(SendriftColors.inkPrimary)
                Spacer()
                if activeFilterCount > 0 {
                    Button {
                        SendriftHaptics.selection()
                        onSelectStatus(nil)
                        directionFilter = .all
                    } label: {
                        Text("Reset")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.primary)
                            .frame(minHeight: 36)
                            .padding(.horizontal, 8)
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                }
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Outcome")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(SendriftColors.inkSecondary)

                FlowWrapLayout(spacing: 8) {
                    sheetPill(label: "All", selected: selectedStatusFilter == nil) {
                        onSelectStatus(nil)
                    }
                    sheetPill(label: "Completed", selected: selectedStatusFilter == .completed) {
                        onSelectStatus(.completed)
                    }
                    sheetPill(label: "Failed", selected: selectedStatusFilter == .failed) {
                        onSelectStatus(.failed)
                    }
                    if hasCancelled || selectedStatusFilter == .cancelled {
                        sheetPill(label: "Cancelled", selected: selectedStatusFilter == .cancelled) {
                            onSelectStatus(.cancelled)
                        }
                    }
                }
            }

            Divider().overlay(SendriftColors.border)

            VStack(alignment: .leading, spacing: 10) {
                Text("Direction")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(SendriftColors.inkSecondary)

                FlowWrapLayout(spacing: 8) {
                    ForEach(HistoryDirectionFilter.allCases, id: \.self) { dir in
                        sheetPill(label: dir.label, selected: directionFilter == dir) {
                            directionFilter = dir
                        }
                    }
                }
            }

            Button {
                SendriftHaptics.selection()
                onDismiss()
            } label: {
                Text(
                    matchingCount == 0
                        ? "Done"
                        : "Show \(matchingCount) \(matchingCount == 1 ? "transfer" : "transfers")"
                )
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(SendriftColors.onPrimary)
                .frame(maxWidth: .infinity)
                .frame(minHeight: 44)
                .background(Capsule().fill(SendriftColors.primary))
            }
            .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.98, highlightsOnHover: true))
            .accessibilityIdentifier("history_filter_done_button")
        }
        .padding(20)
    }

    private func sheetPill(label: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button {
            SendriftHaptics.selection()
            action()
        } label: {
            Text(label)
                .font(.caption.weight(.semibold))
                .foregroundStyle(selected ? SendriftColors.onPrimary : SendriftColors.inkSecondary)
                .padding(.horizontal, 14)
                .frame(minHeight: 40)
                .background(Capsule().fill(selected ? SendriftColors.primary : SendriftColors.surface))
                .overlay(Capsule().strokeBorder(selected ? Color.clear : SendriftColors.outline, lineWidth: 1))
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: !selected))
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct FlowWrapLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? 320
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(width: maxWidth, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX {
                x = bounds.minX
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}
