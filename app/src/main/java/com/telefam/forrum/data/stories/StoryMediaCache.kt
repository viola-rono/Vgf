package com.telefam.forrum.data.stories

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import coil.ImageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * App-private persistent offline cache + network-aware background prefetcher for Telefam Stories.
 * - Always caches thumbnails & photo previews to disk so Home loads instantly offline.
 * - Prefetches the next 3 unseen videos ONLY on Wi-Fi / fast non-restricted connections.
 * - Capped with an LRU 150 MB video evictor and wiped completely on sign-out.
 */
@OptIn(UnstableApi::class)
object StoryMediaCache {
    private const val MAX_VIDEO_CACHE_BYTES = 150L * 1024L * 1024L
    private const val MAX_VIDEO_PREFETCH_COUNT = 3
    private const val PREFETCH_FIRST_BYTES = 1_500_000L

    @Volatile
    private var simpleCache: SimpleCache? = null
    private val cacheLock = Any()

    private fun getCache(context: Context): SimpleCache? {
        simpleCache?.let { return it }
        synchronized(cacheLock) {
            simpleCache?.let { return it }
            return runCatching {
                val appCtx = context.applicationContext
                val dir = File(appCtx.cacheDir, "telefam_story_video_cache").apply { mkdirs() }
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_VIDEO_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(appCtx)
                SimpleCache(dir, evictor, dbProvider).also { simpleCache = it }
            }.getOrNull()
        }
    }

    fun buildDataSourceFactory(context: Context): DataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)
            .setAllowCrossProtocolRedirects(false)
        val cache = getCache(context) ?: return httpFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun isFastUnconstrainedNetwork(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        // Respect Android Data Saver when on cellular
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (cm.isActiveNetworkMetered && cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) {
                return false
            }
        }
        val isWifiOrEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val isNotMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val fastCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            caps.linkDownstreamBandwidthKbps >= 5_000
        return isWifiOrEthernet || isNotMetered || fastCellular
    }

    suspend fun prefetchStories(context: Context, groups: List<StoryGroupModel>) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val imageLoader = ImageLoader(appCtx)
        val ranked = StoryFeedRanker.rankForHome(groups, includeSeen = false)

        // 1. Always cache visible card thumbnails, avatars, and photo previews to disk
        val thumbUrls = buildList {
            ranked.forEach { group ->
                group.ownerAvatarUrl?.takeIf { it.isNotBlank() }?.let(::add)
                val preview = group.previewItem
                preview?.thumbnailUrl?.takeIf { it.isNotBlank() }?.let(::add)
                if (preview != null && preview.mediaKind == "PHOTO") {
                    preview.mediaUrl?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.distinct()

        thumbUrls.forEach { url ->
            runCatching {
                val req = ImageRequest.Builder(appCtx)
                    .data(url)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
                imageLoader.enqueue(req)
            }
        }

        // 2. Prefetch initial bytes of next 3 unseen videos ONLY on Wi-Fi / fast non-restricted data
        if (!isFastUnconstrainedNetwork(appCtx)) return@withContext
        val cache = getCache(appCtx) ?: return@withContext
        val dataSourceFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(
                DefaultHttpDataSource.Factory()
                    .setConnectTimeoutMs(6_000)
                    .setReadTimeoutMs(10_000)
                    .setAllowCrossProtocolRedirects(false)
            )

        val unseenVideos = ranked
            .filterNot { it.isLocalOptimistic }
            .mapNotNull { it.previewItem }
            .filter { it.mediaKind == "VIDEO" && !it.id.startsWith("local_") }
            .take(MAX_VIDEO_PREFETCH_COUNT)

        unseenVideos.forEach { item ->
            val targetUrl = item.hlsUrl ?: item.mediaUrl ?: return@forEach
            if (targetUrl.startsWith("content://") || targetUrl.startsWith("file://")) return@forEach
            runCatching {
                val ds = dataSourceFactory.createDataSource()
                val spec = DataSpec.Builder()
                    .setUri(Uri.parse(targetUrl))
                    .setPosition(0L)
                    .setLength(PREFETCH_FIRST_BYTES)
                    .build()
                CacheWriter(ds, spec, null, null).cache()
            }
        }
    }

    fun clearAll(context: Context) {
        synchronized(cacheLock) {
            runCatching { simpleCache?.release() }
            simpleCache = null
            runCatching {
                File(context.applicationContext.cacheDir, "telefam_story_video_cache").deleteRecursively()
            }
        }
    }
}
