import CoreTransferable
import Foundation
import UniformTypeIdentifiers
import Shared

struct DraftFile: Sendable {
    let id: String
    let url: URL
    let name: String
    let size: Int64
    let mimeType: String
    let relativePath: String?

    func transferItem(kind: TransferItemKind) -> TransferItem {
        TransferItem(
            id: id,
            fileName: name,
            mimeType: mimeType,
            sizeBytes: size,
            bytesTransferred: 0,
            localUri: url.absoluteString,
            kind: kind,
            textContent: nil,
            relativePath: relativePath
        )
    }

    private static let metadata: Set<URLResourceKey> = [
        .isDirectoryKey, .isRegularFileKey, .isSymbolicLinkKey, .fileSizeKey, .contentTypeKey
    ]

    private static var cache: URL {
        URL.cachesDirectory.appending(path: "SendriftOutgoing", directoryHint: .isDirectory)
    }

    static func importSource(_ source: URL) throws -> [DraftFile] {
        guard source.isFileURL else { throw CocoaError(.fileReadUnsupportedScheme) }
        let scoped = source.startAccessingSecurityScopedResource()
        defer { if scoped { source.stopAccessingSecurityScopedResource() } }

        var coordinationError: NSError?
        var result: Result<[DraftFile], Error>?
        NSFileCoordinator().coordinate(readingItemAt: source, options: [.withoutChanges], error: &coordinationError) { url in
            result = Result { try stageSource(url) }
        }
        if let coordinationError { throw coordinationError }
        guard let result else { throw CocoaError(.fileReadUnknown) }
        return try result.get()
    }

    private static func stageSource(_ source: URL) throws -> [DraftFile] {
        let values = try source.resourceValues(forKeys: metadata)
        if values.isSymbolicLink == true { return [] }
        if values.isRegularFile == true { return [try stage(source)] }
        guard values.isDirectory == true else { return [] }

        let root = source.resolvingSymlinksInPath()
        let rootComponents = root.pathComponents
        var enumerationError: Error?
        guard let entries = FileManager.default.enumerator(
            at: root,
            includingPropertiesForKeys: Array(metadata),
            options: [.skipsHiddenFiles],
            errorHandler: { _, error in
                enumerationError = error
                return false
            }
        ) else { throw CocoaError(.fileReadUnknown) }

        var staged: [DraftFile] = []
        do {
            for case let entry as URL in entries {
                let properties = try entry.resourceValues(forKeys: metadata)
                guard properties.isSymbolicLink != true, properties.isRegularFile == true else { continue }
                let components = entry.resolvingSymlinksInPath().pathComponents
                guard components.starts(with: rootComponents) else { throw CocoaError(.fileReadInvalidFileName) }
                let relativePath = ([source.lastPathComponent] + components.dropFirst(rootComponents.count)).joined(separator: "/")
                staged.append(try stage(entry, relativePath: relativePath))
            }
            if let enumerationError { throw enumerationError }
            return staged.sorted { ($0.relativePath ?? $0.name) < ($1.relativePath ?? $1.name) }
        } catch {
            staged.forEach { discard($0.url) }
            throw error
        }
    }

    static func stage(_ source: URL, relativePath: String? = nil) throws -> DraftFile {
        let id = UUID().uuidString
        let directory = cache.appending(path: id, directoryHint: .isDirectory)
        let destination = directory.appending(path: source.lastPathComponent)
        let manager = FileManager.default
        let values = try source.resourceValues(forKeys: metadata)
        do {
            try manager.createDirectory(at: directory, withIntermediateDirectories: true)
            try manager.copyItem(at: source, to: destination)
            return DraftFile(
                id: id,
                url: destination,
                name: source.lastPathComponent,
                size: Int64(try destination.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0),
                mimeType: values.contentType?.preferredMIMEType ?? "application/octet-stream",
                relativePath: relativePath
            )
        } catch {
            try? manager.removeItem(at: directory)
            throw error
        }
    }

    static func discard(_ url: URL) {
        let directory = url.deletingLastPathComponent().standardizedFileURL
        guard directory.deletingLastPathComponent().path == cache.standardizedFileURL.path else { return }
        try? FileManager.default.removeItem(at: directory)
    }
}

struct DraftPhoto: Transferable {
    let file: DraftFile

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(importedContentType: .image) { received in
            Self(file: try DraftFile.stage(received.file))
        }
        FileRepresentation(importedContentType: .movie) { received in
            Self(file: try DraftFile.stage(received.file))
        }
    }
}

struct DraftDrop: Transferable {
    let files: [DraftFile]

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(importedContentType: .folder, shouldAttemptToOpenInPlace: true) { received in
            Self(files: try DraftFile.importSource(received.file))
        }
        FileRepresentation(importedContentType: .data, shouldAttemptToOpenInPlace: true) { received in
            Self(files: try DraftFile.importSource(received.file))
        }
        ProxyRepresentation(importing: { (url: URL) in
            Self(files: try DraftFile.importSource(url))
        })
    }
}
