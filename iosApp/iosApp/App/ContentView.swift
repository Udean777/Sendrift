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

@Observable
final class WorkspaceModals {
    var composerTarget: IosComposerTarget?
    var lastComposerTarget: IosComposerTarget?
    var showRoomDialog = false
    var roomInput = ""
    var showClearAllConfirm = false
}

struct ContentView: View {
    @State private var modals = WorkspaceModals()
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
            .environment(modals)
            .allowsHitTesting(!workspaceModalActive && confirmationItem == nil)
            .accessibilityHidden(workspaceModalActive || confirmationItem != nil)
            .overlay { workspaceOverlays }
            .overlay { if !updateSheetPresented { transferOverlay } }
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
        .overlay {
            SendriftModalOverlay(
                isPresented: updateSheetPresented,
                presentation: .dialog,
                dismissible: confirmationItem == nil,
                onDismiss: { updateSheetPresented = false }
            ) {
                UpdateSheetView(onClose: { updateSheetPresented = false })
            }
            .overlay { transferOverlay }
        }
        .task {
            await observableStore.observeLifecycle()
        }
    }

    private var workspaceModalActive: Bool {
        modals.composerTarget != nil || modals.showRoomDialog || modals.showClearAllConfirm
    }

    private var workspaceOverlays: some View {
        @Bindable var modals = modals
        return Color.clear
            .allowsHitTesting(false)
            .onChange(of: modals.composerTarget?.id) { _, _ in
                if let target = modals.composerTarget {
                    modals.lastComposerTarget = target
                }
            }
            .overlay {
                let currentComposer = modals.composerTarget ?? modals.lastComposerTarget
                SendriftModalOverlay(
                    isPresented: modals.composerTarget != nil,
                    presentation: .adaptive,
                    dismissible: true,
                    onDismiss: { modals.composerTarget = nil }
                ) {
                    if let target = currentComposer {
                        TextComposerSheetView(
                            peer: target.peer,
                            mode: target.mode,
                            onCancel: { modals.composerTarget = nil },
                            onSend: { rawText in
                                modals.composerTarget = nil
                                let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
                                let item = TransferModelsKt.createTextTransferItem(
                                    id: "text-\(nowMs)",
                                    rawText: rawText
                                )
                                dispatch(SendriftActionPrepareSendFiles(peer: target.peer, items: [item]))
                            }
                        )
                    }
                }
            }
            .overlay {
                SendriftAlertModal(
                    isPresented: modals.showRoomDialog,
                    title: "Join with an invitation",
                    description: "Enter the 6-character code shown on the other device.",
                    confirmLabel: "Join room",
                    onDismiss: { modals.showRoomDialog = false },
                    onConfirm: {
                        modals.showRoomDialog = false
                        dispatch(SendriftActionSetRelayRoom(code: modals.roomInput))
                    }
                ) {
                    TextField("Invitation link or code", text: $modals.roomInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .font(.body.monospaced())
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .background(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(SendriftColors.canvas)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .stroke(SendriftColors.outline, lineWidth: 1)
                        )
                        .accessibilityLabel("Invitation link or code")
                }
            }
            .overlay {
                SendriftAlertModal(
                    isPresented: modals.showClearAllConfirm,
                    title: "Clear transfer history?",
                    description: "This permanently clears the transfer list. Files you saved stay where they are.",
                    confirmLabel: "Clear all",
                    destructive: true,
                    onDismiss: { modals.showClearAllConfirm = false },
                    onConfirm: {
                        modals.showClearAllConfirm = false
                        dispatch(SendriftActionClearAllHistory.shared)
                    }
                ) {
                    EmptyView()
                }
            }
            .disabled(confirmationItem != nil)
            .accessibilityHidden(confirmationItem != nil)
    }

    @ViewBuilder private var transferOverlay: some View {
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
}
