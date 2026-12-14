import SwiftUI
import UIKit

enum SendriftToastTone {
    case info
    case success
    case warning
    case error

    var systemImage: String {
        switch self {
        case .info: return "antenna.radiowaves.left.and.right"
        case .success: return "checkmark.circle.fill"
        case .warning: return "exclamationmark.triangle.fill"
        case .error: return "exclamationmark.circle.fill"
        }
    }

    var background: Color {
        switch self {
        case .info: return SendriftColors.terracottaContainer
        case .success: return SendriftColors.sageContainer
        case .warning: return SendriftColors.amberContainer
        case .error: return SendriftColors.dangerContainer
        }
    }

    var foreground: Color {
        switch self {
        case .info: return SendriftColors.onTerracottaContainer
        case .success: return SendriftColors.onSageContainer
        case .warning: return SendriftColors.onAmberContainer
        case .error: return SendriftColors.onDangerContainer
        }
    }
}

struct SendriftInteractiveToastBanner: View {
    let message: String
    var tone: SendriftToastTone = .info
    let onDismiss: () -> Void

    @State private var dragOffsetY: CGFloat = 0

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: tone.systemImage)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(tone.foreground)
                .accessibilityHidden(true)

            Text(message)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(tone.foreground)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)

            Button {
                SendriftHaptics.impact(.light)
                onDismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(tone.foreground)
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
                .fill(tone.background)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(SendriftColors.outline, lineWidth: 1)
        )
        .shadow(color: Color.black.opacity(0.14), radius: 12, x: 0, y: 6)
        .frame(maxWidth: 480)
        .offset(y: max(0, dragOffsetY))
        .gesture(
            DragGesture(minimumDistance: 12)
                .onChanged { value in
                    dragOffsetY = max(0, value.translation.height)
                }
                .onEnded { value in
                    if value.translation.height > 44 {
                        onDismiss()
                    } else {
                        withAnimation(.spring(response: 0.22, dampingFraction: 0.85)) {
                            dragOffsetY = 0
                        }
                    }
                }
        )
        .accessibilityElement(children: .contain)
        .onAppear {
            UIAccessibility.post(notification: .announcement, argument: message)
        }
    }
}

enum SendriftModalPresentation {
    case dialog
    case sheet
    case adaptive
}

struct SendriftModalOverlay<ModalContent: View>: View {
    let isPresented: Bool
    var presentation: SendriftModalPresentation = .adaptive
    var dismissible: Bool = true
    let onDismiss: () -> Void
    @ViewBuilder let content: () -> ModalContent

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var dragOffsetY: CGFloat = 0

    var body: some View {
        GeometryReader { proxy in
            let useDialog: Bool = {
                switch presentation {
                case .dialog, .adaptive: return true
                case .sheet: return false
                }
            }()
            let dialogOuterPadding: CGFloat = proxy.size.width >= 600 ? 20 : 16

            if isPresented {
                ZStack(alignment: useDialog ? .center : .bottom) {
                    Color(red: 31 / 255, green: 36 / 255, blue: 33 / 255)
                        .opacity(0.44)
                        .ignoresSafeArea()
                        .onTapGesture {
                            if dismissible {
                                onDismiss()
                            }
                        }
                        .transition(.opacity)
                        .accessibilityHidden(true)

                    if useDialog {
                        content()
                            .frame(maxWidth: 420)
                            .frame(maxHeight: proxy.size.height * 0.88)
                            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                            .background(
                                RoundedRectangle(cornerRadius: 20, style: .continuous)
                                    .fill(SendriftColors.surface)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 20, style: .continuous)
                                    .stroke(SendriftColors.border, lineWidth: 1)
                            )
                            .shadow(color: Color.black.opacity(0.24), radius: 24, x: 0, y: 12)
                            .padding(dialogOuterPadding)
                            .transition(
                                reduceMotion
                                    ? .opacity
                                    : .opacity.combined(with: .scale(scale: 0.95))
                            )
                            .accessibilityAddTraits(.isModal)
                    } else {
                        VStack(spacing: 0) {
                            Capsule()
                                .fill(SendriftColors.outline.opacity(0.45))
                                .frame(width: 36, height: 4)
                                .padding(.top, 10)
                                .padding(.bottom, 6)
                                .accessibilityHidden(true)

                            content()
                                .frame(maxWidth: .infinity)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(maxHeight: proxy.size.height * 0.92)
                        .background(
                            UnevenRoundedRectangle(
                                topLeadingRadius: 24,
                                bottomLeadingRadius: 0,
                                bottomTrailingRadius: 0,
                                topTrailingRadius: 24,
                                style: .continuous
                            )
                            .fill(SendriftColors.canvas)
                            .ignoresSafeArea(edges: .bottom)
                        )
                        .overlay(
                            UnevenRoundedRectangle(
                                topLeadingRadius: 24,
                                bottomLeadingRadius: 0,
                                bottomTrailingRadius: 0,
                                topTrailingRadius: 24,
                                style: .continuous
                            )
                            .stroke(SendriftColors.border, lineWidth: 1)
                            .ignoresSafeArea(edges: .bottom)
                        )
                        .offset(y: max(0, dragOffsetY))
                        .gesture(
                            DragGesture(minimumDistance: 14)
                                .onChanged { value in
                                    guard dismissible else { return }
                                    dragOffsetY = max(0, value.translation.height)
                                }
                                .onEnded { value in
                                    guard dismissible else { return }
                                    if value.translation.height > 110 {
                                        dragOffsetY = 0
                                        onDismiss()
                                    } else {
                                        withAnimation(SendriftMotion.snappySpring(reduceMotion: reduceMotion)) {
                                            dragOffsetY = 0
                                        }
                                    }
                                }
                        )
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .move(edge: .bottom).combined(with: .opacity)
                        )
                        .accessibilityAddTraits(.isModal)
                    }
                }
            }
        }
        .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: SendriftMotion.dialogDuration), value: isPresented)
    }
}

struct SendriftAlertModal<BodyContent: View>: View {
    let isPresented: Bool
    let title: String
    var description: String? = nil
    let confirmLabel: String
    var cancelLabel: String = "Cancel"
    var destructive: Bool = false
    let onDismiss: () -> Void
    let onConfirm: () -> Void
    @ViewBuilder let bodyContent: () -> BodyContent

    var body: some View {
        SendriftModalOverlay(
            isPresented: isPresented,
            presentation: .dialog,
            dismissible: true,
            onDismiss: onDismiss
        ) {
            VStack(alignment: .leading, spacing: 14) {
                HStack(alignment: .center, spacing: 12) {
                    Text(title)
                        .font(.title3.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .accessibilityAddTraits(.isHeader)

                    CircleIconButtonView(
                        systemImage: "xmark",
                        accessibilityLabel: "Close dialog",
                        background: SendriftColors.tonalSurface,
                        size: 40,
                        action: onDismiss
                    )
                }

                if let description {
                    Text(description)
                        .font(.subheadline)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }

                bodyContent()

                HStack(spacing: 10) {
                    Button {
                        SendriftHaptics.impact(.light)
                        onDismiss()
                    } label: {
                        Text(cancelLabel)
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().fill(SendriftColors.tonalSurface))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))

                    Button {
                        SendriftHaptics.notify(destructive ? .warning : .success)
                        onConfirm()
                    } label: {
                        Text(confirmLabel)
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(destructive ? SendriftColors.onDangerContainer : SendriftColors.onTerracotta)
                            .background(
                                Capsule().fill(destructive ? SendriftColors.dangerContainer : SendriftColors.terracotta)
                            )
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
                }
                .padding(.top, 2)
            }
            .padding(20)
        }
    }
}
