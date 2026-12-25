package com.telefam.forrum.data.stories

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.telefam.forrum.data.network.TelefamApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Coordinates Telefam Stories: live feed API, on-device JSON cache for instant cold launch,
 * mutual-friend audience list, iTunes music search proxy, view/like/mute/report mutations,
 * and persistent WorkManager upload queue with live rounding progress state.
 */
class StoryRepository(
    private val context: Context,
    private val apiClient: TelefamApiClient
) {
    private val moshi = Moshi.Builder().build()
    private val feedAdapter = moshi.adapter(StoryFeedResponse::class.java)
    private val overlayListType = Types.newParameterizedType(List::class.java, StoryOverlay::class.java)
    private val overlayAdapter = moshi.adapter<List<StoryOverlay>>(overlayListType)
    private val draftAdapter = moshi.adapter(QueuedStoryDraft::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val cacheFile = File(context.filesDir, "stories_feed_cache.json")
    private val uploadStagingDir = File(context.filesDir, "story_upload_staging").apply { mkdirs() }

    private val _allStories = MutableStateFlow<List<StoryGroupModel>>(emptyList())
    val allStories: StateFlow<List<StoryGroupModel>> = _allStories.asStateFlow()

    private val _uploadState = MutableStateFlow<StoryUploadProgress?>(null)
    val uploadState: StateFlow<StoryUploadProgress?> = _uploadState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _mutualFriends = MutableStateFlow<List<StoryAudienceMember>>(emptyList())
    val mutualFriends: StateFlow<List<StoryAudienceMember>> = _mutualFriends.asStateFlow()

    init {
        scope.launch { loadFromCache() }
    }

    suspend fun loadFromCache() = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext
        runCatching {
            val parsed = feedAdapter.fromJson(cacheFile.readText())
            if (parsed != null) {
                _allStories.value = parsed.items
            }
        }
    }

    suspend fun refreshFeed(includeSeen: Boolean = true): Result<List<StoryGroupModel>> = withContext(Dispatchers.IO) {
        _isRefreshing.value = true
        try {
            val resp = apiClient.storyApi.getFeed(includeSeen = includeSeen)
            _allStories.value = resp.items
            runCatching { cacheFile.writeText(feedAdapter.toJson(resp)) }
            Result.success(resp.items)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            _isRefreshing.value = false
        }
    }

    suspend fun refreshMutualFriends(): Result<List<StoryAudienceMember>> = withContext(Dispatchers.IO) {
        runCatching {
            val list = apiClient.storyApi.getMutualFriends().items
            _mutualFriends.value = list
            list
        }
    }

    suspend fun searchMusic(query: String): Result<List<StoryMusicTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            apiClient.storyApi.searchMusic(query.trim().ifBlank { "afrobeats" }).items
        }
    }

    fun enqueueStoryUpload(
        slides: List<StoryDraftSlide>,
        visibility: StoryVisibility,
        expiresHours: Int,
        aiLabeled: Boolean,
        locationLabel: String?,
        linkUrl: String?,
        linkLabel: String?,
        musicTrack: StoryMusicTrack?,
        customAudienceIds: List<String>
    ): String {
        val workTag = "story_upload_${UUID.randomUUID()}"
        val coverUri = slides.firstOrNull { !it.localUri.isNullOrBlank() }?.localUri
        _uploadState.value = StoryUploadProgress(
            workId = workTag,
            state = StoryUploadState.UPLOADING,
            progress = 0.08f,
            coverUri = coverUri
        )

        scope.launch {
            runCatching {
                val stagedSpecs = slides.map { slide ->
                    val cachePath = if (slide.mode != StoryMode.TEXT && !slide.localUri.isNullOrBlank()) {
                        val ext = when {
                            slide.mimeType.contains("mp4") -> "mp4"
                            slide.mimeType.contains("quicktime") || slide.mimeType.contains("mov") -> "mov"
                            slide.mimeType.contains("png") -> "png"
                            slide.mimeType.contains("webp") -> "webp"
                            else -> "jpg"
                        }
                        val dest = File(uploadStagingDir, "${UUID.randomUUID()}.$ext")
                        StoryUploadWorker.copyUriToFile(context, Uri.parse(slide.localUri), dest)
                        dest.absolutePath
                    } else ""

                    LocalSlideUploadSpec(
                        mediaKind = when (slide.mode) {
                            StoryMode.TEXT -> "TEXT"
                            StoryMode.VIDEOS -> "VIDEO"
                            else -> if (slide.mimeType.startsWith("video/")) "VIDEO" else "PHOTO"
                        },
                        originalUri = slide.localUri.orEmpty(),
                        localCachePath = cachePath,
                        mimeType = slide.mimeType,
                        naturalWidth = slide.naturalWidth,
                        naturalHeight = slide.naturalHeight,
                        durationMs = slide.durationMs,
                        trimStartMs = slide.trimStartMs,
                        trimEndMs = slide.trimEndMs,
                        textBody = slide.textBody.takeIf { it.isNotBlank() },
                        textBgId = slide.textBgId,
                        textColorHex = slide.textColorHex,
                        textFontId = slide.textFontId,
                        overlaysJson = encodeOverlays(slide.overlays)
                    )
                }

                val baseReq = CreateStoryRequest(
                    visibility = visibility.wire,
                    expiresHours = expiresHours,
                    aiLabeledByOwner = aiLabeled,
                    locationLabel = locationLabel?.trim()?.takeIf { it.isNotBlank() },
                    linkUrl = linkUrl?.trim()?.takeIf { StoryCatalog.isValidHttpsLink(it) },
                    linkLabel = linkLabel?.trim()?.takeIf { it.isNotBlank() },
                    musicTrackId = musicTrack?.trackId,
                    musicTitle = musicTrack?.title,
                    musicArtist = musicTrack?.artist,
                    musicPreviewUrl = musicTrack?.previewUrl,
                    musicArtworkUrl = musicTrack?.artworkUrl,
                    customAudienceIds = customAudienceIds,
                    items = emptyList()
                )
                val draftFile = File(uploadStagingDir, "$workTag.json")
                draftFile.writeText(draftAdapter.toJson(QueuedStoryDraft(baseReq, stagedSpecs)))

                val workRequest = OneTimeWorkRequestBuilder<StoryUploadWorker>()
                    .setInputData(workDataOf(StoryUploadWorker.KEY_DRAFT_FILE to draftFile.absolutePath))
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .addTag(workTag)
                    .build()

                val wm = WorkManager.getInstance(context)
                wm.enqueueUniqueWork(workTag, ExistingWorkPolicy.KEEP, workRequest)

                wm.getWorkInfoByIdFlow(workRequest.id).collect { info ->
                    if (info == null) return@collect
                    when (info.state) {
                        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                            _uploadState.value = StoryUploadProgress(workTag, StoryUploadState.UPLOADING, 0.15f, coverUri)
                        }
                        WorkInfo.State.RUNNING -> {
                            val p = info.progress.getFloat(StoryUploadWorker.KEY_PROGRESS, 0.35f)
                            _uploadState.value = StoryUploadProgress(
                                workId = workTag,
                                state = if (p >= 0.9f) StoryUploadState.PROCESSING else StoryUploadState.UPLOADING,
                                progress = p.coerceIn(0.1f, 0.98f),
                                coverUri = coverUri
                            )
                        }
                        WorkInfo.State.SUCCEEDED -> {
                            _uploadState.value = StoryUploadProgress(workTag, StoryUploadState.UPLOADED, 1.0f, coverUri)
                            refreshFeed(includeSeen = true)
                            return@collect
                        }
                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                            _uploadState.value = StoryUploadProgress(
                                workId = workTag,
                                state = StoryUploadState.FAILED,
                                progress = 0f,
                                coverUri = coverUri,
                                error = info.outputData.getString(StoryUploadWorker.KEY_ERROR) ?: "Upload failed"
                            )
                            return@collect
                        }
                    }
                }
            }.onFailure { err ->
                _uploadState.value = StoryUploadProgress(workTag, StoryUploadState.FAILED, 0f, coverUri, err.message)
            }
        }
        return workTag
    }

    fun clearUploadBadge() {
        _uploadState.value = null
    }

    suspend fun markViewed(itemId: String) {
        // Optimistic local state update so card immediately switches to next unseen thumbnail
        _allStories.value = _allStories.value.map { group ->
            if (group.items.none { it.id == itemId }) group
            else {
                val updatedItems = group.items.map { if (it.id == itemId) it.copy(isViewed = true) else it }
                val nextUnseen = updatedItems.indexOfFirst { !it.isViewed }
                group.copy(
                    items = updatedItems,
                    allViewed = nextUnseen < 0,
                    firstUnseenIndex = if (nextUnseen < 0) 0 else nextUnseen
                )
            }
        }
        runCatching { apiClient.storyApi.recordView(itemId) }
    }

    suspend fun toggleLike(itemId: String): Result<StoryLikeToggleResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val res = apiClient.storyApi.toggleLike(itemId)
            _allStories.value = _allStories.value.map { group ->
                if (group.items.none { it.id == itemId }) group
                else group.copy(
                    items = group.items.map { item ->
                        if (item.id == itemId) item.copy(isLiked = res.liked, likesCount = res.likesCount) else item
                    }
                )
            }
            res
        }
    }

    suspend fun listViewers(itemId: String): Result<List<StoryAudienceMember>> = withContext(Dispatchers.IO) {
        runCatching { apiClient.storyApi.listViewers(itemId).items }
    }

    suspend fun listLikers(itemId: String): Result<List<StoryAudienceMember>> = withContext(Dispatchers.IO) {
        runCatching { apiClient.storyApi.listLikers(itemId).items }
    }

    suspend fun updatePrivacy(storyId: String, visibility: StoryVisibility, customIds: List<String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                apiClient.storyApi.updatePrivacy(storyId, UpdateStoryPrivacyRequest(visibility.wire, customIds))
                _allStories.value = _allStories.value.map { group ->
                    if (group.storyId == storyId) group.copy(visibility = visibility.wire, customAudienceIds = customIds) else group
                }
            }
        }

    suspend fun deleteStory(storyId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            apiClient.storyApi.deleteStory(storyId)
            _allStories.value = _allStories.value.filterNot { it.storyId == storyId }
        }
    }

    suspend fun muteUser(targetUserId: String, muted: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            apiClient.storyApi.setMuted(targetUserId, StoryMuteRequest(muted))
            if (muted) {
                _allStories.value = _allStories.value.filterNot { it.ownerId == targetUserId }
            }
        }
    }

    suspend fun reportItem(itemId: String, reason: String, details: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { apiClient.storyApi.reportItem(itemId, StoryReportRequest(reason, details)).reportId }
    }

    fun encodeOverlays(overlays: List<StoryOverlay>): String =
        runCatching { overlayAdapter.toJson(overlays) }.getOrDefault("[]")

    fun decodeOverlays(raw: String?): List<StoryOverlay> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return runCatching { overlayAdapter.fromJson(raw).orEmpty() }.getOrDefault(emptyList())
    }

    fun wipeForLogout() {
        _allStories.value = emptyList()
        _uploadState.value = null
        _mutualFriends.value = emptyList()
        runCatching { cacheFile.delete() }
    }
}
