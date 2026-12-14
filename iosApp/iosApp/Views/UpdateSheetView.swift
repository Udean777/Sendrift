import SwiftUI
import UIKit
import Shared

private enum IosUpdateCheckState {
    case checking
    case done(UpdateResult)
}

struct UpdateSheetView: View {
    var onClose: (() -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    @State private var checkAttempt: Int = 0
    @State private var checkState: IosUpdateCheckState = .checking
    @State private var copiedCommand: String? = nil

    private var installedVersion: String {
        let raw = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String
        let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return trimmed.isEmpty ? "unknown" : trimmed
    }

    private var statusBadge: (label: String, bg: Color, fg: Color) {
        switch checkState {
        case .checking:
            return ("Checking…", SendriftColors.tonalSurface, SendriftColors.inkSecondary)
        case .done(let result):
            switch onEnum(of: result) {
            case .upToDate:
                return ("Up to date", SendriftColors.sageContainer, SendriftColors.onSageContainer)
            case .available:
                return ("Update available", SendriftColors.terracottaContainer, SendriftColors.onTerracottaContainer)
            case .failed:
                return ("Check failed", SendriftColors.dangerContainer, SendriftColors.onDangerContainer)
            }
        }
    }

    private var latestVersionLabel: String {
        switch checkState {
        case .checking:
            return "Checking…"
        case .done(let result):
            switch onEnum(of: result) {
            case .upToDate(let upToDate):
                return "v\(upToDate.latestVersion)"
            case .available(let available):
                return "v\(available.latestVersion)"
            case .failed:
                return "—"
            }
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                CircleIconButtonView(
                    systemImage: "xmark",
                    accessibilityLabel: "Close",
                    size: 40
                ) {
                    if let onClose {
                        onClose()
                    } else {
                        dismiss()
                    }
                }
                Text("Check for updates")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .lineLimit(1)
                Spacer(minLength: 8)
                let badge = statusBadge
                StatusPillView(
                    label: badge.label,
                    background: badge.bg,
                    foreground: badge.fg
                )
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 16)

            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Installed")
                                .font(.caption)
                                .foregroundStyle(SendriftColors.inkSecondary)
                            Text(installedVersion == "unknown" ? "unknown" : "v\(installedVersion)")
                                .font(.subheadline.weight(.semibold).monospacedDigit())
                                .foregroundStyle(SendriftColors.inkPrimary)
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 2) {
                            Text("Latest release")
                                .font(.caption)
                                .foregroundStyle(SendriftColors.inkSecondary)
                            Text(latestVersionLabel)
                                .font(.subheadline.weight(.semibold).monospacedDigit())
                                .foregroundStyle(SendriftColors.inkPrimary)
                        }
                    }
                    .padding(14)
                    .background(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .fill(SendriftColors.tonalSurface)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(SendriftColors.border, lineWidth: 1)
                    )

                    switch checkState {
                    case .checking:
                        HStack(spacing: 12) {
                            ProgressView()
                                .tint(SendriftColors.terracotta)
                            Text("Checking GitHub Releases…")
                                .font(.subheadline)
                                .foregroundStyle(SendriftColors.inkSecondary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 18)

                    case .done(let result):
                        switch onEnum(of: result) {
                        case .upToDate:
                            Text("You are running the latest version of Sendrift.")
                                .font(.subheadline)
                                .foregroundStyle(SendriftColors.inkPrimary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(14)
                                .modifier(SendriftCardModifier())

                        case .failed(let failed):
                            VStack(alignment: .leading, spacing: 4) {
                                Text(failed.reason)
                                    .font(.subheadline)
                                    .foregroundStyle(SendriftColors.inkPrimary)
                                Text("Check your internet connection and try again.")
                                    .font(.caption)
                                    .foregroundStyle(SendriftColors.inkSecondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14)
                            .background(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .fill(SendriftColors.dangerContainer.opacity(0.45))
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .stroke(SendriftColors.border, lineWidth: 1)
                            )

                        case .available(let available):
                            let guide = UpdateGuide.shared.forPlatform(
                                platform: .ios,
                                latestVersion: available.latestVersion,
                                assetUrl: available.assetUrl
                            )

                            if !available.notes.isEmpty {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text("Release notes")
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(SendriftColors.inkPrimary)
                                    Text(available.notes)
                                        .font(.caption)
                                        .foregroundStyle(SendriftColors.inkSecondary)
                                        .lineLimit(6)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(14)
                                .modifier(SendriftCardModifier())
                            }

                            Text("How to update (build from source)")
                                .font(.headline)
                                .foregroundStyle(SendriftColors.inkPrimary)

                            ForEach(Array(guide.steps.enumerated()), id: \.offset) { index, step in
                                IosUpdateStepCard(
                                    index: index + 1,
                                    step: step,
                                    isCopied: copiedCommand == step.command && step.command != nil,
                                    onCopy: { command in
                                        UIPasteboard.general.string = command
                                        copiedCommand = command
                                    }
                                )
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 16)
            }

            Divider()
                .overlay(SendriftColors.border)

            HStack(spacing: 10) {
                Button {
                    if let url = URL(string: UpdateGuide.shared.FULL_GUIDE_URL) {
                        openURL(url)
                    }
                } label: {
                    Label("Full guide", systemImage: "arrow.up.right")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(Capsule().fill(SendriftColors.tonalSurface))
                        .foregroundStyle(SendriftColors.inkPrimary)
                }

                if case .done(let result) = checkState, case .available(let available) = onEnum(of: result) {
                    Button {
                        if let url = URL(string: available.releaseUrl) {
                            openURL(url)
                        }
                    } label: {
                        Label("Release page", systemImage: "arrow.up.right")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(Capsule().fill(SendriftColors.terracotta))
                            .foregroundStyle(SendriftColors.onTerracotta)
                    }
                } else {
                    Button {
                        checkAttempt += 1
                    } label: {
                        let isChecking: Bool = {
                            if case .checking = checkState { return true }
                            return false
                        }()
                        Label(isChecking ? "Checking…" : "Check again", systemImage: "arrow.clockwise")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(Capsule().fill(SendriftColors.terracotta))
                            .foregroundStyle(SendriftColors.onTerracotta)
                    }
                    .disabled({
                        if case .checking = checkState { return true }
                        return false
                    }())
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .background(SendriftColors.surface)
        }
        .background(SendriftColors.canvas.ignoresSafeArea())
        .task(id: checkAttempt) {
            checkState = .checking
            do {
                let result = try await SendriftIosContainer.shared.getUpdateChecker().check(
                    installedVersion: installedVersion,
                    platform: .ios
                )
                checkState = .done(result)
            } catch {
                if !Task.isCancelled {
                    checkState = .done(UpdateResultFailed(reason: error.localizedDescription))
                }
            }
        }
    }
}

private struct IosUpdateStepCard: View {
    let index: Int
    let step: UpdateStep
    let isCopied: Bool
    let onCopy: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Text("\(index)")
                    .font(.caption.weight(.semibold).monospacedDigit())
                    .foregroundStyle(SendriftColors.onTerracottaContainer)
                    .frame(width: 22, height: 22)
                    .background(Circle().fill(SendriftColors.terracottaContainer))
                Text(step.title)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(SendriftColors.inkPrimary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            if let command = step.command {
                HStack(spacing: 8) {
                    Text(command)
                        .font(.caption.monospaced())
                        .foregroundStyle(SendriftColors.inkPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Button {
                        onCopy(command)
                    } label: {
                        Image(systemName: isCopied ? "checkmark" : "doc.on.doc")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(SendriftColors.inkPrimary)
                            .frame(width: 32, height: 32)
                            .background(Circle().fill(SendriftColors.surface))
                    }
                    .accessibilityLabel("Copy command")
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(SendriftColors.tonalSurface)
                )
            }
        }
        .padding(12)
        .modifier(SendriftCardModifier())
    }
}
