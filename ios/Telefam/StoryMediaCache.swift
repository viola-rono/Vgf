import Foundation
import Network

/// App-private persistent offline cache + network-aware background prefetcher for Telefam Stories (iOS 16+).
/// - Always caches thumbnails, avatars, and photo previews to disk.
/// - Prefetches initial bytes of the next 3 unseen videos ONLY on Wi-Fi or fast unconstrained connections.
/// - Wiped completely on sign-out.
final class StoryMediaCache {
    static let shared = StoryMediaCache()

    private let maxMemoryBytes = 16 * 1024 * 1024
    private let maxDiskBytes = 150 * 1024 * 1024
    private let maxVideoPrefetchCount = 3
    private let prefetchByteLimit = 1_500_000

    private let monitor = NWPathMonitor()
    private let monitorQueue = DispatchQueue(label: "com.telefam.stories.netmonitor")
    private let lock = NSLock()
    private var _isFastUnconstrained = false

    let urlCache: URLCache
    private let session: URLSession

    private init() {
        urlCache = URLCache(
            memoryCapacity: maxMemoryBytes,
            diskCapacity: maxDiskBytes,
            diskPath: "telefam_story_media_cache"
        )
        let config = URLSessionConfiguration.default
        config.urlCache = urlCache
        config.requestCachePolicy = .returnCacheDataElseLoad
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 20
        session = URLSession(configuration: config)

        monitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            let fast = path.status == .satisfied &&
                !path.isConstrained &&
                (path.usesInterfaceType(.wifi) || path.usesInterfaceType(.wiredEthernet) || !path.isExpensive)
            self.lock.lock()
            self._isFastUnconstrained = fast
            self.lock.unlock()
        }
        monitor.start(queue: monitorQueue)
    }

    var isFastUnconstrainedNetwork: Bool {
        lock.lock()
        defer { lock.unlock() }
        return _isFastUnconstrained
    }

    func prefetchStories(_ groups: [StoryGroupDTO]) {
        let ranked = groups
            .filter { $0.isOwner || $0.hasUnseen }
            .sorted { lhs, rhs in
                if lhs.isOwner != rhs.isOwner { return lhs.isOwner }
                if lhs.hasUnseen != rhs.hasUnseen { return lhs.hasUnseen }
                if lhs.isMutualFriend != rhs.isMutualFriend { return lhs.isMutualFriend }
                if lhs.isFollowing != rhs.isFollowing { return lhs.isFollowing }
                return lhs.createdAtEpochMs > rhs.createdAtEpochMs
            }

        // 1. Always cache visible card thumbnails, avatars, and photo previews on disk
        var imageURLStrings: [String] = []
        for group in ranked {
            if let avatar = group.ownerAvatarUrl, !avatar.isEmpty { imageURLStrings.append(avatar) }
            if let preview = group.previewItem {
                if let thumb = preview.thumbnailUrl, !thumb.isEmpty { imageURLStrings.append(thumb) }
                if preview.mediaKind == "PHOTO", let media = preview.mediaUrl, !media.isEmpty {
                    imageURLStrings.append(media)
                }
            }
        }
        let uniqueImages = Array(Set(imageURLStrings))

        Task.detached(priority: .utility) { [weak self] in
            guard let self else { return }
            for raw in uniqueImages {
                guard let url = URL(string: raw), url.scheme?.hasPrefix("http") == true else { continue }
                let req = URLRequest(url: url, cachePolicy: .returnCacheDataElseLoad, timeoutInterval: 10)
                if self.urlCache.cachedResponse(for: req) != nil { continue }
                _ = try? await self.session.data(for: req)
            }

            // 2. Prefetch initial bytes of next 3 unseen videos ONLY on Wi-Fi / fast unconstrained networks
            guard self.isFastUnconstrainedNetwork else { return }
            let unseenVideos = ranked
                .filter { $0.isLocalOptimistic != true }
                .compactMap { $0.previewItem }
                .filter { $0.mediaKind == "VIDEO" && !$0.id.hasPrefix("local_") }
                .prefix(self.maxVideoPrefetchCount)

            for item in unseenVideos {
                guard let raw = item.hlsUrl ?? item.mediaUrl,
                      let url = URL(string: raw),
                      url.scheme?.hasPrefix("http") == true else { continue }
                var req = URLRequest(url: url, cachePolicy: .returnCacheDataElseLoad, timeoutInterval: 10)
                req.setValue("bytes=0-\(self.prefetchByteLimit)", forHTTPHeaderField: "Range")
                _ = try? await self.session.data(for: req)
            }
        }
    }

    func clearAll() {
        urlCache.removeAllCachedResponses()
    }
}
