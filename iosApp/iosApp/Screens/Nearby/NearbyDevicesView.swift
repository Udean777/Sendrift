import SwiftUI
import Shared

enum ShareMode: String, CaseIterable {
    case files = "Send files"
    case text = "Text or link"
    case receive = "Receive"
}

struct NearbyDevicesView: View {
    let state: SendriftUiState
    let isTransferActive: Bool
    let endNotice: TransferEndNotice?
    var allowsSideBySide = false
    var horizontalPadding: CGFloat = SendriftMetrics.compactInset
    let onOpenTransfers: () -> Void
    let onAction: (SendriftAction) -> Void

    @Environment(WorkspacePresentation.self) private var workspace
    @State private var isDropTarget = false

    private var canReview: Bool {
        !workspace.draft.isEmpty && !workspace.isPreparingDraft && !isTransferActive && !state.isAutoDiscoveryPaused
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 0) {
                    modePicker.padding(12)
                    Divider().overlay(SendriftColors.border)

                    if allowsSideBySide {
                        ViewThatFits(in: .horizontal) {
                            HStack(alignment: .top, spacing: 0) {
                                draftPanel.frame(minWidth: 310, maxWidth: .infinity)
                                recipientPanel.frame(minWidth: 250, idealWidth: 285, maxWidth: 340)
                            }
                            stackedPanels
                        }
                    } else {
                        stackedPanels
                    }
                }
                .sendriftCard()
                TransferStripView(state: state.transferState, notice: endNotice, onOpen: onOpenTransfers)
            }
            .frame(maxWidth: 1100)
            .padding(.horizontal, horizontalPadding)
            .padding(.top, 8)
            .padding(.bottom, 20)
            .frame(maxWidth: .infinity, alignment: .top)
        }
    }

    private var stackedPanels: some View {
        VStack(alignment: .leading, spacing: 0) {
            draftPanel
            Divider().overlay(SendriftColors.border)
            recipientPanel
        }
    }

    private var modePicker: some View {
        HStack(spacing: 4) {
            ForEach(ShareMode.allCases, id: \.self) { mode in
                let selected = workspace.shareMode == mode
                Button {
                    workspace.shareMode = mode
                } label: {
                    Text(mode.rawValue)
                        .font(SendriftTypography.navigation)
                        .lineLimit(1)
                        .minimumScaleFactor(0.78)
                        .frame(maxWidth: .infinity, minHeight: SendriftMetrics.minimumControlSize)
                        .foregroundStyle(selected ? SendriftColors.onInverseSurface : SendriftColors.inkPrimary)
                        .background(selected ? SendriftColors.inverseSurface : .clear, in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: !selected))
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }
    }

    private var draftPanel: some View {
        VStack(alignment: .leading, spacing: 12) {
            switch workspace.shareMode {
            case .files:
                fileDropZone
            case .text:
                VStack(alignment: .leading, spacing: 12) {
                    Text("What are you sharing?")
                        .font(.headline)
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 8) { composerButtons }
                        VStack(alignment: .leading, spacing: 8) { composerButtons }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .sendriftCard(background: SendriftColors.tonalSurface)
            case .receive:
                VStack(spacing: 10) {
                    Image(systemName: "tray.and.arrow.down.fill")
                        .font(.system(size: 34))
                        .foregroundStyle(SendriftColors.primary)
                        .accessibilityHidden(true)
                    Text(state.isAutoDiscoveryPaused ? "Discovery paused" : "Ready to receive")
                        .font(.headline)
                    Text("Choose this device on the sender’s screen. Review the request here before accepting.")
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(20)
                .sendriftCard(background: SendriftColors.tonalSurface)
            }

            if !workspace.draft.isEmpty && workspace.shareMode != .receive {
                draftList
            }
        }
        .foregroundStyle(SendriftColors.inkPrimary)
        .padding(16)
    }

    private var fileDropZone: some View {
        VStack(spacing: 12) {
            Image("DraftFolder")
                .resizable()
                .scaledToFit()
                .frame(width: 110, height: 84)
                .accessibilityHidden(true)
            Text(workspace.isPreparingDraft ? "Preparing items…" : workspace.draft.isEmpty ? "Drop files here" : "\(workspace.draft.count) selected")
                .font(.headline)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { fileButtons }
                VStack(spacing: 8) { fileButtons }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 8)
        .padding(.vertical, 20)
        .background(isDropTarget ? SendriftColors.primaryContainer : SendriftColors.tonalSurface, in: RoundedRectangle(cornerRadius: 16))
        .overlay {
            RoundedRectangle(cornerRadius: 16)
                .strokeBorder(isDropTarget ? SendriftColors.primary : SendriftColors.outline, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
                .allowsHitTesting(false)
        }
        .dropDestination(for: DraftDrop.self, action: { drops, _ in
            let files = drops.flatMap(\.files)
            guard !workspace.isPreparingDraft else {
                files.forEach { DraftFile.discard($0.url) }
                return false
            }
            guard !files.isEmpty else {
                workspace.localNoticeMessage = "No files could be added from the drop."
                return false
            }
            workspace.draft.append(contentsOf: files.map { $0.transferItem(kind: .file) })
            return true
        }, isTargeted: { isDropTarget = $0 && !workspace.isPreparingDraft })
    }

    @ViewBuilder private var fileButtons: some View {
        draftButton("Choose files", primary: true) {
            workspace.pickingFolders = false
            workspace.showFileImporter = true
        }
        draftButton("Add folder") {
            workspace.pickingFolders = true
            workspace.showFileImporter = true
        }
        draftButton("Photos") { workspace.showPhotosPicker = true }
    }

    @ViewBuilder private var composerButtons: some View {
        draftButton("Quick note", primary: true) { workspace.composerMode = .note }
        draftButton("Share link") { workspace.composerMode = .link }
    }

    private func draftButton(_ title: String, primary: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(SendriftTypography.caption.weight(.semibold))
                .padding(.horizontal, 12)
                .frame(minHeight: SendriftMetrics.minimumControlSize)
                .foregroundStyle(primary ? SendriftColors.onPrimary : SendriftColors.inkPrimary)
                .background(primary ? SendriftColors.primary : SendriftColors.surface, in: Capsule())
                .overlay {
                    if !primary {
                        Capsule().strokeBorder(SendriftColors.outline).allowsHitTesting(false)
                    }
                }
        }
        .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: true))
        .disabled(workspace.isPreparingDraft)
    }

    private var draftList: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                let count = workspace.draft.count
                let total = workspace.draft.reduce(Int64(0)) { $0 + $1.sizeBytes }
                Text("\(count) \(count == 1 ? "item" : "items") · \(formatBytes(total))")
                    .font(SendriftTypography.caption.weight(.semibold))
                Spacer()
                Button("Clear draft", role: .destructive) {
                    workspace.removeDraftItems(workspace.draft)
                }
                .font(SendriftTypography.caption.weight(.semibold))
                .foregroundStyle(SendriftColors.danger)
                .frame(minHeight: SendriftMetrics.minimumControlSize)
                .disabled(workspace.isPreparingDraft)
            }
            LazyVStack(spacing: 6) {
                ForEach(workspace.draft, id: \.id) { item in
                    let title = item.relativePath ?? item.fileName
                    HStack(spacing: 10) {
                        Image(systemName: draftIcon(item.kind))
                            .foregroundStyle(SendriftColors.primary)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(title).lineLimit(1).truncationMode(.middle)
                            Text(formatBytes(item.sizeBytes))
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }
                        .font(SendriftTypography.caption)
                        Spacer()
                        CircleIconButtonView(
                            systemImage: "xmark",
                            accessibilityLabel: "Remove \(title)",
                            disabled: workspace.isPreparingDraft
                        ) {
                            workspace.removeDraftItems([item])
                        }
                    }
                    .padding(.leading, 10)
                    .padding(.trailing, 4)
                    .padding(.vertical, 4)
                    .sendriftCard(background: SendriftColors.tonalSurface, cornerRadius: 12)
                }
            }
        }
    }

    private func draftIcon(_ kind: TransferItemKind) -> String {
        switch kind {
        case .file: "doc"
        case .media: "photo"
        case .text: "text.alignleft"
        case .link: "link"
        }
    }

    private var recipientPanel: some View {
        let receiving = workspace.shareMode == .receive
        return VStack(alignment: .leading, spacing: 10) {
            Text(receiving ? "Nearby devices" : "Choose a recipient")
                .font(.headline)
                .foregroundStyle(SendriftColors.inkPrimary)
                .accessibilityAddTraits(.isHeader)

            HStack {
                Button {
                    onAction(state.isDiscovering
                        ? SendriftActionStopDiscovery.shared
                        : SendriftActionStartDiscovery.shared)
                } label: {
                    StatusPillView(
                        label: discoveryTitle,
                        background: state.isDiscovering && !state.isAutoDiscoveryPaused && !state.discoveredPeers.isEmpty
                            ? SendriftColors.secondaryContainer : SendriftColors.amberContainer,
                        foreground: state.isDiscovering && !state.isAutoDiscoveryPaused && !state.discoveredPeers.isEmpty
                            ? SendriftColors.onSecondaryContainer : SendriftColors.onAmberContainer,
                        systemImage: state.isDiscovering ? "pause.fill" : "play.fill"
                    )
                    .frame(minHeight: SendriftMetrics.minimumControlSize)
                    .contentShape(Rectangle())
                }
                .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: true))
                .accessibilityHint(state.isDiscovering ? "Pauses discovery" : "Resumes discovery")
                Spacer(minLength: 2)
                CircleIconButtonView(systemImage: "arrow.clockwise", accessibilityLabel: "Refresh nearby devices") {
                    onAction(SendriftActionRefreshDiscovery.shared)
                }
            }

            if let detail = discoveryDetail {
                Text(detail)
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
            }

            if !state.isAutoDiscoveryPaused && !state.discoveredPeers.isEmpty {
                if !receiving && workspace.draft.isEmpty {
                    Text("Add content first, then select a device.")
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                LazyVStack(spacing: 8) {
                    ForEach(state.discoveredPeers, id: \.id) { peer in
                        RecipientCard(
                            peer: peer,
                            receiving: receiving,
                            ready: !receiving && canReview,
                            selected: !receiving && workspace.selectedPeerId == peer.id,
                            busy: isTransferActive || workspace.isPreparingDraft
                        ) {
                            workspace.selectedPeerId = peer.id
                            onAction(SendriftActionPrepareSendFiles(peer: peer, items: workspace.draft))
                        }
                    }
                }
            }
            if state.relayConnectionStatus != .unavailable {
                draftButton(state.relayRoomCode == nil ? "Create or join a room" : "Room settings") {
                    workspace.openSettings(.connection)
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var discoveryTitle: String {
        if state.isAutoDiscoveryPaused { return "Discovery paused" }
        switch onEnum(of: state.discoveryStatus) {
        case .permissionDenied: return "Local network access is off"
        case .error: return state.discoveredPeers.isEmpty ? "Connection issue" : "Devices available"
        case .scanning, .idle:
            if !state.discoveredPeers.isEmpty { return "Connected · \(state.discoveredPeers.count) nearby" }
            return state.isDiscovering ? "Searching for devices" : "No devices found"
        }
    }

    private var discoveryDetail: String? {
        if state.isAutoDiscoveryPaused { return "Resume discovery to find other devices." }
        switch onEnum(of: state.discoveryStatus) {
        case .permissionDenied(let denied): return denied.message
        case .error(let error): return error.message
        case .scanning, .idle:
            return state.discoveredPeers.isEmpty ? "Open Sendrift on another device connected to the same Wi-Fi." : nil
        }
    }


}

private struct RecipientCard: View {
    let peer: PeerDevice
    let receiving: Bool
    let ready: Bool
    let selected: Bool
    let busy: Bool
    let onReview: () -> Void

    @State private var hovering = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Group {
            if receiving {
                label
            } else {
                Button(action: onReview) {
                    label
                }
                .buttonStyle(SendriftTactileButtonStyle())
                .disabled(!ready)
                .accessibilityAddTraits(selected ? .isSelected : [])
                .accessibilityHint(ready ? "Opens transfer review" : "")
                .onHover { hovering = $0 }
            }
        }
    }

    private var label: some View {
        let shape = RoundedRectangle(cornerRadius: 12)
        return HStack(spacing: 10) {
            Image(systemName: deviceSymbolName(for: peer.os))
                .foregroundStyle(ready || selected ? SendriftColors.onPrimaryContainer : SendriftColors.inkSecondary)
                .frame(width: 34, height: 34)
                .background(ready || selected ? SendriftColors.primaryContainer : SendriftColors.insetHigh, in: RoundedRectangle(cornerRadius: 8))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(peer.name)
                    .font(SendriftTypography.navigation)
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .lineLimit(1)
                Text("\(displayOSName(peer.os)) · \(peer.host.hasPrefix("ws-peer:") ? "Relay" : "LAN")")
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
            }
            Spacer(minLength: 2)
            if !receiving {
                if ready {
                    Label(selected ? "Selected" : "Review", systemImage: selected ? "checkmark" : "arrow.right")
                        .labelStyle(.titleAndIcon)
                        .font(SendriftTypography.caption.weight(.semibold))
                        .foregroundStyle(SendriftColors.onPrimary)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 6)
                        .background(SendriftColors.primary, in: Capsule())
                } else {
                    Text(busy ? "Busy" : "Add items")
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
            }
        }
        .padding(9)
        .frame(minHeight: 54)
        .background(background, in: shape)
        .overlay {
            shape.strokeBorder(
                ready || selected ? SendriftColors.primary : SendriftColors.border,
                style: StrokeStyle(lineWidth: 1, dash: ready || selected || receiving ? [] : [4, 3])
            ).allowsHitTesting(false)
        }
        .contentShape(shape)
        .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: 0.14), value: hovering && ready)
        .animation(SendriftMotion.smoothEase(reduceMotion: reduceMotion, duration: 0.14), value: selected)
    }

    private var background: Color {
        if selected || (ready && hovering) { return SendriftColors.primaryContainer }
        return ready ? SendriftColors.surface : SendriftColors.tonalSurface
    }
}
