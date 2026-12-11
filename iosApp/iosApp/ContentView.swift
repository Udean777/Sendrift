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
    @State private var updateSheetPresented: Bool = false

    private var effectiveDark: Bool {
        (themeOverride ?? systemColorScheme) == .dark
    }

    private var localDeviceName: String {
        UIDevice.current.name.isEmpty ? "iPhone" : UIDevice.current.name
    }

    private var isTransferActive: Bool {
        TransferDisplayHelpers.isTransferActive(observableStore.state.transferState)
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
                    CompactShellView(
                        state: observableStore.state,
                        isTransferActive: isTransferActive,
                        recentCompleted: recentCompleted,
                        localDeviceName: localDeviceName,
                        effectiveDark: effectiveDark,
                        reduceMotion: reduceMotion,
                        selectedTab: $selectedTab,
                        themeOverride: $themeOverride,
                        dockTabNamespace: dockTabNamespace,
                        dispatch: dispatch,
                        onCheckUpdates: { updateSheetPresented = true }
                    )
                } else {
                    WideShellView(
                        state: observableStore.state,
                        viewport: viewport,
                        showSplitPane: showSplitPane,
                        isTransferActive: isTransferActive,
                        recentCompleted: recentCompleted,
                        localDeviceName: localDeviceName,
                        effectiveDark: effectiveDark,
                        reduceMotion: reduceMotion,
                        selectedTab: $selectedTab,
                        sidebarOpen: $sidebarOpen,
                        themeOverride: $themeOverride,
                        dispatch: dispatch,
                        onCheckUpdates: { updateSheetPresented = true }
                    )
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
        .sheet(isPresented: $updateSheetPresented) {
            UpdateSheetView()
        }
        .task {
            await observableStore.observeLifecycle()
        }
    }
}
