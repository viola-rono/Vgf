package com.telefam.forrum.data.posts

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class QueuedPostMediaSpec(
    val mediaKind: String,
    val originalUri: String,
    val localPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val autoTrimmed: Boolean = false,
    val coverFrameMs: Long = 0L,
    val manualThumbnailLocalPath: String? = null,
    val serverUploadId: String? = null,
    val serverStorageKey: String? = null,
    val manualThumbnailStorageKey: String? = null
)

@JsonClass(generateAdapter = true)
data class QueuedPostDraft(
    val draftId: String,
    val baseRequest: CreatePostRequest,
    val media: List<QueuedPostMediaSpec>,
    val createdPostId: String? = null
)

/**
 * In-process reactive mirror of active WorkManager background post uploads,
 * keeping both the Upload Progress screen and system notification bar synchronized.
 */
object PostUploadTracker {
    private val _state = MutableStateFlow(PostUploadStageState())
    val state: StateFlow<PostUploadStageState> = _state.asStateFlow()

    fun update(next: PostUploadStageState) {
        _state.value = next
    }

    fun reset() {
        _state.value = PostUploadStageState()
    }
}

/**
 * Durable chunked upload worker supporting:
 * - Resumable 4 MB chunks with SHA-256 verification per chunk
 * - Live notification bar progress (continues even when app is closed)
 * - Automatic exponential retry on flaky mobile connections
 * - Post creation + processing status poll + duplicate match detection
 */
class PostUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val moshi = Moshi.Builder().build()
    private val draftAdapter = moshi.adapter(QueuedPostDraft::class.java)
    private val notifManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        ensureNotificationChannel()
        val draftPath = inputData.getString(KEY_DRAFT_FILE) ?: return@withContext Result.failure()
        val draftFile = File(draftPath)
        if (!draftFile.exists()) return@withContext Result.failure()

        var draft = runCatching { draftAdapter.fromJson(draftFile.readText()) }.getOrNull()
            ?: return@withContext Result.failure()

        val api = TelefamApiClient(SecureSessionStore(applicationContext)).postApi

        try {
            setForeground(createForegroundInfo(0, "Preparing upload..."))

            val totalBytesAll = draft.media.sumOf { maxOf(it.sizeBytes, 1L) }.coerceAtLeast(1L)
            var uploadedBytesAll = 0L
            val uploadedMediaPayloads = mutableListOf<CreatePostMediaPayload>()

            val updatedMediaSpecs = draft.media.toMutableList()
            for (idx in updatedMediaSpecs.indices) {
                var spec = updatedMediaSpecs[idx]

                if (spec.serverStorageKey.isNullOrBlank()) {
                    val file = File(spec.localPath)
                    if (!file.exists()) {
                        copyUriToFile(applicationContext, Uri.parse(spec.originalUri), file)
                    }
                    val actualSize = file.length()
                    if (actualSize <= 0L) return@withContext Result.failure()

                    val storageKey = uploadFileInChunks(
                        api = api,
                        file = file,
                        mediaKind = spec.mediaKind,
                        mimeType = spec.mimeType,
                        existingUploadId = spec.serverUploadId,
                        onUploadId = { uid ->
                            spec = spec.copy(serverUploadId = uid)
                            updatedMediaSpecs[idx] = spec
                            draft = draft.copy(media = updatedMediaSpecs)
                            saveDraft(draftFile, draft)
                        },
                        onChunkProgress = { sentBytes ->
                            val frac = ((uploadedBytesAll + sentBytes).toFloat() / totalBytesAll.toFloat()).coerceIn(0f, 0.72f)
                            val pct = (frac * 100).toInt()
                            val label = if (spec.mediaKind == "VIDEO") {
                                "Uploading video ${pct}%"
                            } else {
                                "Photo ${idx + 1} of ${draft.media.size} (${pct}%)"
                            }
                            PostUploadTracker.update(
                                PostUploadStageState(
                                    workId = id.toString(),
                                    isActive = true,
                                    overallProgress = frac,
                                    uploadDone = false,
                                    uploadSubtitle = label,
                                    processingActive = false,
                                    publishingActive = false,
                                    chipLabel = "Uploading in background"
                                )
                            )
                            runCatching { setForegroundAsync(createForegroundInfo(pct, label)) }
                        }
                    )
                    spec = spec.copy(serverStorageKey = storageKey)
                    updatedMediaSpecs[idx] = spec
                    draft = draft.copy(media = updatedMediaSpecs)
                    saveDraft(draftFile, draft)
                }

                // Upload optional custom manual thumbnail.
                if (!spec.manualThumbnailLocalPath.isNullOrBlank() && spec.manualThumbnailStorageKey.isNullOrBlank()) {
                    val thumbFile = File(spec.manualThumbnailLocalPath!!)
                    if (thumbFile.exists() && thumbFile.length() > 0L) {
                        val thumbKey = uploadFileInChunks(
                            api = api,
                            file = thumbFile,
                            mediaKind = "THUMBNAIL",
                            mimeType = "image/jpeg",
                            existingUploadId = null,
                            onUploadId = {},
                            onChunkProgress = {}
                        )
                        spec = spec.copy(manualThumbnailStorageKey = thumbKey)
                        updatedMediaSpecs[idx] = spec
                        draft = draft.copy(media = updatedMediaSpecs)
                        saveDraft(draftFile, draft)
                    }
                }

                uploadedBytesAll += maxOf(spec.sizeBytes, 1L)
                uploadedMediaPayloads.add(
                    CreatePostMediaPayload(
                        mediaKind = spec.mediaKind,
                        mimeType = spec.mimeType,
                        fileSizeBytes = spec.sizeBytes,
                        naturalWidth = spec.width,
                        naturalHeight = spec.height,
                        durationMs = spec.durationMs,
                        trimStartMs = spec.trimStartMs,
                        trimEndMs = spec.trimEndMs,
                        autoTrimmed = spec.autoTrimmed,
                        originalStorageKey = spec.serverStorageKey!!,
                        manualThumbnailKey = spec.manualThumbnailStorageKey,
                        coverFrameMs = spec.coverFrameMs
                    )
                )
            }

            // Stage 1 complete -> Create post on server.
            val uploadReadyLabel = when {
                draft.media.isEmpty() -> "Ready"
                draft.media.any { it.mediaKind == "VIDEO" } -> "Video ready"
                draft.media.size == 1 -> "Photo ready"
                else -> "${draft.media.size} photos ready"
            }
            PostUploadTracker.update(
                PostUploadStageState(
                    workId = id.toString(),
                    postId = draft.createdPostId,
                    isActive = true,
                    overallProgress = 0.74f,
                    uploadDone = true,
                    uploadSubtitle = uploadReadyLabel,
                    processingActive = true,
                    processingSubtitle = "Adding details...",
                    publishingActive = false,
                    chipLabel = "This may take a few seconds"
                )
            )
            setForeground(createForegroundInfo(74, "Processing content..."))

            val postId = draft.createdPostId ?: run {
                val created = api.createPost(draft.baseRequest.copy(media = uploadedMediaPayloads))
                draft = draft.copy(createdPostId = created.postId)
                saveDraft(draftFile, draft)
                created.postId
            }

            // Poll server worker until published or duplicate match found.
            var lastStatus: PostStatusResponse? = null
            for (poll in 0 until 45) {
                val status = runCatching { api.getPostStatus(postId) }.getOrNull()
                if (status != null) {
                    lastStatus = status
                    val mappedProgress = (0.74f + (status.processingProgress / 100f) * 0.24f).coerceIn(0.75f, 0.99f)
                    if (status.publishState == "DUPLICATE_REVIEW" && status.duplicateMatch != null) {
                        PostUploadTracker.update(
                            PostUploadStageState(
                                workId = id.toString(),
                                postId = postId,
                                isActive = false,
                                overallProgress = 0.92f,
                                uploadDone = true,
                                uploadSubtitle = uploadReadyLabel,
                                processingDone = true,
                                processingSubtitle = "Content matched",
                                publishingActive = true,
                                publishingSubtitle = "Action required",
                                chipLabel = "Review match",
                                publishState = "DUPLICATE_REVIEW",
                                duplicateMatch = status.duplicateMatch
                            )
                        )
                        showCompletionNotification("Review match", "Similar content found")
                        cleanupDraft(draftFile, draft)
                        return@withContext Result.success()
                    }
                    if (status.publishState == "PUBLISHED") {
                        break
                    }
                    val stageText = when (status.processingStage) {
                        "TRANSCODING" -> "Optimizing quality..."
                        "FINGERPRINTING" -> "Checking content..."
                        "PUBLISHING" -> "Almost done..."
                        else -> "Adding details..."
                    }
                    PostUploadTracker.update(
                        PostUploadStageState(
                            workId = id.toString(),
                            postId = postId,
                            isActive = true,
                            overallProgress = mappedProgress,
                            uploadDone = true,
                            uploadSubtitle = uploadReadyLabel,
                            processingActive = status.processingStage != "PUBLISHING",
                            processingDone = status.processingStage == "PUBLISHING",
                            processingSubtitle = if (status.processingStage == "PUBLISHING") "Ready" else stageText,
                            publishingActive = status.processingStage == "PUBLISHING",
                            publishingSubtitle = "Almost done...",
                            chipLabel = "This may take a few seconds"
                        )
                    )
                    runCatching { setForegroundAsync(createForegroundInfo((mappedProgress * 100).toInt(), stageText)) }
                }
                delay(1_500L)
            }

            PostUploadTracker.update(
                PostUploadStageState(
                    workId = id.toString(),
                    postId = postId,
                    isActive = false,
                    overallProgress = 1f,
                    uploadDone = true,
                    uploadSubtitle = uploadReadyLabel,
                    processingDone = true,
                    processingSubtitle = "Done",
                    publishingDone = true,
                    publishingSubtitle = "Posted",
                    chipLabel = "Posted",
                    publishState = lastStatus?.publishState ?: "PUBLISHED"
                )
            )
            showCompletionNotification("Posted", "Your post is live on Telefam")
            cleanupDraft(draftFile, draft)
            Result.success()
        } catch (t: Throwable) {
            if (runAttemptCount < 4) {
                PostUploadTracker.update(
                    PostUploadTracker.state.value.copy(
                        isActive = true,
                        chipLabel = "Retrying upload...",
                        errorMessage = null
                    )
                )
                Result.retry()
            } else {
                PostUploadTracker.update(
                    PostUploadTracker.state.value.copy(
                        isActive = false,
                        errorMessage = t.message ?: "Upload failed",
                        chipLabel = "Tap to retry"
                    )
                )
                showCompletionNotification("Upload paused", "Open Telefam to retry")
                Result.failure()
            }
        }
    }

    private suspend fun uploadFileInChunks(
        api: TelefamPostApi,
        file: File,
        mediaKind: String,
        mimeType: String,
        existingUploadId: String?,
        onUploadId: (String) -> Unit,
        onChunkProgress: (Long) -> Unit
    ): String {
        val totalSize = file.length()
        val uploadId: String
        val chunkSize: Int
        val totalChunks: Int
        val alreadyUploaded: MutableSet<Int>

        if (!existingUploadId.isNullOrBlank()) {
            val status = runCatching { api.getUploadStatus(existingUploadId) }.getOrNull()
            if (status != null && status.status == "COMPLETED" && !status.storageKey.isNullOrBlank()) {
                return status.storageKey
            }
            if (status != null && status.status == "UPLOADING") {
                uploadId = existingUploadId
                chunkSize = PostCatalog.CHUNK_SIZE_BYTES
                totalChunks = status.totalChunks
                alreadyUploaded = status.uploadedChunkIndices.toMutableSet()
            } else {
                val init = api.initUpload(InitPostUploadRequest(mediaKind, mimeType, totalSize))
                uploadId = init.uploadId
                chunkSize = init.chunkSizeBytes
                totalChunks = init.totalChunks
                alreadyUploaded = init.uploadedChunkIndices.toMutableSet()
                onUploadId(uploadId)
            }
        } else {
            val init = api.initUpload(InitPostUploadRequest(mediaKind, mimeType, totalSize))
            uploadId = init.uploadId
            chunkSize = init.chunkSizeBytes
            totalChunks = init.totalChunks
            alreadyUploaded = init.uploadedChunkIndices.toMutableSet()
            onUploadId(uploadId)
        }

        val buffer = ByteArray(chunkSize)
        var bytesDone = 0L
        RandomAccessFile(file, "r").use { raf ->
            for (chunkIndex in 0 until totalChunks) {
                val offset = chunkIndex.toLong() * chunkSize.toLong()
                val remaining = (totalSize - offset).coerceAtLeast(0L)
                val toRead = minOf(chunkSize.toLong(), remaining).toInt()
                if (chunkIndex in alreadyUploaded) {
                    bytesDone += toRead
                    onChunkProgress(bytesDone)
                    continue
                }
                raf.seek(offset)
                raf.readFully(buffer, 0, toRead)
                val chunkBytes = if (toRead == buffer.size) buffer else buffer.copyOf(toRead)
                val sha = sha256Hex(chunkBytes)
                val body = chunkBytes.toRequestBody("application/octet-stream".toMediaType())
                api.uploadChunk(uploadId, chunkIndex, sha, body)
                bytesDone += toRead
                onChunkProgress(bytesDone)
            }
        }

        val completed = api.completeUpload(uploadId)
        return completed.storageKey
    }

    private fun saveDraft(file: File, draft: QueuedPostDraft) {
        runCatching { file.writeText(draftAdapter.toJson(draft)) }
    }

    private fun cleanupDraft(draftFile: File, draft: QueuedPostDraft) {
        draft.media.forEach { m ->
            if (m.localPath.isNotBlank()) runCatching { File(m.localPath).delete() }
            if (!m.manualThumbnailLocalPath.isNullOrBlank()) runCatching { File(m.manualThumbnailLocalPath).delete() }
        }
        runCatching { draftFile.delete() }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Post uploads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            notifManager.createNotificationChannel(channel)
        }
    }

    private fun createForegroundInfo(progressPct: Int, subtitle: String): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_telefam)
            .setContentTitle("Posting your content...")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPct.coerceIn(0, 100), progressPct <= 0)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun showCompletionNotification(title: String, body: String) {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_telefam)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        runCatching { notifManager.notify(NOTIFICATION_ID + 1, notification) }
    }

    companion object {
        const val KEY_DRAFT_FILE = "post_draft_file"
        private const val CHANNEL_ID = "telefam_post_uploads"
        private const val NOTIFICATION_ID = 4207

        fun enqueue(context: Context, draft: QueuedPostDraft): UUID {
            val dir = File(context.filesDir, "post_upload_queue").apply { mkdirs() }
            val draftFile = File(dir, "${draft.draftId}.json")
            val moshi = Moshi.Builder().build()
            draftFile.writeText(moshi.adapter(QueuedPostDraft::class.java).toJson(draft))

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<PostUploadWorker>()
                .setInputData(Data.Builder().putString(KEY_DRAFT_FILE, draftFile.absolutePath).build())
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .build()

            PostUploadTracker.update(
                PostUploadStageState(
                    workId = req.id.toString(),
                    isActive = true,
                    overallProgress = 0.04f,
                    uploadSubtitle = if (draft.media.isEmpty()) "Starting..." else "Uploading media...",
                    chipLabel = "This may take a few seconds"
                )
            )
            WorkManager.getInstance(context)
                .enqueueUniqueWork("post_upload_${draft.draftId}", ExistingWorkPolicy.KEEP, req)
            return req.id
        }

        fun copyUriToFile(context: Context, uri: Uri, dest: File) {
            dest.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out, bufferSize = 32 * 1024) }
            }
        }

        private fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
