import SwiftUI
import Shared

private enum SendriftTab: Hashable {
    case nearby
    case queue
    case history
}

struct ContentView: View {
    @Environment(\.scenePhase) private var scenePhase
    @State private var observableStore = SendriftObservableStore()
    @State private var selectedTab: SendriftTab = .nearby

    private var isTransferActive: Bool {
        switch onEnum(of: observableStore.state.transferState) {
        case .confirmingSend, .waitingForPeerApproval, .awaitingApproval, .transferring, .paused:
            return true
        case .idle, .discovering, .completed, .error:
            return false
        }
    }

    private var confirmingSession: TransferSession? {
        if case .confirmingSend(let state) = onEnum(of: observableStore.state.transferState) {
            return state.session
        }
        return nil
    }

    private var awaitingApprovalState: (session: TransferSession, code: String)? {
        if case .awaitingApproval(let state) = onEnum(of: observableStore.state.transferState) {
            return (state.session, state.verificationCode)
        }
        return nil
    }

    var body: some View {
        TabView(selection: $selectedTab) {
            NearbyDevicesView(
                peers: observableStore.state.discoveredPeers,
                discoveryStatus: observableStore.state.discoveryStatus,
                isDiscovering: observableStore.state.isDiscovering,
                isAutoDiscoveryPaused: observableStore.state.isAutoDiscoveryPaused,
                isTransferActive: isTransferActive,
                onAction: observableStore.dispatch
            )
            .tabItem {
                Label(
                    "Nearby (\(observableStore.state.discoveredPeers.count))",
                    systemImage: "antenna.radiowaves.left.and.right"
                )
            }
            .tag(SendriftTab.nearby)

            ActiveTransferView(
                transferState: observableStore.state.transferState,
                onAction: observableStore.dispatch,
                onNavigateToNearby: { selectedTab = .nearby }
            )
            .tabItem {
                Label("Queue", systemImage: "arrow.up.arrow.down.circle")
            }
            .badge(isTransferActive ? "!" : nil)
            .tag(SendriftTab.queue)

            HistoryView(
                historyRecords: observableStore.state.historyRecords,
                searchQuery: observableStore.state.searchQuery,
                selectedStatusFilter: observableStore.state.selectedStatusFilter,
                pendingSyncCount: observableStore.state.pendingSyncCount,
                syncState: observableStore.state.syncState,
                onAction: observableStore.dispatch
            )
            .tabItem {
                Label(
                    "History (\(observableStore.state.historyRecords.count))",
                    systemImage: "clock.arrow.circlepath"
                )
            }
            .tag(SendriftTab.history)
        }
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
        .alert(
            "Confirm File Send",
            isPresented: Binding(
                get: { confirmingSession != nil },
                set: { isPresented in
                    if !isPresented, let session = confirmingSession {
                        observableStore.dispatch(
                            SendriftActionCancelSendConfirmation(sessionId: session.sessionId)
                        )
                    }
                }
            ),
            presenting: confirmingSession
        ) { session in
            Button("Send") {
                observableStore.dispatch(SendriftActionConfirmSend(sessionId: session.sessionId))
                selectedTab = .queue
            }
            Button("Cancel", role: .cancel) {
                observableStore.dispatch(
                    SendriftActionCancelSendConfirmation(sessionId: session.sessionId)
                )
            }
        } message: { session in
            let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
            Text("Send \(session.items.count) file(s) (\(formatBytes(totalBytes))) to \(session.peer.name) (\(displayOSName(session.peer.os)))?")
        }
        .alert(
            "Incoming File Request",
            isPresented: Binding(
                get: { awaitingApprovalState != nil },
                set: { _ in }
            ),
            presenting: awaitingApprovalState
        ) { awaiting in
            Button("Accept") {
                observableStore.dispatch(
                    SendriftActionAcceptTransfer(sessionId: awaiting.session.sessionId)
                )
                selectedTab = .queue
            }
            Button("Decline", role: .destructive) {
                observableStore.dispatch(
                    SendriftActionDeclineTransfer(sessionId: awaiting.session.sessionId)
                )
            }
        } message: { awaiting in
            let session = awaiting.session
            let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }
            let codeText = awaiting.code.isEmpty ? "" : "\nVerification code: \(awaiting.code)"
            Text("\(session.peer.name) (\(displayOSName(session.peer.os))) wants to send \(session.items.count) file(s) · \(formatBytes(totalBytes)).\(codeText)")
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
}
