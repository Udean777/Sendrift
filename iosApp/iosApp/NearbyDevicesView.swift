import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import Shared

private struct PeerSheetTarget: Identifiable {
    let id: String
    let peer: PeerDevice
}

private enum PendingSendSource {
    case media(PeerDevice)
    case files(PeerDevice)
    case text(PeerDevice)
}

struct NearbyDevicesView: View {
    let peers: [PeerDevice]
    let discoveryStatus: DiscoveryStatus
    let isDiscovering: Bool
    let isAutoDiscoveryPaused: Bool
    let isTransferActive: Bool
    let onAction: (SendriftAction) -> Void

    @State private var sendOptionsTarget: PeerSheetTarget?
    @State private var pendingSendSource: PendingSendSource?
    @State private var pickerTargetPeer: PeerDevice?
    @State private var textComposerTarget: PeerSheetTarget?
    @State private var showFileImporter = false
    @State private var showPhotosPicker = false
    @State private var selectedPhotoItems: [PhotosPickerItem] = []
    @State private var isPreparingMedia = false
    @State private var localNoticeMessage: String?

    private var isErrorStatus: Bool {
        switch onEnum(of: discoveryStatus) {
        case .permissionDenied, .error:
            return true
        case .scanning, .idle:
            return false
        }
    }

    private var discoverySubtitle: String {
        switch onEnum(of: discoveryStatus) {
        case .scanning:
            return "Auto-discovery active · \(peers.count) peer(s) found"
        case .permissionDenied(let denied):
            return denied.message
        case .error(let err):
            return err.message
        case .idle:
            return isAutoDiscoveryPaused
                ? "Visibility paused (\(peers.count) cached)"
                : "Starting auto-discovery (\(peers.count) cached)"
        }
    }

    private var headerAccentColor: Color {
        if isErrorStatus { return SendriftColors.signalRed }
        return isDiscovering ? SendriftColors.cobaltBlue : SendriftColors.amberGold
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 14) {
                    discoveryHeaderCard

                    if isPreparingMedia {
                        HStack(spacing: 10) {
                            ProgressView()
                            Text("Preparing selected photos & videos...")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .sendriftPanel(cornerRadius: 12)
                    }

                    if peers.isEmpty {
                        emptyStateCard
                    } else {
                        Text("NEARBY PEERS (\(peers.count))")
                            .font(.system(size: 11, weight: .bold))
                            .tracking(0.3)
                            .foregroundStyle(SendriftColors.inkSecondary)
                            .padding(.horizontal, 4)

                        ForEach(peers, id: \.id) { peer in
                            peerCard(peer)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
            .background(SendriftColors.canvas.ignoresSafeArea())
            .navigationTitle("Nearby Devices")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    toolbarStatusBadge
                }
            }
            .sheet(
                item: $sendOptionsTarget,
                onDismiss: {
                    guard let pending = pendingSendSource else { return }
                    pendingSendSource = nil
                    switch pending {
                    case .media(let peer):
                        pickerTargetPeer = peer
                        showPhotosPicker = true
                    case .files(let peer):
                        pickerTargetPeer = peer
                        showFileImporter = true
                    case .text(let peer):
                        textComposerTarget = PeerSheetTarget(id: peer.id, peer: peer)
                    }
                }
            ) { target in
                SendSourceSheetView(
                    peer: target.peer,
                    onPickMedia: {
                        pendingSendSource = .media(target.peer)
                        sendOptionsTarget = nil
                    },
                    onPickFiles: {
                        pendingSendSource = .files(target.peer)
                        sendOptionsTarget = nil
                    },
                    onComposeText: {
                        pendingSendSource = .text(target.peer)
                        sendOptionsTarget = nil
                    },
                    onSendClipboard: {
                        pendingSendSource = nil
                        sendOptionsTarget = nil
                        handleSendClipboard(to: target.peer)
                    }
                )
                .presentationDetents([.height(380), .medium])
                .presentationDragIndicator(.visible)
            }
            .sheet(item: $textComposerTarget) { target in
                TextComposerSheetView(
                    peer: target.peer,
                    onCancel: {
                        textComposerTarget = nil
                    },
                    onSend: { rawText in
                        textComposerTarget = nil
                        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
                        let item = TransferModelsKt.createTextTransferItem(
                            id: "text-\(nowMs)",
                            rawText: rawText
                        )
                        onAction(SendriftActionPrepareSendFiles(peer: target.peer, items: [item]))
                    }
                )
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
            }
            .photosPicker(
                isPresented: $showPhotosPicker,
                selection: $selectedPhotoItems,
                maxSelectionCount: 20,
                matching: .any(of: [.images, .videos])
            )
            .onChange(of: selectedPhotoItems) { _, picked in
                guard !picked.isEmpty else { return }
                let targetPeer = pickerTargetPeer
                selectedPhotoItems = []
                pickerTargetPeer = nil
                guard let targetPeer else { return }
                Task {
                    await prepareMediaItems(picked, for: targetPeer)
                }
            }
            .fileImporter(
                isPresented: $showFileImporter,
                allowedContentTypes: [.item],
                allowsMultipleSelection: true
            ) { result in
                defer { pickerTargetPeer = nil }
                guard let targetPeer = pickerTargetPeer else { return }
                guard case .success(let urls) = result, !urls.isEmpty else { return }
                let items = buildTransferItems(from: urls)
                if !items.isEmpty {
                    onAction(SendriftActionPrepareSendFiles(peer: targetPeer, items: items))
                }
            }
            .alert(
                "Sendrift",
                isPresented: Binding(
                    get: { localNoticeMessage != nil },
                    set: { if !$0 { localNoticeMessage = nil } }
                )
            ) {
                Button("OK", role: .cancel) {
                    localNoticeMessage = nil
                }
            } message: {
                Text(localNoticeMessage ?? "")
            }
        }
    }

    @ViewBuilder
    private var toolbarStatusBadge: some View {
        let content = HStack(spacing: 6) {
            BeaconDotView(
                isActive: isDiscovering && !isErrorStatus,
                color: headerAccentColor
            )
            Text(isDiscovering ? "Scanning" : "Paused")
                .font(.caption.weight(.semibold))
                .foregroundStyle(SendriftColors.inkPrimary)
        }
        .fixedSize()

        if #available(iOS 26.0, *) {
            content
                .padding(.horizontal, 6)
        } else {
            content
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(
                    Capsule()
                        .fill(SendriftColors.tonalSurface)
                )
        }
    }

    private var discoveryHeaderCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 10) {
                BeaconDotView(
                    isActive: isDiscovering && !isErrorStatus,
                    color: headerAccentColor
                )
                .padding(.top, 3)

                VStack(alignment: .leading, spacing: 3) {
                    Text("Local Network Radar")
                        .font(.headline)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Text(discoverySubtitle)
                        .font(.caption)
                        .foregroundStyle(isErrorStatus ? SendriftColors.signalRed : SendriftColors.inkSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }

                Spacer(minLength: 0)
            }

            if isDiscovering {
                ScanningLineView(color: headerAccentColor)
            }

            HStack(spacing: 10) {
                Button {
                    onAction(SendriftActionRefreshDiscovery.shared)
                } label: {
                    Label("Refresh", systemImage: "arrow.clockwise")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(SendriftColors.tonalSurface)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(SendriftColors.border, lineWidth: 1)
                        )
                }

                Button {
                    if isDiscovering {
                        onAction(SendriftActionStopDiscovery.shared)
                    } else {
                        onAction(SendriftActionStartDiscovery.shared)
                    }
                } label: {
                    Label(
                        isDiscovering ? "Pause" : "Resume",
                        systemImage: isDiscovering ? "pause.fill" : "play.fill"
                    )
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .foregroundStyle(isDiscovering ? SendriftColors.onSignalRed : SendriftColors.onEmeraldGreen)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(isDiscovering ? SendriftColors.signalRed : SendriftColors.emeraldGreen)
                    )
                }
            }
        }
        .padding(16)
        .sendriftPanel(
            borderColor: isDiscovering ? headerAccentColor.opacity(0.45) : SendriftColors.border,
            cornerRadius: 18
        )
    }

    private func peerCard(_ peer: PeerDevice) -> some View {
        let iconColors: (Color, Color) = {
            switch peer.os {
            case .android:
                return (SendriftColors.emeraldContainer, SendriftColors.onEmeraldContainer)
            case .ios, .macos:
                return (SendriftColors.cobaltContainer, SendriftColors.onCobaltContainer)
            case .windows, .linux:
                return (SendriftColors.amberContainer, SendriftColors.onAmberContainer)
            }
        }()

        return VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(iconColors.0)
                    .frame(width: 44, height: 44)
                    .overlay(
                        Image(systemName: peer.os == .android ? "smartphone" : "iphone")
                            .font(.system(size: 19, weight: .semibold))
                            .foregroundStyle(iconColors.1)
                    )

                VStack(alignment: .leading, spacing: 2) {
                    Text(peer.name)
                        .font(.headline)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Text("\(peer.host):\(peer.port)")
                        .font(.caption.monospaced())
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(1)
                }

                Spacer(minLength: 8)

                VStack(alignment: .trailing, spacing: 4) {
                    OsBadgeView(os: peer.os)
                    if peer.isTrusted {
                        StatusTagView(
                            label: "TRUSTED",
                            background: SendriftColors.emeraldContainer,
                            foreground: SendriftColors.onEmeraldContainer
                        )
                    }
                }
            }

            Button {
                sendOptionsTarget = PeerSheetTarget(id: peer.id, peer: peer)
            } label: {
                Label("Send Content", systemImage: "arrow.up.right")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .foregroundStyle(isTransferActive || isPreparingMedia ? SendriftColors.inkSecondary : SendriftColors.onCobaltBlue)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(isTransferActive || isPreparingMedia ? SendriftColors.tonalSurface : SendriftColors.cobaltBlue)
                    )
            }
            .disabled(isTransferActive || isPreparingMedia)
        }
        .padding(16)
        .sendriftPanel(cornerRadius: 14)
    }

    private var emptyStateCard: some View {
        VStack(spacing: 12) {
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(isErrorStatus ? SendriftColors.signalRedContainer : (isDiscovering ? SendriftColors.cobaltContainer : SendriftColors.amberContainer))
                .frame(width: 56, height: 56)
                .overlay(
                    Image(systemName: "antenna.radiowaves.left.and.right")
                        .font(.system(size: 24, weight: .semibold))
                        .foregroundStyle(headerAccentColor)
                )

            Text(isDiscovering ? "Scanning for nearby peers..." : "Discovery is paused")
                .font(.headline)
                .foregroundStyle(SendriftColors.inkPrimary)

            Text(
                isDiscovering
                    ? "Open Sendrift on your Android or iPhone on the same Wi-Fi network."
                    : "Tap Resume Discovery to broadcast and find nearby devices."
            )
            .font(.caption)
            .foregroundStyle(SendriftColors.inkSecondary)
            .multilineTextAlignment(.center)

            if !isDiscovering {
                Button {
                    onAction(SendriftActionStartDiscovery.shared)
                } label: {
                    Label("Resume Discovery", systemImage: "play.fill")
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 16)
                        .frame(height: 44)
                        .foregroundStyle(SendriftColors.onEmeraldGreen)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(SendriftColors.emeraldGreen)
                        )
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(24)
        .sendriftPanel(cornerRadius: 16)
    }

    private func handleSendClipboard(to peer: PeerDevice) {
        let pasteboard = UIPasteboard.general
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)

        if pasteboard.hasStrings,
           let text = pasteboard.string?.trimmingCharacters(in: .whitespacesAndNewlines),
           !text.isEmpty {
            let item = TransferModelsKt.createTextTransferItem(id: "clip-txt-\(nowMs)", rawText: text)
            onAction(SendriftActionPrepareSendFiles(peer: peer, items: [item]))
            return
        }

        if pasteboard.hasURLs,
           let url = pasteboard.url?.absoluteString.trimmingCharacters(in: .whitespacesAndNewlines),
           !url.isEmpty {
            let item = TransferModelsKt.createTextTransferItem(id: "clip-url-\(nowMs)", rawText: url)
            onAction(SendriftActionPrepareSendFiles(peer: peer, items: [item]))
            return
        }

        if pasteboard.hasImages,
           let image = pasteboard.image,
           let pngData = image.pngData() {
            let fileName = "clipboard_\(nowMs).png"
            let destUrl = FileManager.default.temporaryDirectory.appendingPathComponent(fileName)
            do {
                try pngData.write(to: destUrl, options: .atomic)
                let item = TransferItem(
                    id: "clip-img-\(nowMs)",
                    fileName: fileName,
                    mimeType: "image/png",
                    sizeBytes: Int64(pngData.count),
                    bytesTransferred: 0,
                    localUri: destUrl.absoluteString,
                    kind: .media,
                    textContent: nil
                )
                onAction(SendriftActionPrepareSendFiles(peer: peer, items: [item]))
                return
            } catch {
                localNoticeMessage = "Could not read clipboard image: \(error.localizedDescription)"
                return
            }
        }

        localNoticeMessage = "Clipboard is empty. Copy text, a link, or an image first."
    }

    private func prepareMediaItems(_ picked: [PhotosPickerItem], for peer: PeerDevice) async {
        await MainActor.run {
            isPreparingMedia = true
        }
        defer {
            Task { @MainActor in
                isPreparingMedia = false
            }
        }

        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        var resolved: [TransferItem] = []

        for (index, pickerItem) in picked.enumerated() {
            guard let data = try? await pickerItem.loadTransferable(type: Data.self), !data.isEmpty else {
                continue
            }
            let contentType = pickerItem.supportedContentTypes.first
            let ext = contentType?.preferredFilenameExtension ?? "jpg"
            let mime = contentType?.preferredMIMEType ?? "image/jpeg"
            let baseName = contentType?.conforms(to: .movie) == true ? "video" : "photo"
            let fileName = "\(baseName)_\(nowMs)_\(index + 1).\(ext)"
            let destUrl = FileManager.default.temporaryDirectory.appendingPathComponent(fileName)

            do {
                try data.write(to: destUrl, options: .atomic)
                resolved.append(
                    TransferItem(
                        id: "media-\(nowMs)-\(index)",
                        fileName: fileName,
                        mimeType: mime,
                        sizeBytes: Int64(data.count),
                        bytesTransferred: 0,
                        localUri: destUrl.absoluteString,
                        kind: .media,
                        textContent: nil
                    )
                )
            } catch {
                continue
            }
        }

        await MainActor.run {
            if resolved.isEmpty {
                localNoticeMessage = "Unable to load selected media items."
            } else {
                onAction(SendriftActionPrepareSendFiles(peer: peer, items: resolved))
            }
        }
    }

    private func buildTransferItems(from urls: [URL]) -> [TransferItem] {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        return urls.enumerated().map { index, url in
            let accessed = url.startAccessingSecurityScopedResource()
            defer {
                if accessed {
                    url.stopAccessingSecurityScopedResource()
                }
            }
            let values = try? url.resourceValues(forKeys: [.fileSizeKey, .contentTypeKey])
            let size = Int64(values?.fileSize ?? 0)
            let mime = values?.contentType?.preferredMIMEType ?? "application/octet-stream"
            return TransferItem(
                id: "url-\(nowMs)-\(index)",
                fileName: url.lastPathComponent,
                mimeType: mime,
                sizeBytes: max(size, 0),
                bytesTransferred: 0,
                localUri: url.absoluteString,
                kind: .file,
                textContent: nil
            )
        }
    }
}

private struct SendSourceSheetView: View {
    let peer: PeerDevice
    let onPickMedia: () -> Void
    let onPickFiles: () -> Void
    let onComposeText: () -> Void
    let onSendClipboard: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Send to \(peer.name)")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .lineLimit(1)
                    Text("Choose what you want to share over local Wi-Fi.")
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                Spacer(minLength: 8)
                OsBadgeView(os: peer.os)
            }
            .padding(.bottom, 4)

            optionButton(
                title: "Photos & Videos",
                subtitle: "Select images or video clips from Photos",
                systemImage: "photo.on.rectangle",
                badgeBg: SendriftColors.cobaltContainer,
                badgeFg: SendriftColors.onCobaltContainer,
                action: onPickMedia
            )

            optionButton(
                title: "Files & Documents",
                subtitle: "PDFs, archives, or any file from Files",
                systemImage: "doc.fill",
                badgeBg: SendriftColors.emeraldContainer,
                badgeFg: SendriftColors.onEmeraldContainer,
                action: onPickFiles
            )

            optionButton(
                title: "Text or Link",
                subtitle: "Send a note, snippet, or URL directly",
                systemImage: "text.alignleft",
                badgeBg: SendriftColors.amberContainer,
                badgeFg: SendriftColors.onAmberContainer,
                action: onComposeText
            )

            optionButton(
                title: "Clipboard",
                subtitle: "Send copied text, link, or image right away",
                systemImage: "doc.on.clipboard",
                badgeBg: SendriftColors.signalRedContainer,
                badgeFg: SendriftColors.onSignalRedContainer,
                action: onSendClipboard
            )
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(SendriftColors.surface.ignoresSafeArea())
    }

    private func optionButton(
        title: String,
        subtitle: String,
        systemImage: String,
        badgeBg: Color,
        badgeFg: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(badgeBg)
                    .frame(width: 42, height: 42)
                    .overlay(
                        Image(systemName: systemImage)
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(badgeFg)
                    )

                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(SendriftColors.inkPrimary)
                    Text(subtitle)
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .lineLimit(1)
                }

                Spacer(minLength: 8)

                Image(systemName: "arrow.up.right")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(SendriftColors.inkSecondary)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .sendriftPanel(
                background: SendriftColors.tonalSurface,
                borderColor: SendriftColors.border,
                cornerRadius: 14
            )
        }
    }
}

private struct TextComposerSheetView: View {
    let peer: PeerDevice
    let onCancel: () -> Void
    let onSend: (String) -> Void

    @State private var draftText: String = ""
    @State private var pasteFeedback: String?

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
                Text("Text or Link to \(peer.name)")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .lineLimit(1)
                Spacer(minLength: 8)
                if !trimmed.isEmpty {
                    StatusTagView(
                        label: isLink ? "LINK DETECTED" : "PLAIN TEXT",
                        background: isLink ? SendriftColors.cobaltContainer : SendriftColors.tonalSurface,
                        foreground: isLink ? SendriftColors.onCobaltContainer : SendriftColors.inkSecondary
                    )
                }
            }

            ZStack(alignment: .topLeading) {
                TextEditor(text: $draftText)
                    .scrollContentBackground(.hidden)
                    .padding(10)
                    .frame(minHeight: 130, maxHeight: 220)
                    .background(SendriftColors.tonalSurface)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(SendriftColors.border, lineWidth: 1)
                    )

                if draftText.isEmpty {
                    Text("Type or paste a message or https:// link...")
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
                .tint(SendriftColors.cobaltBlue)
                .buttonBorderShape(.roundedRectangle(radius: 8))

                if !draftText.isEmpty {
                    Button {
                        draftText = ""
                    } label: {
                        Text("Clear")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .frame(height: 36)
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .background(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .stroke(SendriftColors.border, lineWidth: 1)
                            )
                    }
                }

                Spacer()

                Text(trimmed.isEmpty ? "0 B" : "\(trimmed.count) chars · \(formatBytes(byteCount))")
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(SendriftColors.inkSecondary)
            }

            if let pasteFeedback {
                Text(pasteFeedback)
                    .font(.caption)
                    .foregroundStyle(SendriftColors.emeraldGreen)
            }

            Spacer(minLength: 8)

            HStack(spacing: 10) {
                Button(action: onCancel) {
                    Text("Cancel")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(SendriftColors.border, lineWidth: 1)
                        )
                }

                Button {
                    onSend(trimmed)
                } label: {
                    Label("Continue", systemImage: "arrow.up.right")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .foregroundStyle(trimmed.isEmpty ? SendriftColors.inkSecondary : SendriftColors.onCobaltBlue)
                        .background(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(trimmed.isEmpty ? SendriftColors.tonalSurface : SendriftColors.cobaltBlue)
                        )
                }
                .disabled(trimmed.isEmpty)
            }
        }
        .padding(20)
        .background(SendriftColors.surface.ignoresSafeArea())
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
