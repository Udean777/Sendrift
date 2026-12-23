import Foundation
import Shared

enum RoomInvitation {
    static var supportsPrivateRelay: Bool {
        guard let endpoint = Bundle.main.object(forInfoDictionaryKey: "SendriftSignalingURL") as? String,
              let url = URLComponents(string: endpoint.trimmingCharacters(in: .whitespacesAndNewlines)) else { return false }
        return url.scheme == "wss" || (url.scheme == "ws" && ["localhost", "127.0.0.1"].contains(url.host ?? ""))
    }

    static func code(from input: String) -> String? {
        guard input.utf8.count <= 2048 else { return nil }
        let trimmed = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URLComponents(string: trimmed), let scheme = url.scheme?.lowercased() else {
            return SendriftIosContainer.shared.normalizeRoomInput(value: trimmed)
        }

        guard url.user == nil, url.password == nil else { return nil }
        switch scheme {
        case "sendrift":
            guard url.host?.lowercased() == "join", url.path.isEmpty || url.path == "/" else { return nil }
        case "http", "https":
            guard url.host != nil, url.path == "/app" || url.path == "/app/" else { return nil }
        default:
            return nil
        }

        if let fragment = url.fragment, fragment.hasPrefix("invite=") {
            return SendriftIosContainer.shared.normalizeRoomInput(value: String(fragment.dropFirst("invite=".count)))
        }
        guard let code = url.queryItems?.first(where: { $0.name == "room" })?.value else { return nil }
        return SendriftIosContainer.shared.normalizeRoomInput(value: code)
    }

    static func shareURL(for code: String, privateInvitation: Bool) -> URL? {
        var url = URLComponents()
        url.scheme = "https"
        url.host = "sendrift.pages.dev"
        url.path = "/app"
        if privateInvitation {
            url.fragment = "invite=\(code)"
        } else {
            url.queryItems = [URLQueryItem(name: "room", value: code)]
        }
        return url.url
    }

    static func generateRoomCode() -> String {
        let alphabet = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
        var random = SystemRandomNumberGenerator()
        return String((0..<6).map { _ in alphabet[Int.random(in: alphabet.indices, using: &random)] })
    }
}
