import SwiftUI
import UIKit
import Shared

enum SendriftTab: String, CaseIterable, Hashable {
    case nearby
    case queue
    case history

    var mobileTitle: String {
        switch self {
        case .nearby: return "Nearby"
        case .queue: return "Transfers"
        case .history: return "History"
        }
    }

    var sidebarTitle: String {
        switch self {
        case .nearby: return "Nearby & Send"
        case .queue: return "Transfers"
        case .history: return "History"
        }
    }

    var systemImage: String {
        switch self {
        case .nearby: return "antenna.radiowaves.left.and.right"
        case .queue: return "arrow.left.arrow.right"
        case .history: return "clock.arrow.circlepath"
        }
    }
}

private struct ConfirmationSheetItem: Identifiable {
    let id: String
    let session: TransferSession
    let isIncoming: Bool
    let verificationCode: String
    let expiresAtMs: Int64
}

struct ContentView: View {
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.colorScheme) private var systemColorScheme
    @State private var observableStore = SendriftObservableStore()
    @State private var selectedTab: SendriftTab = .nearby
    @State private var sidebarOpen: Bool = true
    @State private var themeOverride: ColorScheme? = nil

    private var effectiveDark: Bool {
        (themeOverride ?? systemColorScheme) == .dark
    }

    private var localDeviceName: String {
        UIDevice.current.name.isEmpty ? "iPhone" : UIDevice.current.name
    }

    private var isTransferActive: Bool {
        switch onEnum(of: observableStore.state.transferState) {
        case .confirmingSend, .waitingForPeerApproval, .awaitingApproval, .transferring, .paused:
            return true
        case .idle, .discovering, .completed, .error:
            return false
        }
    }

    private var recentCompleted: TransferHistoryRecord? {
        observableStore.state.historyRecords.first { $0.status == .completed }
    }

    private var confirmationItem: ConfirmationSheetItem? {
        switch onEnum(of: observableStore.state.transferState) {
        case .confirmingSend(let state):
            return ConfirmationSheetItem(
                id: "send-\(state.session.sessionId)",
                session: state.session,
                isIncoming: false,
                verificationCode: "",
                expiresAtMs: 0
            )
        case .awaitingApproval(let state):
            return ConfirmationSheetItem(
                id: "recv-\(state.session.sessionId)",
                session: state.session,
                isIncoming: true,
                verificationCode: state.verificationCode,
                expiresAtMs: state.expiresAtMs
            )
        default:
            return nil
        }
    }

    var body: some View {
        GeometryReader { proxy in
            let viewport = SendriftViewport.resolve(size: proxy.size)
            let showSplitPane: Bool = {
                switch viewport {
                case .compact: return false
                case .landscapePhone: return !sidebarOpen || proxy.size.width >= 740
                case .medium: return !sidebarOpen
                case .expanded: return true
                }
            }()

            Group {
                if viewport == .compact {
                    compactShell
                } else {
                    wideShell(viewport: viewport, showSplitPane: showSplitPane)
                }
            }
            .background(SendriftColors.canvas.ignoresSafeArea())
        }
        .preferredColorScheme(themeOverride)
        .onChange(of: themeOverride, initial: true) { _, overrideScheme in
            let style: UIUserInterfaceStyle
            switch overrideScheme {
            case .dark: style = .dark
            case .light: style = .light
            default: style = .unspecified
            }
            for scene in UIApplication.shared.connectedScenes {
                guard let windowScene = scene as? UIWindowScene else { continue }
                for window in windowScene.windows {
                    window.overrideUserInterfaceStyle = style
                }
            }
        }
        .tint(SendriftColors.terracotta)
        .task {
            await observableStore.observeLifecycle()
        }
        .onChange(of: scenePhase, initial: true) { _, newPhase in
            switch newPhase {
            case .active:
                observableStore.dispatch(SendriftActionOnForeground.shared)
            case .background:
                observableStore.dispatch(SendriftActionOnBackground.shared)
            default:
                break
            }
        }
        .sheet(
            item: Binding(
                get: { confirmationItem },
                set: { newItem in
                    if newItem == nil, let current = confirmationItem {
                        if current.isIncoming {
                            observableStore.dispatch(
                                SendriftActionDeclineTransfer(sessionId: current.session.sessionId)
                            )
                        } else {
                            observableStore.dispatch(
                                SendriftActionCancelSendConfirmation(sessionId: current.session.sessionId)
                            )
                        }
                    }
                }
            )
        ) { item in
            ConfirmationTransferSheetView(
                session: item.session,
                localDeviceName: localDeviceName,
                isIncoming: item.isIncoming,
                verificationCode: item.verificationCode,
                expiresAtMs: item.expiresAtMs,
                onPrimary: {
                    if item.isIncoming {
                        observableStore.dispatch(
                            SendriftActionAcceptTransfer(sessionId: item.session.sessionId)
                        )
                    } else {
                        observableStore.dispatch(
                            SendriftActionConfirmSend(sessionId: item.session.sessionId)
                        )
                    }
                },
                onSecondary: {
                    if item.isIncoming {
                        observableStore.dispatch(
                            SendriftActionDeclineTransfer(sessionId: item.session.sessionId)
                        )
                    } else {
                        observableStore.dispatch(
                            SendriftActionCancelSendConfirmation(sessionId: item.session.sessionId)
                        )
                    }
                }
            )
            .interactiveDismissDisabled(item.isIncoming)
            .presentationDetents([.large])
            .presentationDragIndicator(.visible)
        }
        .alert(
            "Sendrift",
            isPresented: Binding(
                get: { observableStore.bannerMessage != nil },
                set: { if !$0 { observableStore.bannerMessage = nil } }
            )
        ) {
            Button("OK", role: .cancel) {
                observableStore.bannerMessage = nil
            }
        } message: {
            Text(observableStore.bannerMessage ?? "")
        }
    }

    private var dockSatellite: (isIncoming: Bool, label: String)? {
        switch onEnum(of: observableStore.state.transferState) {
        case .transferring(let transferring):
            let total = transferring.session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
            let done = transferring.session.items.reduce(Int64(0)) { $0 + $1.bytesTransferred }
            let pct = total > 0 ? min(100, max(0, Int((Double(done) / Double(total)) * 100.0))) : 0
            return (transferring.session.isIncoming, "\(pct)%")
        case .paused(let paused):
            return (paused.session.isIncoming, "Paused")
        case .waitingForPeerApproval(let waiting):
            return (waiting.session.isIncoming, "Waiting")
        case .awaitingApproval:
            return (true, "Review")
        case .confirmingSend:
            return (false, "Review")
        default:
            return nil
        }
    }

    // MARK: - Compact Portrait Phone Shell

    private var compactShell: some View {
        VStack(spacing: 0) {
            compactHeader

            ZStack(alignment: .bottom) {
                Group {
                    switch selectedTab {
                    case .nearby:
                        NearbyDevicesView(
                            peers: observableStore.state.discoveredPeers,
                            discoveryStatus: observableStore.state.discoveryStatus,
                            isDiscovering: observableStore.state.isDiscovering,
                            isAutoDiscoveryPaused: observableStore.state.isAutoDiscoveryPaused,
                            isTransferActive: isTransferActive,
                            transferState: observableStore.state.transferState,
                            viewport: .compact,
                            sidebarOpen: false,
                            showDockedStrip: true,
                            bottomPadding: 92,
                            onOpenTransfers: { selectedTab = .queue },
                            onAction: observableStore.dispatch
                        )
                    case .queue:
                        ActiveTransferView(
                            transferState: observableStore.state.transferState,
                            recent: recentCompleted,
                            inline: false,
                            bottomPadding: 92,
                            onAction: observableStore.dispatch,
                            onNavigateToNearby: { selectedTab = .nearby },
                            onNavigateToHistory: { selectedTab = .history }
                        )
                    case .history:
                        HistoryView(
                            historyRecords: observableStore.state.historyRecords,
                            searchQuery: observableStore.state.searchQuery,
                            selectedStatusFilter: observableStore.state.selectedStatusFilter,
                            bottomPadding: 92,
                            onAction: observableStore.dispatch
                        )
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                compactBottomBar
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private var compactHeader: some View {
        HStack(spacing: 12) {
            HStack(spacing: 10) {
                SendriftLogoMark(size: 32)
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(localDeviceName) · Local Wi-Fi")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(1)
                    Text("Sendrift")
                        .font(.title2.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                }
            }

            Spacer(minLength: 8)

            HStack(spacing: 8) {
                switch selectedTab {
                case .nearby:
                    let live = !observableStore.state.isAutoDiscoveryPaused && observableStore.state.isDiscovering
                    let label = observableStore.state.isAutoDiscoveryPaused
                        ? "Paused"
                        : "Live · \(observableStore.state.discoveredPeers.count) nearby"
                    Button {
                        if observableStore.state.isDiscovering {
                            observableStore.dispatch(SendriftActionStopDiscovery.shared)
                        } else {
                            observableStore.dispatch(SendriftActionStartDiscovery.shared)
                        }
                    } label: {
                        StatusPillView(
                            label: label,
                            background: live ? SendriftColors.sageContainer : SendriftColors.amberContainer,
                            foreground: live ? SendriftColors.onSageContainer : SendriftColors.onAmberContainer,
                            systemImage: observableStore.state.isDiscovering ? "pause.fill" : "play.fill"
                        )
                    }
                    .buttonStyle(.plain)

                    CircleIconButtonView(
                        systemImage: "arrow.clockwise",
                        accessibilityLabel: "Refresh nearby devices",
                        size: 38
                    ) {
                        observableStore.dispatch(SendriftActionRefreshDiscovery.shared)
                    }

                case .queue:
                    let live = !observableStore.state.isAutoDiscoveryPaused && observableStore.state.isDiscovering
                    StatusPillView(
                        label: observableStore.state.isAutoDiscoveryPaused
                            ? "Paused"
                            : "Live · \(observableStore.state.discoveredPeers.count) nearby",
                        background: live ? SendriftColors.sageContainer : SendriftColors.amberContainer,
                        foreground: live ? SendriftColors.onSageContainer : SendriftColors.onAmberContainer,
                        systemImage: "wifi"
                    )

                case .history:
                    StatusPillView(
                        label: "On device",
                        background: SendriftColors.sageContainer,
                        foreground: SendriftColors.onSageContainer,
                        systemImage: "checkmark.circle"
                    )
                }

                CircleIconButtonView(
                    systemImage: effectiveDark ? "sun.max" : "moon",
                    accessibilityLabel: effectiveDark ? "Switch to light theme" : "Switch to dark theme",
                    size: 38
                ) {
                    themeOverride = effectiveDark ? .light : .dark
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 10)
    }

    private var compactBottomBar: some View {
        let satellite = dockSatellite
        let showSatellite = satellite != nil && selectedTab != .queue

        return HStack(spacing: 8) {
            HStack(spacing: 4) {
                ForEach(SendriftTab.allCases, id: \.self) { tab in
                    let selected = selectedTab == tab
                    let showLabel = selected || !showSatellite
                    Button {
                        withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                            selectedTab = tab
                        }
                    } label: {
                        HStack(spacing: showLabel ? 6 : 0) {
                            Image(systemName: tab.systemImage)
                                .font(.system(size: 15, weight: selected ? .semibold : .regular))
                            if showLabel {
                                Text(tab.mobileTitle)
                                    .font(.caption.weight(.semibold))
                                    .lineLimit(1)
                                    .transition(.opacity.combined(with: .scale(scale: 0.92)))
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
                        .background(
                            Capsule().fill(selected ? SendriftColors.terracottaContainer : Color.clear)
                        )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(tab.mobileTitle)
                }
            }
            .padding(5)
            .background(Capsule().fill(SendriftColors.surface))
            .overlay(Capsule().stroke(SendriftColors.border, lineWidth: 1))

            if showSatellite, let satellite {
                Button {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                        selectedTab = .queue
                    }
                } label: {
                    HStack(spacing: 7) {
                        Image(systemName: satellite.isIncoming ? "arrow.down" : "arrow.up")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(SendriftColors.inverseAccent)
                        Text(satellite.label)
                            .font(.subheadline.weight(.bold).monospacedDigit())
                            .foregroundStyle(SendriftColors.inverseAccent)
                            .lineLimit(1)
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 54)
                    .background(Capsule().fill(SendriftColors.inverseSurface))
                    .overlay(
                        Capsule().stroke(SendriftColors.onInverseSurface.opacity(0.14), lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Open active transfer \(satellite.label)")
                .transition(.scale(scale: 0.88).combined(with: .opacity))
            }
        }
        .animation(.spring(response: 0.28, dampingFraction: 0.82), value: showSatellite)
        .animation(.spring(response: 0.28, dampingFraction: 0.82), value: selectedTab)
        .padding(.horizontal, 16)
        .padding(.bottom, 12)
    }

    // MARK: - Landscape Phone & Tablet Responsive Shell

    private func wideShell(viewport: SendriftViewport, showSplitPane: Bool) -> some View {
        let sidebarWidth: CGFloat = {
            switch viewport {
            case .expanded: return 256
            case .medium: return 224
            default: return 208
            }
        }()
        let horizontalInset: CGFloat = viewport == .expanded ? 24 : 16
        let isLandscapePhone = viewport == .landscapePhone

        return HStack(spacing: 0) {
            if sidebarOpen {
                sidebarView(viewport: viewport, width: sidebarWidth)
                Rectangle()
                    .fill(SendriftColors.border)
                    .frame(width: 1)
                    .ignoresSafeArea(edges: .vertical)
            }

            VStack(spacing: 0) {
                // Top Bar: icon-only reopen when hidden + network meta & theme switch
                HStack {
                    HStack(spacing: 10) {
                        if !sidebarOpen {
                            CircleIconButtonView(
                                systemImage: "sidebar.left",
                                accessibilityLabel: "Show sidebar",
                                size: 36
                            ) {
                                sidebarOpen = true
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
                            systemImage: effectiveDark ? "sun.max" : "moon",
                            accessibilityLabel: effectiveDark ? "Switch to light theme" : "Switch to dark theme",
                            size: 36
                        ) {
                            themeOverride = effectiveDark ? .light : .dark
                        }
                    }
                }
                .padding(.horizontal, horizontalInset)
                .padding(.vertical, isLandscapePhone ? 8 : 14)

                // Workspace Body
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
                                        peers: observableStore.state.discoveredPeers,
                                        discoveryStatus: observableStore.state.discoveryStatus,
                                        isDiscovering: observableStore.state.isDiscovering,
                                        isAutoDiscoveryPaused: observableStore.state.isAutoDiscoveryPaused,
                                        isTransferActive: isTransferActive,
                                        transferState: observableStore.state.transferState,
                                        viewport: viewport,
                                        sidebarOpen: sidebarOpen,
                                        showDockedStrip: false,
                                        horizontalPadding: 0,
                                        onOpenTransfers: { selectedTab = .queue },
                                        onAction: observableStore.dispatch
                                    )
                                    .frame(width: max(220, leftWidth))

                                    ActiveTransferView(
                                        transferState: observableStore.state.transferState,
                                        recent: recentCompleted,
                                        inline: true,
                                        horizontalPadding: 0,
                                        onAction: observableStore.dispatch,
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
                                        peers: observableStore.state.discoveredPeers,
                                        discoveryStatus: observableStore.state.discoveryStatus,
                                        isDiscovering: observableStore.state.isDiscovering,
                                        isAutoDiscoveryPaused: observableStore.state.isAutoDiscoveryPaused,
                                        isTransferActive: isTransferActive,
                                        transferState: observableStore.state.transferState,
                                        viewport: viewport,
                                        sidebarOpen: sidebarOpen,
                                        showDockedStrip: false,
                                        scrollable: false,
                                        horizontalPadding: 0,
                                        onOpenTransfers: { selectedTab = .queue },
                                        onAction: observableStore.dispatch
                                    )
                                    ActiveTransferView(
                                        transferState: observableStore.state.transferState,
                                        recent: recentCompleted,
                                        inline: true,
                                        scrollable: false,
                                        horizontalPadding: 0,
                                        onAction: observableStore.dispatch,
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
                            transferState: observableStore.state.transferState,
                            recent: recentCompleted,
                            inline: false,
                            horizontalPadding: 0,
                            onAction: observableStore.dispatch,
                            onNavigateToNearby: { selectedTab = .nearby },
                            onNavigateToHistory: { selectedTab = .history }
                        )
                        .frame(maxWidth: 680, maxHeight: .infinity, alignment: .topLeading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, horizontalInset)

                    case .history:
                        HistoryView(
                            historyRecords: observableStore.state.historyRecords,
                            searchQuery: observableStore.state.searchQuery,
                            selectedStatusFilter: observableStore.state.selectedStatusFilter,
                            horizontalPadding: 0,
                            onAction: observableStore.dispatch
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

    private func sidebarView(viewport: SendriftViewport, width: CGFloat) -> some View {
        let isLandscapePhone = viewport == .landscapePhone
        let live = !observableStore.state.isAutoDiscoveryPaused && observableStore.state.isDiscovering
        let count = observableStore.state.discoveredPeers.count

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
                        size: 34
                    ) {
                        sidebarOpen = false
                    }
                }

                VStack(spacing: 4) {
                    ForEach(SendriftTab.allCases, id: \.self) { tab in
                        let selected = selectedTab == tab
                        Button {
                            selectedTab = tab
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: tab.systemImage)
                                    .font(.system(size: 15, weight: selected ? .semibold : .regular))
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
                        }
                        .buttonStyle(.plain)
                    }
                }

                Spacer(minLength: 16)

                // Sidebar Discovery Status Card
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        StatusPillView(
                            label: observableStore.state.isAutoDiscoveryPaused ? "Paused" : (live ? "Discovering" : "Idle"),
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
                            if observableStore.state.isDiscovering {
                                observableStore.dispatch(SendriftActionStopDiscovery.shared)
                            } else {
                                observableStore.dispatch(SendriftActionStartDiscovery.shared)
                            }
                        } label: {
                            Text(observableStore.state.isDiscovering ? "Pause" : "Resume")
                                .font(.caption.weight(.medium))
                                .frame(maxWidth: .infinity)
                                .frame(height: 34)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(Capsule().fill(SendriftColors.surface))
                                .overlay(Capsule().stroke(SendriftColors.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)

                        Button {
                            observableStore.dispatch(SendriftActionRefreshDiscovery.shared)
                        } label: {
                            Text("Refresh")
                                .font(.caption.weight(.medium))
                                .frame(maxWidth: .infinity)
                                .frame(height: 34)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .background(Capsule().fill(SendriftColors.surface))
                                .overlay(Capsule().stroke(SendriftColors.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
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

// MARK: - Two-Way Transfer Confirmation Sheet

private struct ConfirmationTransferSheetView: View {
    let session: TransferSession
    let localDeviceName: String
    let isIncoming: Bool
    let verificationCode: String
    let expiresAtMs: Int64
    let onPrimary: () -> Void
    let onSecondary: () -> Void

    private var fromName: String {
        isIncoming ? session.peer.name : localDeviceName
    }

    private var toName: String {
        isIncoming ? localDeviceName : session.peer.name
    }

    var body: some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }

        VStack(spacing: 0) {
            // Contextual Header
            HStack(spacing: 10) {
                CircleIconButtonView(
                    systemImage: "arrow.left",
                    accessibilityLabel: "Go back",
                    size: 36,
                    action: onSecondary
                )
                Text("Confirm transfer")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .lineLimit(1)
                Spacer()
                StatusPillView(
                    label: isIncoming ? "Awaiting code" : "Review items",
                    background: SendriftColors.amberContainer,
                    foreground: SendriftColors.onAmberContainer
                )
            }
            .padding(.horizontal, 20)
            .padding(.top, 18)
            .padding(.bottom, 12)

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Participants Row
                    HStack(spacing: 8) {
                        HStack(spacing: 8) {
                            Circle()
                                .fill(SendriftColors.surface)
                                .frame(width: 34, height: 34)
                                .overlay(
                                    Image(systemName: isIncoming ? deviceSymbolName(for: session.peer.os) : "iphone")
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(SendriftColors.inkPrimary)
                                )
                            VStack(alignment: .leading, spacing: 1) {
                                Text(isIncoming ? "From" : "From (You)")
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(SendriftColors.inkSecondary)
                                Text(fromName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                    .lineLimit(1)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        Image(systemName: "arrow.right")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(SendriftColors.terracotta)

                        HStack(spacing: 8) {
                            VStack(alignment: .trailing, spacing: 1) {
                                Text(isIncoming ? "To (You)" : "To")
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(SendriftColors.inkSecondary)
                                Text(toName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                    .lineLimit(1)
                            }
                            Circle()
                                .fill(SendriftColors.terracottaContainer)
                                .frame(width: 34, height: 34)
                                .overlay(
                                    Image(systemName: isIncoming ? "iphone" : deviceSymbolName(for: session.peer.os))
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(SendriftColors.onTerracottaContainer)
                                )
                        }
                        .frame(maxWidth: .infinity, alignment: .trailing)
                    }
                    .padding(12)
                    .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 20)

                    // 4-Digit Verification Code Card
                    if !verificationCode.isEmpty {
                        VStack(spacing: 12) {
                            Text("4-digit verification code")
                                .font(.headline)
                                .foregroundStyle(SendriftColors.inkPrimary)
                            Text("Verify that \(session.peer.name) shows this exact code before accepting.")
                                .font(.subheadline)
                                .foregroundStyle(SendriftColors.inkSecondary)
                                .multilineTextAlignment(.center)
                            SegmentedVerificationCodeView(
                                code: verificationCode,
                                expiresAtMs: expiresAtMs
                            )
                        }
                        .frame(maxWidth: .infinity)
                        .padding(20)
                        .sendriftCard(cornerRadius: 20)
                    }

                    // Payload Review List
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(isIncoming ? "Items to receive" : "Items to send")
                                .font(.headline)
                                .foregroundStyle(SendriftColors.inkPrimary)
                            Spacer()
                            Text("\(session.items.count) \(session.items.count == 1 ? "item" : "items") · \(formatBytes(totalBytes))")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }

                        VStack(spacing: 0) {
                            ForEach(Array(session.items.enumerated()), id: \.element.id) { idx, item in
                                if idx > 0 {
                                    Divider().overlay(SendriftColors.border)
                                }
                                payloadRow(item)
                            }
                        }
                        .sendriftCard(cornerRadius: 20)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 20)
            }

            // Decision Footer
            Divider().overlay(SendriftColors.border)
            HStack(spacing: 12) {
                Button(action: onSecondary) {
                    Text(isIncoming ? "Decline" : "Cancel")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(isIncoming ? SendriftColors.onDangerContainer : SendriftColors.inkPrimary)
                        .background(
                            Capsule().fill(isIncoming ? SendriftColors.dangerContainer : SendriftColors.tonalSurface)
                        )
                }
                .buttonStyle(.plain)

                Button(action: onPrimary) {
                    Text(isIncoming ? "Accept transfer" : "Send offer")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(SendriftColors.onTerracotta)
                        .background(Capsule().fill(SendriftColors.terracotta))
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .background(SendriftColors.surface.ignoresSafeArea(edges: .bottom))
        }
        .background(SendriftColors.canvas.ignoresSafeArea())
    }

    private func payloadRow(_ item: TransferItem) -> some View {
        let tint: Color = {
            if item.kind == .link || item.kind == .text { return SendriftColors.inkPrimary }
            let mime = item.mimeType.lowercased()
            if mime.hasPrefix("image/") || mime.hasPrefix("video/") || mime.hasPrefix("audio/") {
                return SendriftColors.sage
            }
            return SendriftColors.terracotta
        }()

        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 12) {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(SendriftColors.tonalSurface)
                    .frame(width: 36, height: 36)
                    .overlay(
                        Image(systemName: itemSymbolName(for: item))
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(tint)
                    )

                VStack(alignment: .leading, spacing: 2) {
                    Text(item.fileName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Text(itemTypeLabel(for: item))
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }

                Spacer(minLength: 8)

                Text(item.kind == .link ? "URL" : formatBytes(item.sizeBytes))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
            }

            if let snippet = item.textContent, !snippet.isEmpty {
                Text(snippet)
                    .font(.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .lineLimit(3)
            }
        }
        .padding(12)
    }
}
