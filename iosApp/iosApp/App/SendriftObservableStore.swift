import Foundation
import Observation
import Shared

@MainActor
@Observable
final class SendriftObservableStore {
    private let store: SendriftTransferStore

    private(set) var state: SendriftUiState
    var bannerMessage: String?
    private(set) var endNotice: TransferEndNotice?
    private(set) var recentTransfers: [TransferHistoryRecord] = []

    init(store: SendriftTransferStore = SendriftIosContainer.shared.getTransferStore()) {
        self.store = store
        self.state = store.uiState.value
    }

    func observeLifecycle() async {
        await withTaskGroup(of: Void.self) { group in
            group.addTask { [store] in
                for await nextState in store.uiState {
                    await MainActor.run {
                        self.state = nextState
                    }
                }
            }
            group.addTask { [store] in
                for await notice in store.transferEndNotice {
                    await MainActor.run { self.endNotice = notice }
                }
            }
            group.addTask { [store] in
                for await records in store.observeRecentTransfers() {
                    await MainActor.run { self.recentTransfers = records }
                }
            }
            group.addTask { [store] in
                for await event in store.events {
                    let message: String
                    switch onEnum(of: event) {
                    case .message(let msg):
                        message = msg.text
                    }
                    await MainActor.run {
                        self.bannerMessage = message
                    }
                }
            }
        }
    }
}
