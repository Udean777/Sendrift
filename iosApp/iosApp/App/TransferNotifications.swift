import ActivityKit
import Shared
import UIKit
import UserNotifications

@MainActor
final class TransferNotifications: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    static let offerCategory = "SENDRIFT_TRANSFER_OFFER"
    private static let accept = "SENDRIFT_ACCEPT_OFFER"
    private static let decline = "SENDRIFT_DECLINE_OFFER"
    private static let requestPrefix = "sendrift-offer-"

    private let center = UNUserNotificationCenter.current()
    private lazy var store = SendriftIosContainer.shared.getTransferStore()
    private var observation: Task<Void, Never>?
    private var backgroundTask: UIBackgroundTaskIdentifier = .invalid
    private var backgroundSessionID: String?
    private var notifiedOfferID: String?
    private var requestingPermission = false
    private var queuedAcceptID: String?
    private var activity: Activity<TransferActivityAttributes>?
    private var activitySessionID: String?
    private var activityContent: TransferActivityAttributes.ContentState?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        center.delegate = self
        center.setNotificationCategories([
            UNNotificationCategory(
                identifier: Self.offerCategory,
                actions: [
                    UNNotificationAction(identifier: Self.accept, title: "Accept", options: [.foreground, .authenticationRequired]),
                    UNNotificationAction(identifier: Self.decline, title: "Decline", options: [.authenticationRequired])
                ],
                intentIdentifiers: [],
                options: []
            )
        ])
        observation = Task { [weak self] in
            guard let self else { return }
            await self.clearPreviousRun()
            for await state in self.store.transferState {
                await self.observe(state)
            }
        }
        return true
    }

    func foregroundChanged(_ foreground: Bool) {
        if foreground {
            store.dispatch(action: SendriftActionOnForeground.shared)
            if let sessionID = queuedAcceptID {
                queuedAcceptID = nil
                dispatch(SendriftActionAcceptTransfer(sessionId: sessionID))
            }
            Task {
                await presentOfferIfNeeded()
                await updateActivity(for: store.transferState.value)
            }
        } else {
            store.dispatch(action: SendriftActionOnBackground.shared)
        }
    }

    func dispatch(_ action: SendriftAction) {
        switch onEnum(of: action) {
        case .confirmSend(let confirmation):
            guard case .confirmingSend(let state) = onEnum(of: store.transferState.value),
                  state.session.sessionId == confirmation.sessionId else { return }
            retainRuntime(for: confirmation.sessionId)
        case .acceptTransfer(let acceptance):
            guard currentOffer(acceptance.sessionId) != nil else { return }
            retainRuntime(for: acceptance.sessionId)
        default:
            break
        }
        store.dispatch(action: action)
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        let action = response.actionIdentifier
        let sessionID = response.notification.request.content.userInfo["sessionId"] as? String
        guard let sessionID else { return }
        await handleOfferAction(action, sessionID: sessionID)
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        guard let sessionID = notification.request.content.userInfo["sessionId"] as? String,
              await isCurrentOffer(sessionID) else { return [] }
        return await UIApplication.shared.applicationState == .active ? [.list] : [.banner, .list]
    }

    private func isCurrentOffer(_ sessionID: String) -> Bool {
        currentOffer(sessionID) != nil
    }

    private func handleOfferAction(_ action: String, sessionID: String) {
        guard currentOffer(sessionID) != nil else {
            removeOffer(sessionID)
            return
        }
        switch action {
        case Self.accept:
            if UIApplication.shared.applicationState == .active {
                dispatch(SendriftActionAcceptTransfer(sessionId: sessionID))
            } else {
                queuedAcceptID = sessionID
            }
        case Self.decline:
            store.dispatch(action: SendriftActionDeclineTransfer(sessionId: sessionID))
        default:
            break
        }
    }

    private func observe(_ state: TransferState) async {
        if let sessionID = sessionID(for: state) {
            retainRuntime(for: sessionID)
        } else if let endingSession = backgroundSessionID {
            Task {
                try? await store.awaitTransferCleanup()
                if backgroundSessionID == endingSession && sessionID(for: store.transferState.value) == nil {
                    finishRuntime()
                }
            }
        }

        if let notifiedOfferID, currentOffer(notifiedOfferID) == nil {
            removeOffer(notifiedOfferID)
            self.notifiedOfferID = nil
        }
        await updateActivity(for: store.transferState.value)
        Task { await presentOfferIfNeeded() }
    }

    private func clearPreviousRun() async {
        for activity in Activity<TransferActivityAttributes>.activities {
            await activity.end(nil, dismissalPolicy: .immediate)
        }
        let pending = await center.pendingNotificationRequests()
        let delivered = await center.deliveredNotifications()
        center.removePendingNotificationRequests(withIdentifiers: pending.map(\.identifier).filter { $0.hasPrefix(Self.requestPrefix) })
        center.removeDeliveredNotifications(withIdentifiers: delivered.map(\.request.identifier).filter { $0.hasPrefix(Self.requestPrefix) })
    }

    private func currentOffer(_ sessionID: String? = nil) -> TransferStateAwaitingApproval? {
        guard case .awaitingApproval(let offer) = onEnum(of: store.transferState.value),
              sessionID == nil || offer.session.sessionId == sessionID,
              offer.expiresAtMs <= 0 || Date().timeIntervalSince1970 * 1_000 < Double(offer.expiresAtMs) else {
            return nil
        }
        return offer
    }

    private func presentOfferIfNeeded() async {
        guard let offer = currentOffer(), notifiedOfferID != offer.session.sessionId else { return }
        let sessionID = offer.session.sessionId
        let settings = await center.notificationSettings()
        guard currentOffer(sessionID) != nil, notifiedOfferID != sessionID else { return }
        if settings.authorizationStatus == .notDetermined {
            guard UIApplication.shared.applicationState == .active, !requestingPermission else { return }
            requestingPermission = true
            let allowed = (try? await center.requestAuthorization(options: [.alert])) ?? false
            requestingPermission = false
            guard allowed else { return }
        } else if settings.authorizationStatus != .authorized && settings.authorizationStatus != .provisional {
            return
        }
        guard currentOffer(sessionID) != nil, notifiedOfferID != sessionID else { return }
        notifiedOfferID = sessionID
        let content = UNMutableNotificationContent()
        content.title = "Incoming Sendrift transfer"
        let itemSummary = offer.session.items.count == 1
            ? offer.session.items[0].fileName
            : "\(offer.session.items.count) items"
        let summary = "\(offer.session.peer.name) · \(itemSummary)"
        content.body = offer.verificationCode.isEmpty ? summary : "\(summary) · Code \(offer.verificationCode)"
        content.categoryIdentifier = Self.offerCategory
        content.userInfo = ["sessionId": sessionID]
        let request = UNNotificationRequest(identifier: Self.requestPrefix + sessionID, content: content, trigger: nil)
        do {
            try await center.add(request)
            if currentOffer(sessionID) == nil { removeOffer(sessionID) }
        } catch {
            if notifiedOfferID == sessionID { notifiedOfferID = nil }
        }
    }

    private func removeOffer(_ sessionID: String) {
        let id = Self.requestPrefix + sessionID
        center.removePendingNotificationRequests(withIdentifiers: [id])
        center.removeDeliveredNotifications(withIdentifiers: [id])
    }

    private func retainRuntime(for sessionID: String) {
        guard backgroundSessionID != sessionID else { return }
        finishRuntime()
        backgroundSessionID = sessionID
        backgroundTask = UIApplication.shared.beginBackgroundTask(withName: "Sendrift transfer") { [weak self] in
            guard let self, self.backgroundSessionID == sessionID else { return }
            self.store.dispatch(action: SendriftActionInterruptTransfer(
                sessionId: sessionID,
                reason: "iOS ended the background transfer"
            ))
            self.removeOffer(sessionID)
            self.finishRuntime()
        }
    }

    private func finishRuntime() {
        backgroundSessionID = nil
        if backgroundTask != .invalid {
            UIApplication.shared.endBackgroundTask(backgroundTask)
            backgroundTask = .invalid
        }
    }

    private func sessionID(for state: TransferState) -> String? {
        switch onEnum(of: state) {
        case .waitingForPeerApproval(let pending): return pending.session.sessionId
        case .awaitingApproval(let offer): return offer.session.sessionId
        case .transferring(let active): return active.session.sessionId
        case .paused(let paused): return paused.session.sessionId
        default: return nil
        }
    }

    private func activitySnapshot(_ state: TransferState) -> (String, TransferActivityAttributes.ContentState, Date?)? {
        switch onEnum(of: state) {
        case .waitingForPeerApproval(let pending):
            let deadline = pending.expiresAtMs > 0 ? Date(timeIntervalSince1970: Double(pending.expiresAtMs) / 1_000) : nil
            return (pending.session.sessionId, .init(title: "Waiting for approval", progress: nil), deadline)
        case .transferring(let active):
            let total = active.session.items.reduce(Int64(0)) { $0 + max(0, $1.sizeBytes) }
            let done = active.session.items.reduce(Int64(0)) { $0 + min(max(0, $1.bytesTransferred), max(0, $1.sizeBytes)) }
            let progress = total > 0 ? Int(100 * (Double(done) / Double(total))) : nil
            let title = active.session.isIncoming ? "Receiving with Sendrift" : "Sending with Sendrift"
            return (active.session.sessionId, .init(title: title, progress: progress), nil)
        case .paused(let paused):
            return (paused.session.sessionId, .init(title: "Sendrift transfer paused", progress: nil), nil)
        default:
            return nil
        }
    }

    private func updateActivity(for state: TransferState) async {
        let snapshot = activitySnapshot(state)
        if activitySessionID != snapshot?.0 {
            let previous = activity
            activity = nil
            activitySessionID = nil
            activityContent = nil
            await previous?.end(nil, dismissalPolicy: .immediate)
        }
        guard let (sessionID, content, deadline) = snapshot,
              activitySnapshot(store.transferState.value)?.0 == sessionID else { return }
        let update = ActivityContent(state: content, staleDate: deadline ?? Date().addingTimeInterval(90))
        if activitySessionID == nil {
            guard UIApplication.shared.applicationState == .active, ActivityAuthorizationInfo().areActivitiesEnabled else { return }
            guard let requested = try? Activity<TransferActivityAttributes>.request(attributes: .init(sessionID: sessionID), content: update, pushType: nil) else { return }
            activity = requested
            activitySessionID = sessionID
            activityContent = content
        } else if content != activityContent {
            activityContent = content
            await activity?.update(update)
        }
    }
}
