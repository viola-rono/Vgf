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
                            detailsJson = """{"reason":"${inspection.rejectReason}"}""",
                            riskScore = 1.0,
                            confidenceLevel = "HIGH",
                            reason = "Unsupported or corrupted media file",
                            categoriesJson = """["invalid_media"]"""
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
                            moderationRiskScore = 1.0,
                            moderationConfidenceLevel = "HIGH",
                            moderationReason = "Unsupported or corrupted media file",
                            moderationCategoriesJson = """["invalid_media"]""",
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
                                val result = runFfmpegPipeline(srcFile, tempDir, item) { earlyThumbFile ->
                                    // Priority persistence: publish thumbnail BEFORE slower transcoding/HLS finishes!
                                    val earlyBytes = earlyThumbFile.readBytes()
                                    val earlyKey = storage.generateDerivedKey("thumbs", item.ownerId.toString(), item.id.toString(), "thumb.jpg")
                                    storage.writeLocalObject(earlyKey, earlyBytes)
                                    thumbKey = earlyKey
                                    storyDb.updateItemThumbnail(item.id, earlyKey)
                                    moderationKeyframes.add(earlyBytes)
                                }
                                result.processedFile?.let { file ->
                                    val key = storage.generateDerivedKey("processed", item.ownerId.toString(), item.id.toString(), "video.mp4")
                                    storage.writeLocalObject(key, file.readBytes())
                                    processedKey = key
                                }
                                if (thumbKey == null) {
                                    result.thumbFile?.let { file ->
                                        val bytes = file.readBytes()
                                        val key = storage.generateDerivedKey("thumbs", item.ownerId.toString(), item.id.toString(), "thumb.jpg")
                                        storage.writeLocalObject(key, bytes)
                                        thumbKey = key
                                        moderationKeyframes.add(bytes)
                                    }
                                }
                                result.captionVttFile?.let { file ->
                                    val key = storage.generateDerivedKey("captions", item.ownerId.toString(), item.id.toString(), "captions.vtt")
                                    storage.writeLocalObject(key, file.readBytes())
                                    captionKey = key
                                    textSnippets.add(file.readText().take(2000))
                                }
                                result.hlsDir?.takeIf { it.isDirectory }?.let { dir ->
                                    var masterKey: String? = null
                                    dir.walkTopDown().filter { it.isFile }.forEach { seg ->
                                        val rel = seg.relativeTo(dir).invariantSeparatorsPath
                                        val segKey = storage.generateDerivedKey("processed", item.ownerId.toString(), item.id.toString(), "hls/$rel")
                                        storage.writeLocalObject(segKey, seg.readBytes())
                                        if (rel == "master.m3u8") masterKey = segKey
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
                moderationStatus = modOutcome.status,
                moderationRiskScore = modOutcome.riskScore,
                moderationConfidenceLevel = modOutcome.confidenceLevel,
                moderationReason = modOutcome.reason,
                moderationCategoriesJson = modOutcome.categoriesJson,
                durationMs = System.currentTimeMillis() - startMs
            )
            logger.info(
                "story_worker={} event=job_completed job_id={} item_id={} mod={} risk={} conf={} ai={} ms={}",
                workerId, job.id, item.id, modOutcome.status, modOutcome.riskScore, modOutcome.confidenceLevel, aiDetected, System.currentTimeMillis() - startMs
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

    private fun runFfmpegPipeline(
        src: File,
        workDir: File,
        item: StoryItemRecord,
        onThumbnailReady: ((File) -> Unit)? = null
    ): FfmpegOutputs {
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

        // 0. Priority fast-start thumbnail extraction FIRST so UI avoids dark screens immediately
        runCmd(
            listOf(
                config.ffmpegBinary, "-y",
                "-ss", trimStartSec.toString(),
                "-i", src.absolutePath,
                "-frames:v", "1", "-q:v", "4",
                thumbJpg.absolutePath
            ),
            timeoutSeconds = 20L
        )
        if (thumbJpg.exists() && thumbJpg.length() > 100L) {
            runCatching { onThumbnailReady?.invoke(thumbJpg) }
        }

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

        // 5. Fallback thumbnail retry only if initial extraction failed
        if (!thumbJpg.exists() || thumbJpg.length() <= 100L) {
            runCmd(
                listOf(
                    config.ffmpegBinary, "-y",
                    "-i", if (mergedMp4.exists()) mergedMp4.absolutePath else src.absolutePath,
                    "-frames:v", "1", "-q:v", "4",
                    thumbJpg.absolutePath
                )
            )
        }

        // 6. Generate multi-variant adaptive HLS ladder preserving natural aspect ratio:
        //    - v360 fast-start (~380 kbps) listed FIRST for weak connections
        //    - v720 HD (~1.2 Mbps) for strong connections
        //    - audio-only AAC 64 kbps fallback stream (when audio exists)
        if (mergedMp4.exists() && mergedMp4.length() > 0L) {
            val playlist = File(hlsDir, "master.m3u8")
            val v360Dir = File(hlsDir, "v360").apply { mkdirs() }
            val v720Dir = File(hlsDir, "v720").apply { mkdirs() }
            val audioDir = File(hlsDir, "audio").apply { mkdirs() }

            val audioMap = if (hasAudio) listOf("-c:a", "aac", "-b:a", "64k", "-ac", "2") else listOf("-an")
            val v360Ok = runCmd(
                listOf(
                    config.ffmpegBinary, "-y",
                    "-i", mergedMp4.absolutePath,
                    "-vf", "scale='if(gt(iw,ih),-2,min(360,iw))':'if(gt(iw,ih),min(360,ih),-2)'",
                    "-c:v", "libx264", "-preset", "veryfast", "-b:v", "380k", "-maxrate", "460k", "-bufsize", "760k",
                    "-pix_fmt", "yuv420p"
                ) + audioMap + listOf(
                    "-start_number", "0", "-hls_time", "3", "-hls_list_size", "0",
                    "-hls_segment_filename", File(v360Dir, "seg_%03d.ts").absolutePath,
                    "-f", "hls", File(v360Dir, "stream.m3u8").absolutePath
                )
            ) == 0 && File(v360Dir, "stream.m3u8").exists()

            val v720Ok = runCmd(
                listOf(
                    config.ffmpegBinary, "-y",
                    "-i", mergedMp4.absolutePath,
                    "-vf", "scale='if(gt(iw,ih),-2,min(720,iw))':'if(gt(iw,ih),min(720,ih),-2)'",
                    "-c:v", "libx264", "-preset", "veryfast", "-b:v", "1200k", "-maxrate", "1450k", "-bufsize", "2400k",
                    "-pix_fmt", "yuv420p"
                ) + (if (hasAudio) listOf("-c:a", "aac", "-b:a", "96k", "-ac", "2") else listOf("-an")) + listOf(
                    "-start_number", "0", "-hls_time", "3", "-hls_list_size", "0",
                    "-hls_segment_filename", File(v720Dir, "seg_%03d.ts").absolutePath,
                    "-f", "hls", File(v720Dir, "stream.m3u8").absolutePath
                )
            ) == 0 && File(v720Dir, "stream.m3u8").exists()

            val audioOnlyOk = hasAudio && runCmd(
                listOf(
                    config.ffmpegBinary, "-y",
                    "-i", audioOnly.absolutePath,
                    "-c:a", "aac", "-b:a", "64k", "-ac", "2",
                    "-start_number", "0", "-hls_time", "3", "-hls_list_size", "0",
                    "-hls_segment_filename", File(audioDir, "seg_%03d.ts").absolutePath,
                    "-f", "hls", File(audioDir, "stream.m3u8").absolutePath
                )
            ) == 0 && File(audioDir, "stream.m3u8").exists()

            if (v360Ok || v720Ok || audioOnlyOk) {
                playlist.writeText(
                    StoryHlsMasterBuilder.buildMasterPlaylist(
                        hasV360 = v360Ok,
                        hasV720 = v720Ok,
                        hasAudioFallback = audioOnlyOk
                    )
                )
            } else {
                // Safe fallback: single-variant stream copy HLS
                runCmd(
                    listOf(
                        config.ffmpegBinary, "-y",
                        "-i", mergedMp4.absolutePath,
                        "-c", "copy",
                        "-start_number", "0",
                        "-hls_time", "3",
                        "-hls_list_size", "0",
                        "-f", "hls",
                        playlist.absolutePath
                    )
                )
            }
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
    ): ModerationScoreResult {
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
            return ModerationScoreResult("SKIPPED_UNCONFIGURED", 0.0, "LOW", null, "[]")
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
        if (inputArray.isEmpty()) return ModerationScoreResult("PASSED", 0.0, "HIGH", null, "[]")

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
        }.getOrNull() ?: return ModerationScoreResult("PENDING", 0.0, "LOW", null, "[]")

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
            return ModerationScoreResult("PENDING", 0.0, "LOW", null, "[]")
        }

        val result = StoryModerationScorer.evaluateOmniResponse(raw)
        storyDb.recordModerationEvent(
            storyItemId = itemId,
            provider = "openai_omni_moderation",
            model = "omni-moderation-latest",
            flagged = result.status == "FLAGGED" || result.status == "REJECTED",
            aiSourceDetected = aiDetected,
            status = result.status,
            detailsJson = raw.take(4000),
            riskScore = result.riskScore,
            confidenceLevel = result.confidenceLevel,
            reason = result.reason,
            categoriesJson = result.categoriesJson
        )
        return result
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

data class ModerationScoreResult(
    val status: String,
    val riskScore: Double,
    val confidenceLevel: String,
    val reason: String?,
    val categoriesJson: String
)

/**
 * Pure server-authoritative scorer implementing Telefam's confirmed thresholds:
 * - REJECTED (auto-remove): riskScore >= 0.85 or severe category
 * - FLAGGED (warning): 0.50 <= riskScore < 0.85 or API flagged
 * - PASSED: riskScore < 0.50
 */
object StoryModerationScorer {
    const val AUTO_REMOVE_THRESHOLD = 0.85
    const val WARNING_THRESHOLD = 0.50

    private val json = Json { ignoreUnknownKeys = true }
    private val severeCategories = setOf(
        "sexual/minors",
        "violence/graphic",
        "self-harm/instructions"
    )

    fun evaluateOmniResponse(rawJson: String): ModerationScoreResult {
        val parsed = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return ModerationScoreResult("PENDING", 0.0, "LOW", null, "[]")
        val firstResult = (parsed["results"] as? JsonArray)?.firstOrNull()?.jsonObject
            ?: return ModerationScoreResult("PASSED", 0.0, "HIGH", null, "[]")
        val flagged = firstResult["flagged"]?.jsonPrimitive?.booleanOrNull == true
        val categories = firstResult["categories"] as? JsonObject
        val scores = firstResult["category_scores"] as? JsonObject

        var maxScore = 0.0
        val matchedCategories = mutableListOf<Pair<String, Double>>()
        scores?.forEach { (cat, value) ->
            val score = value.jsonPrimitive.content.toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: 0.0
            if (score > maxScore) maxScore = score
            val boolFlag = categories?.get(cat)?.jsonPrimitive?.booleanOrNull == true
            if (boolFlag || score >= 0.30) {
                matchedCategories.add(cat to score)
            }
        }
        val severe = categories?.any { (cat, v) ->
            cat in severeCategories && v.jsonPrimitive.booleanOrNull == true
        } == true

        val sortedCats = matchedCategories.sortedByDescending { it.second }.map { it.first }
        val status = when {
            severe || maxScore >= AUTO_REMOVE_THRESHOLD -> "REJECTED"
            maxScore >= WARNING_THRESHOLD || flagged -> "FLAGGED"
            else -> "PASSED"
        }
        val confidenceLevel = when {
            maxScore >= 0.80 -> "HIGH"
            maxScore >= 0.50 -> "MEDIUM"
            else -> "LOW"
        }
        val reason = when (status) {
            "REJECTED" -> "Removed because of violations"
            "FLAGGED" -> "Flagged for possible violations"
            else -> null
        }
        val catsJson = buildJsonArray {
            sortedCats.take(6).forEach { add(JsonPrimitive(it)) }
        }.toString()

        return ModerationScoreResult(
            status = status,
            riskScore = maxScore,
            confidenceLevel = confidenceLevel,
            reason = reason,
            categoriesJson = catsJson
        )
    }

    private fun humanizeCategory(raw: String): String =
        raw.replace('/', ' ').replace('-', ' ').replace('_', ' ').trim()
}

/**
 * Generates an adaptive HLS master playlist with the low-bitrate 360p stream listed FIRST
 * for rapid playback start on weak networks, plus 720p HD and an ultra-light audio-only fallback.
 */
object StoryHlsMasterBuilder {
    fun buildMasterPlaylist(
        hasV360: Boolean,
        hasV720: Boolean,
        hasAudioFallback: Boolean
    ): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-VERSION:3")
        appendLine("#EXT-X-INDEPENDENT-SEGMENTS")
        if (hasV360) {
            appendLine("#EXT-X-STREAM-INF:BANDWIDTH=460000,AVERAGE-BANDWIDTH=380000,RESOLUTION=360x640")
            appendLine("v360/stream.m3u8")
        }
        if (hasV720) {
            appendLine("#EXT-X-STREAM-INF:BANDWIDTH=1450000,AVERAGE-BANDWIDTH=1200000,RESOLUTION=720x1280")
            appendLine("v720/stream.m3u8")
        }
        if (hasAudioFallback) {
            appendLine("#EXT-X-STREAM-INF:BANDWIDTH=72000,AVERAGE-BANDWIDTH=64000,CODECS=\"mp4a.40.2\"")
            appendLine("audio/stream.m3u8")
        }
    }
}

