import SwiftUI
import UIKit
import Shared

enum SettingsTab: String, CaseIterable {
    case connection = "Connection"
    case device = "Device"
}

struct SettingsView: View {
    let state: SendriftUiState
    let deviceName: String
    let effectiveDark: Bool
    let busy: Bool
    let onClose: () -> Void
    let onSaveName: (String) -> Void
    let onToggleAppearance: () -> Void
    let onCheckUpdates: () -> Void
    let dispatch: (SendriftAction) -> Void
    let onJoin: (String) -> Void

    @Bindable var workspace: WorkspacePresentation
    @State private var editingName = ""
    @State private var feedback: String?

    private var inRoom: Bool { state.relayRoomCode != nil }
    private var relayAvailable: Bool { state.relayConnectionStatus != .unavailable }
    private var canCreatePrivate: Bool { state.privateRelayEnabled && RoomInvitation.supportsPrivateRelay }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text(workspace.settingsTab == .device ? "Device settings" : "Connection")
                        .font(SendriftTypography.brand)
                        .accessibilityAddTraits(.isHeader)
                    Text(inRoom ? (state.relayRoomCode == "Private" ? "Private room" : "Code room") : "Local network")
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
                Spacer()
                CircleIconButtonView(systemImage: "xmark", accessibilityLabel: "Close settings", action: onClose)
            }
            .padding(16)
            .padding(.bottom, 2)

            if let feedback {
                Text(feedback)
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 8)
                    .accessibilityAddTraits(.updatesFrequently)
            }
            ViewThatFits(in: .vertical) {
                settingsContent.fixedSize(horizontal: false, vertical: true)
                ScrollView {
                    settingsContent
                }
                .scrollBounceBehavior(.basedOnSize)
                .scrollDismissesKeyboard(.interactively)
            }
        }
        .foregroundStyle(SendriftColors.inkPrimary)
        .onAppear { editingName = deviceName }
        .onChange(of: workspace.settingsTab) { _, _ in feedback = nil }
        .task(id: feedback) {
            guard let current = feedback else { return }
            try? await Task.sleep(for: .seconds(4))
            if !Task.isCancelled && current == feedback { feedback = nil }
        }
    }

    private var settingsContent: some View {
        VStack(alignment: .leading, spacing: 16) {
            Picker("Settings section", selection: $workspace.settingsTab) {
                ForEach(SettingsTab.allCases, id: \.self) { tab in
                    Text(tab.rawValue).tag(tab)
                }
            }
            .pickerStyle(.segmented)
            if workspace.settingsTab == .device {
                devicePanel
            } else if workspace.showJoinForm {
                joinPanel
            } else {
                connectionPanel
            }
        }
        .padding(.horizontal, 16)
        .padding(.bottom, 20)
    }

    private var devicePanel: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 8) {
                Text("Device name").font(SendriftTypography.navigation)
                Text("Shown to nearby devices when discovering or sending.")
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
                HStack(spacing: 8) {
                    input("Device name", text: $editingName)
                        .onChange(of: editingName) { _, value in
                            if value.count > 48 { editingName = String(value.prefix(48)) }
                        }
                        .onSubmit(saveName)
                    pill("Save", primary: true, disabled: editNameTrimmed.isEmpty || editNameTrimmed == deviceName, action: saveName)
                }
            }
            Divider()
            preference("Appearance", detail: effectiveDark ? "Dark theme" : "Light theme") {
                pill(effectiveDark ? "Light" : "Dark", action: onToggleAppearance)
            }
            Divider()
            preference("App updates", detail: "Check for a new iOS release") {
                pill("Check", action: onCheckUpdates)
            }
        }
    }

    private var editNameTrimmed: String {
        editingName.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func saveName() {
        guard !editNameTrimmed.isEmpty, editNameTrimmed != deviceName else { return }
        onSaveName(editNameTrimmed)
        editingName = editNameTrimmed
        announce("Device name saved. Nearby devices see it after you reopen Sendrift.")
    }

    private func preference<Control: View>(_ title: String, detail: String, @ViewBuilder control: () -> Control) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(SendriftTypography.navigation)
                Text(detail).font(SendriftTypography.caption).foregroundStyle(SendriftColors.inkSecondary)
            }
            Spacer()
            control()
        }
    }

    private var connectionPanel: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 8) {
                StatusPillView(
                    label: inRoom ? (state.relayRoomCode == "Private" ? "Private room" : "Code room") : "Local network",
                    background: inRoom ? SendriftColors.primaryContainer : SendriftColors.secondaryContainer,
                    foreground: inRoom ? SendriftColors.onPrimaryContainer : SendriftColors.onSecondaryContainer,
                    showDot: true
                )
                Text(state.relayStatusText ?? "Nearby devices on the same Wi-Fi appear automatically.")
                    .font(SendriftTypography.body)
                    .foregroundStyle(SendriftColors.inkSecondary)
                if state.isRelayRoomChangePending {
                    Text("Sendrift will switch rooms when this transfer ends.")
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.amber)
                }
                if let room = state.relayRoomCode, state.relayConnectionStatus == .reconnecting {
                    Text(room == "Private"
                         ? "Check your network. If the invitation expired or was already used, ask the host for a new one."
                         : "Check your network. Some relays require a private invitation.")
                        .font(SendriftTypography.caption)
                        .foregroundStyle(SendriftColors.inkSecondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .sendriftCard(background: SendriftColors.tonalSurface)

            if relayAvailable {
                if inRoom || state.isRelayRoomChangePending {
                    pill(inRoom ? "Leave room" : "Cancel room change") {
                        feedback = nil
                        dispatch(SendriftActionSetRelayRoom(code: nil))
                    }
                }
                if let invite = state.relayInvite, state.relayConnectionStatus != .invitationUnavailable {
                    TimelineView(.periodic(from: .now, by: 1)) { timeline in
                        if let expiry = state.relayInviteExpiresAtMs?.int64Value,
                           timeline.date.timeIntervalSince1970 >= Double(expiry) / 1000 {
                            Text("This invitation expired. Create a new one to share.")
                                .font(SendriftTypography.caption)
                                .foregroundStyle(SendriftColors.danger)
                            pill("Create private invitation", primary: true, disabled: busy || !canCreatePrivate) {
                                dispatch(SendriftActionCreateRelayInvite.shared)
                            }
                        } else {
                            invitationCard(invite, isPrivate: true)
                        }
                    }
                } else if let room = state.relayRoomCode, room != "Private",
                          state.relayConnectionStatus != .roomCodeUnavailable {
                    invitationCard(room, isPrivate: false)
                }

                if !inRoom || (state.relayConnectionStatus == .invitationUnavailable && canCreatePrivate) {
                    pill(
                        canCreatePrivate ? "Create private invitation" : "Create room code",
                        primary: true,
                        disabled: busy || (state.relayConnectionStatus != .connected && state.relayConnectionStatus != .invitationUnavailable)
                    ) {
                        if canCreatePrivate {
                            dispatch(SendriftActionCreateRelayInvite.shared)
                        } else {
                            dispatch(SendriftActionSetRelayRoom(code: RoomInvitation.generateRoomCode()))
                        }
                    }
                }
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) { connectionActions }
                    VStack(alignment: .leading, spacing: 8) { connectionActions }
                }
            } else {
                Text("Room codes and private invitations require a configured relay.")
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.inkSecondary)
            }

            if let error = workspace.roomInputError, !workspace.showJoinForm {
                Text(error)
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.danger)
            }
        }
    }

    @ViewBuilder private var connectionActions: some View {
        pill("Join a room") {
            feedback = nil
            workspace.showJoinForm = true
            workspace.roomInputError = nil
        }
        pill("Scan QR") { workspace.showQrScanner = true }
    }

    private var joinPanel: some View {
        VStack(alignment: .leading, spacing: 10) {
            pill("Back") {
                workspace.showJoinForm = false
                workspace.roomInputError = nil
            }
            Text("Invitation link or room code").font(SendriftTypography.navigation)
            input("Paste link or code", text: $workspace.roomInput)
                .onChange(of: workspace.roomInput) { _, _ in workspace.roomInputError = nil }
                .onSubmit(join)
            if let error = workspace.roomInputError {
                Text(error)
                    .font(SendriftTypography.caption)
                    .foregroundStyle(SendriftColors.danger)
            }
            HStack(spacing: 8) {
                pill("Join", primary: true, disabled: workspace.roomInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, action: join)
                pill("Scan QR") { workspace.showQrScanner = true }
            }
        }
    }

    private func join() {
        onJoin(workspace.roomInput)
    }

    private func invitationCard(_ code: String, isPrivate: Bool) -> some View {
        let url = RoomInvitation.shareURL(for: code, privateInvitation: isPrivate)
        return VStack(alignment: .leading, spacing: 10) {
            Text(isPrivate ? "Private invitation" : "Room code").font(SendriftTypography.navigation)
            if let url {
                QrInviteImage(text: url.absoluteString)
                    .frame(maxWidth: .infinity)
            }
            Text(code)
                .font(SendriftTypography.compactCode)
                .textSelection(.enabled)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(10)
                .sendriftCard(cornerRadius: 10)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { invitationActions(code, url: url) }
                VStack(alignment: .leading, spacing: 8) { invitationActions(code, url: url) }
            }
        }
        .padding(12)
        .sendriftCard(background: SendriftColors.tonalSurface)
    }

    @ViewBuilder private func invitationActions(_ code: String, url: URL?) -> some View {
        pill("Copy code") {
            UIPasteboard.general.string = code
            announce(state.relayRoomCode == "Private" ? "Invitation code copied" : "Room code copied")
        }
        if let url {
            pill("Copy link") {
                UIPasteboard.general.url = url
                announce("Invitation link copied")
            }
            ShareLink(item: url) {
                Label("Share", systemImage: "square.and.arrow.up")
                    .font(SendriftTypography.navigation)
                    .padding(.horizontal, 12)
                    .frame(minHeight: SendriftMetrics.minimumControlSize)
            }
            .buttonStyle(.plain)
        }
    }

    private func announce(_ message: String) {
        feedback = message
        UIAccessibility.post(notification: .announcement, argument: message)
    }

    private func input(_ label: String, text: Binding<String>) -> some View {
        TextField(label, text: text)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .font(SendriftTypography.body)
            .padding(.horizontal, 12)
            .frame(minHeight: SendriftMetrics.minimumControlSize)
            .sendriftCard(borderColor: SendriftColors.outline, cornerRadius: 10)
    }

    private func pill(_ label: String, primary: Bool = false, disabled: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(SendriftTypography.navigation)
                .foregroundStyle(primary ? SendriftColors.onPrimary : SendriftColors.inkPrimary)
                .padding(.horizontal, 12)
                .frame(minHeight: SendriftMetrics.minimumControlSize)
                .background(primary ? SendriftColors.primary : SendriftColors.surface, in: Capsule())
                .overlay {
                    if !primary { Capsule().strokeBorder(SendriftColors.outline).allowsHitTesting(false) }
                }
        }
        .buttonStyle(SendriftTactileButtonStyle(highlightsOnHover: true))
        .disabled(disabled)
    }
}
