import SwiftUI
import UniformTypeIdentifiers
import Shared

struct NearbyDevicesView: View {
    let peers: [PeerDevice]
    let discoveryStatus: DiscoveryStatus
    let isDiscovering: Bool
    let isAutoDiscoveryPaused: Bool
    let isTransferActive: Bool
    let onAction: (SendriftAction) -> Void

    @State private var pickerTargetPeer: PeerDevice?
    @State private var showFileImporter = false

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
                pickerTargetPeer = peer
                showFileImporter = true
            } label: {
                Label("Choose Files & Send", systemImage: "arrow.up.right")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .foregroundStyle(isTransferActive ? SendriftColors.inkSecondary : SendriftColors.onCobaltBlue)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(isTransferActive ? SendriftColors.tonalSurface : SendriftColors.cobaltBlue)
                    )
            }
            .disabled(isTransferActive)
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
                localUri: url.absoluteString
            )
        }
    }
}
