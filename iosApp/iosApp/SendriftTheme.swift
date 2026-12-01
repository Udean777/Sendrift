import SwiftUI
import UIKit
import Shared

enum SendriftColors {
    static let canvas = adaptive(light: 0xF5F6FA, dark: 0x0D0F14)
    static let surface = adaptive(light: 0xFFFFFF, dark: 0x161922)
    static let tonalSurface = adaptive(light: 0xECEFF6, dark: 0x1E2330)
    static let border = adaptive(light: 0xDDE1EC, dark: 0x2B3242)
    static let inkPrimary = adaptive(light: 0x111318, dark: 0xF3F5F9)
    static let inkSecondary = adaptive(light: 0x4E5565, dark: 0x9DA6B8)

    static let cobaltBlue = adaptive(light: 0x1A66FF, dark: 0x5492FF)
    static let onCobaltBlue = adaptive(light: 0xFFFFFF, dark: 0x071B45)
    static let cobaltContainer = adaptive(light: 0xDCE8FF, dark: 0x162C59)
    static let onCobaltContainer = adaptive(light: 0x0B3799, dark: 0xBFD7FF)

    static let signalRed = adaptive(light: 0xE12D26, dark: 0xFF5C54)
    static let onSignalRed = adaptive(light: 0xFFFFFF, dark: 0x3E0806)
    static let signalRedContainer = adaptive(light: 0xFFE2E0, dark: 0x4B1918)
    static let onSignalRedContainer = adaptive(light: 0x9E1510, dark: 0xFFC7C4)

    static let emeraldGreen = adaptive(light: 0x087D43, dark: 0x2AD17E)
    static let onEmeraldGreen = adaptive(light: 0xFFFFFF, dark: 0x062917)
    static let emeraldContainer = adaptive(light: 0xD9F9E6, dark: 0x113924)
    static let onEmeraldContainer = adaptive(light: 0x06562E, dark: 0xA9F5C9)

    static let amberGold = adaptive(light: 0xD97706, dark: 0xFBBF24)
    static let amberContainer = adaptive(light: 0xFEF0C7, dark: 0x423009)
    static let onAmberContainer = adaptive(light: 0x8A4B03, dark: 0xFDE68A)

    private static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(
            uiColor: UIColor { traits in
                let hex = traits.userInterfaceStyle == .dark ? dark : light
                return UIColor(
                    red: CGFloat((hex >> 16) & 0xFF) / 255.0,
                    green: CGFloat((hex >> 8) & 0xFF) / 255.0,
                    blue: CGFloat(hex & 0xFF) / 255.0,
                    alpha: 1.0
                )
            }
        )
    }
}

struct SendriftPanelModifier: ViewModifier {
    var background: Color = SendriftColors.surface
    var borderColor: Color = SendriftColors.border
    var cornerRadius: CGFloat = 14

    func body(content: Content) -> some View {
        content
            .background(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .fill(background)
            )
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .stroke(borderColor, lineWidth: 1)
            )
    }
}

extension View {
    func sendriftPanel(
        background: Color = SendriftColors.surface,
        borderColor: Color = SendriftColors.border,
        cornerRadius: CGFloat = 14
    ) -> some View {
        modifier(
            SendriftPanelModifier(
                background: background,
                borderColor: borderColor,
                cornerRadius: cornerRadius
            )
        )
    }
}

struct StatusTagView: View {
    let label: String
    let background: Color
    let foreground: Color

    var body: some View {
        Text(label)
            .font(.system(size: 11, weight: .bold))
            .tracking(0.3)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(background)
            )
            .foregroundStyle(foreground)
    }
}

struct OsBadgeView: View {
    let os: DeviceOS

    private var colors: (Color, Color) {
        switch os {
        case .android:
            return (SendriftColors.emeraldContainer, SendriftColors.onEmeraldContainer)
        case .ios, .macos:
            return (SendriftColors.cobaltContainer, SendriftColors.onCobaltContainer)
        case .windows, .linux:
            return (SendriftColors.amberContainer, SendriftColors.onAmberContainer)
        }
    }

    var body: some View {
        StatusTagView(
            label: displayOSName(os).uppercased(),
            background: colors.0,
            foreground: colors.1
        )
    }
}

struct VerificationCodeTicketView: View {
    let code: String
    var accentColor: Color = SendriftColors.signalRed
    var containerColor: Color = SendriftColors.signalRedContainer
    var textColor: Color = SendriftColors.onSignalRedContainer

    var body: some View {
        let digits = Array(code.trimmingCharacters(in: .whitespacesAndNewlines).prefix(6))
        if !digits.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text("VERIFICATION CODE")
                    .font(.system(size: 11, weight: .bold))
                    .tracking(0.3)
                    .foregroundStyle(textColor)

                HStack(spacing: 8) {
                    ForEach(Array(digits.enumerated()), id: \.offset) { _, ch in
                        Text(String(ch))
                            .font(.system(size: 24, weight: .bold, design: .monospaced))
                            .foregroundStyle(textColor)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .fill(SendriftColors.surface)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .stroke(accentColor, lineWidth: 1.5)
                            )
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(containerColor.opacity(0.55))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(accentColor.opacity(0.45), lineWidth: 1)
            )
        }
    }
}

struct BeaconDotView: View {
    let isActive: Bool
    let color: Color

    @State private var pulse = false

    var body: some View {
        ZStack {
            if isActive {
                Circle()
                    .fill(color.opacity(pulse ? 0.18 : 0.42))
                    .frame(width: 14, height: 14)
                    .animation(
                        .easeInOut(duration: 0.85).repeatForever(autoreverses: true),
                        value: pulse
                    )
            }
            Circle()
                .fill(color)
                .frame(width: 8, height: 8)
        }
        .frame(width: 14, height: 14)
        .onAppear {
            pulse = isActive
        }
        .onChange(of: isActive) { _, active in
            pulse = active
        }
    }
}

struct ScanningLineView: View {
    let color: Color

    @State private var sweep = false

    var body: some View {
        GeometryReader { proxy in
            let width = proxy.size.width
            let segmentWidth = max(48, width * 0.34)
            let startX = -segmentWidth
            let endX = width

            ZStack(alignment: .leading) {
                Capsule()
                    .fill(SendriftColors.tonalSurface)
                Capsule()
                    .fill(color)
                    .frame(width: segmentWidth)
                    .offset(x: sweep ? endX : startX)
                    .animation(
                        .easeInOut(duration: 1.15).repeatForever(autoreverses: false),
                        value: sweep
                    )
            }
            .clipShape(Capsule())
        }
        .frame(height: 4)
        .onAppear {
            sweep = true
        }
    }
}

struct TransferProgressBarView: View {
    let progress: Double
    let color: Color

    var body: some View {
        let clamped = max(0.0, min(1.0, progress))
        GeometryReader { proxy in
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(SendriftColors.tonalSurface)
                Capsule()
                    .fill(color)
                    .frame(width: proxy.size.width * clamped)
            }
        }
        .frame(height: 6)
    }
}

struct SessionFilePreviewCard: View {
    let items: [TransferItem]

    var body: some View {
        let previewItems = Array(items.prefix(4))
        let extraCount = max(0, items.count - previewItems.count)

        VStack(alignment: .leading, spacing: 6) {
            ForEach(previewItems, id: \.id) { item in
                HStack {
                    Text(item.fileName)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Spacer(minLength: 8)
                    Text(formatBytes(item.sizeBytes))
                        .font(.caption.monospaced())
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
            }
            if extraCount > 0 {
                Text("+\(extraCount) more file(s)")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(SendriftColors.cobaltBlue)
            }
        }
        .padding(12)
        .sendriftPanel(
            background: SendriftColors.tonalSurface,
            borderColor: SendriftColors.border,
            cornerRadius: 12
        )
    }
}
