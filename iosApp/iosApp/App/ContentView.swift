import PhotosUI
import SwiftUI
import UIKit
import Shared

enum SendriftTab: String, CaseIterable, Hashable {
    case nearby
    case queue
    case history

    var mobileTitle: String {
        switch self {
        case .nearby: return "Share"
        case .queue: return "Transfers"
        case .history: return "History"
        }
    }

    var sidebarTitle: String {
        switch self {
        case .nearby: return "Share"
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

enum HistoryDirectionFilter: String, CaseIterable, Hashable {
    case all
    case sent
    case received

    var label: String {
        switch self {
        case .all: return "All directions"
        case .sent: return "Sent"
        case .received: return "Received"
        }
    }
}

private struct ConfirmationSheetItem: Identifiable {
    let id: String
    let session: TransferSession
    let phase: TransferApprovalPhase
    let verificationCode: String
    let expiresAtMs: Int64
}

@MainActor
@Observable
final class WorkspacePresentation {
    var selectedPeerId: String?
    var draft: [TransferItem] = []
    var shareMode: ShareMode = .files
    var pickingFolders = false
    var showFileImporter = false
    var showPhotosPicker = false
    var selectedPhotoItems: [PhotosPickerItem] = []
    var isPreparingDraft = false
    var showQrScanner = false
    var localNoticeMessage: String?
    var selectedHistoryGroup: HistoryEntryGroup?
    var historyDirectionFilter: HistoryDirectionFilter = .all
    var showHistoryFilterSheet = false

    var composerMode: IosComposerMode?
    var lastComposerMode: IosComposerMode?
    var showSettings = false
    var settingsTab: SettingsTab = .device
    var showJoinForm = false
    var roomInput = ""
    var roomInputError: String?

    func openSettings(_ tab: SettingsTab) {
        settingsTab = tab
        showJoinForm = false
        roomInput = ""
        roomInputError = nil
        showSettings = true
    }
    var showClearAllConfirm = false
    var cancelTransferSessionID: String?
    func importFiles(_ urls: [URL]) {
        guard !urls.isEmpty, !isPreparingDraft else { return }
        isPreparingDraft = true
        Task {
            let results = await Task.detached(priority: .userInitiated) {
                urls.map { url in (try? DraftFile.importSource(url)) ?? [] }
            }.value
            let files = results.flatMap { $0 }
            draft.append(contentsOf: files.map { $0.transferItem(kind: .file) })
            isPreparingDraft = false
            if files.isEmpty {
                localNoticeMessage = "No files could be added. Empty folders aren't shared."
            } else if results.contains(where: \.isEmpty) {
                localNoticeMessage = "Some files or folders couldn't be added."
            }
        }
    }

    func importPhotos(_ photos: [PhotosPickerItem]) {
        guard !photos.isEmpty, !isPreparingDraft else { return }
        isPreparingDraft = true
        Task {
            var imported: [TransferItem] = []
            for photo in photos {
                if let loaded = try? await photo.loadTransferable(type: DraftPhoto.self) {
                    imported.append(loaded.file.transferItem(kind: .media))
                }
            }
            draft.append(contentsOf: imported)
            isPreparingDraft = false
            if imported.count < photos.count {
                localNoticeMessage = imported.isEmpty
                    ? "Couldn't add the selected photos or videos."
                    : "Some photos or videos couldn't be added."
            }
        }
    }

    func removeDraftItems(_ items: [TransferItem]) {
        let ids = Set(items.map(\.id))
        draft.removeAll { ids.contains($0.id) }
        for item in items {
            if let uri = item.localUri, let url = URL(string: uri) {
                DraftFile.discard(url)
            }
        }
    }

    func consumeDraft(for session: TransferSession) {
        let sentIDs = Set(session.items.map(\.id))
        draft.removeAll { sentIDs.contains($0.id) }
    }

}

struct ContentView: View {
    @State private var workspace = WorkspacePresentation()
    let dispatch: (SendriftAction) -> Void
    @Environment(\.colorScheme) private var systemColorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var observableStore = SendriftObservableStore()
    @State private var selectedTab: SendriftTab = .nearby
    @State private var sidebarOpen: Bool = true
    @AppStorage("sendrift.appearance") private var appearance = ""
    @AppStorage("sendrift.deviceName") private var savedDeviceName = ""
    private var themeOverride: ColorScheme? {
        switch appearance {
        case "light": .light
        case "dark": .dark
        default: nil
        }
    }

    private func toggleAppearance() {
        appearance = effectiveDark ? "light" : "dark"
    }
    @State private var hiddenWaitingSessionID: String?
    @State private var updateSheetPresented: Bool = false
    @State private var submittedDraftSessionID: String?

    private var effectiveDark: Bool {
        (themeOverride ?? systemColorScheme) == .dark
    }

    private var localDeviceName: String {
        if !savedDeviceName.isEmpty { return savedDeviceName }
        return UIDevice.current.name.isEmpty ? "iOS Device" : UIDevice.current.name
    }

    private var isTransferActive: Bool {
        TransferDisplayHelpers.isTransferActive(observableStore.state.transferState)
    }

    private var confirmationItem: ConfirmationSheetItem? {
        switch onEnum(of: observableStore.state.transferState) {
        case .confirmingSend(let state):
            return ConfirmationSheetItem(
                id: "send-\(state.session.sessionId)",
                session: state.session,
                phase: .review,
                verificationCode: "",
                expiresAtMs: 0
            )
        case .awaitingApproval(let state):
            return ConfirmationSheetItem(
                id: "recv-\(state.session.sessionId)",
                session: state.session,
                phase: .incoming,
                verificationCode: state.verificationCode,
                expiresAtMs: state.expiresAtMs
            )
        default:
            return nil
        }
    }

    private var transferPrompt: ConfirmationSheetItem? {
        if let confirmationItem { return confirmationItem }
        guard case .waitingForPeerApproval(let waiting) = onEnum(of: observableStore.state.transferState),
              hiddenWaitingSessionID != waiting.session.sessionId else { return nil }
        return ConfirmationSheetItem(
            id: "waiting-\(waiting.session.sessionId)",
            session: waiting.session,
            phase: .waiting,
            verificationCode: waiting.verificationCode,
            expiresAtMs: waiting.expiresAtMs
        )
    }

    private var cancelTransferSessionID: String? {
        guard let id = workspace.cancelTransferSessionID,
              id == TransferDisplayHelpers.cancellableSessionID(observableStore.state.transferState) else { return nil }
        return id
    }

    var body: some View {
        @Bindable var workspace = workspace
        GeometryReader { proxy in
            let viewport = SendriftViewport.resolve(size: proxy.size)
            let useCompactShell = viewport == .compact || viewport == .landscapePhone

            Group {
                if useCompactShell {
                    CompactShellView(
                        state: observableStore.state,
                        isTransferActive: isTransferActive,
                        recentTransfers: observableStore.recentTransfers,
                        transferEndNotice: observableStore.endNotice,
                        effectiveDark: effectiveDark,
                        reduceMotion: reduceMotion,
                        selectedTab: $selectedTab,
                        onToggleAppearance: toggleAppearance,
                        onOpenSettings: workspace.openSettings,
                        dispatch: dispatch,
                        onCheckUpdates: { updateSheetPresented = true }
                    )
                } else {
                    WideShellView(
                        state: observableStore.state,
                        viewport: viewport,
                        isTransferActive: isTransferActive,
                        recentTransfers: observableStore.recentTransfers,
                        transferEndNotice: observableStore.endNotice,
                        localDeviceName: localDeviceName,
                        effectiveDark: effectiveDark,
                        reduceMotion: reduceMotion,
                        selectedTab: $selectedTab,
                        sidebarOpen: $sidebarOpen,
                        onToggleAppearance: toggleAppearance,
                        onOpenSettings: workspace.openSettings,
                        dispatch: dispatch,
                        onCheckUpdates: { updateSheetPresented = true }
                    )
                }
            }
            .background(SendriftColors.canvas.ignoresSafeArea())
            .overlay(alignment: .bottom) {
                if let banner = workspace.localNoticeMessage ?? observableStore.bannerMessage {
                    SendriftInteractiveToastBanner(message: banner, tone: .info) {
                        withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: 0.16)) {
                            if workspace.localNoticeMessage != nil {
                                workspace.localNoticeMessage = nil
                            } else {
                                observableStore.bannerMessage = nil
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, SendriftMetrics.compactInset)
                    .transition(SendriftMotion.toastTransition(reduceMotion: reduceMotion))
                }
            }
            .environment(workspace)
            .allowsHitTesting(!workspaceModalActive && !updateSheetPresented && transferPrompt == nil)
            .accessibilityHidden(workspaceModalActive || updateSheetPresented || transferPrompt != nil)
            .overlay {
                workspaceOverlays
                    .allowsHitTesting(workspaceModalActive && !updateSheetPresented && transferPrompt == nil)
            }
            .onChange(of: confirmationItem?.id) { _, _ in
                if let submittedDraftSessionID, confirmationItem == nil {
                    if let session = observableStore.state.activeSession, session.sessionId == submittedDraftSessionID {
                        workspace.consumeDraft(for: session)
                    }
                    self.submittedDraftSessionID = nil
                }
            }
            .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion), value: observableStore.bannerMessage != nil)
        }
        .fileImporter(
            isPresented: $workspace.showFileImporter,
            allowedContentTypes: workspace.pickingFolders ? [.folder] : [.item],
            allowsMultipleSelection: true
        ) { result in
            switch result {
            case .success(let urls):
                workspace.importFiles(urls)
            case .failure(let error):
                if (error as? CocoaError)?.code != .userCancelled {
                    workspace.localNoticeMessage = "Couldn't open the selected files."
                }
            }
        }
        .photosPicker(
            isPresented: $workspace.showPhotosPicker,
            selection: $workspace.selectedPhotoItems,
            maxSelectionCount: 20,
            matching: .any(of: [.images, .videos])
        )
        .onChange(of: workspace.selectedPhotoItems) { _, photos in
            guard !photos.isEmpty else { return }
            workspace.selectedPhotoItems = []
            workspace.importPhotos(photos)
        }
        .sheet(isPresented: $workspace.showQrScanner) {
            QrScannerSheet { scanned in
                workspace.showQrScanner = false
                joinRoom(scanned)
            }
        }
        .task(id: workspace.localNoticeMessage) {
            guard let message = workspace.localNoticeMessage else { return }
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled, workspace.localNoticeMessage == message else { return }
            workspace.localNoticeMessage = nil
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
        .onOpenURL { url in
            guard url.scheme?.lowercased() == "sendrift", url.host?.lowercased() == "join" else { return }
            workspace.openSettings(.connection)
            joinRoom(url.absoluteString)
        }
        .tint(SendriftColors.primary)
        .overlay {
            SendriftModalOverlay(
                isPresented: updateSheetPresented,
                presentation: .adaptive,
                dismissible: transferPrompt == nil,
                onDismiss: { updateSheetPresented = false }
            ) {
                UpdateSheetView(onClose: { updateSheetPresented = false })
            }
            .accessibilityHidden(transferPrompt != nil)
        }
        .overlay { transferOverlay }
        .task {
            await observableStore.observeLifecycle()
        }
    }

    private func joinRoom(_ input: String) {
        workspace.settingsTab = .connection
        workspace.showSettings = true
        guard observableStore.state.relayConnectionStatus != .unavailable else {
            workspace.showJoinForm = false
            workspace.roomInputError = "Room codes and private invitations require a configured relay."
            return
        }
        guard let code = RoomInvitation.code(from: input) else {
            workspace.showJoinForm = true
            workspace.roomInputError = "Enter a 6-character room code or a valid private invitation."
            return
        }
        if code.hasPrefix("SD2.") && !RoomInvitation.supportsPrivateRelay {
            workspace.showJoinForm = true
            workspace.roomInputError = "Private invitations require a secure relay connection."
            return
        }
        workspace.roomInput = ""
        workspace.roomInputError = nil
        workspace.showJoinForm = false
        dispatch(SendriftActionSetRelayRoom(code: code))
    }

    private var workspaceModalActive: Bool {
        workspace.composerMode != nil ||
            workspace.showSettings ||
            workspace.showHistoryFilterSheet ||
            workspace.showClearAllConfirm ||
            cancelTransferSessionID != nil
    }

    private var workspaceOverlays: some View {
        @Bindable var workspace = workspace
        return Color.clear
            .allowsHitTesting(false)
            .onChange(of: workspace.composerMode?.id) { _, _ in
                if let target = workspace.composerMode {
                    workspace.lastComposerMode = target
                }
            }
            .overlay {
                let currentComposer = workspace.composerMode ?? workspace.lastComposerMode
                SendriftModalOverlay(
                    isPresented: workspace.composerMode != nil,
                    presentation: .adaptive,
                    dismissible: true,
                    onDismiss: { workspace.composerMode = nil }
                ) {
                    if let mode = currentComposer {
                        TextComposerSheetView(
                            mode: mode,
                            onCancel: { workspace.composerMode = nil },
                            onAdd: { rawText in
                                workspace.draft.append(
                                    TransferModelsKt.createTextTransferItem(id: UUID().uuidString, rawText: rawText)
                                )
                                workspace.composerMode = nil
                            }
                        )
                        .id(mode)
                    }
                }
            }
            .overlay {
                SendriftModalOverlay(
                    isPresented: workspace.showSettings,
                    onDismiss: { workspace.showSettings = false }
                ) {
                    SettingsView(
                        state: observableStore.state,
                        deviceName: localDeviceName,
                        effectiveDark: effectiveDark,
                        busy: isTransferActive,
                        onClose: { workspace.showSettings = false },
                        onSaveName: { savedDeviceName = $0 },
                        onToggleAppearance: toggleAppearance,
                        onCheckUpdates: {
                            workspace.showSettings = false
                            updateSheetPresented = true
                        },
                        dispatch: dispatch,
                        onJoin: joinRoom,
                        workspace: workspace
                    )
                }
            }
            .overlay {
                SendriftModalOverlay(
                    isPresented: workspace.showHistoryFilterSheet,
                    presentation: .adaptive,
                    onDismiss: { workspace.showHistoryFilterSheet = false }
                ) {
                    HistoryFilterSheetView(
                        historyRecords: observableStore.state.historyRecords,
                        selectedStatusFilter: observableStore.state.selectedStatusFilter,
                        directionFilter: $workspace.historyDirectionFilter,
                        onSelectStatus: { dispatch(SendriftActionSelectStatusFilter(status: $0)) },
                        onDismiss: { workspace.showHistoryFilterSheet = false }
                    )
                }
            }
            .overlay {
                SendriftAlertModal(
                    isPresented: workspace.showClearAllConfirm,
                    title: "Clear transfer history?",
                    description: "This permanently clears the transfer list. Files you saved stay where they are.",
                    confirmLabel: "Clear all",
                    destructive: true,
                    onDismiss: { workspace.showClearAllConfirm = false },
                    onConfirm: {
                        workspace.showClearAllConfirm = false
                        dispatch(SendriftActionClearAllHistory.shared)
                    }
                ) {
                    EmptyView()
                }
            }
            .overlay {
                SendriftModalOverlay(
                    isPresented: workspace.showHistoryFilterSheet,
                    presentation: .adaptive,
                    onDismiss: { workspace.showHistoryFilterSheet = false }
                ) {
                    HistoryFilterSheetView(
                        historyRecords: observableStore.state.historyRecords,
                        selectedStatusFilter: observableStore.state.selectedStatusFilter,
                        directionFilter: $workspace.historyDirectionFilter,
                        onSelectStatus: { dispatch(SendriftActionSelectStatusFilter(status: $0)) },
                        onDismiss: { workspace.showHistoryFilterSheet = false }
                    )
                }
            }
            .overlay {
                SendriftAlertModal(
                    isPresented: cancelTransferSessionID != nil,
                    title: "Cancel this transfer?",
                    description: "The transfer will stop on both devices.",
                    confirmLabel: "Cancel transfer",
                    cancelLabel: "Keep going",
                    destructive: true,
                    onDismiss: { workspace.cancelTransferSessionID = nil },
                    onConfirm: {
                        guard let id = cancelTransferSessionID else { return }
                        workspace.cancelTransferSessionID = nil
                        dispatch(SendriftActionCancelTransfer(sessionId: id))
                    }
                ) { EmptyView() }
            }
            .disabled(transferPrompt != nil)
            .accessibilityHidden(transferPrompt != nil)
    }

    @ViewBuilder private var transferOverlay: some View {
        if let item = transferPrompt {
            SendriftModalOverlay(
                isPresented: true,
                presentation: .adaptive,
                dismissible: item.phase == .review,
                dialogMaxWidth: 590,
                onDismiss: { dismissTransferPrompt(item) }
            ) {
                ConfirmationTransferSheetView(
                    session: item.session,
                    localDeviceName: localDeviceName,
                    phase: item.phase,
                    verificationCode: item.verificationCode,
                    expiresAtMs: item.expiresAtMs,
                    onPrimary: {
                        guard transferPrompt?.id == item.id else { return }
                        switch item.phase {
                        case .incoming:
                            selectedTab = .queue
                            dispatch(SendriftActionAcceptTransfer(sessionId: item.session.sessionId))
                        case .review:
                            selectedTab = .queue
                            submittedDraftSessionID = item.session.sessionId
                            dispatch(SendriftActionConfirmSend(sessionId: item.session.sessionId))
                        case .waiting:
                            selectedTab = .queue
                            hiddenWaitingSessionID = item.session.sessionId
                        }
                    },
                    onSecondary: { dismissTransferPrompt(item) }
                )
                .id(item.id)
            }
        }
    }

    private func dismissTransferPrompt(_ item: ConfirmationSheetItem) {
        guard transferPrompt?.id == item.id else { return }
        switch item.phase {
        case .incoming:
            selectedTab = .queue
            dispatch(SendriftActionDeclineTransfer(sessionId: item.session.sessionId))
        case .review:
            dispatch(SendriftActionCancelSendConfirmation(sessionId: item.session.sessionId))
        case .waiting:
            dispatch(SendriftActionCancelTransfer(sessionId: item.session.sessionId))
        }
    }
}
