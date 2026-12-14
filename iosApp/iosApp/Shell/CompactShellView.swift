import SwiftUI
import Shared

struct CompactShellView: View {
    let state: SendriftUiState
    let isTransferActive: Bool
    let recentCompleted: TransferHistoryRecord?
    let localDeviceName: String
    let effectiveDark: Bool
    let reduceMotion: Bool
    @Binding var selectedTab: SendriftTab
    @Binding var themeOverride: ColorScheme?
    let dockTabNamespace: Namespace.ID
    let dispatch: (SendriftAction) -> Void
    var onCheckUpdates: () -> Void = {}

    var body: some View {
        VStack(spacing: 0) {
            compactHeader

            ZStack(alignment: .bottom) {
                Group {
                    switch selectedTab {
                    case .nearby:
                        NearbyDevicesView(
                            state: state,
                            isTransferActive: isTransferActive,
                            viewport: .compact,
                            sidebarOpen: false,
                            showDockedStrip: true,
                            bottomPadding: 92,
                            onOpenTransfers: {
                                withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion)) {
                                    selectedTab = .queue
                                }
                            },
                            onAction: dispatch
                        )
                    case .queue:
                        ActiveTransferView(
                            transferState: state.transferState,
                            recent: recentCompleted,
                            inline: false,
                            bottomPadding: 92,
                            onAction: dispatch,
                            onNavigateToNearby: {
                                withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion)) {
                                    selectedTab = .nearby
                                }
                            },
                            onNavigateToHistory: {
                                withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion)) {
                                    selectedTab = .history
                                }
                            }
                        )
                    case .history:
                        HistoryView(
                            historyRecords: state.historyRecords,
                            searchQuery: state.searchQuery,
                            selectedStatusFilter: state.selectedStatusFilter,
                            bottomPadding: 92,
                            onAction: dispatch
                        )
                    }
                }
                .id(selectedTab)
                .transition(SendriftMotion.screenTransition(reduceMotion: reduceMotion))
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                compactBottomBar
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private var compactHeader: some View {
        let live = !state.isAutoDiscoveryPaused && state.isDiscovering
        let statusLabel = TransferDisplayHelpers.discoveryStatusLabel(
            isAutoDiscoveryPaused: state.isAutoDiscoveryPaused,
            peerCount: state.discoveredPeers.count
        )

        return VStack(spacing: 10) {
            HStack(spacing: 12) {
                HStack(spacing: 10) {
                    SendriftLogoMark(size: 32)
                    Text("Sendrift")
                        .font(.title2.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                }

                Spacer(minLength: 8)

                HStack(spacing: 8) {
                    if selectedTab == .nearby {
                        CircleIconButtonView(
                            systemImage: "arrow.clockwise",
                            accessibilityLabel: "Refresh nearby devices",
                            size: 44
                        ) {
                            dispatch(SendriftActionRefreshDiscovery.shared)
                        }
                    }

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
                        themeOverride = effectiveDark ? .light : .dark
                    }
                }
            }

            HStack(spacing: 12) {
                Text("\(localDeviceName) · Local Wi-Fi")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .lineLimit(1)
                    .truncationMode(.tail)

                Spacer(minLength: 8)

                switch selectedTab {
                case .nearby:
                    Button {
                        SendriftHaptics.selection()
                        if state.isDiscovering {
                            dispatch(SendriftActionStopDiscovery.shared)
                        } else {
                            dispatch(SendriftActionStartDiscovery.shared)
                        }
                    } label: {
                        StatusPillView(
                            label: statusLabel,
                            background: live ? SendriftColors.sageContainer : SendriftColors.amberContainer,
                            foreground: live ? SendriftColors.onSageContainer : SendriftColors.onAmberContainer,
                            systemImage: state.isDiscovering ? "pause.fill" : "play.fill"
                        )
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                    .accessibilityHint(state.isDiscovering ? "Double-tap to pause discovery" : "Double-tap to resume discovery")
                    .fixedSize()

                case .queue:
                    StatusPillView(
                        label: statusLabel,
                        background: live ? SendriftColors.sageContainer : SendriftColors.amberContainer,
                        foreground: live ? SendriftColors.onSageContainer : SendriftColors.onAmberContainer,
                        systemImage: "wifi"
                    )
                    .fixedSize()

                case .history:
                    StatusPillView(
                        label: "On device",
                        background: SendriftColors.sageContainer,
                        foreground: SendriftColors.onSageContainer,
                        systemImage: "checkmark.circle"
                    )
                    .fixedSize()
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 14)
        .padding(.bottom, 12)
    }

    private var compactBottomBar: some View {
        let satellite = TransferDisplayHelpers.dockSatellite(for: state.transferState)
        let showSatellite = satellite != nil && selectedTab != .queue

        return HStack(spacing: 8) {
            HStack(spacing: 4) {
                ForEach(SendriftTab.allCases, id: \.self) { tab in
                    let selected = selectedTab == tab
                    let showLabel = selected || !showSatellite
                    Button {
                        SendriftHaptics.selection()
                        withAnimation(SendriftMotion.snappySpring(reduceMotion: reduceMotion)) {
                            selectedTab = tab
                        }
                    } label: {
                        HStack(spacing: showLabel ? 6 : 0) {
                            Image(systemName: tab.systemImage)
                                .font(.system(size: 15, weight: selected ? .semibold : .regular))
                                .accessibilityHidden(true)
                            if showLabel {
                                Text(tab.mobileTitle)
                                    .font(.caption.weight(.semibold))
                                    .lineLimit(1)
                                    .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.92)))
                            }
                            if tab == .queue && isTransferActive && !showSatellite {
                                Text("1")
                                    .font(.caption2.weight(.bold).monospacedDigit())
                                    .foregroundStyle(SendriftColors.onTerracotta)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(Capsule().fill(SendriftColors.terracotta))
                            }
                        }
                        .padding(.horizontal, showLabel ? 14 : 12)
                        .frame(minHeight: 44)
                        .foregroundStyle(selected ? SendriftColors.onTerracottaContainer : SendriftColors.inkSecondary)
                        .background {
                            if selected {
                                Capsule()
                                    .fill(SendriftColors.terracottaContainer)
                                    .matchedGeometryEffect(id: "dockActivePill", in: dockTabNamespace)
                            }
                        }
                        .contentShape(Capsule())
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                    .accessibilityLabel(tab == .queue && isTransferActive ? "\(tab.mobileTitle), 1 active" : tab.mobileTitle)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            .padding(5)
            .background(Capsule().fill(SendriftColors.surface))
            .overlay(Capsule().stroke(SendriftColors.border, lineWidth: 1))

            if showSatellite, let satellite {
                Button {
                    SendriftHaptics.selection()
                    withAnimation(SendriftMotion.snappySpring(reduceMotion: reduceMotion)) {
                        selectedTab = .queue
                    }
                } label: {
                    HStack(spacing: 7) {
                        Image(systemName: satellite.isIncoming ? "arrow.down" : "arrow.up")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(SendriftColors.inverseAccent)
                            .accessibilityHidden(true)
                        Text(satellite.label)
                            .font(.subheadline.weight(.bold).monospacedDigit())
                            .foregroundStyle(SendriftColors.inverseAccent)
                            .lineLimit(1)
                            .contentTransition(.numericText())
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 54)
                    .background(Capsule().fill(SendriftColors.inverseSurface))
                    .overlay(
                        Capsule().stroke(SendriftColors.outline.opacity(0.4), lineWidth: 1)
                    )
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                .accessibilityLabel("Open active transfer \(satellite.label)")
                .transition(reduceMotion ? .opacity : .scale(scale: 0.88).combined(with: .opacity))
            }
        }
        .animation(SendriftMotion.snappySpring(reduceMotion: reduceMotion), value: showSatellite)
        .animation(SendriftMotion.snappySpring(reduceMotion: reduceMotion), value: selectedTab)
        .padding(.horizontal, 16)
        .padding(.bottom, 12)
    }
}
