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
        case .info: return SendriftColors.primaryContainer
        case .success: return SendriftColors.secondaryContainer
        case .warning: return SendriftColors.amberContainer
        case .error: return SendriftColors.dangerContainer
        }
    }

    var foreground: Color {
        switch self {
        case .info: return SendriftColors.onPrimaryContainer
        case .success: return SendriftColors.onSecondaryContainer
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
                .font(SendriftTypography.body.weight(.medium))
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
                .strokeBorder(SendriftColors.border, lineWidth: 1)
                .allowsHitTesting(false)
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
    var dialogMaxWidth: CGFloat = 420
    let onDismiss: () -> Void
    @ViewBuilder let content: () -> ModalContent

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var dragOffsetY: CGFloat = 0

    var body: some View {
        GeometryReader { proxy in
            let useDialog: Bool = {
                switch presentation {
                case .dialog: return true
                case .adaptive: return SendriftViewport.resolve(size: proxy.size) != .compact
                case .sheet: return false
                }
            }()
            let dialogOuterPadding: CGFloat = proxy.size.width >= 600 ? 20 : 16

            if isPresented {
                ZStack(alignment: useDialog ? .center : .bottom) {
                    SendriftColors.scrim
                        .ignoresSafeArea()
                        .onTapGesture {
                            if dismissible {
                                onDismiss()
                            }
                        }
                        .transition(.opacity)
                        .accessibilityHidden(true)

                    let shape = UnevenRoundedRectangle(
                        topLeadingRadius: SendriftMetrics.modalRadius,
                        bottomLeadingRadius: useDialog ? SendriftMetrics.modalRadius : 0,
                        bottomTrailingRadius: useDialog ? SendriftMetrics.modalRadius : 0,
                        topTrailingRadius: SendriftMetrics.modalRadius,
                        style: .continuous
                    )

                    VStack(spacing: 0) {
                        if !useDialog {
                            Capsule()
                                .fill(SendriftColors.outline.opacity(0.45))
                                .frame(width: 36, height: 4)
                                .padding(.top, 10)
                                .padding(.bottom, 6)
                                .accessibilityHidden(true)
                        }
                        content()
                            .frame(maxWidth: .infinity)
                    }
                    .frame(maxWidth: useDialog ? dialogMaxWidth : .infinity)
                    .background {
                        shape.fill(SendriftColors.surface)
                            .ignoresSafeArea(edges: useDialog ? [] : .bottom)
                    }
                    .overlay {
                        shape.strokeBorder(SendriftColors.border, lineWidth: 1)
                            .ignoresSafeArea(edges: useDialog ? [] : .bottom)
                            .allowsHitTesting(false)
                    }
                    .compositingGroup()
                    .shadow(color: .black.opacity(0.24), radius: 24, y: 12)
                    .frame(
                        maxHeight: proxy.size.height * (useDialog ? 0.88 : 0.92),
                        alignment: useDialog ? .center : .bottom
                    )
                    .padding(useDialog ? dialogOuterPadding : 0)
                    .offset(y: useDialog ? 0 : max(0, dragOffsetY))
                    .simultaneousGesture(
                        DragGesture(minimumDistance: 14)
                            .onChanged { value in
                                dragOffsetY = max(0, value.translation.height)
                            }
                            .onEnded { value in
                                if value.translation.height > 110 {
                                    dragOffsetY = 0
                                    onDismiss()
                                } else {
                                    withAnimation(SendriftMotion.snappySpring(reduceMotion: reduceMotion)) {
                                        dragOffsetY = 0
                                    }
                                }
                            },
                        including: !useDialog && dismissible ? .all : .none
                    )
                    .transition(
                        reduceMotion
                            ? .opacity
                            : useDialog ? .opacity.combined(with: .scale(scale: 0.95))
                                        : .move(edge: .bottom).combined(with: .opacity)
                    )
                    .accessibilityAddTraits(.isModal)
                }
            }
        }
        .allowsHitTesting(isPresented)
        .onChange(of: isPresented) { _, presented in
            if !presented { dragOffsetY = 0 }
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
            presentation: .adaptive,
            dismissible: true,
            onDismiss: onDismiss
        ) {
            VStack(alignment: .leading, spacing: 14) {
                HStack(alignment: .center, spacing: 12) {
                    Text(title)
                        .font(SendriftTypography.brand)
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
                            .font(SendriftTypography.navigation)
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().fill(SendriftColors.tonalSurface))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: true))

                    Button {
                        SendriftHaptics.notify(destructive ? .warning : .success)
                        onConfirm()
                    } label: {
                        Text(confirmLabel)
                            .font(SendriftTypography.navigation)
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(destructive ? SendriftColors.onDanger : SendriftColors.onPrimary)
                            .background(
                                Capsule().fill(destructive ? SendriftColors.danger : SendriftColors.primary)
                            )
                    }
                    .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: true))
                }
                .padding(.top, 2)
            }
            .padding(20)
        }
    }
}
