import SwiftUI
import Shared

struct WideShellView: View {
    let state: SendriftUiState
    let viewport: SendriftViewport
    let isTransferActive: Bool
    let recentTransfers: [TransferHistoryRecord]
    let transferEndNotice: TransferEndNotice?
    let localDeviceName: String
    let effectiveDark: Bool
    let reduceMotion: Bool
    @Binding var selectedTab: SendriftTab
    @Binding var sidebarOpen: Bool
    let onToggleAppearance: () -> Void
    let onOpenSettings: (SettingsTab) -> Void
    let dispatch: (SendriftAction) -> Void
    var onCheckUpdates: () -> Void = {}

    var body: some View {
        let sidebarWidth: CGFloat = {
            switch viewport {
            case .expanded: return 256
            case .medium: return 204
            default: return 208
            }
        }()
        let horizontalInset = viewport == .expanded ? SendriftMetrics.wideInset : SendriftMetrics.compactInset
        let isLandscapePhone = viewport == .landscapePhone

        HStack(spacing: 0) {
            if sidebarOpen {
                sidebarView(width: sidebarWidth)
                    .transition(reduceMotion ? .opacity : .move(edge: .leading).combined(with: .opacity))
                Rectangle()
                    .fill(SendriftColors.border)
                    .frame(width: 1)
                    .ignoresSafeArea(edges: .vertical)
            }

            VStack(spacing: 0) {
                HStack {
                    HStack(spacing: 10) {
                        if !sidebarOpen {
                            CircleIconButtonView(
                                systemImage: "sidebar.left",
                                accessibilityLabel: "Show sidebar",
                                size: 44
                            ) {
                                withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion)) {
                                    sidebarOpen = true
                                }
                            }
                            SendriftLogoMark(size: 26)
                            Text("Sendrift")
                                .font(SendriftTypography.brand)
                                .foregroundStyle(SendriftColors.inkPrimary)
                        }
                    }

                    Spacer()

                    HStack(spacing: 10) {
                        Button {
                            onOpenSettings(.connection)
                        } label: {
                            Text(connectionLabel)
                                .font(SendriftTypography.caption)
                                .foregroundStyle(SendriftColors.inkSecondary)
                                .frame(minHeight: SendriftMetrics.minimumControlSize)
                        }
                        .buttonStyle(SendriftTactileButtonStyle())
                        CircleIconButtonView(
                            systemImage: "arrow.down.circle",
                            accessibilityLabel: "Check for updates",
                            size: 44
                        ) {
                            onCheckUpdates()
                        }
                        CircleIconButtonView(
                            systemImage: effectiveDark ? "sun.max" : "moon",
                            accessibilityLabel: effectiveDark ? "Switch to light theme" : "Switch to dark theme",
                            size: 44
                        ) {
                            SendriftHaptics.selection()
                            onToggleAppearance()
                        }
                        CircleIconButtonView(systemImage: "gearshape", accessibilityLabel: "Settings") {
                            onOpenSettings(.device)
                        }
                    }
                }
                .padding(.horizontal, horizontalInset)
                .padding(.vertical, isLandscapePhone ? 8 : 14)

                Group {
                    switch selectedTab {
                    case .nearby:
                        NearbyDevicesView(
                            state: state,
                            isTransferActive: isTransferActive,
                            endNotice: transferEndNotice,
                            allowsSideBySide: true,
                            horizontalPadding: horizontalInset,
                            onOpenTransfers: { selectedTab = .queue },
                            onAction: dispatch
                        )

                    case .queue:
                        ActiveTransferView(
                            transferState: state.transferState,
                            endNotice: transferEndNotice,
                            recentRecords: recentTransfers,
                            peers: state.discoveredPeers,
                            horizontalPadding: 0,
                            onAction: dispatch,
                            onNavigateToNearby: { selectedTab = .nearby },
                            onNavigateToHistory: { selectedTab = .history }
                        )
                        .frame(maxWidth: 680, maxHeight: .infinity, alignment: .topLeading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, horizontalInset)

                    case .history:
                        HistoryView(
                            historyRecords: state.historyRecords,
                            searchQuery: state.searchQuery,
                            selectedStatusFilter: state.selectedStatusFilter,
                            isWide: true,
                            horizontalPadding: 0,
                            onAction: dispatch,
                            onNavigateToNearby: { selectedTab = .nearby }
                        )
                        .frame(maxWidth: 680, maxHeight: .infinity, alignment: .topLeading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, horizontalInset)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
    }

    private var connectionLabel: String {
        guard let room = state.relayRoomCode else { return "Local network" }
        return room == "Private" ? "Private room" : "Room \(room)"
    }

    private func sidebarView(width: CGFloat) -> some View {
        return ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(localDeviceName)
                            .font(.caption.weight(.medium))
                            .foregroundStyle(SendriftColors.inkSecondary)
                            .lineLimit(1)
                        HStack(spacing: 8) {
                            SendriftLogoMark(size: viewport == .expanded ? 28 : 24)
                            Text("Sendrift")
                                .font(SendriftTypography.brand)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                                .accessibilityAddTraits(.isHeader)
                        }
                        .layoutPriority(1)
                    }
                    Spacer(minLength: 4)
                    CircleIconButtonView(
                        systemImage: "sidebar.left",
                        accessibilityLabel: "Hide sidebar",
                        background: SendriftColors.tonalSurface,
                        size: 44
                    ) {
                        withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion)) {
                            sidebarOpen = false
                        }
                    }
                }

                VStack(spacing: 4) {
                    ForEach(SendriftTab.allCases, id: \.self) { tab in
                        let selected = selectedTab == tab
                        Button {
                            SendriftHaptics.selection()
                            withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion)) {
                                selectedTab = tab
                            }
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: tab.systemImage)
                                    .font(.system(size: 15, weight: selected ? .semibold : .regular))
                                    .accessibilityHidden(true)
                                Text(tab.sidebarTitle)
                                    .font(SendriftTypography.navigation)
                                    .lineLimit(1)
                                Spacer()
                                if tab == .queue && isTransferActive {
                                    Text("1")
                                        .font(.caption2.weight(.bold).monospacedDigit())
                                        .foregroundStyle(SendriftColors.onPrimary)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(Capsule().fill(SendriftColors.primary))
                                }
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 44)
                            .foregroundStyle(selected ? SendriftColors.onPrimaryContainer : SendriftColors.inkSecondary)
                            .background(
                                Capsule().fill(selected ? SendriftColors.primaryContainer : Color.clear)
                            )
                            .contentShape(Capsule())
                        }
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.98, highlightsOnHover: true))
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }


            }
            .padding(SendriftMetrics.compactInset)
            .frame(minHeight: 520, alignment: .top)
        }
        .frame(width: width)
        .background(SendriftColors.surface.ignoresSafeArea(edges: .vertical))
    }
}
