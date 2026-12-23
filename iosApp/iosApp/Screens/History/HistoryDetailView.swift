import QuickLook
import SwiftUI
import UIKit
import Shared

struct HistoryDetailScreenView: View {
    let group: HistoryEntryGroup
    let dateFormatter: DateFormatter
    let horizontalPadding: CGFloat
    let bottomPadding: CGFloat
    let onBack: () -> Void
    let onDelete: () -> Void
    let onCopyText: (String) -> Void
    @Environment(\.openURL) private var openURL
    @State private var selectedItemId: String?
    @State private var copiedItemId: String?
    @State private var quickLookURL: URL?

    private var activeItem: TransferHistoryRecord? {
        if let selectedItemId, let found = group.items.first(where: { $0.id == selectedItemId }) {
            return found
        }
        return group.items.first
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    Button {
                        SendriftHaptics.selection()
                        onBack()
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "chevron.left")
                                .font(.system(size: 13, weight: .semibold))
                            Text("Back to history")
                                .font(.subheadline.weight(.semibold))
                        }
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 40)
                        .background(Capsule().fill(SendriftColors.surface))
                        .overlay(Capsule().strokeBorder(SendriftColors.border, lineWidth: 1))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: true))
                    .accessibilityIdentifier("history_detail_back_button")

                    Spacer()

                    Button(role: .destructive) {
                        SendriftHaptics.impact(.light)
                        onDelete()
                    } label: {
                        Label("Delete", systemImage: "trash")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.onDangerContainer)
                            .padding(.horizontal, 14)
                            .frame(minHeight: 40)
                            .background(Capsule().fill(SendriftColors.dangerContainer))
                            .overlay(Capsule().strokeBorder(SendriftColors.danger.opacity(0.35), lineWidth: 1))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96, highlightsOnHover: true))
                    .accessibilityIdentifier("history_detail_delete_button")
                }

                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .top, spacing: 10) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(group.isFolder ? "Folder: \(group.title)" : group.title)
                                .font(.headline)
                                .foregroundStyle(SendriftColors.inkPrimary)
                            Text("\(group.isIncoming ? "From" : "To") \(group.peerName) · \(displayOSName(group.peerOs))")
                                .font(.caption)
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }
                        Spacer()
                        statusPill
                    }

                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                        metadataTile(label: "Size", value: formatBytes(group.totalBytes))
                        metadataTile(label: "Items", value: "\(group.items.count)")
                        metadataTile(label: "Duration", value: formatDurationMs(group.durationMs))
                        metadataTile(label: "Avg speed", value: formatAverageSpeed(totalBytes: group.totalBytes, durationMs: group.durationMs))
                    }

                    metadataTile(
                        label: "Date",
                        value: dateFormatter.string(from: Date(timeIntervalSince1970: Double(group.createdAt) / 1000.0))
                    )
                }
                .padding(14)
                .sendriftCard(cornerRadius: 20)

                if group.isFolder && group.items.count > 1 {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Files in \(group.title) (\(group.items.count))")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.inkPrimary)

                        ForEach(group.items, id: \.id) { item in
                            let isSelected = item.id == activeItem?.id
                            Button {
                                SendriftHaptics.selection()
                                selectedItemId = item.id
                            } label: {
                                HStack {
                                    Text(item.relativePath ?? item.fileName)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(isSelected ? SendriftColors.onPrimaryContainer : SendriftColors.inkPrimary)
                                        .lineLimit(1)
                                    Spacer()
                                    Text(formatBytes(item.sizeBytes))
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(isSelected ? SendriftColors.onPrimaryContainer : SendriftColors.inkSecondary)
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 8)
                                .background(
                                    RoundedRectangle(cornerRadius: 10)
                                        .fill(isSelected ? SendriftColors.primaryContainer : SendriftColors.tonalSurface)
                                )
                            }
                            .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.98, highlightsOnHover: !isSelected))
                        }
                    }
                    .padding(14)
                    .sendriftCard(cornerRadius: 20)
                }

                if let item = activeItem {
                    itemDetailCard(item)
                }
            }
            .padding(.horizontal, horizontalPadding)
            .padding(.top, 4)
            .padding(.bottom, bottomPadding)
        }
        .quickLookPreview($quickLookURL)
    }

    @ViewBuilder
    private func itemDetailCard(_ item: TransferHistoryRecord) -> some View {
        let fileURL = availableFileURL(for: item)
        let isCopied = copiedItemId == item.id

        VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(item.relativePath ?? item.fileName)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(SendriftColors.inkPrimary)
                Text("\(item.mimeType.isEmpty ? "application/octet-stream" : item.mimeType) · \(formatBytes(item.sizeBytes))")
                    .font(.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
            }

            if let text = item.textContent, !text.isEmpty {
                let isLink = item.itemKind == .link
                Text(text)
                    .font(isLink ? SendriftTypography.compactCode : SendriftTypography.caption)
                    .foregroundStyle(isLink ? SendriftColors.onPrimaryContainer : SendriftColors.inkPrimary)
                    .textSelection(.enabled)
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 12).fill(SendriftColors.tonalSurface))

                HStack(spacing: 8) {
                    Button {
                        SendriftHaptics.impact(.light)
                        onCopyText(text)
                        copiedItemId = item.id
                        Task {
                            try? await Task.sleep(for: .seconds(1.8))
                            if copiedItemId == item.id { copiedItemId = nil }
                        }
                    } label: {
                        Label(isCopied ? "Copied" : "Copy", systemImage: isCopied ? "checkmark" : "doc.on.doc")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().strokeBorder(SendriftColors.outline, lineWidth: 1))
                            .contentTransition(.symbolEffect(.replace))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97, highlightsOnHover: true))

                    ShareLink(item: text) {
                        Label("Share", systemImage: "square.and.arrow.up")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().fill(SendriftColors.tonalSurface))
                            .overlay(Capsule().strokeBorder(SendriftColors.border, lineWidth: 1))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97, highlightsOnHover: true))

                    if isLink, TransferModelsKt.isSafeHttpLink(rawText: text), let url = URL(string: text) {
                        Button {
                            openURL(url)
                        } label: {
                            Label("Open link", systemImage: "arrow.up.right")
                                .font(.caption.weight(.semibold))
                                .frame(maxWidth: .infinity)
                                .frame(minHeight: 44)
                                .foregroundStyle(SendriftColors.onPrimary)
                                .background(Capsule().fill(SendriftColors.primary))
                        }
                        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97, highlightsOnHover: true))
                    }
                }
            } else if let fileURL {
                itemPreviewView(item: item, url: fileURL)

                HStack(spacing: 8) {
                    Button {
                        SendriftHaptics.selection()
                        quickLookURL = fileURL
                    } label: {
                        Label("Open", systemImage: "arrow.up.right.square")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.onPrimary)
                            .background(Capsule().fill(SendriftColors.primary))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97, highlightsOnHover: true))

                    ShareLink(item: fileURL) {
                        Label("Share", systemImage: "square.and.arrow.up")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 44)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(Capsule().fill(SendriftColors.tonalSurface))
                            .overlay(Capsule().strokeBorder(SendriftColors.border, lineWidth: 1))
                    }
                    .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97, highlightsOnHover: true))
                }
            } else {
                HStack(alignment: .top, spacing: 10) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.system(size: 16))
                        .foregroundStyle(SendriftColors.onAmberContainer)
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 3) {
                        Text("File no longer available")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(SendriftColors.inkPrimary)
                        Text(
                            item.savedUri == nil
                                ? "This transfer did not keep a local file reference on this device."
                                : "This file was moved or deleted from this device. Session details remain available here."
                        )
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(12)
                .background(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(SendriftColors.amberContainer.opacity(0.45))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(SendriftColors.amber.opacity(0.35), lineWidth: 1)
                )
            }
        }
        .padding(14)
        .sendriftCard(cornerRadius: 20)
    }

    private func availableFileURL(for item: TransferHistoryRecord) -> URL? {
        guard let uriString = item.savedUri, let url = URL(string: uriString), url.isFileURL else {
            return nil
        }
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    @ViewBuilder
    private var statusPill: some View {
        let (label, bg, fg): (String, Color, Color) = {
            switch group.status {
            case .completed:
                return ("Completed", SendriftColors.secondaryContainer, SendriftColors.onSecondaryContainer)
            case .failed:
                return ("Failed", SendriftColors.dangerContainer, SendriftColors.onDangerContainer)
            case .cancelled:
                return ("Cancelled", SendriftColors.tonalSurface, SendriftColors.inkSecondary)
            }
        }()
        StatusPillView(label: label, background: bg, foreground: fg)
    }

    private func metadataTile(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(SendriftColors.inkSecondary)
            Text(value)
                .font(.caption.weight(.medium))
                .foregroundStyle(SendriftColors.inkPrimary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(RoundedRectangle(cornerRadius: 10).fill(SendriftColors.tonalSurface))
    }

    @ViewBuilder
    private func itemPreviewView(item: TransferHistoryRecord, url: URL) -> some View {
        let ext = (item.fileName as NSString).pathExtension.lowercased()
        let imageExts: Set<String> = ["png", "jpg", "jpeg", "avif", "webp", "gif", "svg", "bmp", "ico", "tif", "tiff", "heic", "heif", "jxl"]
        let textExts: Set<String> = ["txt", "md", "json", "log", "csv", "xml", "yaml", "yml", "swift", "kt", "ts", "js", "html", "css"]
        let isImage = item.mimeType.lowercased().hasPrefix("image/") || imageExts.contains(ext)
        let isText = item.mimeType.lowercased().hasPrefix("text/") || textExts.contains(ext)

        if isImage, let uiImage = UIImage(contentsOfFile: url.path) {
            Button {
                quickLookURL = url
            } label: {
                Image(uiImage: uiImage)
                    .resizable()
                    .scaledToFit()
                    .frame(maxWidth: .infinity, maxHeight: 340)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Preview \(item.fileName)")
        } else if isText,
                  let data = try? Data(contentsOf: url),
                  data.count <= 64 * 1024,
                  let snippet = String(data: data, encoding: .utf8),
                  !snippet.isEmpty {
            Text(snippet)
                .font(SendriftTypography.compactCode)
                .foregroundStyle(SendriftColors.inkPrimary)
                .lineLimit(10)
                .textSelection(.enabled)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 12).fill(SendriftColors.tonalSurface))
        } else {
            HStack(spacing: 10) {
                Image(systemName: "doc.fill")
                    .font(.system(size: 16))
                    .foregroundStyle(SendriftColors.primary)
                Text("Saved on this device. Tap Open to preview or Share to export.")
                    .font(.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 12).fill(SendriftColors.tonalSurface))
        }
    }

    private func formatDurationMs(_ durationMs: Int64) -> String {
        if durationMs <= 0 { return "—" }
        if durationMs < 1000 { return "< 1s" }
        let totalSeconds = durationMs / 1000
        let minutes = totalSeconds / 60
        let seconds = totalSeconds % 60
        return minutes > 0 ? "\(minutes)m \(seconds)s" : "\(seconds)s"
    }

    private func formatAverageSpeed(totalBytes: Int64, durationMs: Int64) -> String {
        if totalBytes <= 0 || durationMs <= 0 { return "—" }
        let bytesPerSec = max(1, Int64(Double(totalBytes) * 1000.0 / Double(durationMs)))
        return "\(formatBytes(bytesPerSec))/s"
    }
}
