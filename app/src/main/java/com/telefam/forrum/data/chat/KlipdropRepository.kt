package com.telefam.forrum.data.chat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Fetches GIFs, Stickers, and Clips from the Open Mood Sticker Atlas / Klipdrop public catalog.
 * Enforces strict HTTPS allowlist and Room offline caching so stickers render without network hits.
 */
class KlipdropRepository(
    private val dao: KlipdropCacheDao,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    suspend fun getGreetingSticker(): KlipdropItem? = withContext(Dispatchers.IO) {
        val result = search(category = "stickers", query = "hello", limit = 6).getOrNull()
        result?.items?.firstOrNull()
    }

    suspend fun search(
        category: String,
        query: String,
        limit: Int = 24
    ): Result<KlipdropSearchResponse> = withContext(Dispatchers.IO) {
        val normalizedCat = when (category.lowercase()) {
            "stickers", "sticker" -> "stickers"
            "clips", "clip" -> "clips"
            else -> "gifs"
        }
        val queryKey = query.trim().lowercase().ifBlank { "trending" }

        // Serve from Room cache first if fresh
        val cached = dao.getCached(normalizedCat, queryKey)
        if (cached.isNotEmpty() && System.currentTimeMillis() - cached.first().cachedAtEpochMs < CACHE_TTL_MS) {
            return@withContext Result.success(
                KlipdropSearchResponse(
                    items = cached.map {
                        KlipdropItem(it.id, it.category, it.title, it.previewUrl, it.fullUrl, it.isTransparent)
                    },
                    fromCache = true
                )
            )
        }

        val networkResult = runCatching {
            val encodedQ = URLEncoder.encode(if (queryKey == "trending") "happy" else queryKey, "UTF-8")
            val endpoint = "$CATALOG_BASE_URL/$normalizedCat?q=$encodedQ&limit=${limit.coerceIn(1, 30)}"
            val request = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Catalog HTTP ${resp.code}")
                val raw = resp.body?.string().orEmpty()
                parseItems(raw, normalizedCat)
            }
        }

        val fetched = networkResult.getOrNull().orEmpty()
        if (fetched.isNotEmpty()) {
            val now = System.currentTimeMillis()
            dao.upsertAll(
                fetched.map {
                    KlipdropCacheEntity(
                        id = "${normalizedCat}_${it.id}",
                        category = normalizedCat,
                        queryKey = queryKey,
                        title = it.title,
                        previewUrl = it.previewUrl,
                        fullUrl = it.fullUrl,
                        isTransparent = it.isTransparent,
                        cachedAtEpochMs = now
                    )
                }
            )
            dao.pruneOlderThan(now - MAX_CACHE_AGE_MS)
            return@withContext Result.success(KlipdropSearchResponse(items = fetched, fromCache = false))
        }

        // Offline fallback to any stale cached entries
        if (cached.isNotEmpty()) {
            return@withContext Result.success(
                KlipdropSearchResponse(
                    items = cached.map {
                        KlipdropItem(it.id, it.category, it.title, it.previewUrl, it.fullUrl, it.isTransparent)
                    },
                    fromCache = true
                )
            )
        }

        Result.failure(networkResult.exceptionOrNull() ?: IllegalStateException("Unavailable offline"))
    }

    private fun parseItems(rawJson: String, category: String): List<KlipdropItem> {
        val trimmed = rawJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("items")
                    ?: obj.optJSONArray("results")
                    ?: obj.optJSONObject("data")?.optJSONArray("data")
                    ?: obj.optJSONArray("data")
                    ?: JSONArray()
            }
            else -> return emptyList()
        }
        val out = mutableListOf<KlipdropItem>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { item.optString("slug").ifBlank { i.toString() } }
            val title = item.optString("title").ifBlank { category }
            val fileObj = item.optJSONObject("file")
            val hdUrl = fileObj?.optJSONObject("hd")?.optJSONObject("webp")?.optString("url")
                ?: fileObj?.optJSONObject("hd")?.optJSONObject("gif")?.optString("url")
                ?: item.optString("fullUrl")
                ?: item.optString("url")
            val smUrl = fileObj?.optJSONObject("sm")?.optJSONObject("webp")?.optString("url")
                ?: fileObj?.optJSONObject("sm")?.optJSONObject("gif")?.optString("url")
                ?: item.optString("previewUrl")
                ?: hdUrl

            val safeFull = hdUrl.takeIf { isAllowedMediaUrl(it) } ?: continue
            val safePreview = smUrl.takeIf { isAllowedMediaUrl(it) } ?: safeFull
            out.add(
                KlipdropItem(
                    id = id,
                    category = category,
                    title = title,
                    previewUrl = safePreview,
                    fullUrl = safeFull,
                    isTransparent = category == "stickers"
                )
            )
        }
        return out
    }

    companion object {
        private const val CATALOG_BASE_URL = "https://open-mood-sticker-atlas.lovable.app/api"
        private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L
        private const val MAX_CACHE_AGE_MS = 7L * 24L * 60L * 60L * 1000L

        private val ALLOWED_HOST_SUFFIXES = listOf(
            "klipy.com",
            "open-mood-sticker-atlas.lovable.app",
            "lovable.app",
            "tenor.com",
            "giphy.com"
        )

        fun isAllowedMediaUrl(rawUrl: String?): Boolean {
            if (rawUrl.isNullOrBlank()) return false
            return runCatching {
                val uri = URI(rawUrl.trim())
                if (!uri.scheme.equals("https", ignoreCase = true)) return false
                val host = uri.host?.lowercase() ?: return false
                ALLOWED_HOST_SUFFIXES.any { suffix -> host == suffix || host.endsWith(".$suffix") }
            }.getOrDefault(false)
        }
    }
}
