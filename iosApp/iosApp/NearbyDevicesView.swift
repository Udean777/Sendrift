import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import Shared

private enum IosComposerMode: String, Identifiable {
    case note
    case link
    var id: String { rawValue }
}

private struct IosComposerTarget: Identifiable {
    let id: String
    let peer: PeerDevice
    let mode: IosComposerMode
}

struct NearbyDevicesView: View {
    let state: SendriftUiState
    let isTransferActive: Bool
    let viewport: SendriftViewport
    let sidebarOpen: Bool
    var showDockedStrip: Bool = true
    var scrollable: Bool = true
    var horizontalPadding: CGFloat = 20
    var bottomPadding: CGFloat = 20
    let onOpenTransfers: () -> Void
    let onAction: (SendriftAction) -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var selectedPeerId: String? = nil
    @State private var pickerTargetPeer: PeerDevice?
    @State private var composerTarget: IosComposerTarget?
    @State private var lastComposerTarget: IosComposerTarget?
    @State private var showFileImporter = false
    @State private var showPhotosPicker = false
    @State private var selectedPhotoItems: [PhotosPickerItem] = []
    @State private var isPreparingMedia = false
    @State private var localNoticeMessage: String?
    @State private var showRoomDialog = false
    @State private var roomInput = ""

    private var peers: [PeerDevice] { state.discoveredPeers }
    private var discoveryStatus: DiscoveryStatus { state.discoveryStatus }
    private var isAutoDiscoveryPaused: Bool { state.isAutoDiscoveryPaused }
    private var transferState: TransferState { state.transferState }

    private var selectedPeer: PeerDevice? {
        peers.first { $0.id == selectedPeerId } ?? peers.first
    }

    private var canSend: Bool {
        !isAutoDiscoveryPaused && !isTransferActive && !isPreparingMedia && selectedPeer != nil
    }

    private var isErrorStatus: Bool {
        switch onEnum(of: discoveryStatus) {
        case .permissionDenied, .error:
            return true
        case .scanning, .idle:
            return false
        }
    }

    var body: some View {
        Group {
            if scrollable {
                ScrollView {
                    contentStack
                }
            } else {
                contentStack
            }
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
        .onChange(of: composerTarget?.id) { _, _ in
            if let composerTarget {
                lastComposerTarget = composerTarget
            }
        }
        .overlay {
            let currentComposer = composerTarget ?? lastComposerTarget
            SendriftModalOverlay(
                isPresented: composerTarget != nil,
                presentation: .adaptive,
                dismissible: true,
                onDismiss: { composerTarget = nil }
            ) {
                if let target = currentComposer {
                    TextComposerSheetView(
                        peer: target.peer,
                        mode: target.mode,
                        onCancel: { composerTarget = nil },
                        onSend: { rawText in
                            composerTarget = nil
                            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
                            let item = TransferModelsKt.createTextTransferItem(
                                id: "text-\(nowMs)",
                                rawText: rawText
                            )
                            onAction(SendriftActionPrepareSendFiles(peer: target.peer, items: [item]))
                        }
                    )
                }
            }
        }
        .overlay {
            SendriftAlertModal(
                isPresented: showRoomDialog,
                title: "Join with a room code",
                description: "Enter the 6-character code shown on the other device.",
                confirmLabel: "Join room",
                onDismiss: { showRoomDialog = false },
                onConfirm: {
                    showRoomDialog = false
                    onAction(SendriftActionSetRelayRoom(code: roomInput))
                }
            ) {
                TextField("6-character room code", text: $roomInput)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .font(.body.monospaced())
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(SendriftColors.canvas)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(SendriftColors.outline, lineWidth: 1)
                    )
                    .accessibilityLabel("6-character room code")
            }
        }
        .overlay(alignment: .bottom) {
            if let notice = localNoticeMessage {
                SendriftInteractiveToastBanner(message: notice, tone: .info) {
                    withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: 0.16)) {
                        localNoticeMessage = nil
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, bottomPadding)
                .transition(SendriftMotion.toastTransition(reduceMotion: reduceMotion))
            }
        }
        .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion), value: localNoticeMessage != nil)
        .task(id: localNoticeMessage) {
            guard let current = localNoticeMessage else { return }
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled, localNoticeMessage == current else { return }
            withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: 0.16)) {
                localNoticeMessage = nil
            }
        }
    }

    private var contentStack: some View {
        let isCompact = viewport == .compact
        let peerColumnsCount = (viewport == .medium && sidebarOpen) ? 3 : 2
        let peerColumns = Array(repeating: GridItem(.flexible(), spacing: 12), count: peerColumnsCount)

        return VStack(alignment: .leading, spacing: 20) {
            // 1. Nearby Devices Section
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("1. Pick a nearby device")
                        .font(viewport == .expanded ? .title3.weight(.semibold) : (isCompact ? .subheadline.weight(.semibold) : .headline))
                        .foregroundStyle(isCompact ? SendriftColors.inkSecondary : SendriftColors.inkPrimary)
                    Spacer(minLength: 8)
                    if !isAutoDiscoveryPaused, let peer = selectedPeer {
                        Text("\(peer.name) selected")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(SendriftColors.onTerracottaContainer)
                            .lineLimit(1)
                    }
                }

                if let status = state.relayStatusText {
                    Text(status)
                        .font(.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                    if let room = state.relayRoomCode {
                        Text("Room \(room)").font(.caption)
                    }
                    if state.isRelayRoomChangePending {
                        Text("Room will change after the current transfer.").font(.caption)
                    }
                    Button("Join with a room code") {
                        roomInput = state.relayRoomCode ?? ""
                        showRoomDialog = true
                    }
                    if state.relayRoomCode != nil || state.isRelayRoomChangePending {
                        Button("Return to automatic discovery") {
                            onAction(SendriftActionSetRelayRoom(code: nil))
                        }
                    }
                }

                if isPreparingMedia {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("Preparing selected photos & videos...")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(SendriftColors.inkSecondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(12)
                    .sendriftCard(cornerRadius: 16)
                }

                if isAutoDiscoveryPaused || peers.isEmpty || isErrorStatus {
                    emptyDiscoveryCard
                } else if isCompact {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 12) {
                            ForEach(peers, id: \.id) { peer in
                                peerTile(peer, compact: true)
                                    .frame(width: 144)
                            }
                        }
                        .padding(.bottom, 2)
                    }
                } else {
                    LazyVGrid(columns: peerColumns, spacing: 12) {
                        ForEach(peers, id: \.id) { peer in
                            peerTile(peer, compact: false)
                        }
                    }
                }
            }

            // 2. Tactile 2x2 Send Tray
            sendTrayCard(isCompact: isCompact)

            if showDockedStrip && isCompact {
                TransferStripView(
                    state: transferState,
                    onOpen: onOpenTransfers
                )
            }
        }
        .padding(.horizontal, horizontalPadding)
        .padding(.top, 4)
        .padding(.bottom, bottomPadding)
    }

    private func peerTile(_ peer: PeerDevice, compact: Bool) -> some View {
        let selected = peer.id == selectedPeer?.id
        let bg = selected ? SendriftColors.terracotta : SendriftColors.surface
        let fg = selected ? SendriftColors.onTerracotta : SendriftColors.inkPrimary
        let subFg = selected ? SendriftColors.onTerracotta.opacity(0.9) : SendriftColors.inkSecondary
        let badgeBg = selected ? SendriftColors.surface : SendriftColors.tonalSurface
        let badgeFg = selected ? SendriftColors.onTerracottaContainer : SendriftColors.inkSecondary
        let osSubtitle = (selected && viewport == .expanded)
            ? "\(displayOSName(peer.os)) · Selected"
            : displayOSName(peer.os)

        return Button {
            SendriftHaptics.selection()
            withAnimation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: SendriftMotion.colorDuration)) {
                selectedPeerId = peer.id
            }
        } label: {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    HStack(spacing: 6) {
                        Image(systemName: deviceSymbolName(for: peer.os))
                            .font(.system(size: 20, weight: .medium))
                            .foregroundStyle(selected ? SendriftColors.onTerracotta : SendriftColors.inkSecondary)
                            .accessibilityHidden(true)
                        if selected {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(SendriftColors.onTerracotta)
                                .accessibilityHidden(true)
                        }
                    }
                    Spacer()
                    StatusPillView(
                        label: "LAN",
                        background: badgeBg,
                        foreground: badgeFg
                    )
                }

                VStack(alignment: .leading, spacing: 2) {
                    Text(peer.name)
                        .font(compact ? .subheadline.weight(.semibold) : .headline)
                        .foregroundStyle(fg)
                        .lineLimit(1)
                    Text(osSubtitle)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(subFg)
                        .lineLimit(1)
                }
            }
            .padding(compact ? 12 : 16)
            .frame(maxWidth: .infinity, minHeight: compact ? 98 : 108, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(bg)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(selected ? Color.clear : SendriftColors.outline, lineWidth: 1)
            )
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.98))
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func sendTrayCard(isCompact: Bool) -> some View {
        let targetName = (!isAutoDiscoveryPaused && selectedPeer != nil)
            ? selectedPeer!.name
            : "a nearby device"
        let horizontalTile = !isCompact
        let gridColumns = [
            GridItem(.flexible(), spacing: 12),
            GridItem(.flexible(), spacing: 12),
        ]

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("2. Send to \(targetName)")
                    .font(.headline)
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .lineLimit(1)
                Spacer()
                Image(systemName: "arrow.up.right")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(SendriftColors.terracotta)
            }

            LazyVGrid(columns: gridColumns, spacing: 12) {
                sendTileButton(
                    systemImage: "folder",
                    label: "Files",
                    description: "Docs, archives",
                    background: SendriftColors.terracottaContainer,
                    iconColor: SendriftColors.onTerracottaContainer,
                    labelColor: SendriftColors.onTerracottaContainer,
                    descriptionColor: SendriftColors.onTerracottaContainer.opacity(0.88),
                    horizontal: horizontalTile
                ) {
                    guard let peer = selectedPeer else { return }
                    pickerTargetPeer = peer
                    showFileImporter = true
                }

                sendTileButton(
                    systemImage: "photo.on.rectangle.angled",
                    label: viewport == .expanded ? "Photos & media" : "Photos",
                    description: "Camera & video",
                    background: SendriftColors.tonalSurface,
                    iconColor: SendriftColors.sage,
                    horizontal: horizontalTile
                ) {
                    guard let peer = selectedPeer else { return }
                    pickerTargetPeer = peer
                    showPhotosPicker = true
                }

                sendTileButton(
                    systemImage: "square.and.pencil",
                    label: "Quick note",
                    description: "Short message",
                    background: SendriftColors.tonalSurface,
                    iconColor: SendriftColors.inkPrimary,
                    horizontal: horizontalTile
                ) {
                    guard let peer = selectedPeer else { return }
                    composerTarget = IosComposerTarget(id: "\(peer.id)-note", peer: peer, mode: .note)
                }

                sendTileButton(
                    systemImage: "link",
                    label: "Share link",
                    description: "Paste a URL",
                    background: SendriftColors.tonalSurface,
                    iconColor: SendriftColors.inkPrimary,
                    horizontal: horizontalTile
                ) {
                    guard let peer = selectedPeer else { return }
                    composerTarget = IosComposerTarget(id: "\(peer.id)-link", peer: peer, mode: .link)
                }
            }
        }
        .padding(viewport == .expanded ? 20 : 16)
        .sendriftCard(cornerRadius: 20)
    }

    private func sendTileButton(
        systemImage: String,
        label: String,
        description: String,
        background: Color,
        iconColor: Color,
        labelColor: Color = SendriftColors.inkPrimary,
        descriptionColor: Color = SendriftColors.inkSecondary,
        horizontal: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button {
            SendriftHaptics.impact(.light)
            action()
        } label: {
            Group {
                if horizontal {
                    HStack(spacing: 12) {
                        Image(systemName: systemImage)
                            .font(.system(size: 19, weight: .medium))
                            .foregroundStyle(iconColor)
                            .accessibilityHidden(true)
                        Text(label)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(labelColor)
                            .lineLimit(1)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 14)
                    .frame(maxWidth: .infinity, minHeight: 54, alignment: .leading)
                } else {
                    VStack(alignment: .leading, spacing: 8) {
                        Image(systemName: systemImage)
                            .font(.system(size: 20, weight: .medium))
                            .foregroundStyle(iconColor)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(label)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(labelColor)
                                .lineLimit(1)
                            Text(description)
                                .font(.caption)
                                .foregroundStyle(descriptionColor)
                                .lineLimit(1)
                        }
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, minHeight: 86, alignment: .leading)
                }
            }
            .background(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(background)
            )
            .opacity(canSend ? 1.0 : 0.5)
        }
        .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.97))
        .disabled(!canSend)
    }

    private var emptyDiscoveryCard: some View {
        let title: String
        let subtitle: String
        switch onEnum(of: discoveryStatus) {
        case .permissionDenied(let denied):
            title = "Local network access is off"
            subtitle = denied.message
        case .error(let err):
            title = "Could not find devices"
            subtitle = err.message
        case .scanning, .idle:
            if isAutoDiscoveryPaused {
                title = "Discovery paused"
                subtitle = "Resume discovery to see available devices on your Wi-Fi."
            } else {
                title = "Waiting for nearby devices"
                subtitle = "Open Sendrift on another device connected to the same Wi-Fi."
            }
        }

        return VStack(spacing: 8) {
            if isErrorStatus {
                Image(systemName: "exclamationmark.triangle.fill")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(SendriftColors.onDangerContainer)
                    .accessibilityHidden(true)
            } else if !isAutoDiscoveryPaused && !reduceMotion {
                ProgressView()
                    .tint(SendriftColors.sage)
            }
            Text(title)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(isErrorStatus ? SendriftColors.onDangerContainer : SendriftColors.inkPrimary)
                .multilineTextAlignment(.center)
            Text(subtitle)
                .font(.caption)
                .foregroundStyle(isErrorStatus ? SendriftColors.onDangerContainer : SendriftColors.inkSecondary)
                .multilineTextAlignment(.center)
            if isAutoDiscoveryPaused || isErrorStatus {
                Button {
                    SendriftHaptics.impact(.light)
                    onAction(SendriftActionStartDiscovery.shared)
                } label: {
                    Text(isErrorStatus ? "Try again" : "Resume discovery")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .background(Capsule().fill(SendriftColors.tonalSurface))
                }
                .buttonStyle(SendriftTactileButtonStyle(pressedScale: 0.96))
                .padding(.top, 4)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(20)
        .sendriftCard(
            background: isErrorStatus ? SendriftColors.dangerContainer : SendriftColors.surface,
            borderColor: isErrorStatus ? SendriftColors.danger.opacity(0.35) : SendriftColors.border,
            cornerRadius: 20
        )
    }

    private func prepareMediaItems(_ picked: [PhotosPickerItem], for peer: PeerDevice) async {
        await MainActor.run { isPreparingMedia = true }
        defer { Task { @MainActor in isPreparingMedia = false } }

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
                if accessed { url.stopAccessingSecurityScopedResource() }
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

private struct TextComposerSheetView: View {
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
