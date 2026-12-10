import SwiftUI
import UIKit

struct InlineTextContentCardView: View {
    let text: String
    let isLink: Bool

    @Environment(\.openURL) private var openURL
    @State private var copiedRecently = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(text)
                .font(isLink ? .caption.monospaced() : .subheadline)
                .foregroundStyle(isLink ? SendriftColors.terracotta : SendriftColors.inkPrimary)
                .textSelection(.enabled)

            HStack(spacing: 8) {
                Button {
                    SendriftHaptics.impact(.light)
                    UIPasteboard.general.string = text
                    copiedRecently = true
                    Task {
                        try? await Task.sleep(for: .seconds(1.8))
                        copiedRecently = false
                    }
                } label: {
                    Label(copiedRecently ? "Copied" : "Copy", systemImage: copiedRecently ? "checkmark" : "doc.on.doc")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(Capsule().stroke(SendriftColors.outline, lineWidth: 1))
                        .contentTransition(.symbolEffect(.replace))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))

                if isLink, let url = URL(string: text) {
                    Button {
                        openURL(url)
                    } label: {
                        Label("Open link", systemImage: "arrow.up.right")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.onTerracotta)
                            .background(Capsule().fill(SendriftColors.terracotta))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
                }
            }
        }
        .padding(12)
        .sendriftCard(background: SendriftColors.surface, cornerRadius: 16)
    }
}
