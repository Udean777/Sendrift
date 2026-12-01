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

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Local Network Discovery")
                                .font(.headline)
                            Text(discoverySubtitle)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button("Refresh") {
                            onAction(SendriftActionRefreshDiscovery.shared)
                        }
                        .buttonStyle(.borderless)
                        Button(isDiscovering ? "Pause" : "Resume") {
                            if isDiscovering {
                                onAction(SendriftActionStopDiscovery.shared)
                            } else {
                                onAction(SendriftActionStartDiscovery.shared)
                            }
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    if isDiscovering {
                        ProgressView()
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }

                if peers.isEmpty {
                    Section {
                        ContentUnavailableView(
                            isDiscovering ? "Looking for nearby peers..." : "No nearby devices yet",
                            systemImage: "wifi",
                            description: Text(
                                isDiscovering
                                    ? "This device is visible to nearby Sendrift peers on your local network."
                                    : "Tap Resume to scan Sendrift devices on your local network."
                            )
                        )
                    }
                } else {
                    Section("Nearby Peers") {
                        ForEach(peers, id: \.id) { peer in
                            VStack(alignment: .leading, spacing: 10) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(peer.name)
                                            .font(.headline)
                                        Text("\(peer.host):\(peer.port)")
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    Text(displayOSName(peer.os))
                                        .font(.caption2.weight(.semibold))
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 4)
                                        .background(.secondary.opacity(0.15), in: Capsule())
                                    if peer.isTrusted {
                                        Text("Trusted")
                                            .font(.caption2.weight(.semibold))
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 4)
                                            .background(.teal.opacity(0.18), in: Capsule())
                                            .foregroundStyle(.teal)
                                    }
                                }

                                Button("Choose Files & Send") {
                                    pickerTargetPeer = peer
                                    showFileImporter = true
                                }
                                .buttonStyle(.borderedProminent)
                                .disabled(isTransferActive)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
            }
            .navigationTitle("Nearby Devices")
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
