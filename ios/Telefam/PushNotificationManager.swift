import Foundation
import UIKit
import UserNotifications

struct NotificationPreferencesDTO: Codable, Equatable {
    var muted: Bool = false
    var showPreview: Bool = true
    var soundEnabled: Bool = true
    var vibrateEnabled: Bool = true
}

enum TelefamPushConstants {
    static let appGroupId = "group.com.telefam.forrum.app"
    static let categoryChatMessage = "TELEFAM_CHAT_MESSAGE"
    static let actionReply = "TELEFAM_ACTION_REPLY"
    static let actionMarkRead = "TELEFAM_ACTION_MARK_READ"
    static let prefsKeyPrefix = "telefam_push_prefs_"
    static let promptedKeyPrefix = "telefam_push_prompted_"
    static let activeUserIdKey = "telefam_active_user_id"
    static let apiBaseUrlKey = "telefam_api_base_url"
}

@MainActor
final class TelefamPushManager: ObservableObject {
    static let shared = TelefamPushManager()

    @Published var preferences: NotificationPreferencesDTO = NotificationPreferencesDTO()
    @Published var permissionGranted: Bool = false
    @Published var pendingConversationDeepLink: String?
    @Published var activeConversationId: String?

    private weak var authClient: TelefamAuthClient?
    private weak var chatsStore: ChatsStore?
    private var activeUserId: String = ""
    private var lastDeviceTokenHex: String?
    private let sharedDefaults = UserDefaults(suiteName: TelefamPushConstants.appGroupId) ?? .standard

    private init() {}

    static func registerNotificationCategories() {
        let replyAction = UNTextInputNotificationAction(
            identifier: TelefamPushConstants.actionReply,
            title: "Reply",
            options: [],
            textInputButtonTitle: "Send",
            textInputPlaceholder: "Message"
        )
        let markReadAction = UNNotificationAction(
            identifier: TelefamPushConstants.actionMarkRead,
            title: "Mark as Read",
            options: []
        )
        let chatCategory = UNNotificationCategory(
            identifier: TelefamPushConstants.categoryChatMessage,
            actions: [replyAction, markReadAction],
            intentIdentifiers: [],
            options: [.customDismissAction]
        )
        UNUserNotificationCenter.current().setNotificationCategories([chatCategory])
    }

    func attach(authClient: TelefamAuthClient, chatsStore: ChatsStore?, ownerUserId: String) {
        self.authClient = authClient
        self.chatsStore = chatsStore
        self.activeUserId = ownerUserId
        sharedDefaults.set(ownerUserId, forKey: TelefamPushConstants.activeUserIdKey)
        sharedDefaults.set(authClient.baseURLString, forKey: TelefamPushConstants.apiBaseUrlKey)
        loadCachedPreferences(for: ownerUserId)
        Task {
            await refreshAuthorizationStatus()
            await syncPreferencesFromServer()
            await uploadCurrentTokenIfAvailable()
        }
    }

    func attachChatsStore(_ chatsStore: ChatsStore) {
        self.chatsStore = chatsStore
    }

    func requestAuthorizationAfterSignIn(ownerUserId: String) {
        guard !ownerUserId.isEmpty else { return }
        let promptedKey = TelefamPushConstants.promptedKeyPrefix + ownerUserId
        if sharedDefaults.bool(forKey: promptedKey) {
            UIApplication.shared.registerForRemoteNotifications()
            return
        }
        sharedDefaults.set(true, forKey: promptedKey)
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { [weak self] granted, _ in
            Task { @MainActor in
                self?.permissionGranted = granted
                if granted {
                    UIApplication.shared.registerForRemoteNotifications()
                }
            }
        }
    }

    func refreshAuthorizationStatus() async {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        permissionGranted = (settings.authorizationStatus == .authorized ||
                             settings.authorizationStatus == .provisional ||
                             settings.authorizationStatus == .ephemeral)
        if permissionGranted {
            UIApplication.shared.registerForRemoteNotifications()
        }
    }

    func handleApnsDeviceToken(_ tokenData: Data) {
        let hex = tokenData.map { String(format: "%02x", $0) }.joined()
        guard hex.count >= 32 else { return }
        lastDeviceTokenHex = hex
        Task { await uploadCurrentTokenIfAvailable() }
    }

    func updatePreferences(_ next: NotificationPreferencesDTO) {
        preferences = next
        saveCachedPreferences(next, for: activeUserId)
        Task {
            guard let client = authClient,
                  let url = URL(string: "\(client.baseURLString)/v1/push/preferences"),
                  var req = client.authorizedRequest(url: url, method: "PUT"),
                  let body = try? JSONEncoder().encode(next) else { return }
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = body
            if let (data, res) = try? await URLSession.shared.data(for: req),
               let http = res as? HTTPURLResponse,
               (200...299).contains(http.statusCode),
               let saved = try? JSONDecoder().decode(NotificationPreferencesDTO.self, from: data) {
                self.preferences = saved
                self.saveCachedPreferences(saved, for: self.activeUserId)
            }
        }
    }

    func syncPreferencesFromServer() async {
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/push/preferences"),
              let req = client.authorizedRequest(url: url, method: "GET") else { return }
        guard let (data, res) = try? await URLSession.shared.data(for: req),
              let http = res as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let decoded = try? JSONDecoder().decode(NotificationPreferencesDTO.self, from: data) else { return }
        preferences = decoded
        saveCachedPreferences(decoded, for: activeUserId)
    }

    func uploadCurrentTokenIfAvailable() async {
        guard let token = lastDeviceTokenHex,
              let client = authClient,
              !activeUserId.isEmpty,
              let url = URL(string: "\(client.baseURLString)/v1/push/tokens"),
              var req = client.authorizedRequest(url: url, method: "POST") else { return }

        #if DEBUG
        let isSandbox = true
        #else
        let isSandbox = false
        #endif

        let version = (Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String) ?? ""
        let payload: [String: Any] = [
            "platform": "ios",
            "token": token,
            "sandbox": isSandbox,
            "appVersion": version
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: payload) else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = body
        _ = try? await URLSession.shared.data(for: req)
    }

    func revokeAndClearForLogout() async {
        let prevUserId = activeUserId
        if let client = authClient,
           let url = URL(string: "\(client.baseURLString)/v1/push/tokens"),
           let req = client.authorizedRequest(url: url, method: "DELETE") {
            _ = try? await URLSession.shared.data(for: req)
        }
        UNUserNotificationCenter.current().removeAllDeliveredNotifications()
        UNUserNotificationCenter.current().removeAllPendingNotificationRequests()
        UIApplication.shared.applicationIconBadgeNumber = 0
        if !prevUserId.isEmpty {
            sharedDefaults.removeObject(forKey: TelefamPushConstants.prefsKeyPrefix + prevUserId)
        }
        sharedDefaults.removeObject(forKey: TelefamPushConstants.activeUserIdKey)
        activeUserId = ""
        activeConversationId = nil
        pendingConversationDeepLink = nil
        preferences = NotificationPreferencesDTO()
    }

    func clearConversationNotifications(_ conversationId: String) {
        let center = UNUserNotificationCenter.current()
        center.getDeliveredNotifications { delivered in
            let ids = delivered
                .filter { ($0.request.content.userInfo["conversationId"] as? String) == conversationId }
                .map(\.request.identifier)
            if !ids.isEmpty {
                center.removeDeliveredNotifications(withIdentifiers: ids)
            }
        }
    }

    func handleNotificationResponse(_ response: UNNotificationResponse) async {
        let userInfo = response.notification.request.content.userInfo
        let recipientUserId = (userInfo["recipientUserId"] as? String) ?? ""
        let conversationId = (userInfo["conversationId"] as? String) ?? ""
        let senderId = (userInfo["senderId"] as? String) ?? ""

        // Strict account boundary check: never act on another account's notification.
        guard !activeUserId.isEmpty,
              recipientUserId == activeUserId,
              !conversationId.isEmpty else { return }

        switch response.actionIdentifier {
        case TelefamPushConstants.actionReply:
            guard let textResp = response as? UNTextInputNotificationResponse else { return }
            let trimmed = textResp.userText.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty, !senderId.isEmpty else { return }
            await chatsStore?.sendText(
                conversationId: conversationId,
                peerUserId: senderId,
                text: trimmed
            )
            chatsStore?.markRead(conversationId: conversationId)
            clearConversationNotifications(conversationId)

        case TelefamPushConstants.actionMarkRead:
            chatsStore?.markRead(conversationId: conversationId)
            clearConversationNotifications(conversationId)
            await markConversationReadRemote(conversationId: conversationId)

        case UNNotificationDefaultActionIdentifier:
            pendingConversationDeepLink = conversationId

        default:
            break
        }
    }

    private func markConversationReadRemote(conversationId: String) async {
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/\(conversationId)/read"),
              var req = client.authorizedRequest(url: url, method: "POST") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = Data("{}".utf8)
        _ = try? await URLSession.shared.data(for: req)
    }

    func shouldPresentInForeground(userInfo: [AnyHashable: Any]) -> Bool {
        let recipientUserId = (userInfo["recipientUserId"] as? String) ?? ""
        let conversationId = (userInfo["conversationId"] as? String) ?? ""
        guard !activeUserId.isEmpty, recipientUserId == activeUserId else { return false }
        if preferences.muted { return false }
        if let activeConv = activeConversationId, activeConv == conversationId { return false }
        return true
    }

    func openSystemNotificationSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        UIApplication.shared.open(url)
    }

    private func saveCachedPreferences(_ prefs: NotificationPreferencesDTO, for userId: String) {
        guard !userId.isEmpty, let data = try? JSONEncoder().encode(prefs) else { return }
        sharedDefaults.set(data, forKey: TelefamPushConstants.prefsKeyPrefix + userId)
    }

    private func loadCachedPreferences(for userId: String) {
        guard !userId.isEmpty,
              let data = sharedDefaults.data(forKey: TelefamPushConstants.prefsKeyPrefix + userId),
              let decoded = try? JSONDecoder().decode(NotificationPreferencesDTO.self, from: data) else {
            preferences = NotificationPreferencesDTO()
            return
        }
        preferences = decoded
    }
}

final class TelefamAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        Task { @MainActor in
            TelefamPushManager.registerNotificationCategories()
        }
        return true
    }

    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        Task { @MainActor in
            TelefamPushManager.shared.handleApnsDeviceToken(deviceToken)
        }
    }

    func application(
        _ application: UIApplication,
        didFailToRegisterForRemoteNotificationsWithError error: Error
    ) {
        // Silent in production; never leak APNs configuration details.
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        let userInfo = notification.request.content.userInfo
        Task { @MainActor in
            let manager = TelefamPushManager.shared
            guard manager.shouldPresentInForeground(userInfo: userInfo) else {
                completionHandler([])
                return
            }
            var options: UNNotificationPresentationOptions = [.banner, .list, .badge]
            if manager.preferences.soundEnabled {
                options.insert(.sound)
            }
            completionHandler(options)
        }
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        Task { @MainActor in
            await TelefamPushManager.shared.handleNotificationResponse(response)
            completionHandler()
        }
    }
}
