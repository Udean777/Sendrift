import SwiftUI
import Shared

@main
struct iOSApp: App {
    init() {
        SendriftIosContainer.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
