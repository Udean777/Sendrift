import ActivityKit

struct TransferActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        let title: String
        let progress: Int?
    }

    let sessionID: String
}
