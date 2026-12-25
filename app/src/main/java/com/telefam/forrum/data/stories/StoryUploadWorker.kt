package com.telefam.forrum.data.stories

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Persistent retryable background worker that uploads Story media directly via
 * presigned PUT URLs (S3/R2 or local signed fallback) and submits the story payload.
 */
class StoryUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val draftFilePath = inputData.getString(KEY_DRAFT_FILE) ?: return@withContext Result.failure()
        val draftFile = File(draftFilePath)
        if (!draftFile.exists()) return@withContext Result.failure()

        val moshi = Moshi.Builder().build()
        val requestAdapter = moshi.adapter(CreateStoryRequest::class.java)
        val mapType = Types.newParameterizedType(List::class.java, LocalSlideUploadSpec::class.java)
        val specsAdapter = moshi.adapter<List<LocalSlideUploadSpec>>(mapType)

        val draftJson = runCatching {
            moshi.adapter(QueuedStoryDraft::class.java).fromJson(draftFile.readText())
        }.getOrNull() ?: return@withContext Result.failure()

        val sessionStore = SecureSessionStore(applicationContext)
        val apiClient = TelefamApiClient(sessionStore)
        val storyApi = apiClient.storyApi
        val uploaderClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        try {
            val uploadedItems = mutableListOf<CreateStoryItemPayload>()
            val totalSlides = draftJson.slides.size.coerceAtLeast(1)

            draftJson.slides.forEachIndexed { idx, spec ->
                setProgress(workDataOf(KEY_PROGRESS to (idx.toFloat() / totalSlides) * 0.85f))
                if (spec.mediaKind == "TEXT") {
                    uploadedItems.add(
                        CreateStoryItemPayload(
                            mediaKind = "TEXT",
                            naturalWidth = 1080,
                            naturalHeight = 1920,
                            durationMs = 5_000L,
                            textBody = spec.textBody,
                            textBgId = spec.textBgId,
                            textColorHex = spec.textColorHex,
                            textFontId = spec.textFontId,
                            overlaysJson = spec.overlaysJson
                        )
                    )
                } else {
                    val tempFile = File(spec.localCachePath)
                    if (!tempFile.exists()) {
                        val uri = runCatching { Uri.parse(spec.originalUri) }.getOrNull()
                            ?: return@withContext Result.failure()
                        copyUriToFile(applicationContext, uri, tempFile)
                    }
                    val sizeBytes = tempFile.length()
                    if (sizeBytes <= 0L || sizeBytes > StoryCatalog.MAX_VIDEO_BYTES) {
                        return@withContext Result.failure(workDataOf(KEY_ERROR to "File exceeds 50 MB limit"))
                    }
                    val presign = storyApi.presignUpload(
                        PresignStoryUploadRequest(
                            mediaKind = spec.mediaKind,
                            mimeType = spec.mimeType,
                            fileSizeBytes = sizeBytes
                        )
                    )
                    val putReq = Request.Builder()
                        .url(presign.uploadUrl)
                        .put(tempFile.asRequestBody(spec.mimeType.toMediaType()))
                        .header("Content-Type", spec.mimeType)
                        .build()
                    uploaderClient.newCall(putReq).execute().use { res ->
                        if (!res.isSuccessful) {
                            if (res.code in 500..599 || res.code == 429) {
                                return@withContext Result.retry()
                            }
                            return@withContext Result.failure(workDataOf(KEY_ERROR to "Upload failed (${res.code})"))
                        }
                    }
                    uploadedItems.add(
                        CreateStoryItemPayload(
                            mediaKind = spec.mediaKind,
                            mimeType = spec.mimeType,
                            fileSizeBytes = sizeBytes,
                            naturalWidth = spec.naturalWidth,
                            naturalHeight = spec.naturalHeight,
                            durationMs = spec.durationMs,
                            trimStartMs = spec.trimStartMs,
                            trimEndMs = spec.trimEndMs,
                            originalStorageKey = presign.storageKey,
                            overlaysJson = spec.overlaysJson
                        )
                    )
                }
            }

            setProgress(workDataOf(KEY_PROGRESS to 0.92f))
            val createReq = draftJson.baseRequest.copy(items = uploadedItems)
            storyApi.createStory(createReq)
            setProgress(workDataOf(KEY_PROGRESS to 1.0f))

            // Cleanup queued draft and temp copies on success
            draftJson.slides.forEach { s ->
                if (s.localCachePath.isNotBlank()) runCatching { File(s.localCachePath).delete() }
            }
            runCatching { draftFile.delete() }
            Result.success(workDataOf(KEY_PROGRESS to 1.0f))
        } catch (t: Throwable) {
            if (runAttemptCount < 4) Result.retry()
            else Result.failure(workDataOf(KEY_ERROR to (t.message ?: "Upload failed")))
        } finally {
            // keep references clean for GC
            requestAdapter.hashCode()
            specsAdapter.hashCode()
        }
    }

    companion object {
        const val KEY_DRAFT_FILE = "draft_file"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"

        fun copyUriToFile(context: Context, uri: Uri, dest: File) {
            dest.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
        }
    }
}

@com.squareup.moshi.JsonClass(generateAdapter = true)
data class LocalSlideUploadSpec(
    val mediaKind: String,
    val originalUri: String,
    val localCachePath: String,
    val mimeType: String,
    val naturalWidth: Int,
    val naturalHeight: Int,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val textBody: String? = null,
    val textBgId: String? = null,
    val textColorHex: String? = null,
    val textFontId: String? = null,
    val overlaysJson: String = "[]"
)

@com.squareup.moshi.JsonClass(generateAdapter = true)
data class QueuedStoryDraft(
    val baseRequest: CreateStoryRequest,
    val slides: List<LocalSlideUploadSpec>
)
