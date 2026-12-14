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

    private var activeItem: TransferHistoryRecord? {
        if let selectedItemId, let found = group.items.first(where: { $0.id == selectedItemId }) {
            return found
        }
        return group.items.first
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Button(action: onBack) {
                        Label("Back to history", systemImage: "chevron.left")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(SendriftColors.terracotta)
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    Button(role: .destructive, action: onDelete) {
                        Label("Delete", systemImage: "trash")
                            .font(.subheadline.weight(.medium))
                    }
                    .buttonStyle(.plain)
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
                                selectedItemId = item.id
                            } label: {
                                HStack {
                                    Text(item.relativePath ?? item.fileName)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(isSelected ? SendriftColors.onTerracottaContainer : SendriftColors.inkPrimary)
                                        .lineLimit(1)
                                    Spacer()
                                    Text(formatBytes(item.sizeBytes))
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(isSelected ? SendriftColors.onTerracottaContainer : SendriftColors.inkSecondary)
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 8)
                                .background(
                                    RoundedRectangle(cornerRadius: 10)
                                        .fill(isSelected ? SendriftColors.terracottaContainer : SendriftColors.tonalSurface)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(14)
                    .sendriftCard(cornerRadius: 20)
                }

                if let item = activeItem {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.relativePath ?? item.fileName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                Text("\(item.mimeType.isEmpty ? "application/octet-stream" : item.mimeType) · \(formatBytes(item.sizeBytes))")
                                    .font(.caption)
                                    .foregroundStyle(SendriftColors.inkSecondary)
                            }
                            Spacer()
                            if let uriString = item.savedUri, let url = URL(string: uriString) {
                                ShareLink(item: url) {
                                    Label("Share", systemImage: "square.and.arrow.up")
                                        .font(.caption.weight(.semibold))
                                }
                                .buttonStyle(.bordered)
                            }
                        }

                        if let text = item.textContent, !text.isEmpty {
                            Text(text)
                                .font(.caption)
                                .textSelection(.enabled)
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(RoundedRectangle(cornerRadius: 12).fill(SendriftColors.tonalSurface))
                            HStack {
                                Button("Copy") { onCopyText(text) }
                                    .buttonStyle(.bordered)
                                if item.itemKind == .link, let url = URL(string: text) {
                                    Button("Open link") { openURL(url) }
                                        .buttonStyle(.borderedProminent)
                                }
                            }
                        } else if let uriString = item.savedUri, let url = URL(string: uriString) {
                            itemPreviewView(item: item, url: url)
                        } else {
                            Text("File reference is no longer available.")
                                .font(.caption)
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }
                    }
                    .padding(14)
                    .sendriftCard(cornerRadius: 20)
                }
            }
            .padding(.horizontal, horizontalPadding)
            .padding(.top, 4)
            .padding(.bottom, bottomPadding)
        }
    }

    @ViewBuilder
    private var statusPill: some View {
        let (label, bg, fg): (String, Color, Color) = {
            switch group.status {
            case .completed:
                return ("Completed", SendriftColors.sageContainer, SendriftColors.onSageContainer)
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
        let isImage = item.mimeType.lowercased().hasPrefix("image/") || imageExts.contains(ext)

        if isImage, let uiImage = UIImage(contentsOfFile: url.path) {
            Image(uiImage: uiImage)
                .resizable()
                .scaledToFit()
                .frame(maxHeight: 340)
                .clipShape(RoundedRectangle(cornerRadius: 12))
        } else {
            Text("Preview is only available for image files.")
                .font(.caption)
                .foregroundStyle(SendriftColors.inkSecondary)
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
