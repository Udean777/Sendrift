import SwiftUI
import UIKit

enum SendriftMotion {
    static let colorDuration: Double = 0.10
    static let screenDuration: Double = 0.20
    static let dialogDuration: Double = 0.22

    static func snappySpring(reduceMotion: Bool) -> Animation {
        reduceMotion
            ? .linear(duration: 0.01)
            : .spring(response: 0.26, dampingFraction: 0.82)
    }

    static func smoothEase(reduceMotion: Bool, duration: Double = screenDuration) -> Animation {
        reduceMotion
            ? .linear(duration: 0.01)
            : .timingCurve(0.2, 0, 0, 1, duration: duration)
    }

    static func progressAnimation(reduceMotion: Bool) -> Animation {
        reduceMotion
            ? .linear(duration: 0.01)
            : .easeOut(duration: 0.15)
    }

    static func screenTransition(reduceMotion: Bool) -> AnyTransition {
        if reduceMotion {
            return .opacity
        }
        return .asymmetric(
            insertion: .opacity.combined(with: .offset(y: 6)),
            removal: .opacity
        )
    }

    static func toastTransition(reduceMotion: Bool) -> AnyTransition {
        if reduceMotion {
            return .opacity
        }
        return .asymmetric(
            insertion: .opacity.combined(with: .move(edge: .bottom)).combined(with: .scale(scale: 0.97)),
            removal: .opacity.combined(with: .move(edge: .bottom))
        )
    }
}

struct SendriftTactileButtonStyle: ButtonStyle {
    var pressedScale: CGFloat = 0.97
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? pressedScale : 1.0)
            .opacity(configuration.isPressed ? 0.88 : 1.0)
            .animation(
                reduceMotion ? .linear(duration: 0.01) : .spring(response: 0.20, dampingFraction: 0.82),
                value: configuration.isPressed
            )
    }
}

enum SendriftHaptics {
    static func selection() {
        let generator = UISelectionFeedbackGenerator()
        generator.selectionChanged()
    }

    static func impact(_ style: UIImpactFeedbackGenerator.FeedbackStyle = .light) {
        let generator = UIImpactFeedbackGenerator(style: style)
        generator.impactOccurred()
    }

    static func notify(_ type: UINotificationFeedbackGenerator.FeedbackType) {
        let generator = UINotificationFeedbackGenerator()
        generator.notificationOccurred(type)
    }
}

struct SendriftToastBanner: View {
    let message: String
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "exclamationmark.circle")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(SendriftColors.onTerracottaContainer)
                .accessibilityHidden(true)

            Text(message)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(SendriftColors.onTerracottaContainer)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)

            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(SendriftColors.onTerracottaContainer)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.92))
            .accessibilityLabel("Dismiss message")
        }
        .padding(.leading, 14)
        .padding(.trailing, 4)
        .padding(.vertical, 6)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(SendriftColors.terracottaContainer)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(SendriftColors.outline, lineWidth: 1)
        )
        .shadow(color: Color.black.opacity(0.14), radius: 12, x: 0, y: 6)
        .frame(maxWidth: 480)
        .accessibilityElement(children: .contain)
        .onAppear {
            UIAccessibility.post(notification: .announcement, argument: message)
        }
    }
}
