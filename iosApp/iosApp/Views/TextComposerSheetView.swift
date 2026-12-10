import SwiftUI
import UniformTypeIdentifiers
import Shared

enum IosComposerMode: String, Identifiable {
    case note
    case link
    var id: String { rawValue }
}

struct IosComposerTarget: Identifiable {
    let id: String
    let peer: PeerDevice
    let mode: IosComposerMode
}

struct TextComposerSheetView: View {
    let peer: PeerDevice
    let mode: IosComposerMode
    let onCancel: () -> Void
    let onSend: (String) -> Void

    @State private var draftText: String = ""
    @State private var pasteFeedback: String?
    @State private var validationError: String?

    private var trimmed: String {
        draftText.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private var isLink: Bool {
        guard !trimmed.isEmpty else { return false }
        return TransferModelsKt.detectTextTransferKind(rawText: trimmed) == .link
    }

    private var byteCount: Int64 {
        Int64(trimmed.utf8.count)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(mode == .link ? "Share link" : "Quick note")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                    Text("To \(peer.name)")
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                Spacer(minLength: 8)
                if !trimmed.isEmpty {
                    StatusPillView(
                        label: isLink ? "Web link" : "Note",
                        background: isLink ? SendriftColors.terracottaContainer : SendriftColors.tonalSurface,
                        foreground: isLink ? SendriftColors.onTerracottaContainer : SendriftColors.inkSecondary
                    )
                }
            }

            ZStack(alignment: .topLeading) {
                TextEditor(text: $draftText)
                    .scrollContentBackground(.hidden)
                    .padding(10)
                    .frame(minHeight: mode == .link ? 72 : 130, maxHeight: 220)
                    .background(SendriftColors.surface)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(SendriftColors.border, lineWidth: 1)
                    )
                    .onChange(of: draftText) { _, _ in
                        validationError = nil
                    }

                if draftText.isEmpty {
                    Text(mode == .link ? "https://" : "Write a short note or paste a link")
                        .font(.subheadline)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 18)
                        .allowsHitTesting(false)
                }
            }

            HStack(spacing: 8) {
                PasteButton(supportedContentTypes: [.url, .utf8PlainText, .plainText, .text]) { providers in
                    loadPastedText(from: providers)
                }
                .tint(SendriftColors.terracotta)
                .buttonBorderShape(.capsule)

                if !draftText.isEmpty {
                    Button {
                        draftText = ""
                        validationError = nil
                    } label: {
                        Text("Clear")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().stroke(SendriftColors.border, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }

                Spacer()

                Text(trimmed.isEmpty ? "0 B" : "\(trimmed.count) chars · \(formatBytes(byteCount))")
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
            }

            if let validationError {
                Text(validationError)
                    .font(.caption)
                    .foregroundStyle(SendriftColors.danger)
            }

            if let pasteFeedback {
                Text(pasteFeedback)
                    .font(.caption)
                    .foregroundStyle(SendriftColors.sage)
            }

            Spacer(minLength: 8)

            HStack(spacing: 12) {
                Button(action: onCancel) {
                    Text("Cancel")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(Capsule().fill(SendriftColors.tonalSurface))
                }
                .buttonStyle(.plain)

                Button {
                    if mode == .link && !isLink {
                        validationError = "Enter a complete URL starting with https:// or http://."
                    } else {
                        onSend(trimmed)
                    }
                } label: {
                    Text("Review transfer")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(trimmed.isEmpty ? SendriftColors.inkSecondary : SendriftColors.onTerracotta)
                        .background(
                            Capsule().fill(trimmed.isEmpty ? SendriftColors.tonalSurface : SendriftColors.terracotta)
                        )
                }
                .buttonStyle(.plain)
                .disabled(trimmed.isEmpty)
            }
        }
        .padding(20)
        .background(SendriftColors.canvas.ignoresSafeArea())
        .task(id: pasteFeedback) {
            guard pasteFeedback != nil else { return }
            try? await Task.sleep(for: .seconds(1.8))
            pasteFeedback = nil
        }
    }

    private func loadPastedText(from providers: [NSItemProvider]) {
        for provider in providers {
            if provider.canLoadObject(ofClass: String.self) {
                _ = provider.loadObject(ofClass: String.self) { text, _ in
                    guard let text, !text.isEmpty else { return }
                    Task { @MainActor in
                        draftText = text
                        pasteFeedback = "Pasted from clipboard"
                    }
                }
                return
            }
            if provider.canLoadObject(ofClass: URL.self) {
                _ = provider.loadObject(ofClass: URL.self) { url, _ in
                    guard let urlString = url?.absoluteString, !urlString.isEmpty else { return }
                    Task { @MainActor in
                        draftText = urlString
                        pasteFeedback = "Pasted link from clipboard"
                    }
                }
                return
            }
        }
    }
}
