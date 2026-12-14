import SwiftUI
import UIKit
import Shared

enum SendriftViewport: Equatable {
    case compact
    case landscapePhone
    case medium
    case expanded

    static func resolve(size: CGSize) -> SendriftViewport {
        if size.width < 600 {
            return .compact
        }
        if size.height < 500 {
            return .landscapePhone
        }
        if size.width < 1024 {
            return .medium
        }
        return .expanded
    }
}

enum SendriftColors {
    static let canvas = adaptive(light: 0xF4EFE6, dark: 0x14130E)
    static let surface = adaptive(light: 0xFFFDF9, dark: 0x1D1C16)
    static let tonalSurface = adaptive(light: 0xEAE3D5, dark: 0x2B2A24)
    static let insetHigh = adaptive(light: 0xDED5C6, dark: 0x3B3933)
    static let border = adaptive(light: 0xD8CFC0, dark: 0x59413C)
    static let outline = adaptive(light: 0x8D716B, dark: 0xA88A84)
    static let inkPrimary = adaptive(light: 0x1F2421, dark: 0xE7E2D9)
    static let inkSecondary = adaptive(light: 0x575D59, dark: 0xE1BFB8)

    static let inverseSurface = Color(red: 31 / 255, green: 36 / 255, blue: 33 / 255)
    static let onInverseSurface = Color(red: 255 / 255, green: 253 / 255, blue: 249 / 255)
    static let inverseAccent = Color(red: 255 / 255, green: 180 / 255, blue: 164 / 255)

    static let terracotta = adaptive(light: 0xB83A21, dark: 0xFFB4A4)
    static let onTerracotta = adaptive(light: 0xFFFFFF, dark: 0x640D00)
    static let terracottaContainer = adaptive(light: 0xFCEAE6, dark: 0xB83A21)
    static let onTerracottaContainer = adaptive(light: 0x7A2110, dark: 0xFFDED7)

    static let sage = adaptive(light: 0x245C43, dark: 0x99D3B3)
    static let onSage = adaptive(light: 0xFFFFFF, dark: 0x003824)
    static let sageContainer = adaptive(light: 0xE0EFE7, dark: 0x19533A)
    static let onSageContainer = adaptive(light: 0x245C43, dark: 0x8BC5A6)

    static let danger = adaptive(light: 0xBA1A1A, dark: 0xFFB4AB)
    static let onDanger = adaptive(light: 0xFFFFFF, dark: 0x690005)
    static let dangerContainer = adaptive(light: 0xFFDAD6, dark: 0x93000A)
    static let onDangerContainer = adaptive(light: 0x93000A, dark: 0xFFDAD6)

    static let amber = adaptive(light: 0xB45309, dark: 0xFBBF24)
    static let amberContainer = adaptive(light: 0xFEF3C7, dark: 0x47320F)
    static let onAmberContainer = adaptive(light: 0x78350F, dark: 0xFEF3C7)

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

struct SendriftCardModifier: ViewModifier {
    var background: Color = SendriftColors.surface
    var borderColor: Color = SendriftColors.border
    var cornerRadius: CGFloat = 20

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
    func sendriftCard(
        background: Color = SendriftColors.surface,
        borderColor: Color = SendriftColors.border,
        cornerRadius: CGFloat = 20
    ) -> some View {
        modifier(
            SendriftCardModifier(
                background: background,
                borderColor: borderColor,
                cornerRadius: cornerRadius
            )
        )
    }
}

struct StatusPillView: View {
    let label: String
    let background: Color
    let foreground: Color
    var systemImage: String? = nil
    var showDot: Bool = false
    var dotColor: Color? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        HStack(spacing: 5) {
            if showDot {
                Circle()
                    .fill(dotColor ?? foreground)
                    .frame(width: 6, height: 6)
                    .accessibilityHidden(true)
            } else if let systemImage {
                Image(systemName: systemImage)
                    .font(.system(size: 11, weight: .semibold))
                    .accessibilityHidden(true)
            }
            Text(label)
                .font(.caption.weight(.medium))
                .lineLimit(1)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(Capsule().fill(background))
        .foregroundStyle(foreground)
        .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: SendriftMotion.colorDuration), value: label)
    }
}

struct CircleIconButtonView: View {
    let systemImage: String
    let accessibilityLabel: String
    var background: Color = SendriftColors.surface
    var foreground: Color = SendriftColors.inkPrimary
    var size: CGFloat = 44
    var disabled: Bool = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(disabled ? foreground.opacity(0.45) : foreground)
                .frame(width: size, height: size)
                .background(Circle().fill(background))
                .overlay(Circle().stroke(SendriftColors.outline, lineWidth: 1))
                .contentShape(Circle())
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.94))
        .disabled(disabled)
        .accessibilityLabel(accessibilityLabel)
    }
}

struct TransferProgressBarView: View {
    let progress: Double
    var color: Color = SendriftColors.terracotta
    var trackColor: Color = SendriftColors.tonalSurface
    var height: CGFloat = 10
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let clamped = max(0.0, min(1.0, progress))
        GeometryReader { proxy in
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(trackColor)
                Capsule()
                    .fill(color)
                    .frame(width: proxy.size.width * clamped)
                    .animation(SendriftMotion.progressAnimation(reduceMotion: reduceMotion), value: clamped)
            }
        }
        .frame(height: height)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Transfer progress")
        .accessibilityValue("\(Int(clamped * 100)) percent")
    }
}

struct SendriftLogoMark: View {
    var size: CGFloat = 28

    var body: some View {
        Canvas { context, canvasSize in
            let sx = canvasSize.width / 100.0
            let sy = canvasSize.height / 100.0

            let bgRect = CGRect(x: 0, y: 0, width: canvasSize.width, height: canvasSize.height)
            context.fill(
                Path(roundedRect: bgRect, cornerSize: CGSize(width: 24 * sx, height: 24 * sy)),
                with: .color(Color(red: 26/255, green: 32/255, blue: 30/255))
            )

            let topRect = CGRect(x: 18 * sx, y: 16 * sy, width: 64 * sx, height: 32 * sy)
            context.fill(
                Path(roundedRect: topRect, cornerSize: CGSize(width: 16 * sx, height: 16 * sy)),
                with: .color(Color(red: 189/255, green: 65/255, blue: 32/255))
            )

            let bottomRect = CGRect(x: 18 * sx, y: 52 * sy, width: 64 * sx, height: 32 * sy)
            context.fill(
                Path(roundedRect: bottomRect, cornerSize: CGSize(width: 16 * sx, height: 16 * sy)),
                with: .color(Color(red: 35/255, green: 98/255, blue: 70/255))
            )

            let bridgeRect = CGRect(x: 27 * sx, y: 42 * sy, width: 46 * sx, height: 16 * sy)
            context.fill(
                Path(bridgeRect),
                with: .color(Color(red: 24/255, green: 61/255, blue: 46/255))
            )

            var topArrow = Path()
            topArrow.move(to: CGPoint(x: 28 * sx, y: 50 * sy))
            topArrow.addCurve(
                to: CGPoint(x: 46 * sx, y: 34 * sy),
                control1: CGPoint(x: 28 * sx, y: 39.5 * sy),
                control2: CGPoint(x: 35.5 * sx, y: 34 * sy)
            )
            topArrow.addLine(to: CGPoint(x: 60 * sx, y: 34 * sy))
            topArrow.addLine(to: CGPoint(x: 60 * sx, y: 28.5 * sy))
            topArrow.addLine(to: CGPoint(x: 72 * sx, y: 38.5 * sy))
            topArrow.addLine(to: CGPoint(x: 60 * sx, y: 48.5 * sy))
            topArrow.addLine(to: CGPoint(x: 60 * sx, y: 42.5 * sy))
            topArrow.addLine(to: CGPoint(x: 45.5 * sx, y: 42.5 * sy))
            topArrow.addCurve(
                to: CGPoint(x: 35 * sx, y: 50 * sy),
                control1: CGPoint(x: 40 * sx, y: 42.5 * sy),
                control2: CGPoint(x: 36.5 * sx, y: 45.5 * sy)
            )
            topArrow.closeSubpath()

            var bottomArrow = Path()
            bottomArrow.move(to: CGPoint(x: 72 * sx, y: 50 * sy))
            bottomArrow.addCurve(
                to: CGPoint(x: 54 * sx, y: 66 * sy),
                control1: CGPoint(x: 72 * sx, y: 60.5 * sy),
                control2: CGPoint(x: 64.5 * sx, y: 66 * sy)
            )
            bottomArrow.addLine(to: CGPoint(x: 40 * sx, y: 66 * sy))
            bottomArrow.addLine(to: CGPoint(x: 40 * sx, y: 71.5 * sy))
            bottomArrow.addLine(to: CGPoint(x: 28 * sx, y: 61.5 * sy))
            bottomArrow.addLine(to: CGPoint(x: 40 * sx, y: 51.5 * sy))
            bottomArrow.addLine(to: CGPoint(x: 40 * sx, y: 57.5 * sy))
            bottomArrow.addLine(to: CGPoint(x: 54.5 * sx, y: 57.5 * sy))
            bottomArrow.addCurve(
                to: CGPoint(x: 65 * sx, y: 50 * sy),
                control1: CGPoint(x: 60 * sx, y: 57.5 * sy),
                control2: CGPoint(x: 63.5 * sx, y: 54.5 * sy)
            )
            bottomArrow.closeSubpath()

            let ivory = Color(red: 254/255, green: 251/255, blue: 245/255)
            context.fill(topArrow, with: .color(ivory))
            context.fill(bottomArrow, with: .color(ivory))
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

struct SegmentedVerificationCodeView: View {
    let code: String
    var expiresAtMs: Int64 = 0

    @State private var secondsRemaining: Int = 0

    private var digits: [String] {
        let padded = code.padding(toLength: 4, withPad: " ", startingAt: 0)
        return padded.prefix(4).map { String($0) }
    }

    var body: some View {
        VStack(spacing: 12) {
            HStack(spacing: 8) {
                ForEach(Array(digits.enumerated()), id: \.offset) { _, digit in
                    Text(digit)
                        .font(.system(size: 30, weight: .bold).monospacedDigit())
                        .foregroundStyle(SendriftColors.onTerracottaContainer)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(SendriftColors.terracottaContainer)
                        )
                }
            }
            .frame(maxWidth: 280)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Verification code \(digits.joined(separator: " "))")

            HStack(spacing: 8) {
                StatusPillView(
                    label: "Local LAN · Direct P2P",
                    background: SendriftColors.sageContainer,
                    foreground: SendriftColors.onSageContainer,
                    systemImage: "lock.fill"
                )

                if expiresAtMs > 0 {
                    Text(secondsRemaining > 0 ? "\(secondsRemaining)s left" : "Expired")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .contentTransition(.numericText())
                }
            }
        }
        .task(id: expiresAtMs) {
            guard expiresAtMs > 0 else { return }
            while !Task.isCancelled {
                let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
                let rem = max(0, Int((expiresAtMs - nowMs + 999) / 1000))
                secondsRemaining = rem
                if rem <= 0 { break }
                try? await Task.sleep(for: .milliseconds(1000))
            }
        }
    }
}

func deviceSymbolName(for os: DeviceOS) -> String {
    switch os {
    case .android, .ios: return "iphone"
    case .macos: return "laptopcomputer"
    case .windows, .linux: return "desktopcomputer"
    case .web: return "globe"
    }
}

func itemSymbolName(for item: TransferItem) -> String {
    if item.kind == .link { return "link" }
    if item.kind == .text { return "note.text" }
    let mime = item.mimeType.lowercased()
    if mime.hasPrefix("image/") { return "photo" }
    if mime.hasPrefix("video/") { return "film" }
    if mime.hasPrefix("audio/") { return "waveform" }
    return "doc.text"
}

func itemTypeLabel(for item: TransferItem) -> String {
    if item.kind == .link { return "Web link" }
    if item.kind == .text { return "Note" }
    let mime = item.mimeType.lowercased()
    if mime.hasPrefix("image/") { return "Photo" }
    if mime.hasPrefix("video/") { return "Video" }
    if mime.hasPrefix("audio/") { return "Audio" }
    return "Document"
}
