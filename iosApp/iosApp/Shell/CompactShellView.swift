import SwiftUI
import Shared

struct CompactShellView: View {
    let state: SendriftUiState
    let isTransferActive: Bool
    let recentTransfers: [TransferHistoryRecord]
    let transferEndNotice: TransferEndNotice?
    let effectiveDark: Bool
    let reduceMotion: Bool
    @Binding var selectedTab: SendriftTab
    let onToggleAppearance: () -> Void
    let onOpenSettings: (SettingsTab) -> Void
    let dispatch: (SendriftAction) -> Void
    var onCheckUpdates: () -> Void = {}

    var body: some View {
        VStack(spacing: 0) {
            header

            Group {
                switch selectedTab {
                case .nearby:
                    NearbyDevicesView(
                        state: state,
                        isTransferActive: isTransferActive,
                        endNotice: transferEndNotice,
                        horizontalPadding: SendriftMetrics.compactInset,
                        onOpenTransfers: { select(.queue) },
                        onAction: dispatch
                    )
                case .queue:
                    ActiveTransferView(
                        transferState: state.transferState,
                        endNotice: transferEndNotice,
                        recentRecords: recentTransfers,
                        peers: state.discoveredPeers,
                        horizontalPadding: SendriftMetrics.compactInset,
                        onAction: dispatch,
                        onNavigateToNearby: { select(.nearby) },
                        onNavigateToHistory: { select(.history) }
                    )
                case .history:
                    HistoryView(
                        historyRecords: state.historyRecords,
                        searchQuery: state.searchQuery,
                        selectedStatusFilter: state.selectedStatusFilter,
                        isWide: false,
                        horizontalPadding: SendriftMetrics.compactInset,
                        onAction: dispatch,
                        onNavigateToNearby: { select(.nearby) }
                    )
                }
            }
            .transition(SendriftMotion.screenTransition(reduceMotion: reduceMotion))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                SendriftLogoMark(size: 30)
                Text("Sendrift")
                    .font(SendriftTypography.brand)
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .lineLimit(1)
                    .accessibilityAddTraits(.isHeader)
                Spacer(minLength: 4)
                CircleIconButtonView(
                    systemImage: "arrow.down.circle",
                    accessibilityLabel: "Check for updates",
                    action: onCheckUpdates
                )
                CircleIconButtonView(
                    systemImage: effectiveDark ? "sun.max" : "moon",
                    accessibilityLabel: effectiveDark ? "Switch to light theme" : "Switch to dark theme",
                    action: onToggleAppearance
                )
                CircleIconButtonView(systemImage: "gearshape", accessibilityLabel: "Settings") {
                    onOpenSettings(.device)
                }
            }
            navigation
        }
        .padding(.horizontal, SendriftMetrics.compactInset)
        .padding(.top, 4)
        .padding(.bottom, 6)
        .background(alignment: .bottom) {
            SendriftColors.border.frame(height: 1)
        }

    }

    private var navigation: some View {
        HStack(spacing: 4) {
            ForEach(SendriftTab.allCases, id: \.self) { tab in
                let selected = selectedTab == tab
                Button {
                    select(tab)
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: tab.systemImage)
                            .accessibilityHidden(true)
                        Text(tab.mobileTitle)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                        if tab == .queue && isTransferActive {
                            Circle()
                                .fill(SendriftColors.primary)
                                .frame(width: 6, height: 6)
                                .accessibilityHidden(true)
                        }
                    }
                    .font(SendriftTypography.navigation)
                    .foregroundStyle(selected ? SendriftColors.onPrimaryContainer : SendriftColors.inkPrimary)
                    .frame(maxWidth: .infinity, minHeight: SendriftMetrics.minimumControlSize)
                    .background(selected ? SendriftColors.primaryContainer : .clear, in: Capsule())
                    .contentShape(Capsule())
                }
                .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: !selected))
                .accessibilityLabel(tab == .queue && isTransferActive ? "Transfers, 1 active" : tab.mobileTitle)
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }
    }

    private func select(_ tab: SendriftTab) {
        SendriftHaptics.selection()
        withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion)) {
            selectedTab = tab
        }
    }
}
