import SwiftUI
import UIKit
import Shared

enum TransferApprovalPhase {
    case review
    case incoming
    case waiting

    var title: String {
        switch self {
        case .review: "Confirm transfer"
        case .incoming: "Incoming transfer"
        case .waiting: "Waiting for approval"
        }
    }

    var primaryAction: String {
        switch self {
        case .review: "Send request"
        case .incoming: "Accept transfer"
        case .waiting: "View transfers"
        }
    }

    var secondaryAction: String {
        switch self {
        case .review: "Cancel"
        case .incoming: "Decline"
        case .waiting: "Cancel request"
        }
    }
}

struct ConfirmationTransferSheetView: View {
    let session: TransferSession
    let localDeviceName: String
    let phase: TransferApprovalPhase
    let verificationCode: String
    let expiresAtMs: Int64
    let onPrimary: () -> Void
    let onSecondary: () -> Void

    private var incoming: Bool { phase == .incoming }
    private var itemSummary: String { TransferDisplayHelpers.itemSummary(session.items) }

    var body: some View {
        VStack(spacing: 0) {
            header
            Divider().overlay(SendriftColors.border)

            ViewThatFits(in: .vertical) {
                reviewContent.fixedSize(horizontal: false, vertical: true)
                ScrollView { reviewContent }
                    .scrollBounceBehavior(.basedOnSize)
            }

            Divider().overlay(SendriftColors.border)
            TimelineView(.periodic(from: .now, by: 1)) { timeline in
                let expired = expiresAtMs > 0 && timeline.date.timeIntervalSince1970 * 1_000 >= Double(expiresAtMs)
                footer(expired: expired)
            }
            .padding(16)
        }
        .foregroundStyle(SendriftColors.inkPrimary)
    }

    private var reviewContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            participants
            if !verificationCode.isEmpty { codeCard }
            payload
        }
        .padding(16)
    }

    private var header: some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                Text(phase.title)
                    .font(SendriftTypography.brand)
                    .accessibilityAddTraits(.isHeader)
                Text(subtitle)
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .lineLimit(2)
            }
            Spacer(minLength: 0)
            if phase == .review {
                CircleIconButtonView(systemImage: "xmark", accessibilityLabel: "Close review", action: onSecondary)
            }
        }
        .padding(16)
    }

    private var subtitle: String {
        switch phase {
        case .review: "To \(session.peer.name)"
        case .incoming: "\(session.peer.name) wants to share \(itemSummary)"
        case .waiting: "Waiting for \(session.peer.name) to accept"
        }
    }

    private var participants: some View {
        let localSymbol = UIDevice.current.userInterfaceIdiom == .pad ? "ipad" : "iphone"
        let peerSymbol = deviceSymbolName(for: session.peer.os)
        let from = participant(
            incoming ? "From" : "From (You)",
            name: incoming ? session.peer.name : localDeviceName,
            symbol: incoming ? peerSymbol : localSymbol
        )
        let to = participant(
            incoming ? "To (You)" : "To",
            name: incoming ? localDeviceName : session.peer.name,
            symbol: incoming ? localSymbol : peerSymbol
        )
        return ViewThatFits(in: .horizontal) {
            HStack(spacing: 12) {
                from.frame(minWidth: 150, maxWidth: .infinity)
                directionArrow("arrow.right")
                to.frame(minWidth: 150, maxWidth: .infinity)
            }
            VStack(alignment: .leading, spacing: 10) {
                from
                directionArrow("arrow.down")
                to
            }
        }
        .padding(12)
        .sendriftCard(background: SendriftColors.tonalSurface)
    }

    private func participant(_ title: String, name: String, symbol: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: symbol)
                .frame(width: 36, height: 36)
                .foregroundStyle(SendriftColors.onPrimaryContainer)
                .background(SendriftColors.primaryContainer, in: RoundedRectangle(cornerRadius: 9))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                Text(name)
                    .font(SendriftTypography.navigation)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func directionArrow(_ symbol: String) -> some View {
        Image(systemName: symbol)
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(SendriftColors.primary)
            .frame(width: 36)
            .accessibilityHidden(true)
    }

    private var codeCard: some View {
        VStack(spacing: 10) {
            Text("Verification code").font(SendriftTypography.navigation)
            Text(incoming
                 ? "Make sure the code matches the one on \(session.peer.name) before accepting."
                 : "Ask the person using \(session.peer.name) to check this code before accepting.")
                .font(SendriftTypography.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
                .multilineTextAlignment(.center)
            SegmentedVerificationCodeView(
                code: verificationCode,
                expiresAtMs: expiresAtMs,
                connectionLabel: TransferDisplayHelpers.connectionLabel(session.peer)
            )
        }
        .frame(maxWidth: .infinity)
        .padding(14)
        .sendriftCard()
    }

    private var payload: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(incoming ? "Items to receive" : "Items to send").font(SendriftTypography.navigation)
                Spacer()
                Text(itemSummary)
                    .font(SendriftTypography.compactCode)
                    .foregroundStyle(SendriftColors.inkSecondary)
            }
            LazyVStack(spacing: 0) {
                ForEach(session.items, id: \.id) { item in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 10) {
                            Image(systemName: itemSymbolName(for: item))
                                .foregroundStyle(SendriftColors.primary)
                                .frame(width: 34, height: 34)
                                .background(SendriftColors.primaryContainer, in: RoundedRectangle(cornerRadius: 8))
                                .accessibilityHidden(true)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.relativePath ?? item.fileName)
                                    .font(SendriftTypography.navigation)
                                    .lineLimit(1)
                                    .truncationMode(.middle)
                                Text(itemTypeLabel(for: item))
                                    .font(SendriftTypography.caption)
                                    .foregroundStyle(SendriftColors.inkSecondary)
                            }
                            Spacer(minLength: 4)
                            Text(item.kind == .link ? "URL" : formatBytes(item.sizeBytes))
                                .font(SendriftTypography.compactCode)
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }
                        if let snippet = item.textContent, !snippet.isEmpty {
                            Text(snippet)
                                .font(SendriftTypography.caption)
                                .foregroundStyle(SendriftColors.inkSecondary)
                                .lineLimit(3)
                        }
                    }
                    .padding(12)
                    if item.id != session.items.last?.id {
                        Divider().overlay(SendriftColors.border)
                    }
                }
            }
            .sendriftCard()
        }
    }

    private func footer(expired: Bool) -> some View {
        HStack(spacing: 10) {
            TransferActionButton(
                title: phase.secondaryAction,
                style: phase == .review ? .secondary : .destructive,
                action: onSecondary
            )
            TransferActionButton(
                title: incoming && expired ? "Offer expired" : phase.primaryAction,
                style: .primary,
                disabled: incoming && expired,
                action: onPrimary
            )
        }
    }
}

struct TransferActionButton: View {
    enum Style {
        case primary
        case secondary
        case destructive
    }

    let title: String
    var style: Style = .secondary
    var disabled = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(SendriftTypography.navigation)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 12)
                .padding(.vertical, 5)
                .frame(maxWidth: .infinity, minHeight: SendriftMetrics.minimumControlSize)
                .foregroundStyle(foreground)
                .background(background, in: Capsule())
                .overlay {
                    if style == .secondary {
                        Capsule().strokeBorder(SendriftColors.outline).allowsHitTesting(false)
                    }
                }
        }
        .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: true))
        .disabled(disabled)
    }

    private var foreground: Color {
        switch style {
        case .primary: SendriftColors.onPrimary
        case .secondary: SendriftColors.inkPrimary
        case .destructive: SendriftColors.onDangerContainer
        }
    }

    private var background: Color {
        switch style {
        case .primary: SendriftColors.primary
        case .secondary: SendriftColors.surface
        case .destructive: SendriftColors.dangerContainer
        }
    }
}
