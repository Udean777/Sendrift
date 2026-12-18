import SwiftUI
import UIKit
import Shared

enum SendriftViewport: Equatable {
    case compact
    case landscapePhone
    case medium
    case expanded

    static func resolve(size: CGSize) -> SendriftViewport {
        if size.height < 500 && size.width >= 768 {
            return .landscapePhone
        }
        if size.width < 768 {
            return .compact
        }
        if size.width < 1024 {
            return .medium
        }
        return .expanded
    }
}

enum SendriftColors {
    static let canvas = adaptive(light: 0xF6F6EE, dark: 0x101023)
    static let surface = adaptive(light: 0xFFFFFF, dark: 0x1B1A35)
    static let tonalSurface = adaptive(light: 0xEEF0FB, dark: 0x262443)
    static let insetHover = adaptive(light: 0xE3E7F7, dark: 0x222B4A)
    static let insetHigh = adaptive(light: 0xD8DEF2, dark: 0x2A355A)
    static let border = adaptive(light: 0xD6D5E1, dark: 0xBAC6EC, darkOpacity: 0.16)
    static let outline = adaptive(light: 0x606A8A, dark: 0x6E7CA6)
    static let inkPrimary = adaptive(light: 0x191833, dark: 0xF5F7FF)
    static let inkSecondary = adaptive(light: 0x4B5470, dark: 0xB9B9D4)

    static let inverseSurface = adaptive(light: 0x191833, dark: 0x262443)
    static let onInverseSurface = adaptive(light: 0xFFFFFF, dark: 0xF5F7FF)
    static let inverseAccent = adaptive(light: 0xD5F8ED, dark: 0x76F7DB)

    static let primary = adaptive(light: 0x5036CA, dark: 0x76F7DB)
    static let onPrimary = adaptive(light: 0xFFFFFF, dark: 0x101023)
    static let primaryContainer = adaptive(light: 0xE5E7FF, dark: 0xA194FF, darkOpacity: 0.16)
    static let onPrimaryContainer = adaptive(light: 0x30278C, dark: 0xDDD9FF)

    static let secondary = adaptive(light: 0x006B56, dark: 0x55E5BB)
    static let onSecondary = adaptive(light: 0xFFFFFF, dark: 0x101023)
    static let secondaryContainer = adaptive(light: 0xD5F8ED, dark: 0x55E5BB, darkOpacity: 0.16)
    static let onSecondaryContainer = adaptive(light: 0x006B56, dark: 0x83F4D1)

    static let danger = adaptive(light: 0xB91C1C, dark: 0xFCA5A5)
    static let onDanger = adaptive(light: 0xFFFFFF, dark: 0x450A0A)
    static let dangerContainer = adaptive(light: 0xFFF1F2, dark: 0x331B26)
    static let onDangerContainer = adaptive(light: 0xB91C1C, dark: 0xFCA5A5)

    static let amber = adaptive(light: 0xB45309, dark: 0xFBBF24)
    static let amberContainer = adaptive(light: 0xFEF3C7, dark: 0x47320F)
    static let onAmberContainer = adaptive(light: 0x78350F, dark: 0xFEF3C7)
    static let scrim = Color(red: 16.0 / 255, green: 16.0 / 255, blue: 35.0 / 255).opacity(0.50)

    private static func adaptive(light: UInt32, dark: UInt32, darkOpacity: CGFloat = 1) -> Color {
        Color(
            uiColor: UIColor { traits in
                let isDark = traits.userInterfaceStyle == .dark
                let hex = isDark ? dark : light
                return UIColor(
                    red: CGFloat((hex >> 16) & 0xFF) / 255.0,
                    green: CGFloat((hex >> 8) & 0xFF) / 255.0,
                    blue: CGFloat(hex & 0xFF) / 255.0,
                    alpha: isDark ? darkOpacity : 1
                )
            }
        )
    }
}

enum SendriftMetrics {
    static let compactInset: CGFloat = 16
    static let wideInset: CGFloat = 24
    static let cardRadius: CGFloat = 16
    static let modalRadius: CGFloat = 20
    static let minimumControlSize: CGFloat = 44
}

enum SendriftTypography {
    static let brand = Font.custom("SchibstedGrotesk-Regular_Bold", size: 20, relativeTo: .title3)
    static let navigation = Font.custom("SchibstedGrotesk-Regular_SemiBold", size: 14, relativeTo: .subheadline)
    static let body = Font.custom("SchibstedGrotesk-Regular", size: 15, relativeTo: .subheadline)
    static let caption = Font.custom("SchibstedGrotesk-Regular", size: 12, relativeTo: .caption)
    static let code = Font.custom("FragmentMono-Regular", size: 16, relativeTo: .body)
    static let compactCode = Font.custom("FragmentMono-Regular", size: 12, relativeTo: .caption)
}

struct SendriftCardModifier: ViewModifier {
    var background: Color = SendriftColors.surface
    var borderColor: Color = SendriftColors.border
    var cornerRadius: CGFloat = SendriftMetrics.cardRadius

    func body(content: Content) -> some View {
        content
            .background(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .fill(background)
            )
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(borderColor, lineWidth: 1)
                    .allowsHitTesting(false)
            )
    }
}

extension View {
    func sendriftCard(
        background: Color = SendriftColors.surface,
        borderColor: Color = SendriftColors.border,
        cornerRadius: CGFloat = SendriftMetrics.cardRadius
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
                .font(SendriftTypography.caption.weight(.medium))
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
    var size: CGFloat = SendriftMetrics.minimumControlSize
    var disabled: Bool = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(foreground)
                .frame(width: size, height: size)
                .background(Circle().fill(background))
                .overlay(Circle().strokeBorder(SendriftColors.border, lineWidth: 1))
                .contentShape(Circle())
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.94, highlightsOnHover: true))
        .disabled(disabled)
        .accessibilityLabel(accessibilityLabel)
        .accessibilityInputLabels([accessibilityLabel])
    }
}

struct TransferProgressBarView: View {
    let progress: Double
    var color: Color = SendriftColors.primary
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
            let outline = Color(red: 26/255, green: 18/255, blue: 56/255)
            let mint = Color(red: 100/255, green: 247/255, blue: 222/255)
            let lavender = Color(red: 166/255, green: 139/255, blue: 255/255)

            // Glossy purple-indigo badge
            let bgRect = CGRect(x: 0, y: 0, width: canvasSize.width, height: canvasSize.height)
            let bgPath = Path(roundedRect: bgRect, cornerSize: CGSize(width: 23 * sx, height: 23 * sy))
            let bgGradient = Gradient(stops: [
                .init(color: Color(red: 96/255, green: 68/255, blue: 229/255), location: 0.0),
                .init(color: Color(red: 48/255, green: 32/255, blue: 133/255), location: 0.58),
                .init(color: Color(red: 23/255, green: 19/255, blue: 56/255), location: 1.0)
            ])
            context.fill(
                bgPath,
                with: .linearGradient(bgGradient, startPoint: CGPoint(x: 50 * sx, y: 0), endPoint: CGPoint(x: 50 * sx, y: 100 * sy))
            )
            let rimRect = CGRect(x: 1.25 * sx, y: 1.25 * sy, width: 97.5 * sx, height: 97.5 * sy)
            context.stroke(
                Path(roundedRect: rimRect, cornerSize: CGSize(width: 21.75 * sx, height: 21.75 * sy)),
                with: .color(Color(red: 221/255, green: 210/255, blue: 255/255).opacity(0.28)),
                lineWidth: 2.4 * sx
            )

            // Pulse arcs
            let arcCenter = CGPoint(x: 50 * sx, y: 51 * sy)
            var leftOuter = Path()
            leftOuter.addArc(center: arcCenter, radius: 38 * sx, startAngle: .degrees(142), endAngle: .degrees(218), clockwise: false)
            context.stroke(leftOuter, with: .color(mint), style: StrokeStyle(lineWidth: 3.0 * sx, lineCap: .round))

            var rightOuter = Path()
            rightOuter.addArc(center: arcCenter, radius: 38 * sx, startAngle: .degrees(-38), endAngle: .degrees(38), clockwise: false)
            context.stroke(rightOuter, with: .color(mint), style: StrokeStyle(lineWidth: 3.0 * sx, lineCap: .round))

            var leftInner = Path()
            leftInner.addArc(center: arcCenter, radius: 31 * sx, startAngle: .degrees(144), endAngle: .degrees(216), clockwise: false)
            context.stroke(leftInner, with: .color(lavender), style: StrokeStyle(lineWidth: 2.6 * sx, lineCap: .round))

            var rightInner = Path()
            rightInner.addArc(center: arcCenter, radius: 31 * sx, startAngle: .degrees(-36), endAngle: .degrees(36), clockwise: false)
            context.stroke(rightInner, with: .color(lavender), style: StrokeStyle(lineWidth: 2.6 * sx, lineCap: .round))

            // Antenna
            var stem = Path()
            stem.move(to: CGPoint(x: 50 * sx, y: 22 * sy))
            stem.addLine(to: CGPoint(x: 50 * sx, y: 33 * sy))
            context.stroke(stem, with: .color(outline), style: StrokeStyle(lineWidth: 3.8 * sx, lineCap: .round))

            let orbRect = CGRect(x: 45.6 * sx, y: 15.1 * sy, width: 8.8 * sx, height: 8.8 * sy)
            let orbPath = Path(ellipseIn: orbRect)
            context.fill(orbPath, with: .color(mint))
            context.stroke(orbPath, with: .color(outline), lineWidth: 2.0 * sx)

            // Ear pods
            let earFill = Color(red: 230/255, green: 224/255, blue: 255/255)
            let leftEar = Path(roundedRect: CGRect(x: 23 * sx, y: 48.5 * sy, width: 7.2 * sx, height: 14.5 * sy), cornerSize: CGSize(width: 3.6 * sx, height: 3.6 * sy))
            context.fill(leftEar, with: .color(earFill))
            context.stroke(leftEar, with: .color(outline), lineWidth: 2.2 * sx)

            let rightEar = Path(roundedRect: CGRect(x: 69.8 * sx, y: 48.5 * sy, width: 7.2 * sx, height: 14.5 * sy), cornerSize: CGSize(width: 3.6 * sx, height: 3.6 * sy))
            context.fill(rightEar, with: .color(earFill))
            context.stroke(rightEar, with: .color(outline), lineWidth: 2.2 * sx)

            // Helmet shell
            let helmetPath = Path(ellipseIn: CGRect(x: 26.5 * sx, y: 33 * sy, width: 47 * sx, height: 45 * sy))
            let helmetGradient = Gradient(stops: [
                .init(color: .white, location: 0.0),
                .init(color: Color(red: 228/255, green: 222/255, blue: 255/255), location: 0.68),
                .init(color: Color(red: 192/255, green: 181/255, blue: 242/255), location: 1.0)
            ])
            context.fill(
                helmetPath,
                with: .linearGradient(helmetGradient, startPoint: CGPoint(x: 50 * sx, y: 32 * sy), endPoint: CGPoint(x: 50 * sx, y: 79 * sy))
            )
            context.stroke(helmetPath, with: .color(outline), lineWidth: 2.6 * sx)

            // Visor
            let visorPath = Path(roundedRect: CGRect(x: 31.5 * sx, y: 40.5 * sy, width: 37 * sx, height: 29.5 * sy), cornerSize: CGSize(width: 14.5 * sx, height: 14.5 * sy))
            let visorGradient = Gradient(stops: [
                .init(color: Color(red: 53/255, green: 154/255, blue: 155/255), location: 0.0),
                .init(color: Color(red: 29/255, green: 51/255, blue: 84/255), location: 0.48),
                .init(color: Color(red: 40/255, green: 24/255, blue: 82/255), location: 1.0)
            ])
            context.fill(
                visorPath,
                with: .linearGradient(visorGradient, startPoint: CGPoint(x: 34 * sx, y: 40 * sy), endPoint: CGPoint(x: 66 * sx, y: 70 * sy))
            )
            context.stroke(visorPath, with: .color(outline), lineWidth: 2.4 * sx)

            // Visor gloss
            var gloss = Path()
            gloss.move(to: CGPoint(x: 35.8 * sx, y: 52.8 * sy))
            gloss.addCurve(
                to: CGPoint(x: 44.2 * sx, y: 43.3 * sy),
                control1: CGPoint(x: 36 * sx, y: 46.2 * sy),
                control2: CGPoint(x: 39.8 * sx, y: 43.7 * sy)
            )
            context.stroke(
                gloss,
                with: .color(Color(red: 216/255, green: 255/255, blue: 250/255).opacity(0.72)),
                style: StrokeStyle(lineWidth: 2.5 * sx, lineCap: .round, lineJoin: .round)
            )

            // Neon eyes & smile
            context.fill(Path(ellipseIn: CGRect(x: 39.3 * sx, y: 51.3 * sy, width: 5.4 * sx, height: 7.4 * sy)), with: .color(mint))
            context.fill(Path(ellipseIn: CGRect(x: 55.3 * sx, y: 51.3 * sy, width: 5.4 * sx, height: 7.4 * sy)), with: .color(mint))

            var smile = Path()
            smile.move(to: CGPoint(x: 45.2 * sx, y: 61.6 * sy))
            smile.addCurve(
                to: CGPoint(x: 54.8 * sx, y: 61.6 * sy),
                control1: CGPoint(x: 46.8 * sx, y: 65.4 * sy),
                control2: CGPoint(x: 53.2 * sx, y: 65.4 * sy)
            )
            smile.addCurve(
                to: CGPoint(x: 45.2 * sx, y: 61.6 * sy),
                control1: CGPoint(x: 51.8 * sx, y: 62.6 * sy),
                control2: CGPoint(x: 48.2 * sx, y: 62.6 * sy)
            )
            smile.closeSubpath()
            context.fill(smile, with: .color(mint))
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

struct SegmentedVerificationCodeView: View {
    let code: String
    var expiresAtMs: Int64 = 0
    let connectionLabel: String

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
                        .foregroundStyle(SendriftColors.onPrimaryContainer)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(SendriftColors.primaryContainer)
                        )
                }
            }
            .frame(maxWidth: 280)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Verification code \(digits.joined(separator: " "))")

            HStack(spacing: 8) {
                StatusPillView(
                    label: connectionLabel,
                    background: SendriftColors.secondaryContainer,
                    foreground: SendriftColors.onSecondaryContainer,
                    systemImage: "lock.fill"
                )

                if expiresAtMs > 0 {
                    TimelineView(.periodic(from: .now, by: 1)) { timeline in
                        let deadline = Date(timeIntervalSince1970: Double(expiresAtMs) / 1_000)
                        let remaining = Int(max(0, ceil(deadline.timeIntervalSince(timeline.date))))
                        Text(remaining > 0 ? "\(remaining)s left" : "Expired")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(SendriftColors.inkSecondary)
                            .contentTransition(.numericText())
                    }
                }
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
