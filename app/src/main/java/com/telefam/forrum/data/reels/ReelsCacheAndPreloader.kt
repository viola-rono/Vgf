package com.telefam.forrum.data.reels

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure policy helpers for adaptive disk cache sizing (100–250 MB based on free storage),
 * compact counters (4.7K, 32K, 1.2M), and next-5 preload windowing.
 */
object ReelsCachePolicy {
    const val MIN_CACHE_BYTES: Long = 100L * 1024L * 1024L
    const val MAX_CACHE_BYTES: Long = 250L * 1024L * 1024L
    const val PRELOAD_AHEAD_COUNT: Int = 5
    const val PRELOAD_CHUNK_BYTES: Long = 1_536L * 1024L // 1.5 MB opening chunk

    /**
     * Scales cache budget between 100 MB and 250 MB using ~5% of available disk space
     * so low-end phones never run out of storage while higher-storage devices stay fast.
     */
    fun computeAdaptiveBudgetBytes(availableFreeBytes: Long): Long {
        if (availableFreeBytes <= 0L) return MIN_CACHE_BYTES
        val fivePercent = (availableFreeBytes * 0.05).toLong()
        return fivePercent.coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES)
    }

    fun formatCompactCount(count: Long): String {
        val safe = count.coerceAtLeast(0L)
        return when {
            safe >= 1_000_000L -> String.format(Locale.US, "%.1fM", safe / 1_000_000.0).replace(".0M", "M")
            safe >= 1_000L -> String.format(Locale.US, "%.1fK", safe / 1_000.0).replace(".0K", "K")
            else -> safe.toString()
        }
    }

    fun selectPreloadSlice(totalSize: Int, currentIndex: Int, ahead: Int = PRELOAD_AHEAD_COUNT): IntRange {
        if (totalSize <= 0) return IntRange.EMPTY
        val start = (currentIndex + 1).coerceAtLeast(0)
        val end = (currentIndex + ahead).coerceAtMost(totalSize - 1)
        return if (start <= end) start..end else IntRange.EMPTY
    }
}

/**
 * Shared LRU Media3 disk cache + background next-5 video chunk preloader.
 */
@UnstableApi
object ReelsMediaCache {
    private const val CACHE_DIR_NAME = "telefam_reels_cache"
    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preloadedKeys = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var cacheInstance: SimpleCache? = null

    fun getCache(context: Context): SimpleCache {
        return cacheInstance ?: synchronized(this) {
            cacheInstance ?: run {
                val appCtx = context.applicationContext
                val dir = File(appCtx.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
                val freeBytes = runCatching { StatFs(appCtx.cacheDir.path).availableBytes }.getOrDefault(0L)
                val budgetBytes = ReelsCachePolicy.computeAdaptiveBudgetBytes(freeBytes)
                val evictor = LeastRecentlyUsedCacheEvictor(budgetBytes)
                val dbProvider = StandaloneDatabaseProvider(appCtx)
                SimpleCache(dir, evictor, dbProvider).also { cacheInstance = it }
            }
        }
    }

    fun createCacheDataSourceFactory(context: Context): CacheDataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
        val upstream = DefaultDataSource.Factory(context.applicationContext, httpFactory)
        return CacheDataSource.Factory()
            .setCache(getCache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun preloadUpcoming(context: Context, reels: List<ReelItemDto>, currentIndex: Int) {
        val range = ReelsCachePolicy.selectPreloadSlice(reels.size, currentIndex)
        if (range.isEmpty()) return
        val factory = createCacheDataSourceFactory(context)
        for (idx in range) {
            val item = reels.getOrNull(idx) ?: continue
            val url = item.mediaUrl?.takeIf { it.isNotBlank() } ?: item.hlsUrl?.takeIf { it.isNotBlank() } ?: continue
            val key = item.postId
            if (!preloadedKeys.add(key)) continue
            preloadScope.launch {
                runCatching {
                    val dataSource = factory.createDataSource()
                    val length = if (url.endsWith(".m3u8")) 256L * 1024L else ReelsCachePolicy.PRELOAD_CHUNK_BYTES
                    val spec = DataSpec.Builder()
                        .setUri(Uri.parse(url))
                        .setPosition(0L)
                        .setLength(length)
                        .setKey(key)
                        .build()
                    CacheWriter(dataSource, spec, null, null).cache()
                }.onFailure {
                    preloadedKeys.remove(key)
                }
            }
        }
    }

    fun clearIfLowStorage(context: Context) {
        val freeBytes = runCatching { StatFs(context.applicationContext.cacheDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (freeBytes < 120L * 1024L * 1024L) {
            runCatching {
                cacheInstance?.release()
                cacheInstance = null
                preloadedKeys.clear()
                File(context.applicationContext.cacheDir, CACHE_DIR_NAME).deleteRecursively()
            }
        }
    }
}

/**
 * Zero-permission MediaStore video download exporter (scoped storage compliant).
 */
object ReelsDownloader {
    suspend fun saveVideoToDevice(context: Context, signedDownloadUrl: String, fileNameBase: String): Boolean =
        withContext(Dispatchers.IO) {
            val safeName = "Telefam_${fileNameBase.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24)}_${System.currentTimeMillis()}.mp4"
            val conn = (URL(signedDownloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Telefam")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
                    resolver.openOutputStream(uri)?.use { out ->
                        conn.inputStream.use { it.copyTo(out) }
                    } ?: return@withContext false
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } else {
                    val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
                    val outFile = File(targetDir, safeName)
                    conn.inputStream.use { input -> outFile.outputStream().use { input.copyTo(it) } }
                    true
                }
            } catch (_: Throwable) {
                false
            } finally {
                conn.disconnect()
            }
        }
}
