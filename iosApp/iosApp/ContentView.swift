import SwiftUI
import Shared

private enum SendriftTab: Hashable {
    case nearby
    case queue
    case history
}

private struct SessionSheetItem: Identifiable {
    let id: String
    let session: TransferSession
    let verificationCode: String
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

    private var confirmingSheetItem: SessionSheetItem? {
        if case .confirmingSend(let state) = onEnum(of: observableStore.state.transferState) {
            return SessionSheetItem(
                id: state.session.sessionId,
                session: state.session,
                verificationCode: ""
            )
        }
        return nil
    }

    private var awaitingApprovalSheetItem: SessionSheetItem? {
        if case .awaitingApproval(let state) = onEnum(of: observableStore.state.transferState) {
            return SessionSheetItem(
                id: state.session.sessionId,
                session: state.session,
                verificationCode: state.verificationCode
            )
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
                Label("Nearby", systemImage: "antenna.radiowaves.left.and.right")
            }
            .badge(observableStore.state.discoveredPeers.count)
            .tag(SendriftTab.nearby)

            ActiveTransferView(
                transferState: observableStore.state.transferState,
                onAction: observableStore.dispatch,
                onNavigateToNearby: { selectedTab = .nearby }
            )
            .tabItem {
                Label("Queue", systemImage: "arrow.up.arrow.down")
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
                Label("History", systemImage: "clock.arrow.circlepath")
            }
            .badge(Int(observableStore.state.pendingSyncCount))
            .tag(SendriftTab.history)
        }
        .tint(SendriftColors.cobaltBlue)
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
                get: { confirmingSheetItem },
                set: { newItem in
                    if newItem == nil, let current = confirmingSheetItem {
                        observableStore.dispatch(
                            SendriftActionCancelSendConfirmation(sessionId: current.session.sessionId)
                        )
                    }
                }
            )
        ) { item in
            ConfirmSendSheetView(
                session: item.session,
                onConfirm: {
                    observableStore.dispatch(
                        SendriftActionConfirmSend(sessionId: item.session.sessionId)
                    )
                    selectedTab = .queue
                },
                onCancel: {
                    observableStore.dispatch(
                        SendriftActionCancelSendConfirmation(sessionId: item.session.sessionId)
                    )
                }
            )
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
        }
        .sheet(
            item: Binding(
                get: { awaitingApprovalSheetItem },
                set: { _ in }
            )
        ) { item in
            IncomingApprovalSheetView(
                session: item.session,
                verificationCode: item.verificationCode,
                onAccept: {
                    observableStore.dispatch(
                        SendriftActionAcceptTransfer(sessionId: item.session.sessionId)
                    )
                    selectedTab = .queue
                },
                onDecline: {
                    observableStore.dispatch(
                        SendriftActionDeclineTransfer(sessionId: item.session.sessionId)
                    )
                }
            )
            .interactiveDismissDisabled(true)
            .presentationDetents([.medium, .large])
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
}

private struct ConfirmSendSheetView: View {
    let session: TransferSession
    let onConfirm: () -> Void
    let onCancel: () -> Void

    var body: some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }

        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Confirm File Send")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(SendriftColors.inkPrimary)
                Spacer()
                OsBadgeView(os: session.peer.os)
            }

            Text("Send \(session.items.count) file(s) (\(formatBytes(totalBytes))) to \(session.peer.name)?")
                .font(.subheadline)
                .foregroundStyle(SendriftColors.inkSecondary)

            SessionFilePreviewCard(items: session.items)

            Spacer(minLength: 8)

            HStack(spacing: 10) {
                Button(action: onCancel) {
                    Text("Cancel")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(SendriftColors.border, lineWidth: 1)
                        )
                }

                Button(action: onConfirm) {
                    Label("Send", systemImage: "arrow.up.right")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(SendriftColors.onCobaltBlue)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(SendriftColors.cobaltBlue)
                        )
                }
            }
        }
        .padding(20)
        .background(SendriftColors.surface.ignoresSafeArea())
    }
}

private struct IncomingApprovalSheetView: View {
    let session: TransferSession
    let verificationCode: String
    let onAccept: () -> Void
    let onDecline: () -> Void

    var body: some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }

        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 6) {
                    StatusTagView(
                        label: "INCOMING REQUEST",
                        background: SendriftColors.signalRedContainer,
                        foreground: SendriftColors.onSignalRedContainer
                    )
                    Text(session.peer.name)
                        .font(.title3.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                }
                Spacer()
                OsBadgeView(os: session.peer.os)
            }

            Text("Wants to send \(session.items.count) file(s) (\(formatBytes(totalBytes))) over local Wi-Fi.")
                .font(.subheadline)
                .foregroundStyle(SendriftColors.inkSecondary)

            if !verificationCode.isEmpty {
                VerificationCodeTicketView(code: verificationCode)
            }

            SessionFilePreviewCard(items: session.items)

            Spacer(minLength: 8)

            HStack(spacing: 10) {
                Button(action: onDecline) {
                    Text("Decline")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(SendriftColors.signalRed)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(SendriftColors.signalRed.opacity(0.45), lineWidth: 1)
                        )
                }

                Button(action: onAccept) {
                    Label("Accept", systemImage: "checkmark")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(SendriftColors.onEmeraldGreen)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(SendriftColors.emeraldGreen)
                        )
                }
            }
        }
        .padding(20)
        .background(SendriftColors.surface.ignoresSafeArea())
    }
}
