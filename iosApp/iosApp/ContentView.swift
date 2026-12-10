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
    let dispatch: (SendriftAction) -> Void
    @Environment(\.colorScheme) private var systemColorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var dockTabNamespace
    @State private var observableStore = SendriftObservableStore()
    @State private var selectedTab: SendriftTab = .nearby
    @State private var sidebarOpen: Bool = true
    @State private var themeOverride: ColorScheme? = nil
    @State private var lastConfirmationItem: ConfirmationSheetItem? = nil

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
            .overlay(alignment: .bottom) {
                if let banner = observableStore.bannerMessage {
                    SendriftInteractiveToastBanner(message: banner, tone: .info) {
                        withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: 0.16)) {
                            observableStore.bannerMessage = nil
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, viewport == .compact ? 84 : 20)
                    .transition(SendriftMotion.toastTransition(reduceMotion: reduceMotion))
                }
            }
            .overlay {
                let currentPrompt = confirmationItem ?? lastConfirmationItem
                SendriftModalOverlay(
                    isPresented: confirmationItem != nil,
                    presentation: .adaptive,
                    dismissible: currentPrompt?.isIncoming == false,
                    onDismiss: {
                        if let current = confirmationItem {
                            if current.isIncoming {
                                dispatch(SendriftActionDeclineTransfer(sessionId: current.session.sessionId))
                            } else {
                                dispatch(SendriftActionCancelSendConfirmation(sessionId: current.session.sessionId))
                            }
                        }
                    }
                ) {
                    if let item = currentPrompt {
                        ConfirmationTransferSheetView(
                            session: item.session,
                            localDeviceName: localDeviceName,
                            isIncoming: item.isIncoming,
                            verificationCode: item.verificationCode,
                            expiresAtMs: item.expiresAtMs,
                            onPrimary: {
                                if item.isIncoming {
                                    dispatch(SendriftActionAcceptTransfer(sessionId: item.session.sessionId))
                                } else {
                                    dispatch(SendriftActionConfirmSend(sessionId: item.session.sessionId))
                                }
                            },
                            onSecondary: {
                                if item.isIncoming {
                                    dispatch(SendriftActionDeclineTransfer(sessionId: item.session.sessionId))
                                } else {
                                    dispatch(SendriftActionCancelSendConfirmation(sessionId: item.session.sessionId))
                                }
                            }
                        )
                    }
                }
            }
            .onChange(of: confirmationItem?.id) { _, _ in
                if let confirmationItem {
                    lastConfirmationItem = confirmationItem
                }
            }
            .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion), value: observableStore.bannerMessage != nil)
        }
        .task(id: observableStore.bannerMessage) {
            guard let current = observableStore.bannerMessage else { return }
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled, observableStore.bannerMessage == current else { return }
            withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: 0.16)) {
                observableStore.bannerMessage = nil
            }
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
                            state: observableStore.state,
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
                            transferState: observableStore.state.transferState,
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
                            historyRecords: observableStore.state.historyRecords,
                            searchQuery: observableStore.state.searchQuery,
                            selectedStatusFilter: observableStore.state.selectedStatusFilter,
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
        VStack(spacing: 10) {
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
                    let live = !observableStore.state.isAutoDiscoveryPaused && observableStore.state.isDiscovering
                    let label = observableStore.state.isAutoDiscoveryPaused
                        ? "Paused"
                        : "Live · \(observableStore.state.discoveredPeers.count) nearby"
                    Button {
                        SendriftHaptics.selection()
                        if observableStore.state.isDiscovering {
                            dispatch(SendriftActionStopDiscovery.shared)
                        } else {
                            dispatch(SendriftActionStartDiscovery.shared)
                        }
                    } label: {
                        StatusPillView(
                            label: label,
                            background: live ? SendriftColors.sageContainer : SendriftColors.amberContainer,
                            foreground: live ? SendriftColors.onSageContainer : SendriftColors.onAmberContainer,
                            systemImage: observableStore.state.isDiscovering ? "pause.fill" : "play.fill"
                        )
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                    .accessibilityHint(observableStore.state.isDiscovering ? "Double-tap to pause discovery" : "Double-tap to resume discovery")
                    .fixedSize()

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
        let satellite = dockSatellite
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
                    .transition(reduceMotion ? .opacity : .move(edge: .leading).combined(with: .opacity))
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
                                        state: observableStore.state,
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
                                        transferState: observableStore.state.transferState,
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
                                        state: observableStore.state,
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
                                        transferState: observableStore.state.transferState,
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
                            transferState: observableStore.state.transferState,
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
                            historyRecords: observableStore.state.historyRecords,
                            searchQuery: observableStore.state.searchQuery,
                            selectedStatusFilter: observableStore.state.selectedStatusFilter,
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
                            SendriftHaptics.selection()
                            if observableStore.state.isDiscovering {
                                dispatch(SendriftActionStopDiscovery.shared)
                            } else {
                                dispatch(SendriftActionStartDiscovery.shared)
                            }
                        } label: {
                            Text(observableStore.state.isDiscovering ? "Pause" : "Resume")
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
            HStack(spacing: 12) {
                CircleIconButtonView(
                    systemImage: "arrow.left",
                    accessibilityLabel: "Go back",
                    size: 44,
                    action: onSecondary
                )
                VStack(alignment: .leading, spacing: 4) {
                    Text(isIncoming ? "Incoming transfer" : "Confirm transfer")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    StatusPillView(
                        label: isIncoming ? "Awaiting code" : "Review items",
                        background: SendriftColors.amberContainer,
                        foreground: SendriftColors.onAmberContainer
                    )
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.top, 18)
            .padding(.bottom, 14)

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Participants Card (stacked vertically so avatars & device names never clip on mobile)
                    VStack(spacing: 10) {
                        HStack(spacing: 12) {
                            Circle()
                                .fill(SendriftColors.surface)
                                .frame(width: 40, height: 40)
                                .overlay(
                                    Image(systemName: isIncoming ? deviceSymbolName(for: session.peer.os) : "iphone")
                                        .font(.system(size: 16, weight: .semibold))
                                        .foregroundStyle(SendriftColors.inkPrimary)
                                )
                                .fixedSize()
                            VStack(alignment: .leading, spacing: 2) {
                                Text(isIncoming ? "From" : "From (You)")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(SendriftColors.inkSecondary)
                                Text(fromName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                    .lineLimit(1)
                                    .truncationMode(.tail)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }

                        HStack(spacing: 12) {
                            Image(systemName: "arrow.down")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(SendriftColors.terracotta)
                                .frame(width: 40)
                            Rectangle()
                                .fill(SendriftColors.border)
                                .frame(height: 1)
                        }

                        HStack(spacing: 12) {
                            Circle()
                                .fill(SendriftColors.terracottaContainer)
                                .frame(width: 40, height: 40)
                                .overlay(
                                    Image(systemName: isIncoming ? "iphone" : deviceSymbolName(for: session.peer.os))
                                        .font(.system(size: 16, weight: .semibold))
                                        .foregroundStyle(SendriftColors.onTerracottaContainer)
                                )
                                .fixedSize()
                            VStack(alignment: .leading, spacing: 2) {
                                Text(isIncoming ? "To (You)" : "To")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(SendriftColors.inkSecondary)
                                Text(toName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                    .lineLimit(1)
                                    .truncationMode(.tail)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                    .padding(14)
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
                Button {
                    SendriftHaptics.impact(.light)
                    onSecondary()
                } label: {
                    Text(isIncoming ? "Decline" : "Cancel")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 46)
                        .foregroundStyle(isIncoming ? SendriftColors.onDangerContainer : SendriftColors.inkPrimary)
                        .background(
                            Capsule().fill(isIncoming ? SendriftColors.dangerContainer : SendriftColors.tonalSurface)
                        )
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))

                Button {
                    SendriftHaptics.notify(.success)
                    onPrimary()
                } label: {
                    Text(isIncoming ? "Accept transfer" : "Send offer")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 46)
                        .foregroundStyle(SendriftColors.onTerracotta)
                        .background(Capsule().fill(SendriftColors.terracotta))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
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
                    .frame(width: 40, height: 40)
                    .overlay(
                        Image(systemName: itemSymbolName(for: item))
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(tint)
                    )
                    .fixedSize()

                VStack(alignment: .leading, spacing: 2) {
                    Text(item.fileName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    Text(itemTypeLabel(for: item))
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Text(item.kind == .link ? "URL" : formatBytes(item.sizeBytes))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .fixedSize()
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
