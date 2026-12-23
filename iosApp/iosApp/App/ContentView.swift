import PhotosUI
import Shared
import SwiftUI
import UIKit

@MainActor
@Observable
final class IosHostCoordinator: IosHostDelegate {
    var pickingFolders = false
    var showFileImporter = false
    var showPhotosPicker = false
    var selectedPhotoItems: [PhotosPickerItem] = []
    var showQrScanner = false

    private var pendingFileCompletion: (([TransferItem]) -> Void)?
    private var pendingQrScanned: ((String) -> Void)?
    private var pendingQrDismiss: (() -> Void)?

    func requestPickFiles(onResult: @escaping ([TransferItem]) -> Void) {
        completePendingFiles([])
        pendingFileCompletion = onResult
        pickingFolders = false
        showFileImporter = true
    }

    func requestPickMedia(onResult: @escaping ([TransferItem]) -> Void) {
        completePendingFiles([])
        pendingFileCompletion = onResult
        showPhotosPicker = true
    }

    func requestPickFolder(onResult: @escaping ([TransferItem]) -> Void) {
        completePendingFiles([])
        pendingFileCompletion = onResult
        pickingFolders = true
        showFileImporter = true
    }

    func requestQrScanner(
        onScanned: @escaping (String) -> Void,
        onDismiss: @escaping () -> Void
    ) {
        pendingQrScanned = onScanned
        pendingQrDismiss = onDismiss
        showQrScanner = true
    }

    func saveDeviceName(name: String) {
        UserDefaults.standard.set(name, forKey: "sendrift.deviceName")
    }

    func handleFileImportResult(_ result: Result<[URL], Error>) {
        guard let completion = pendingFileCompletion else { return }
        pendingFileCompletion = nil
        switch result {
        case .success(let urls):
            guard !urls.isEmpty else {
                completion([])
                return
            }
            Task {
                let imported = await Task.detached(priority: .userInitiated) {
                    urls.flatMap { url in (try? DraftFile.importSource(url)) ?? [] }
                        .map { $0.transferItem(kind: .file) }
                }.value
                completion(imported)
            }
        case .failure:
            completion([])
        }
    }

    func handlePhotosChanged(_ photos: [PhotosPickerItem]) {
        guard let completion = pendingFileCompletion else { return }
        pendingFileCompletion = nil
        guard !photos.isEmpty else {
            completion([])
            return
        }
        Task {
            var imported: [TransferItem] = []
            for photo in photos {
                if let loaded = try? await photo.loadTransferable(type: DraftPhoto.self) {
                    imported.append(loaded.file.transferItem(kind: .media))
                }
            }
            completion(imported)
        }
    }

    func cancelPendingFilesIfDismissed() {
        completePendingFiles([])
    }

    func handleQrScanned(_ value: String) {
        let onScanned = pendingQrScanned
        pendingQrScanned = nil
        pendingQrDismiss = nil
        showQrScanner = false
        onScanned?(value)
    }

    func handleQrDismissed() {
        let onDismiss = pendingQrDismiss
        pendingQrScanned = nil
        pendingQrDismiss = nil
        showQrScanner = false
        onDismiss?()
    }

    private func completePendingFiles(_ items: [TransferItem]) {
        if let completion = pendingFileCompletion {
            pendingFileCompletion = nil
            completion(items)
        }
    }
}

struct ContentView: View {
    let dispatch: (SendriftAction) -> Void
    @State private var coordinator = IosHostCoordinator()

    private var appVersion: String {
        (Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .nonEmpty ?? "1.0.0"
    }

    private var initialDeviceName: String {
        if let saved = UserDefaults.standard.string(forKey: "sendrift.deviceName"), !saved.isEmpty {
            return saved
        }
        return UIDevice.current.name.isEmpty ? "iOS Device" : UIDevice.current.name
    }

    var body: some View {
        ComposeHostView(
            store: SendriftIosContainer.shared.getTransferStore(),
            updateChecker: SendriftIosContainer.shared.getUpdateChecker(),
            appVersion: appVersion,
            initialDeviceName: initialDeviceName,
            coordinator: coordinator,
            dispatch: dispatch
        )
        .ignoresSafeArea(.all)
        .fileImporter(
            isPresented: $coordinator.showFileImporter,
            allowedContentTypes: coordinator.pickingFolders ? [.folder] : [.item],
            allowsMultipleSelection: true
        ) { result in
            coordinator.handleFileImportResult(result)
        }
        .onChange(of: coordinator.showFileImporter) { _, presented in
            if !presented {
                coordinator.cancelPendingFilesIfDismissed()
            }
        }
        .photosPicker(
            isPresented: $coordinator.showPhotosPicker,
            selection: $coordinator.selectedPhotoItems,
            maxSelectionCount: 20,
            matching: .any(of: [.images, .videos])
        )
        .onChange(of: coordinator.selectedPhotoItems) { _, photos in
            guard !photos.isEmpty else { return }
            coordinator.selectedPhotoItems = []
            coordinator.handlePhotosChanged(photos)
        }
        .onChange(of: coordinator.showPhotosPicker) { _, presented in
            if !presented && coordinator.selectedPhotoItems.isEmpty {
                coordinator.cancelPendingFilesIfDismissed()
            }
        }
        .sheet(isPresented: $coordinator.showQrScanner, onDismiss: {
            coordinator.handleQrDismissed()
        }) {
            QrScannerSheet { scanned in
                coordinator.handleQrScanned(scanned)
            }
        }
        .onOpenURL { url in
            guard url.scheme?.lowercased() == "sendrift", url.host?.lowercased() == "join" else { return }
            dispatch(SendriftActionSetRelayRoom(code: url.absoluteString))
        }
    }
}

private struct ComposeHostView: UIViewControllerRepresentable {
    let store: SendriftTransferStore
    let updateChecker: UpdateChecker
    let appVersion: String
    let initialDeviceName: String
    let coordinator: IosHostCoordinator
    let dispatch: (SendriftAction) -> Void

    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.makeSendriftViewController(
            store: store,
            updateChecker: updateChecker,
            appVersion: appVersion,
            initialDeviceName: initialDeviceName,
            delegate: coordinator,
            onAction: dispatch
        )
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

private extension String {
    var nonEmpty: String? { isEmpty ? nil : self }
}
