import AVFoundation
import CoreImage.CIFilterBuiltins
import SwiftUI
import UIKit

struct QrInviteImage: View {
    let text: String
    private static let context = CIContext()

    var body: some View {
        if let image = generateQRCode(from: text) {
            Image(uiImage: image)
                .interpolation(.none)
                .resizable()
                .scaledToFit()
                .frame(width: 160, height: 160)
                .padding(8)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .accessibilityLabel("Room invitation QR code")
        }
    }

    private func generateQRCode(from string: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(string.utf8)
        filter.correctionLevel = "M"
        guard let outputImage = filter.outputImage,
              let cgImage = Self.context.createCGImage(outputImage, from: outputImage.extent)
        else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

struct QrScannerSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    let onScan: (String) -> Void
    @State private var permission: AVAuthorizationStatus?
    @State private var unavailableMessage: String?

    var body: some View {
        NavigationStack {
            Group {
                if permission == .denied || permission == .restricted {
                    VStack(spacing: 14) {
                        Text("Camera access is off. Allow access in Settings or join using a code.")
                            .multilineTextAlignment(.center)
                        if permission == .denied, let url = URL(string: UIApplication.openSettingsURLString) {
                            Button("Open Settings") { openURL(url) }
                        }
                    }
                    .padding()
                } else if let unavailableMessage {
                    Text(unavailableMessage)
                        .multilineTextAlignment(.center)
                        .padding()
                } else if permission == .authorized {
                    QrCameraRepresentable(
                        onScan: onScan,
                        onUnavailable: { unavailableMessage = $0 }
                    )
                } else {
                    ProgressView()
                }
            }
            .navigationTitle("Scan QR invitation")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active && permission == .denied {
                    permission = AVCaptureDevice.authorizationStatus(for: .video)
                }
            }
            .task {
                let status = AVCaptureDevice.authorizationStatus(for: .video)
                if status == .denied || status == .restricted {
                    permission = status
                } else if AVCaptureDevice.default(for: .video) == nil {
                    unavailableMessage = "Camera unavailable. Join using an invitation link or room code."
                } else if status == .notDetermined {
                    permission = await AVCaptureDevice.requestAccess(for: .video) ? .authorized : .denied
                } else {
                    permission = status
                }
            }
        }
    }
}

private struct QrCameraRepresentable: UIViewControllerRepresentable {
    let onScan: (String) -> Void
    let onUnavailable: (String) -> Void

    func makeUIViewController(context: Context) -> QrScannerViewController {
        let controller = QrScannerViewController()
        controller.onScan = onScan
        controller.onUnavailable = onUnavailable
        return controller
    }

    func updateUIViewController(_ uiViewController: QrScannerViewController, context: Context) {}
}

private final class QrScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onScan: ((String) -> Void)?
    var onUnavailable: ((String) -> Void)?
    private var captureSession: AVCaptureSession?
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var didScan = false
    private let captureQueue = DispatchQueue(label: "id.sendrift.qr-camera")

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        guard let videoDevice = AVCaptureDevice.default(for: .video),
              let videoInput = try? AVCaptureDeviceInput(device: videoDevice)
        else {
            onUnavailable?("Camera access is unavailable on this device.")
            return
        }
        let session = AVCaptureSession()
        guard session.canAddInput(videoInput) else {
            onUnavailable?("Unable to start camera preview.")
            return
        }
        session.addInput(videoInput)
        let metadataOutput = AVCaptureMetadataOutput()
        guard session.canAddOutput(metadataOutput) else {
            onUnavailable?("QR scanning is unavailable.")
            return
        }
        session.addOutput(metadataOutput)
        metadataOutput.setMetadataObjectsDelegate(self, queue: .main)
        metadataOutput.metadataObjectTypes = [.qr]

        let preview = AVCaptureVideoPreviewLayer(session: session)
        preview.videoGravity = .resizeAspectFill
        preview.frame = view.bounds
        view.layer.addSublayer(preview)
        self.previewLayer = preview
        self.captureSession = session
        captureQueue.async {
            session.startRunning()
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if let session = captureSession { captureQueue.async { session.stopRunning() } }
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard !didScan,
              let object = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let value = object.stringValue?.trimmingCharacters(in: .whitespacesAndNewlines),
              !value.isEmpty
        else { return }
        didScan = true
        if let session = captureSession { captureQueue.async { session.stopRunning() } }
        onScan?(value)
    }
}
