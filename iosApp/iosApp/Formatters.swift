import Foundation
import Shared

func formatBytes(_ bytes: Int64) -> String {
    if bytes < 1024 {
        return "\(bytes) B"
    }
    let kb = Double(bytes) / 1024.0
    if kb < 1024.0 {
        return String(format: "%.1f KB", kb)
    }
    let mb = kb / 1024.0
    if mb < 1024.0 {
        return String(format: "%.1f MB", mb)
    }
    let gb = mb / 1024.0
    return String(format: "%.1f GB", gb)
}

func displayOSName(_ os: DeviceOS) -> String {
    switch os {
    case .android: return "Android"
    case .ios: return "iOS"
    case .macos: return "macOS"
    case .windows: return "Windows"
    case .linux: return "Linux"
    case .web: return "Web"
    }
}
