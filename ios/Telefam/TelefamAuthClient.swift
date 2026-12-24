import Foundation
import Network

enum AuthErrorKind: Equatable {
    case noInternet
    case invalidPhone
    case invalidOtp
    case rateLimited
    case sessionExpired
    case appleUnavailable
    case usernameTaken
    case serverMasked

    var message: String {
        switch self {
        case .noInternet: return "No internet connection. Check your network and try again."
        case .invalidPhone: return "Enter a valid phone number."
        case .invalidOtp: return "Enter the 6-digit verification code."
        case .rateLimited: return "Too many requests. Please try again later."
        case .sessionExpired: return "Session expired. Please sign in again."
        case .appleUnavailable: return "Sign in with Apple is unavailable right now."
        case .usernameTaken: return "Username is already taken."
        case .serverMasked: return "Something went wrong. Please try again."
        }
    }
}

struct OtpSendResponse: Decodable {
    let challengeId: String
    let expiresInSeconds: Int
    let resendAfterSeconds: Int
    let maskedPhone: String
}

struct AuthUserDTO: Decodable {
    let userId: String
    let maskedIdentifier: String
    let authProvider: String
    let verified: Bool
    let profileCompleted: Bool?
}

struct UserProfileDTO: Decodable {
    let userId: String
    let displayName: String
    let username: String
    let dateOfBirth: String
    let gender: String
    let bio: String
    let avatarUrl: String?
    let profileCompleted: Bool
    let isVerified: Bool?
    let followersCount: Int64?
    let followingCount: Int64?
    let backgroundPhotos: [ProfileBackgroundDTO]?
}

struct UpdateProfilePayload: Encodable {
    let displayName: String
    let username: String
    let dateOfBirth: String
    let gender: String
    let bio: String
}

struct UsernameCheckDTO: Decodable {
    let username: String
    let available: Bool
    let reason: String?
}

struct AvatarUploadDTO: Decodable {
    let avatarUrl: String
}

struct AuthSessionResponse: Decodable {
    let accessToken: String
    let refreshToken: String
    let expiresInSeconds: Int64
    let user: AuthUserDTO
}

private struct ApiErrorBody: Decodable {
    let errorCode: String?
}

@MainActor
final class TelefamAuthClient: ObservableObject {
    @Published var isOnline: Bool = true
    let contactsCache = ContactsEncryptedCache()
    let ownerProfileStore = OwnerProfileEncryptedStore()
    let visitedProfileCache = VisitedProfileEncryptedCache()
    @Published var lastRealtimeEvent: RealtimeSSEEvent?
    @Published var realtimeRevision: Int = 0
    private var realtimeClient: TelefamRealtimeSSEClient?
    private let sessionStore: KeychainSessionStore
    private let baseURL: URL
    private let monitor = NWPathMonitor()
    private let urlSession: URLSession
    private let imageURLSession: URLSession
    private let redirectBlocker = RedirectBlockingDelegate()
    private var refreshTask: Task<StoredSession?, Never>?

    var baseURLString: String {
        baseURL.absoluteString.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }

    func authorizedRequest(url: URL, method: String) -> URLRequest? {
        guard let session = sessionStore.loadSession() else { return nil }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("ios", forHTTPHeaderField: "X-Client-Platform")
        req.setValue(sessionStore.getOrCreateDeviceId(), forHTTPHeaderField: "X-Device-Id")
        req.setValue("Bearer \(session.accessToken)", forHTTPHeaderField: "Authorization")
        return req
    }

    init(sessionStore: KeychainSessionStore) {
        self.sessionStore = sessionStore
        let configured = (Bundle.main.object(forInfoDictionaryKey: "TELEFAM_API_BASE_URL") as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        var raw = configured.isEmpty || configured.hasPrefix("$(") ? "https://api.telefam.app" : configured
        #if !DEBUG
        if raw.lowercased().hasPrefix("http://") {
            raw = "https://" + raw.dropFirst(7)
        }
        #endif
        self.baseURL = URL(string: raw.hasSuffix("/") ? raw : raw + "/")!

        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 15
        config.timeoutIntervalForResource = 25
        config.waitsForConnectivity = false
        self.urlSession = URLSession(configuration: config)
        self.imageURLSession = URLSession(configuration: config, delegate: redirectBlocker, delegateQueue: nil)

        monitor.pathUpdateHandler = { [weak self] path in
            let nowOnline = (path.status == .satisfied)
            Task { @MainActor in
                guard let self else { return }
                let wasOffline = !self.isOnline
                self.isOnline = nowOnline
                if nowOnline && wasOffline, let active = self.sessionStore.loadSession() {
                    _ = await self.refreshIfNeeded(minRemainingSeconds: 300)
                    await self.flushPendingContactsIfNeeded(ownerUserId: active.userId)
                    await self.flushPendingProfileIfNeeded(ownerUserId: active.userId)
                    await self.flushPendingSocialSafetyIfNeeded(ownerUserId: active.userId)
                }
            }
        }
        monitor.start(queue: DispatchQueue(label: "com.telefam.forrum.network"))
    }

    deinit {
        monitor.cancel()
    }

    func sendOtp(phoneE164: String, countryIso: String) async -> Result<OtpSendResponse, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        return await post(
            path: "v1/auth/otp/send",
            body: ["phoneE164": phoneE164, "countryIso": countryIso],
            authenticated: false
        )
    }

    func verifyOtp(challengeId: String, phoneE164: String, code: String) async -> Result<StoredSession, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        let res: Result<AuthSessionResponse, AuthErrorKind> = await post(
            path: "v1/auth/otp/verify",
            body: ["challengeId": challengeId, "phoneE164": phoneE164, "code": code],
            authenticated: false
        )
        return res.map { persistSession($0) }
    }

    func authenticateWithApple(identityToken: String, nonceHash: String) async -> Result<StoredSession, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        let res: Result<AuthSessionResponse, AuthErrorKind> = await post(
            path: "v1/auth/apple",
            body: ["identityToken": identityToken, "nonceHash": nonceHash],
            authenticated: false
        )
        return res.map { persistSession($0) }
    }

    func refreshIfNeeded(minRemainingSeconds: Int64 = 120) async -> StoredSession? {
        guard let current = sessionStore.loadSession() else { return nil }
        let now = Int64(Date().timeIntervalSince1970)
        if current.accessExpiresAtEpochSec - now > minRemainingSeconds { return current }
        // Preserve session while offline.
        guard isOnline else { return current }

        if let existing = refreshTask { return await existing.value }
        let task = Task<StoredSession?, Never> {
            defer { self.refreshTask = nil }
            let res: Result<AuthSessionResponse, AuthErrorKind> = await self.post(
                path: "v1/auth/token/refresh",
                body: ["refreshToken": current.refreshToken],
                authenticated: false
            )
            switch res {
            case .success(let payload):
                return self.persistSession(payload)
            case .failure(.sessionExpired):
                self.sessionStore.clearSession()
                return nil
            case .failure:
                return current
            }
        }
        refreshTask = task
        return await task.value
    }

    func startRealtimeStream() {
        guard realtimeClient == nil else { return }
        let client = TelefamRealtimeSSEClient(baseURL: baseURL, sessionStore: sessionStore)
        realtimeClient = client
        client.start { [weak self] event in
            guard let self else { return }
            self.lastRealtimeEvent = event
            self.realtimeRevision &+= 1
        }
    }

    func stopRealtimeStream() {
        realtimeClient?.stop()
        realtimeClient = nil
    }

    func logout() async {
        stopRealtimeStream()
        if let current = sessionStore.loadSession() {
            contactsCache.clearForUser(ownerUserId: current.userId)
            ownerProfileStore.clearUser(ownerUserId: current.userId)
            visitedProfileCache.clearUser(ownerUserId: current.userId)
            if isOnline {
                let _: Result<[String: String], AuthErrorKind> = await post(
                    path: "v1/auth/logout",
                    body: ["refreshToken": current.refreshToken],
                    authenticated: false
                )
            }
        }
        sessionStore.clearSession()
        sessionStore.rotateDeviceId()
    }

    private func persistSession(_ response: AuthSessionResponse) -> StoredSession {
        let expiresAt = Int64(Date().timeIntervalSince1970) + response.expiresInSeconds
        let stored = StoredSession(
            userId: response.user.userId,
            accessToken: response.accessToken,
            refreshToken: response.refreshToken,
            accessExpiresAtEpochSec: expiresAt,
            authProvider: response.user.authProvider,
            maskedIdentifier: response.user.maskedIdentifier,
            profileCompleted: response.user.profileCompleted ?? false
        )
        sessionStore.saveSession(stored)
        return stored
    }

    func fetchProfile() async -> Result<UserProfileDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        let res: Result<UserProfileDTO, AuthErrorKind> = await request(method: "GET", path: "v1/profile", queryItems: nil, bodyData: nil, authenticated: true)
        if case .success(let profile) = res, profile.profileCompleted {
            sessionStore.updateProfileCompleted(true)
        }
        return res
    }

    func checkUsername(_ username: String) async -> Result<UsernameCheckDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        return await request(
            method: "GET",
            path: "v1/profile/username/check",
            queryItems: [URLQueryItem(name: "username", value: username)],
            bodyData: nil,
            authenticated: true
        )
    }

    func updateProfile(_ payload: UpdateProfilePayload) async -> Result<UserProfileDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        guard let encoded = try? JSONEncoder().encode(payload) else {
            return .failure(.serverMasked)
        }
        let res: Result<UserProfileDTO, AuthErrorKind> = await request(method: "PUT", path: "v1/profile", queryItems: nil, bodyData: encoded, authenticated: true)
        if case .success = res {
            sessionStore.updateProfileCompleted(true)
        }
        return res
    }

    func uploadAvatar(jpegData: Data) async -> Result<AvatarUploadDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        let boundary = "TelefamBoundary-\(UUID().uuidString)"
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"avatar\"; filename=\"avatar.jpg\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(jpegData)
        body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)

        let url = baseURL.appendingPathComponent("v1/profile/avatar")
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("ios", forHTTPHeaderField: "X-Client-Platform")
        req.setValue(sessionStore.getOrCreateDeviceId(), forHTTPHeaderField: "X-Device-Id")
        req.setValue(UUID().uuidString, forHTTPHeaderField: "Idempotency-Key")
        if let token = sessionStore.loadSession()?.accessToken {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = body
        return await execute(req)
    }

    func uploadBackground(jpegData: Data) async -> Result<BackgroundListResponseDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        guard !jpegData.isEmpty, jpegData.count <= 4 * 1024 * 1024 else {
            return .failure(.serverMasked)
        }
        let boundary = "TelefamBoundary-\(UUID().uuidString)"
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"background\"; filename=\"background.jpg\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(jpegData)
        body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)

        let url = baseURL.appendingPathComponent("v1/profile/backgrounds")
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("ios", forHTTPHeaderField: "X-Client-Platform")
        req.setValue(sessionStore.getOrCreateDeviceId(), forHTTPHeaderField: "X-Device-Id")
        req.setValue(UUID().uuidString, forHTTPHeaderField: "Idempotency-Key")
        if let token = sessionStore.loadSession()?.accessToken {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = body
        return await execute(req)
    }

    func deleteBackground(photoId: String) async -> Result<BackgroundListResponseDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        guard let uuid = UUID(uuidString: photoId.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            return .failure(.serverMasked)
        }
        return await request(
            method: "DELETE",
            path: "v1/profile/backgrounds/\(uuid.uuidString.lowercased())",
            queryItems: nil,
            bodyData: nil,
            authenticated: true
        )
    }

    func reorderBackgrounds(orderedIds: [String]) async -> Result<BackgroundListResponseDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        let validated = orderedIds.compactMap { UUID(uuidString: $0)?.uuidString.lowercased() }
        guard validated.count == orderedIds.count, validated.count <= OwnerProfileEncryptedStore.maxBackgrounds else {
            return .failure(.serverMasked)
        }
        let body = try? JSONSerialization.data(withJSONObject: ["orderedIds": validated])
        return await request(
            method: "PUT",
            path: "v1/profile/backgrounds/reorder",
            queryItems: nil,
            bodyData: body,
            authenticated: true
        )
    }

    func downloadSignedImageData(from urlString: String?, maxBytes: Int = 2 * 1024 * 1024) async -> Data? {
        guard OwnerProfileSecurity.isSafeSignedHTTPS(urlString),
              let urlString, let url = URL(string: urlString) else {
            return nil
        }
        do {
            let (data, response) = try await imageURLSession.data(from: url)
            guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  !data.isEmpty, data.count <= maxBytes,
                  ProfileImageProcessor.detectFormat(bytes: data) != nil else {
                return nil
            }
            return data
        } catch {
            return nil
        }
    }

    func flushPendingProfileIfNeeded(ownerUserId: String) async {
        guard isOnline, !ownerUserId.isEmpty else { return }
        let pending = ownerProfileStore.pendingMutations(ownerUserId: ownerUserId)
        for item in pending {
            switch item.type {
            case OwnerProfileEncryptedStore.mutationUploadAvatar:
                guard let key = item.localBlobKey,
                      let bytes = ownerProfileStore.readEncryptedBlob(ownerUserId: ownerUserId, blobKey: key) else {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
                    continue
                }
                let res = await uploadAvatar(jpegData: bytes)
                if case .success = res {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id, deleteBlob: false)
                } else if case .failure(.noInternet) = res {
                    return
                } else if case .failure(.rateLimited) = res {
                    return
                } else {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id, deleteBlob: false)
                }
            case OwnerProfileEncryptedStore.mutationAddBackground:
                guard let key = item.localBlobKey,
                      let bytes = ownerProfileStore.readEncryptedBlob(ownerUserId: ownerUserId, blobKey: key) else {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
                    continue
                }
                let existingIds = Set(ownerProfileStore.readProfile(ownerUserId: ownerUserId)?.backgrounds.map(\.id) ?? [])
                let res = await uploadBackground(jpegData: bytes)
                if case .success(let list) = res {
                    if let newBg = list.items.first(where: { !existingIds.contains($0.id) }) ?? list.items.last {
                        ownerProfileStore.saveEncryptedBlob(
                            ownerUserId: ownerUserId,
                            blobKey: OwnerProfileEncryptedStore.bgBlobKey(for: newBg.id),
                            data: bytes
                        )
                    }
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id, deleteBlob: true)
                } else if case .failure(.noInternet) = res {
                    return
                } else if case .failure(.rateLimited) = res {
                    return
                } else {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id, deleteBlob: true)
                }
            case OwnerProfileEncryptedStore.mutationDeleteBackground:
                guard let targetId = item.targetId else {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
                    continue
                }
                let res = await deleteBackground(photoId: targetId)
                if case .success = res {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
                } else if case .failure(.noInternet) = res {
                    return
                } else if case .failure(.rateLimited) = res {
                    return
                } else {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
                }
            case OwnerProfileEncryptedStore.mutationReorderBackgrounds:
                let res = await reorderBackgrounds(orderedIds: item.orderedIds)
                if case .success = res {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
                } else if case .failure(.noInternet) = res {
                    return
                } else if case .failure(.rateLimited) = res {
                    return
                } else {
                    ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
                }
            default:
                ownerProfileStore.removeMutation(ownerUserId: ownerUserId, mutationId: item.id)
            }
        }
    }

    func fetchContacts(
        ownerUserId: String,
        tab: ContactsTabOption,
        sort: ContactsSortOption,
        query: String,
        offset: Int = 0,
        limit: Int = 30
    ) async -> Result<ContactsListResponseDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        let cleaned = query.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "@", with: "", options: .anchored)
        var items: [URLQueryItem] = [
            URLQueryItem(name: "tab", value: tab.rawValue),
            URLQueryItem(name: "sort", value: sort.rawValue),
            URLQueryItem(name: "limit", value: String(min(max(limit, 1), 50))),
            URLQueryItem(name: "offset", value: String(max(offset, 0)))
        ]
        if !cleaned.isEmpty {
            items.append(URLQueryItem(name: "q", value: String(cleaned.prefix(64))))
        }
        let signals = DeviceDiscoverySignalsPayload.collectFromDevice()
        var extraHeaders: [String: String] = [:]
        if let c = signals.countryIso { extraHeaders["X-Device-Country"] = c }
        if let tz = signals.timezoneId { extraHeaders["X-Device-Timezone"] = tz }
        if let lang = signals.languageTag { extraHeaders["X-Device-Language"] = lang }

        let res: Result<ContactsListResponseDTO, AuthErrorKind> = await request(
            method: "GET",
            path: "v1/contacts",
            queryItems: items,
            bodyData: nil,
            authenticated: true,
            extraHeaders: extraHeaders
        )
        if case .success(let page) = res {
            let pendingByTarget = Dictionary(
                uniqueKeysWithValues: contactsCache.pendingMutations(ownerUserId: ownerUserId).map { ($0.targetUserId, $0) }
            )
            let mergedItems = page.items.map { item -> ContactItemDTO in
                var copy = item
                if let pending = pendingByTarget[item.userId] {
                    copy.relationship = item.relationshipStatus.applyingOptimistic(action: pending.action).rawValue
                }
                return copy
            }
            if tab == .all && cleaned.isEmpty && sort == .default {
                if offset == 0 {
                    contactsCache.saveUsers(ownerUserId: ownerUserId, items: mergedItems)
                } else {
                    let existing = contactsCache.loadUsers(ownerUserId: ownerUserId, tab: .all, sort: .default, query: "")
                    let existingIds = Set(existing.map(\.userId))
                    let combined = existing + mergedItems.filter { !existingIds.contains($0.userId) }
                    contactsCache.saveUsers(ownerUserId: ownerUserId, items: combined)
                }
            }
            return .success(ContactsListResponseDTO(items: mergedItems, nextOffset: page.nextOffset, hasMore: page.hasMore))
        }
        return res
    }

    func toggleFollow(ownerUserId: String, target: ContactItemDTO) async -> Result<RelationshipStatus, AuthErrorKind> {
        let current = target.relationshipStatus
        let action = current.nextAction
        let optimistic = current.applyingOptimistic(action: action)
        let idempotencyKey = UUID().uuidString
        let mutation = PendingFollowItem(
            idempotencyKey: idempotencyKey,
            targetUserId: target.userId,
            action: action,
            createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
        )
        contactsCache.enqueueMutation(ownerUserId: ownerUserId, mutation: mutation, optimisticStatus: optimistic)
        guard isOnline else {
            return .success(optimistic)
        }
        guard let validatedUuid = UUID(uuidString: target.userId) else {
            contactsCache.removeMutation(ownerUserId: ownerUserId, idempotencyKey: idempotencyKey, serverStatus: current, targetUserId: target.userId)
            return .failure(.serverMasked)
        }
        let body = try? JSONSerialization.data(withJSONObject: ["action": action])
        let res: Result<FollowMutationResponseDTO, AuthErrorKind> = await request(
            method: "POST",
            path: "v1/contacts/\(validatedUuid.uuidString.lowercased())/follow",
            queryItems: nil,
            bodyData: body,
            authenticated: true,
            idempotencyKey: idempotencyKey
        )
        switch res {
        case .success(let dto):
            let confirmed = RelationshipStatus(rawValue: dto.relationship) ?? optimistic
            contactsCache.removeMutation(ownerUserId: ownerUserId, idempotencyKey: idempotencyKey, serverStatus: confirmed, targetUserId: target.userId)
            return .success(confirmed)
        case .failure(.noInternet), .failure(.rateLimited):
            return .success(optimistic)
        case .failure(let kind):
            contactsCache.removeMutation(ownerUserId: ownerUserId, idempotencyKey: idempotencyKey, serverStatus: current, targetUserId: target.userId)
            return .failure(kind)
        }
    }

    func flushPendingContactsIfNeeded(ownerUserId: String) async {
        guard isOnline, !ownerUserId.isEmpty else { return }
        let pending = contactsCache.pendingMutations(ownerUserId: ownerUserId)
        for item in pending {
            guard let validatedUuid = UUID(uuidString: item.targetUserId) else {
                contactsCache.removeMutation(ownerUserId: ownerUserId, idempotencyKey: item.idempotencyKey)
                continue
            }
            let body = try? JSONSerialization.data(withJSONObject: ["action": item.action])
            let res: Result<FollowMutationResponseDTO, AuthErrorKind> = await request(
                method: "POST",
                path: "v1/contacts/\(validatedUuid.uuidString.lowercased())/follow",
                queryItems: nil,
                bodyData: body,
                authenticated: true,
                idempotencyKey: item.idempotencyKey
            )
            switch res {
            case .success(let dto):
                let confirmed = RelationshipStatus(rawValue: dto.relationship) ?? .none
                contactsCache.removeMutation(ownerUserId: ownerUserId, idempotencyKey: item.idempotencyKey, serverStatus: confirmed, targetUserId: item.targetUserId)
            case .failure(.noInternet), .failure(.rateLimited):
                return
            case .failure:
                contactsCache.removeMutation(ownerUserId: ownerUserId, idempotencyKey: item.idempotencyKey)
            }
        }
        let signals = DeviceDiscoverySignalsPayload.collectFromDevice()
        if let encoded = try? JSONEncoder().encode(signals) {
            let _: Result<EmptyResponse, AuthErrorKind> = await request(
                method: "POST",
                path: "v1/contacts/signals",
                queryItems: nil,
                bodyData: encoded,
                authenticated: true
            )
        }
    }

    private struct EmptyResponse: Decodable {}

    private func post<T: Decodable>(
        path: String,
        body: [String: String],
        authenticated: Bool
    ) async -> Result<T, AuthErrorKind> {
        let encoded = try? JSONSerialization.data(withJSONObject: body)
        return await request(method: "POST", path: path, queryItems: nil, bodyData: encoded, authenticated: authenticated)
    }

    private func request<T: Decodable>(
        method: String,
        path: String,
        queryItems: [URLQueryItem]?,
        bodyData: Data?,
        authenticated: Bool,
        idempotencyKey: String = UUID().uuidString,
        extraHeaders: [String: String] = [:]
    ) async -> Result<T, AuthErrorKind> {
        var components = URLComponents(url: baseURL.appendingPathComponent(path), resolvingAgainstBaseURL: false)
        components?.queryItems = queryItems
        guard let url = components?.url else {
            return .failure(.serverMasked)
        }
        var req = URLRequest(url: url)
        req.httpMethod = method
        if bodyData != nil {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("ios", forHTTPHeaderField: "X-Client-Platform")
        req.setValue(sessionStore.getOrCreateDeviceId(), forHTTPHeaderField: "X-Device-Id")
        req.setValue(idempotencyKey, forHTTPHeaderField: "Idempotency-Key")
        for (key, value) in extraHeaders {
            req.setValue(value, forHTTPHeaderField: key)
        }
        if authenticated, let token = sessionStore.loadSession()?.accessToken {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = bodyData
        return await execute(req)
    }

    func fetchPublicUserProfile(
        ownerUserId: String,
        route: UserProfileRoute
    ) async -> Result<PublicProfileDTO, AuthErrorKind> {
        let cached = route.userId.flatMap {
            visitedProfileCache.getProfile(ownerUserId: ownerUserId, targetUserId: $0)
        }
        guard isOnline else {
            return cached.map { .success($0) } ?? .failure(.noInternet)
        }
        let path: String
        if let uid = route.userId, !uid.isEmpty {
            guard let validUuid = UUID(uuidString: uid.trimmingCharacters(in: .whitespacesAndNewlines)) else {
                return .failure(.serverMasked)
            }
            path = "v1/users/\(validUuid.uuidString.lowercased())"
        } else if let uname = route.username, !uname.isEmpty {
            let clean = UserProfileSafetyValidator.sanitizeUsername(uname)
            guard UserProfileSafetyValidator.isValidUsername(clean) else {
                return .failure(.serverMasked)
            }
            path = "v1/users/by-username/\(clean)"
        } else {
            return .failure(.serverMasked)
        }
        let res: Result<PublicProfileDTO, AuthErrorKind> = await request(
            method: "GET",
            path: path,
            queryItems: nil,
            bodyData: nil,
            authenticated: true
        )
        if case .success(let profile) = res {
            visitedProfileCache.upsertProfile(ownerUserId: ownerUserId, profile: profile)
        }
        return res
    }

    func fetchUserConnections(
        targetUserId: String,
        kind: SocialListKind,
        limit: Int = 30,
        offset: Int = 0
    ) async -> Result<ContactsListResponseDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        guard let validUuid = UUID(uuidString: targetUserId.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            return .failure(.serverMasked)
        }
        return await request(
            method: "GET",
            path: "v1/users/\(validUuid.uuidString.lowercased())/connections",
            queryItems: [
                URLQueryItem(name: "type", value: kind.rawValue),
                URLQueryItem(name: "limit", value: "\(min(max(limit, 1), 50))"),
                URLQueryItem(name: "offset", value: "\(max(offset, 0))")
            ],
            bodyData: nil,
            authenticated: true
        )
    }

    func setNickname(
        ownerUserId: String,
        targetUserId: String,
        rawNickname: String
    ) async -> Result<String?, AuthErrorKind> {
        let cleaned = UserProfileSafetyValidator.sanitizeNickname(rawNickname)
        guard isOnline else {
            visitedProfileCache.enqueueAction(
                ownerUserId: ownerUserId,
                action: PendingSocialSafetyAction(
                    id: UUID().uuidString,
                    targetUserId: targetUserId,
                    type: cleaned.isEmpty ? "NICKNAME_CLEAR" : "NICKNAME_SET",
                    value: cleaned,
                    createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                )
            )
            if var cached = visitedProfileCache.getProfile(ownerUserId: ownerUserId, targetUserId: targetUserId) {
                cached.nickname = cleaned.isEmpty ? nil : cleaned
                visitedProfileCache.upsertProfile(ownerUserId: ownerUserId, profile: cached)
            }
            return .success(cleaned.isEmpty ? nil : cleaned)
        }
        guard let validUuid = UUID(uuidString: targetUserId.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            return .failure(.serverMasked)
        }
        if cleaned.isEmpty {
            let res: Result<NicknameUpdateResponseDTO, AuthErrorKind> = await request(
                method: "DELETE",
                path: "v1/users/\(validUuid.uuidString.lowercased())/nickname",
                queryItems: nil,
                bodyData: nil,
                authenticated: true
            )
            if case .success = res,
               var cached = visitedProfileCache.getProfile(ownerUserId: ownerUserId, targetUserId: targetUserId) {
                cached.nickname = nil
                visitedProfileCache.upsertProfile(ownerUserId: ownerUserId, profile: cached)
            }
            return res.map { _ in nil }
        }
        let body = try? JSONEncoder().encode(["nickname": cleaned])
        let res: Result<NicknameUpdateResponseDTO, AuthErrorKind> = await request(
            method: "PUT",
            path: "v1/users/\(validUuid.uuidString.lowercased())/nickname",
            queryItems: nil,
            bodyData: body,
            authenticated: true
        )
        if case .success(let dto) = res,
           var cached = visitedProfileCache.getProfile(ownerUserId: ownerUserId, targetUserId: targetUserId) {
            cached.nickname = dto.nickname
            visitedProfileCache.upsertProfile(ownerUserId: ownerUserId, profile: cached)
        }
        return res.map { $0.nickname }
    }

    func setUserBlocked(
        ownerUserId: String,
        targetUserId: String,
        block: Bool
    ) async -> Result<Bool, AuthErrorKind> {
        guard isOnline else {
            visitedProfileCache.enqueueAction(
                ownerUserId: ownerUserId,
                action: PendingSocialSafetyAction(
                    id: UUID().uuidString,
                    targetUserId: targetUserId,
                    type: block ? "BLOCK" : "UNBLOCK",
                    value: "",
                    createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                )
            )
            if var cached = visitedProfileCache.getProfile(ownerUserId: ownerUserId, targetUserId: targetUserId) {
                cached.isBlockedByViewer = block
                if block {
                    cached.relationship = "none"
                    cached.bio = ""
                    cached.backgroundPhotos = []
                }
                visitedProfileCache.upsertProfile(ownerUserId: ownerUserId, profile: cached)
            }
            return .success(block)
        }
        guard let validUuid = UUID(uuidString: targetUserId.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            return .failure(.serverMasked)
        }
        let res: Result<BlockMutationResponseDTO, AuthErrorKind> = await request(
            method: block ? "POST" : "DELETE",
            path: "v1/users/\(validUuid.uuidString.lowercased())/block",
            queryItems: nil,
            bodyData: nil,
            authenticated: true
        )
        if case .success(let dto) = res,
           var cached = visitedProfileCache.getProfile(ownerUserId: ownerUserId, targetUserId: targetUserId) {
            cached.isBlockedByViewer = dto.blocked
            cached.followersCount = dto.followersCount
            cached.followingCount = dto.followingCount
            if dto.blocked {
                cached.relationship = "none"
                cached.bio = ""
                cached.backgroundPhotos = []
            }
            visitedProfileCache.upsertProfile(ownerUserId: ownerUserId, profile: cached)
        }
        return res.map { $0.blocked }
    }

    func flushPendingSocialSafetyIfNeeded(ownerUserId: String) async {
        guard isOnline, !ownerUserId.isEmpty else { return }
        let pending = visitedProfileCache.pendingActions(ownerUserId: ownerUserId)
        for item in pending {
            guard let validUuid = UUID(uuidString: item.targetUserId.trimmingCharacters(in: .whitespacesAndNewlines)) else {
                visitedProfileCache.removeAction(ownerUserId: ownerUserId, id: item.id)
                continue
            }
            let target = validUuid.uuidString.lowercased()
            switch item.type {
            case "NICKNAME_SET":
                let body = try? JSONEncoder().encode(["nickname": item.value])
                let res: Result<NicknameUpdateResponseDTO, AuthErrorKind> = await request(
                    method: "PUT",
                    path: "v1/users/\(target)/nickname",
                    queryItems: nil,
                    bodyData: body,
                    authenticated: true,
                    idempotencyKey: item.id
                )
                if case .failure(.noInternet) = res { return }
                if case .failure(.rateLimited) = res { return }
                visitedProfileCache.removeAction(ownerUserId: ownerUserId, id: item.id)
            case "NICKNAME_CLEAR":
                let res: Result<NicknameUpdateResponseDTO, AuthErrorKind> = await request(
                    method: "DELETE",
                    path: "v1/users/\(target)/nickname",
                    queryItems: nil,
                    bodyData: nil,
                    authenticated: true,
                    idempotencyKey: item.id
                )
                if case .failure(.noInternet) = res { return }
                if case .failure(.rateLimited) = res { return }
                visitedProfileCache.removeAction(ownerUserId: ownerUserId, id: item.id)
            case "BLOCK", "UNBLOCK":
                let res: Result<BlockMutationResponseDTO, AuthErrorKind> = await request(
                    method: item.type == "BLOCK" ? "POST" : "DELETE",
                    path: "v1/users/\(target)/block",
                    queryItems: nil,
                    bodyData: nil,
                    authenticated: true,
                    idempotencyKey: item.id
                )
                if case .failure(.noInternet) = res { return }
                if case .failure(.rateLimited) = res { return }
                visitedProfileCache.removeAction(ownerUserId: ownerUserId, id: item.id)
            default:
                visitedProfileCache.removeAction(ownerUserId: ownerUserId, id: item.id)
            }
        }
    }

    func lookupUsername(_ rawUsername: String) async -> Result<UsernameLookupResponseDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        let cleaned = UserProfileSafetyValidator.sanitizeUsername(rawUsername)
        return await request(
            method: "GET",
            path: "v1/users/lookup/username",
            queryItems: [URLQueryItem(name: "username", value: cleaned)],
            bodyData: nil,
            authenticated: true
        )
    }

    func submitUserReport(
        targetUserId: String,
        reason: ReportReasonOption,
        impersonatedUsername: String?,
        details: String,
        idempotencyKey: String
    ) async -> Result<ReportUserResponseDTO, AuthErrorKind> {
        guard isOnline else { return .failure(.noInternet) }
        guard let validUuid = UUID(uuidString: targetUserId.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            return .failure(.serverMasked)
        }
        let payload = ReportUserRequestDTO(
            reason: reason.rawValue,
            impersonatedUsername: impersonatedUsername.map { UserProfileSafetyValidator.sanitizeUsername($0) },
            details: UserProfileSafetyValidator.sanitizeDetails(details)
        )
        guard let encoded = try? JSONEncoder().encode(payload) else {
            return .failure(.serverMasked)
        }
        return await request(
            method: "POST",
            path: "v1/users/\(validUuid.uuidString.lowercased())/report",
            queryItems: nil,
            bodyData: encoded,
            authenticated: true,
            idempotencyKey: idempotencyKey
        )
    }

    private func execute<T: Decodable>(_ req: URLRequest, allowAuthRetry: Bool = true) async -> Result<T, AuthErrorKind> {
        do {
            let (data, response) = try await urlSession.data(for: req)
            guard let http = response as? HTTPURLResponse else {
                return .failure(.serverMasked)
            }
            if (200...299).contains(http.statusCode) {
                guard let decoded = try? JSONDecoder().decode(T.self, from: data) else {
                    return .failure(.serverMasked)
                }
                return .success(decoded)
            }
            if http.statusCode == 401 && allowAuthRetry && req.value(forHTTPHeaderField: "Authorization") != nil {
                if let refreshed = await refreshIfNeeded(minRemainingSeconds: 0) {
                    var retryReq = req
                    retryReq.setValue("Bearer \(refreshed.accessToken)", forHTTPHeaderField: "Authorization")
                    return await execute(retryReq, allowAuthRetry: false)
                }
                return .failure(.sessionExpired)
            }
            let apiErr = try? JSONDecoder().decode(ApiErrorBody.self, from: data)
            switch http.statusCode {
            case 400, 422:
                if apiErr?.errorCode == "INVALID_PHONE" { return .failure(.invalidPhone) }
                if apiErr?.errorCode == "INVALID_OTP" || apiErr?.errorCode == "OTP_ATTEMPTS_EXCEEDED" {
                    return .failure(.invalidOtp)
                }
                return .failure(.serverMasked)
            case 401, 403:
                return .failure(.sessionExpired)
            case 409:
                return .failure(.usernameTaken)
            case 429:
                return .failure(.rateLimited)
            default:
                return .failure(.serverMasked)
            }
        } catch let urlErr as URLError where urlErr.code == .notConnectedToInternet || urlErr.code == .timedOut || urlErr.code == .networkConnectionLost {
            return .failure(.noInternet)
        } catch {
            return .failure(.serverMasked)
        }
    }
}

private final class RedirectBlockingDelegate: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}
