package com.telefam.forrum.backend.stories

import com.telefam.forrum.backend.security.ServerConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Durable background worker pool for Telefam Stories.
 * Never runs heavy media transcoding, FFmpeg, fingerprinting, or moderation inside HTTP request threads.
 */
class StoryProcessingWorker(
    private val config: ServerConfig,
    private val storyDb: StoryDatabase,
    private val storage: StoryStorageService,
    private val httpClient: HttpClient = HttpClient(CIO)
) {
    private val logger = LoggerFactory.getLogger("StoryProcessingWorker")
    private val json = Json { ignoreUnknownKeys = true }
    private val workerId = "worker-${UUID.randomUUID().toString().take(8)}"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        scope.launch {
            logger.info("story_worker={} event=started ffmpeg_available={}", workerId, isCommandAvailable(config.ffmpegBinary))
            while (isActive) {
                val job = runCatching { storyDb.claimNextJob(workerId) }
                    .onFailure { logger.warn("story_worker={} event=claim_error err={}", workerId, it.message) }
                    .getOrNull()
                if (job == null) {
                    delay(2_500L)
                    continue
                }
                processJobSafely(job)
            }
        }
    }

    private suspend fun processJobSafely(job: StoryJobRecord) {
        val startMs = System.currentTimeMillis()
        try {
            val item = storyDb.getItemForWorker(job.storyItemId)
                ?: throw IllegalStateException("Story item ${job.storyItemId} missing")

            var processedKey = item.processedMediaKey
            var hlsKey = item.hlsPlaylistKey
            var thumbKey = item.thumbnailKey
            var captionKey = item.captionVttKey
            var width = item.naturalWidth
            var height = item.naturalHeight
            var aiDetected = false
            var aiSource: String? = null
            val moderationKeyframes = mutableListOf<ByteArray>()
            val textSnippets = mutableListOf<String>()

            if (!item.textBody.isNullOrBlank()) textSnippets.add(item.textBody)
            if (item.overlaysJson.isNotBlank() && item.overlaysJson != "[]") textSnippets.add(item.overlaysJson.take(1200))

            if (item.mediaKind != "TEXT" && !item.originalStorageKey.isNullOrBlank()) {
                storyDb.markJobStage(job.id, "VALIDATE")
                val originalBytes = storage.readLocalObject(item.originalStorageKey)
                if (originalBytes != null) {
                    val inspection = StoryMediaInspector.inspectBytes(originalBytes, item.mediaKind)
                    if (!inspection.valid) {
                        storyDb.recordModerationEvent(
                            storyItemId = item.id,
                            provider = "media_validator",
                            model = null,
                            flagged = true,
                            aiSourceDetected = false,
                            status = "REJECTED",
                            detailsJson = """{"reason":"${inspection.rejectReason}"}"""
                        )
                        storyDb.completeJob(
                            jobId = job.id,
                            storyId = job.storyId,
                            storyItemId = item.id,
                            processedKey = null,
                            hlsKey = null,
                            thumbKey = null,
                            captionKey = null,
                            width = width,
                            height = height,
                            aiDetected = false,
                            aiSource = null,
                            moderationStatus = "REJECTED",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                        return
                    }

                    aiDetected = inspection.aiSourceDetected
                    aiSource = inspection.aiDetectionSource
                    if (inspection.width > 0 && inspection.height > 0) {
                        width = inspection.width
                        height = inspection.height
                    }

                    if (item.mediaKind == "PHOTO") {
                        storyDb.markJobStage(job.id, "FINGERPRINT_IMAGE")
                        StoryMediaInspector.computeImageDHashHex(originalBytes)?.let { dhash ->
                            storyDb.recordFingerprint(item.id, 0, 0L, inspection.sha256Hex, dhash)
                        }
                        moderationKeyframes.add(originalBytes.takeIf { it.size <= 4 * 1024 * 1024 } ?: originalBytes.copyOf(0))
                        processedKey = item.originalStorageKey
                        thumbKey = item.originalStorageKey
                    } else if (item.mediaKind == "VIDEO") {
                        if (isCommandAvailable(config.ffmpegBinary) && !storage.isS3Enabled) {
                            storyDb.markJobStage(job.id, "FFMPEG_PIPELINE")
                            val tempDir = Files.createTempDirectory("telefam_story_${item.id}").toFile()
                            try {
                                val srcFile = storage.resolveLocalFile(item.originalStorageKey)
                                val result = runFfmpegPipeline(srcFile, tempDir, item)
                                result.processedFile?.let { file ->
                                    val key = storage.generateDerivedKey("processed", item.ownerId.toString(), item.id.toString(), "video.mp4")
                                    storage.writeLocalObject(key, file.readBytes())
                                    processedKey = key
                                }
                                result.thumbFile?.let { file ->
                                    val bytes = file.readBytes()
                                    val key = storage.generateDerivedKey("thumbs", item.ownerId.toString(), item.id.toString(), "thumb.jpg")
                                    storage.writeLocalObject(key, bytes)
                                    thumbKey = key
                                    moderationKeyframes.add(bytes)
                                }
                                result.captionVttFile?.let { file ->
                                    val key = storage.generateDerivedKey("captions", item.ownerId.toString(), item.id.toString(), "captions.vtt")
                                    storage.writeLocalObject(key, file.readBytes())
                                    captionKey = key
                                    textSnippets.add(file.readText().take(2000))
                                }
                                result.hlsDir?.takeIf { it.isDirectory }?.let { dir ->
                                    var masterKey: String? = null
                                    dir.listFiles()?.forEach { seg ->
                                        val segKey = storage.generateDerivedKey("processed", item.ownerId.toString(), item.id.toString(), "hls/${seg.name}")
                                        storage.writeLocalObject(segKey, seg.readBytes())
                                        if (seg.name == "master.m3u8") masterKey = segKey
                                    }
                                    hlsKey = masterKey
                                }
                                // Per-frame perceptual fingerprinting across video timeline
                                storyDb.markJobStage(job.id, "FINGERPRINT_FRAMES")
                                result.frameFiles.forEachIndexed { idx, frameFile ->
                                    val fBytes = frameFile.readBytes()
                                    StoryMediaInspector.computeImageDHashHex(fBytes)?.let { dhash ->
                                        storyDb.recordFingerprint(
                                            storyItemId = item.id,
                                            frameIndex = idx,
                                            frameTsMs = idx * 5_000L,
                                            sha256Hex = if (idx == 0) inspection.sha256Hex else null,
                                            dhashHex = dhash
                                        )
                                    }
                                    if (idx < 3 && fBytes.size <= 3 * 1024 * 1024) {
                                        moderationKeyframes.add(fBytes)
                                    }
                                }
                            } finally {
                                tempDir.deleteRecursively()
                            }
                        } else {
                            // Keep original safely and record file-level SHA-256 while external transcoding is unavailable.
                            storyDb.recordFingerprint(item.id, 0, 0L, inspection.sha256Hex, "pending_ffmpeg")
                            processedKey = item.originalStorageKey
                        }
                    }
                }
            }

            // Omni Moderation API check (multimodal text + keyframes via omni-moderation-latest)
            storyDb.markJobStage(job.id, "MODERATION")
            val modOutcome = runOmniModeration(
                itemId = item.id,
                texts = textSnippets,
                keyframeJpegs = moderationKeyframes.filter { it.isNotEmpty() }.take(3),
                aiDetected = aiDetected,
                aiSource = aiSource
            )

            storyDb.completeJob(
                jobId = job.id,
                storyId = job.storyId,
                storyItemId = item.id,
                processedKey = processedKey,
                hlsKey = hlsKey,
                thumbKey = thumbKey,
                captionKey = captionKey,
                width = width,
                height = height,
                aiDetected = aiDetected,
                aiSource = aiSource,
                moderationStatus = modOutcome,
                durationMs = System.currentTimeMillis() - startMs
            )
            logger.info(
                "story_worker={} event=job_completed job_id={} item_id={} mod={} ai={} ms={}",
                workerId, job.id, item.id, modOutcome, aiDetected, System.currentTimeMillis() - startMs
            )
        } catch (t: Throwable) {
            val dur = System.currentTimeMillis() - startMs
            logger.warn("story_worker={} event=job_failed job_id={} attempts={} err={}", workerId, job.id, job.attempts, t.message)
            storyDb.failJob(job, t.message ?: "Processing error", dur)
        }
    }

    private data class FfmpegOutputs(
        val processedFile: File?,
        val thumbFile: File?,
        val captionVttFile: File?,
        val hlsDir: File?,
        val frameFiles: List<File>
    )

    private fun runFfmpegPipeline(src: File, workDir: File, item: StoryItemRecord): FfmpegOutputs {
        val trimStartSec = (item.trimStartMs.coerceAtLeast(0L) / 1000.0)
        val rawDurationMs = if (item.trimEndMs > item.trimStartMs) item.trimEndMs - item.trimStartMs else item.durationMs
        val clampedDurationSec = (rawDurationMs.coerceAtLeast(1_000L).coerceAtMost(StoryMediaInspector.MAX_VIDEO_DURATION_MS) / 1000.0)

        val videoOnly = File(workDir, "video_only.mp4")
        val audioOnly = File(workDir, "audio_only.aac")
        val mergedMp4 = File(workDir, "merged.mp4")
        val thumbJpg = File(workDir, "thumb.jpg")
        val captionVtt = File(workDir, "captions.vtt")
        val hlsDir = File(workDir, "hls").apply { mkdirs() }
        val framesDir = File(workDir, "frames").apply { mkdirs() }

        // 1. Demux video track + re-encode compressed H.264 preserving natural aspect ratio
        runCmd(
            listOf(
                config.ffmpegBinary, "-y",
                "-ss", trimStartSec.toString(),
                "-t", clampedDurationSec.toString(),
                "-i", src.absolutePath,
                "-an", "-c:v", "libx264", "-preset", "veryfast", "-crf", "26",
                "-pix_fmt", "yuv420p", "-movflags", "+faststart",
                videoOnly.absolutePath
            )
        )

        // 2. Demux audio stream (if present) and encode AAC
        val hasAudio = runCmd(
            listOf(
                config.ffmpegBinary, "-y",
                "-ss", trimStartSec.toString(),
                "-t", clampedDurationSec.toString(),
                "-i", src.absolutePath,
                "-vn", "-c:a", "aac", "-b:a", "96k",
                audioOnly.absolutePath
            )
        ) == 0 && audioOnly.exists() && audioOnly.length() > 100L

        // 3. Remux separated video + audio streams cleanly
        if (videoOnly.exists() && videoOnly.length() > 0L) {
            if (hasAudio) {
                runCmd(
                    listOf(
                        config.ffmpegBinary, "-y",
                        "-i", videoOnly.absolutePath,
                        "-i", audioOnly.absolutePath,
                        "-c", "copy", "-shortest", "-movflags", "+faststart",
                        mergedMp4.absolutePath
                    )
                )
            } else {
                videoOnly.copyTo(mergedMp4, overwrite = true)
            }
        }

        // 4. Extract embedded caption/subtitle stream to WebVTT when available
        val captionOk = runCmd(
            listOf(
                config.ffmpegBinary, "-y",
                "-i", src.absolutePath,
                "-map", "0:s:0",
                captionVtt.absolutePath
            )
        ) == 0 && captionVtt.exists() && captionVtt.length() > 10L

        // 5. Generate thumbnail preserving aspect ratio
        runCmd(
            listOf(
                config.ffmpegBinary, "-y",
                "-ss", trimStartSec.toString(),
                "-i", src.absolutePath,
                "-frames:v", "1", "-q:v", "4",
                thumbJpg.absolutePath
            )
        )

        // 6. Generate adaptive HLS stream preserving aspect ratio
        if (mergedMp4.exists() && mergedMp4.length() > 0L) {
            val playlist = File(hlsDir, "master.m3u8")
            runCmd(
                listOf(
                    config.ffmpegBinary, "-y",
                    "-i", mergedMp4.absolutePath,
                    "-c", "copy",
                    "-start_number", "0",
                    "-hls_time", "4",
                    "-hls_list_size", "0",
                    "-f", "hls",
                    playlist.absolutePath
                )
            )
        }

        // 7. Extract 1 frame every 5 seconds for per-frame dHash fingerprinting & moderation
        runCmd(
            listOf(
                config.ffmpegBinary, "-y",
                "-i", if (mergedMp4.exists()) mergedMp4.absolutePath else src.absolutePath,
                "-vf", "fps=1/5,scale=320:-2",
                "-frames:v", "24",
                File(framesDir, "frame_%03d.jpg").absolutePath
            )
        )

        val frames = framesDir.listFiles()?.filter { it.extension == "jpg" }?.sortedBy { it.name }.orEmpty()
        return FfmpegOutputs(
            processedFile = mergedMp4.takeIf { it.exists() && it.length() > 0L },
            thumbFile = thumbJpg.takeIf { it.exists() && it.length() > 0L },
            captionVttFile = if (captionOk) captionVtt else null,
            hlsDir = hlsDir.takeIf { File(it, "master.m3u8").exists() },
            frameFiles = frames
        )
    }

    private suspend fun runOmniModeration(
        itemId: UUID,
        texts: List<String>,
        keyframeJpegs: List<ByteArray>,
        aiDetected: Boolean,
        aiSource: String?
    ): String {
        if (config.openAiApiKey.isBlank()) {
            storyDb.recordModerationEvent(
                storyItemId = itemId,
                provider = "openai_omni_moderation",
                model = "omni-moderation-latest",
                flagged = false,
                aiSourceDetected = aiDetected,
                status = "SKIPPED_UNCONFIGURED",
                detailsJson = """{"aiSource":${JsonPrimitive(aiSource ?: "")},"note":"OPENAI_API_KEY not set"}"""
            )
            return "SKIPPED_UNCONFIGURED"
        }

        val inputArray = buildJsonArray {
            val combinedText = texts.joinToString("\n").trim().take(4000)
            if (combinedText.isNotEmpty()) {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", combinedText)
                })
            }
            for (jpg in keyframeJpegs) {
                val b64 = Base64.getEncoder().encodeToString(jpg)
                add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject {
                        put("url", "data:image/jpeg;base64,$b64")
                    })
                })
            }
        }
        if (inputArray.isEmpty()) return "PASSED"

        val payload = buildJsonObject {
            put("model", "omni-moderation-latest")
            put("input", inputArray)
        }

        val resp = runCatching {
            httpClient.post("https://api.openai.com/v1/moderations") {
                header("Authorization", "Bearer ${config.openAiApiKey}")
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
        }.getOrNull() ?: return "PENDING"

        val raw = runCatching { resp.bodyAsText() }.getOrDefault("")
        if (resp.status.value !in 200..299) {
            storyDb.recordModerationEvent(
                storyItemId = itemId,
                provider = "openai_omni_moderation",
                model = "omni-moderation-latest",
                flagged = false,
                aiSourceDetected = aiDetected,
                status = "ERROR_HTTP_${resp.status.value}",
                detailsJson = raw.take(500)
            )
            return "PENDING"
        }

        val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
        val firstResult = (parsed?.get("results") as? JsonArray)?.firstOrNull()?.jsonObject
        val flagged = firstResult?.get("flagged")?.jsonPrimitive?.booleanOrNull == true
        val categories = firstResult?.get("categories") as? JsonObject
        val severe = categories?.let {
            it["sexual/minors"]?.jsonPrimitive?.booleanOrNull == true ||
                it["violence/graphic"]?.jsonPrimitive?.booleanOrNull == true ||
                it["self-harm/instructions"]?.jsonPrimitive?.booleanOrNull == true
        } == true

        val status = when {
            severe -> "REJECTED"
            flagged -> "FLAGGED"
            else -> "PASSED"
        }

        storyDb.recordModerationEvent(
            storyItemId = itemId,
            provider = "openai_omni_moderation",
            model = "omni-moderation-latest",
            flagged = flagged,
            aiSourceDetected = aiDetected,
            status = status,
            detailsJson = raw.take(4000)
        )
        return status
    }

    private fun isCommandAvailable(cmd: String): Boolean = runCatching {
        val proc = ProcessBuilder(cmd, "-version")
            .redirectErrorStream(true)
            .start()
        val finished = proc.waitFor(3, TimeUnit.SECONDS)
        finished && proc.exitValue() == 0
    }.getOrDefault(false)

    private fun runCmd(args: List<String>, timeoutSeconds: Long = 90L): Int = runCatching {
        val proc = ProcessBuilder(args)
            .redirectErrorStream(true)
            .start()
        proc.inputStream.readBytes()
        if (!proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            return -1
        }
        proc.exitValue()
    }.getOrDefault(-1)
}
