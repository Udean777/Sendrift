import SwiftUI
import Shared

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(TransferNotifications.self) private var notifications
    @Environment(\.scenePhase) private var scenePhase

    init() {
        SendriftIosContainer.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            ContentView(dispatch: notifications.dispatch)
                .onOpenURL { url in
                    let raw = url.absoluteString
                    if raw.contains("#invite=") || raw.contains("room=") || raw.contains("SD2") {
                        notifications.dispatch(SendriftActionSetRelayRoom(code: raw))
                    }
                }
        }
        .onChange(of: scenePhase, initial: true) { _, phase in
            switch phase {
            case .active: notifications.foregroundChanged(true)
            case .background: notifications.foregroundChanged(false)
            default: break
            }
        }
    }
}
