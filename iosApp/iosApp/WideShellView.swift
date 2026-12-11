import SwiftUI
import Shared

struct WideShellView: View {
    let state: SendriftUiState
    let viewport: SendriftViewport
    let showSplitPane: Bool
    let isTransferActive: Bool
    let recentCompleted: TransferHistoryRecord?
    let localDeviceName: String
    let effectiveDark: Bool
    let reduceMotion: Bool
    @Binding var selectedTab: SendriftTab
    @Binding var sidebarOpen: Bool
    @Binding var themeOverride: ColorScheme?
    let dispatch: (SendriftAction) -> Void
    var onCheckUpdates: () -> Void = {}

    var body: some View {
        let sidebarWidth: CGFloat = {
            switch viewport {
            case .expanded: return 256
            case .medium: return 224
            default: return 208
            }
        }()
        let horizontalInset: CGFloat = viewport == .expanded ? 24 : 16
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
                                .font(.title3.weight(.bold))
                                .foregroundStyle(SendriftColors.inkPrimary)
                        }
                    }

                    Spacer()

                    HStack(spacing: 10) {
                        Text("Local Wi-Fi · Direct P2P")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(SendriftColors.inkSecondary)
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
                            themeOverride = effectiveDark ? .light : .dark
                        }
                    }
                }
                .padding(.horizontal, horizontalInset)
                .padding(.vertical, isLandscapePhone ? 8 : 14)

                Group {
                    switch selectedTab {
                    case .nearby:
                        if showSplitPane {
                            GeometryReader { splitProxy in
                                let gap: CGFloat = viewport == .expanded ? 24 : 18
                                let available = min(splitProxy.size.width, 1160)
                                let leftWidth = (available - gap) * (7.0 / 12.0)
                                let rightWidth = (available - gap) * (5.0 / 12.0)

                                HStack(alignment: .top, spacing: gap) {
                                    NearbyDevicesView(
                                        state: state,
                                        isTransferActive: isTransferActive,
                                        viewport: viewport,
                                        sidebarOpen: sidebarOpen,
                                        showDockedStrip: false,
                                        horizontalPadding: 0,
                                        onOpenTransfers: { selectedTab = .queue },
                                        onAction: dispatch
                                    )
                                    .frame(width: max(220, leftWidth))

                                    ActiveTransferView(
                                        transferState: state.transferState,
                                        recent: recentCompleted,
                                        inline: true,
                                        horizontalPadding: 0,
                                        onAction: dispatch,
                                        onNavigateToNearby: { selectedTab = .nearby },
                                        onNavigateToHistory: { selectedTab = .history }
                                    )
                                    .frame(width: max(180, rightWidth))
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .padding(.horizontal, horizontalInset)
                        } else {
                            ScrollView {
                                VStack(spacing: 20) {
                                    NearbyDevicesView(
                                        state: state,
                                        isTransferActive: isTransferActive,
                                        viewport: viewport,
                                        sidebarOpen: sidebarOpen,
                                        showDockedStrip: false,
                                        scrollable: false,
                                        horizontalPadding: 0,
                                        onOpenTransfers: { selectedTab = .queue },
                                        onAction: dispatch
                                    )
                                    ActiveTransferView(
                                        transferState: state.transferState,
                                        recent: recentCompleted,
                                        inline: true,
                                        scrollable: false,
                                        horizontalPadding: 0,
                                        onAction: dispatch,
                                        onNavigateToNearby: { selectedTab = .nearby },
                                        onNavigateToHistory: { selectedTab = .history }
                                    )
                                }
                                .padding(.horizontal, horizontalInset)
                                .padding(.bottom, 24)
                            }
                        }

                    case .queue:
                        ActiveTransferView(
                            transferState: state.transferState,
                            recent: recentCompleted,
                            inline: false,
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
                            horizontalPadding: 0,
                            onAction: dispatch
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

    private func sidebarView(width: CGFloat) -> some View {
        let isLandscapePhone = viewport == .landscapePhone
        let live = !state.isAutoDiscoveryPaused && state.isDiscovering
        let count = state.discoveredPeers.count
        let statusLabel = TransferDisplayHelpers.sidebarDiscoveryLabel(
            isAutoDiscoveryPaused: state.isAutoDiscoveryPaused,
            isDiscovering: state.isDiscovering
        )

        return ScrollView {
            VStack(alignment: .leading, spacing: isLandscapePhone ? 14 : 22) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(localDeviceName)
                            .font(.caption.weight(.medium))
                            .foregroundStyle(SendriftColors.inkSecondary)
                            .lineLimit(1)
                        HStack(spacing: 8) {
                            SendriftLogoMark(size: viewport == .expanded ? 28 : 24)
                            Text("Sendrift")
                                .font(viewport == .expanded ? .title.weight(.bold) : .title3.weight(.bold))
                                .foregroundStyle(SendriftColors.inkPrimary)
                        }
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
                                    .font(.subheadline.weight(.semibold))
                                    .lineLimit(1)
                                Spacer()
                                if tab == .queue && isTransferActive {
                                    Text("1")
                                        .font(.caption2.weight(.bold).monospacedDigit())
                                        .foregroundStyle(SendriftColors.onTerracotta)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(Capsule().fill(SendriftColors.terracotta))
                                }
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 44)
                            .foregroundStyle(selected ? SendriftColors.onTerracottaContainer : SendriftColors.inkSecondary)
                            .background(
                                Capsule().fill(selected ? SendriftColors.terracottaContainer : Color.clear)
                            )
                            .contentShape(Capsule())
                        }
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.98))
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }

                Spacer(minLength: 16)

                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        StatusPillView(
                            label: statusLabel,
                            background: live ? SendriftColors.sageContainer : SendriftColors.amberContainer,
                            foreground: live ? SendriftColors.onSageContainer : SendriftColors.onAmberContainer,
                            showDot: true,
                            dotColor: live ? SendriftColors.sage : SendriftColors.amber
                        )
                        Spacer()
                        Text("\(count) \(count == 1 ? "peer" : "peers")")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(SendriftColors.inkSecondary)
                    }

                    HStack(spacing: 6) {
                        Button {
                            SendriftHaptics.selection()
                            if state.isDiscovering {
                                dispatch(SendriftActionStopDiscovery.shared)
                            } else {
                                dispatch(SendriftActionStartDiscovery.shared)
                            }
                        } label: {
                            Text(state.isDiscovering ? "Pause" : "Resume")
                                .font(.caption.weight(.medium))
                                .frame(maxWidth: .infinity)
                                .frame(minHeight: 44)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(Capsule().fill(SendriftColors.surface))
                                .overlay(Capsule().stroke(SendriftColors.outline, lineWidth: 1))
                        }
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))

                        Button {
                            SendriftHaptics.impact(.light)
                            dispatch(SendriftActionRefreshDiscovery.shared)
                        } label: {
                            Text("Refresh")
                                .font(.caption.weight(.medium))
                                .frame(maxWidth: .infinity)
                                .frame(minHeight: 44)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(Capsule().fill(SendriftColors.surface))
                                .overlay(Capsule().stroke(SendriftColors.outline, lineWidth: 1))
                        }
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                    }
                }
                .padding(12)
                .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 20)
            }
            .padding(isLandscapePhone ? 14 : 20)
            .frame(minHeight: isLandscapePhone ? nil : 520, alignment: .top)
        }
        .frame(width: width)
        .background(SendriftColors.surface.ignoresSafeArea(edges: .vertical))
    }
}
