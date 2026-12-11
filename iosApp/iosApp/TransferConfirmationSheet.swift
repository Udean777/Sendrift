import SwiftUI
import Shared

struct ConfirmationTransferSheetView: View {
    let session: TransferSession
    let localDeviceName: String
    let isIncoming: Bool
    let verificationCode: String
    let expiresAtMs: Int64
    let onPrimary: () -> Void
    let onSecondary: () -> Void

    private var fromName: String {
        isIncoming ? session.peer.name : localDeviceName
    }

    private var toName: String {
        isIncoming ? localDeviceName : session.peer.name
    }

    var body: some View {
        let totalBytes = session.items.reduce(Int64(0)) { $0 + $1.sizeBytes }

        VStack(spacing: 0) {
            HStack(spacing: 12) {
                CircleIconButtonView(
                    systemImage: "arrow.left",
                    accessibilityLabel: "Go back",
                    size: 44,
                    action: onSecondary
                )
                VStack(alignment: .leading, spacing: 4) {
                    Text(isIncoming ? "Incoming transfer" : "Confirm transfer")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    StatusPillView(
                        label: isIncoming ? "Check the code" : "Review items",
                        background: SendriftColors.amberContainer,
                        foreground: SendriftColors.onAmberContainer
                    )
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.top, 18)
            .padding(.bottom, 14)

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(spacing: 10) {
                        HStack(spacing: 12) {
                            Circle()
                                .fill(SendriftColors.surface)
                                .frame(width: 40, height: 40)
                                .overlay(
                                    Image(systemName: isIncoming ? deviceSymbolName(for: session.peer.os) : "iphone")
                                        .font(.system(size: 16, weight: .semibold))
                                        .foregroundStyle(SendriftColors.inkPrimary)
                                )
                                .fixedSize()
                            VStack(alignment: .leading, spacing: 2) {
                                Text(isIncoming ? "From" : "From (You)")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(SendriftColors.inkSecondary)
                                Text(fromName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                    .lineLimit(1)
                                    .truncationMode(.tail)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }

                        HStack(spacing: 12) {
                            Image(systemName: "arrow.down")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(SendriftColors.terracotta)
                                .frame(width: 40)
                            Rectangle()
                                .fill(SendriftColors.border)
                                .frame(height: 1)
                        }

                        HStack(spacing: 12) {
                            Circle()
                                .fill(SendriftColors.terracottaContainer)
                                .frame(width: 40, height: 40)
                                .overlay(
                                    Image(systemName: isIncoming ? "iphone" : deviceSymbolName(for: session.peer.os))
                                        .font(.system(size: 16, weight: .semibold))
                                        .foregroundStyle(SendriftColors.onTerracottaContainer)
                                )
                                .fixedSize()
                            VStack(alignment: .leading, spacing: 2) {
                                Text(isIncoming ? "To (You)" : "To")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(SendriftColors.inkSecondary)
                                Text(toName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                    .lineLimit(1)
                                    .truncationMode(.tail)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                    .padding(14)
                    .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 20)

                    if !verificationCode.isEmpty {
                        VStack(spacing: 12) {
                            Text("4-digit verification code")
                                .font(.headline)
                                .foregroundStyle(SendriftColors.inkPrimary)
                            Text("Make sure the code matches the one on \(session.peer.name) before you accept.")
                                .font(.subheadline)
                                .foregroundStyle(SendriftColors.inkSecondary)
                                .multilineTextAlignment(.center)
                            SegmentedVerificationCodeView(
                                code: verificationCode,
                                expiresAtMs: expiresAtMs
                            )
                        }
                        .frame(maxWidth: .infinity)
                        .padding(20)
                        .sendriftCard(cornerRadius: 20)
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(isIncoming ? "Items to receive" : "Items to send")
                                .font(.headline)
                                .foregroundStyle(SendriftColors.inkPrimary)
                            Spacer()
                            Text("\(session.items.count) \(session.items.count == 1 ? "item" : "items") · \(formatBytes(totalBytes))")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }

                        VStack(spacing: 0) {
                            ForEach(Array(session.items.enumerated()), id: \.element.id) { idx, item in
                                if idx > 0 {
                                    Divider().overlay(SendriftColors.border)
                                }
                                payloadRow(item)
                            }
                        }
                        .sendriftCard(cornerRadius: 20)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 20)
            }

            Divider().overlay(SendriftColors.border)
            HStack(spacing: 12) {
                Button {
                    SendriftHaptics.impact(.light)
                    onSecondary()
                } label: {
                    Text(isIncoming ? "Decline" : "Cancel")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 46)
                        .foregroundStyle(isIncoming ? SendriftColors.onDangerContainer : SendriftColors.inkPrimary)
                        .background(
                            Capsule().fill(isIncoming ? SendriftColors.dangerContainer : SendriftColors.tonalSurface)
                        )
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))

                Button {
                    SendriftHaptics.notify(.success)
                    onPrimary()
                } label: {
                    Text(isIncoming ? "Accept transfer" : "Send request")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 46)
                        .foregroundStyle(SendriftColors.onTerracotta)
                        .background(Capsule().fill(SendriftColors.terracotta))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .background(SendriftColors.surface.ignoresSafeArea(edges: .bottom))
        }
        .background(SendriftColors.canvas.ignoresSafeArea())
    }

    private func payloadRow(_ item: TransferItem) -> some View {
        let tint: Color = {
            if item.kind == .link || item.kind == .text { return SendriftColors.inkPrimary }
            let mime = item.mimeType.lowercased()
            if mime.hasPrefix("image/") || mime.hasPrefix("video/") || mime.hasPrefix("audio/") {
                return SendriftColors.sage
            }
            return SendriftColors.terracotta
        }()

        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 12) {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(SendriftColors.tonalSurface)
                    .frame(width: 40, height: 40)
                    .overlay(
                        Image(systemName: itemSymbolName(for: item))
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(tint)
                    )
                    .fixedSize()

                VStack(alignment: .leading, spacing: 2) {
                    Text(item.fileName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    Text(itemTypeLabel(for: item))
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Text(item.kind == .link ? "URL" : formatBytes(item.sizeBytes))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .fixedSize()
            }

            if let snippet = item.textContent, !snippet.isEmpty {
                Text(snippet)
                    .font(.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                    .lineLimit(3)
            }
        }
        .padding(12)
    }
}
