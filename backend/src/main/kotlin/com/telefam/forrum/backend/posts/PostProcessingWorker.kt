package com.telefam.forrum.backend.posts

import com.telefam.forrum.backend.security.ServerConfig
import com.telefam.forrum.backend.stories.StoryMediaInspector
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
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
 * Sandboxed, bounded-concurrency media processing worker for Telefam Posts:
 * - Isolated per-job temp directory with path confinement and guaranteed cleanup
 * - Argument-array ProcessBuilder execution with hard timeouts (no shell)
 * - FFmpeg demux (video + audio), store reusable audio track, remux, source-aware HLS ladder
 * - Embedded subtitle extraction + optional low-bitrate Whisper transcription
 * - Per-frame dHash + SHA-256 duplicate fingerprinting
 * - Topic extraction for future recommendation feeds
 * - Zero-cost omni-moderation-latest keyframe+transcript moderation with silent fail-open
 */
class PostProcessingWorker(
    private val config: ServerConfig,
    private val postDb: PostDatabase,
    private val storage: PostStorageService,
    private val httpClient: HttpClient = HttpClient(CIO) {
        install(HttpTimeout) {
            requestTimeoutMillis = 25_000L
            connectTimeoutMillis = 8_000L
            socketTimeoutMillis = 25_000L
        }
    }
) {
    private val logger = LoggerFactory.getLogger("PostProcessingWorker")
    private val json = Json { ignoreUnknownKeys = true }
    private val workerId = "post-worker-${UUID.randomUUID().toString().take(8)}"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val concurrencyGate = Semaphore(permits = 2)

    fun start() {
        val ffmpegReady = isCommandAvailable(config.ffmpegBinary)
        logger.info("post_worker={} event=started ffmpeg_available={}", workerId, ffmpegReady)
        repeat(2) {
            scope.launch {
                while (isActive) {
                    val job = runCatching { postDb.claimNextJob(workerId) }
                        .onFailure { logger.warn("post_worker={} event=claim_error err={}", workerId, it.message) }
                        .getOrNull()
                    if (job == null) {
                        delay(2_500L)
                        continue
                    }
                    concurrencyGate.withPermit {
                        processJobSafely(job)
                    }
                }
            }
        }
    }

    private suspend fun processJobSafely(job: PostJobRecord) {
        val startMs = System.currentTimeMillis()
        try {
            val post = postDb.getPostForWorker(job.postId)
                ?: throw IllegalStateException("Post ${job.postId} not found")

            val ffmpegAvailable = isCommandAvailable(config.ffmpegBinary)
            val ffprobeAvailable = isCommandAvailable(config.ffprobeBinary)
            val ownerDisplayName = postDb.getUserDisplayName(post.ownerUserId)

            var anyAiDetected = post.aiDetected
            var aiSource: String? = null
            var duplicateFound: DuplicateMatchView? = null
            val moderationKeyframes = mutableListOf<ByteArray>()
            val transcriptParts = mutableListOf<String>()

            postDb.markJobStage(job.id, post.postId, "PROCESSING_CONTENT", 35)

            for (media in post.media) {
                val origKey = media.originalStorageKey ?: continue
                val origFile = storage.resolveSafeFile(origKey)
                if (!origFile.isFile) continue

                if (media.mediaKind == "PHOTO") {
                    val bytes = origFile.readBytes()
                    val sha = PostStorageService.sha256Hex(bytes)
                    val aiTag = StoryMediaInspector.scanAiMetadata(bytes)
                    if (aiTag != null) {
                        anyAiDetected = true
                        aiSource = aiTag
                    }
                    val dhash = StoryMediaInspector.computeImageDHashHex(bytes)
                    val frameList = if (dhash != null) listOf(Triple(0, 0L, dhash)) else emptyList()
                    val dup = postDb.recordFingerprintsAndFindDuplicate(
                        postId = post.postId,
                        mediaId = media.id,
                        ownerId = post.ownerUserId,
                        isVideo = false,
                        frames = frameList,
                        sha256Hex = sha
                    )
                    if (dup != null && duplicateFound == null) duplicateFound = dup

                    if (moderationKeyframes.size < 5 && bytes.size <= 4 * 1024 * 1024) {
                        moderationKeyframes.add(bytes)
                    }
                    postDb.updateMediaOutputs(
                        mediaId = media.id,
                        processedKey = origKey,
                        hlsKey = null,
                        qualitiesJson = """["original"]""",
                        thumbKey = origKey,
                        captionVttKey = null,
                        transcriptText = "",
                        extractedAudioTrackId = null,
                        sha256Hex = sha,
                        width = media.naturalWidth,
                        height = media.naturalHeight,
                        durationMs = 0L,
                        state = "READY"
                    )
                } else if (media.mediaKind == "VIDEO") {
                    val sha = sha256File(origFile)
                    val headBytes = readHeadAndTail(origFile)
                    val aiTag = StoryMediaInspector.scanAiMetadata(headBytes)
                    if (aiTag != null) {
                        anyAiDetected = true
                        aiSource = aiTag
                    }

                    var processedKey: String? = origKey
                    var hlsKey: String? = null
                    var thumbKey: String? = media.manualThumbnailKey
                    var captionVttKey: String? = null
                    var transcriptText = ""
                    var extractedAudioTrackId: UUID? = null
                    var qualitiesJson = """["original"]"""
                    var width = media.naturalWidth
                    var height = media.naturalHeight
                    var durationMs = media.durationMs
                    val fingerprintedFrames = mutableListOf<Triple<Int, Long, String>>()

                    if (ffmpegAvailable) {
                        val sandboxDir = Files.createTempDirectory("telefam_post_${media.id}").toFile()
                        try {
                            if (ffprobeAvailable) {
                                val probe = probeVideo(origFile)
                                if (probe.first > 0) width = probe.first
                                if (probe.second > 0) height = probe.second
                                if (probe.third > 0L && durationMs <= 0L) durationMs = probe.third
                            }

                            val trimStartSec = (media.trimStartMs.coerceAtLeast(0L) / 1000.0)
                            val rawDurMs = if (media.trimEndMs > media.trimStartMs) media.trimEndMs - media.trimStartMs else durationMs
                            val clampedDurSec = (rawDurMs.coerceAtLeast(1_000L).coerceAtMost(PostPolicies.MAX_VIDEO_DURATION_MS) / 1000.0)

                            // 1. Priority fast-start thumbnail extraction (if no custom manual thumbnail).
                            val coverSec = (media.coverFrameMs.coerceAtLeast(media.trimStartMs) / 1000.0)
                            val thumbFile = File(sandboxDir, "thumb.jpg")
                            if (media.manualThumbnailKey.isNullOrBlank()) {
                                runCmd(
                                    listOf(
                                        config.ffmpegBinary, "-y",
                                        "-ss", coverSec.toString(),
                                        "-i", origFile.absolutePath,
                                        "-frames:v", "1", "-q:v", "4",
                                        thumbFile.absolutePath
                                    ),
                                    timeoutSeconds = 20L
                                )
                                if (thumbFile.isFile && thumbFile.length() > 100L) {
                                    val tBytes = thumbFile.readBytes()
                                    val key = storage.generateDerivedKey("thumbs", post.ownerUserId, media.id, "thumb.jpg")
                                    storage.writeObject(key, tBytes)
                                    thumbKey = key
                                    postDb.updateMediaThumbnail(media.id, key)
                                    moderationKeyframes.add(tBytes)
                                }
                            } else {
                                storage.readObject(media.manualThumbnailKey)?.let {
                                    if (it.size <= 4 * 1024 * 1024) moderationKeyframes.add(it)
                                }
                            }

                            // 2. Demux video track & re-encode clean H.264 stream.
                            postDb.markJobStage(job.id, post.postId, "TRANSCODING", 50)
                            val videoOnly = File(sandboxDir, "video_only.mp4")
                            val audioOnly = File(sandboxDir, "audio_only.aac")
                            val mergedMp4 = File(sandboxDir, "merged.mp4")

                            runCmd(
                                listOf(
                                    config.ffmpegBinary, "-y",
                                    "-ss", trimStartSec.toString(),
                                    "-t", clampedDurSec.toString(),
                                    "-i", origFile.absolutePath,
                                    "-an", "-c:v", "libx264", "-preset", "veryfast", "-crf", "24",
                                    "-pix_fmt", "yuv420p", "-movflags", "+faststart",
                                    videoOnly.absolutePath
                                ),
                                timeoutSeconds = 120L
                            )

                            // 3. Demux audio track (if present) and store as reusable Telefam audio library item.
                            val hasAudio = runCmd(
                                listOf(
                                    config.ffmpegBinary, "-y",
                                    "-ss", trimStartSec.toString(),
                                    "-t", clampedDurSec.toString(),
                                    "-i", origFile.absolutePath,
                                    "-vn", "-c:a", "aac", "-b:a", "96k",
                                    audioOnly.absolutePath
                                ),
                                timeoutSeconds = 60L
                            ) == 0 && audioOnly.isFile && audioOnly.length() > 256L

                            if (hasAudio) {
                                val audioKey = storage.generateDerivedKey("audio", post.ownerUserId, media.id, "original_sound.aac")
                                storage.writeObject(audioKey, audioOnly.readBytes())
                                extractedAudioTrackId = postDb.insertExtractedAudioTrack(
                                    ownerId = post.ownerUserId,
                                    sourcePostId = post.postId,
                                    artistDisplayName = ownerDisplayName,
                                    storageKey = audioKey,
                                    durationMs = (clampedDurSec * 1000).toLong()
                                )
                            }

                            // 4. Remux separated video + audio streams.
                            if (videoOnly.isFile && videoOnly.length() > 0L) {
                                if (hasAudio) {
                                    runCmd(
                                        listOf(
                                            config.ffmpegBinary, "-y",
                                            "-i", videoOnly.absolutePath,
                                            "-i", audioOnly.absolutePath,
                                            "-c", "copy", "-shortest", "-movflags", "+faststart",
                                            mergedMp4.absolutePath
                                        ),
                                        timeoutSeconds = 60L
                                    )
                                } else {
                                    videoOnly.copyTo(mergedMp4, overwrite = true)
                                }
                            }
                            if (mergedMp4.isFile && mergedMp4.length() > 0L) {
                                val key = storage.generateDerivedKey("processed", post.ownerUserId, media.id, "video.mp4")
                                storage.writeObject(key, mergedMp4.readBytes())
                                processedKey = key
                            }

                            // 5. Generate source-aware adaptive HLS ladder (never upscaling).
                            val activeInput = if (mergedMp4.isFile && mergedMp4.length() > 0L) mergedMp4 else origFile
                            val hlsDir = File(sandboxDir, "hls").apply { mkdirs() }
                            val renditions = PostQualityLadder.planRenditions(width, height)
                            val succeeded = mutableListOf<VideoRenditionSpec>()

                            for (spec in renditions) {
                                val rDir = File(hlsDir, spec.id).apply { mkdirs() }
                                val audioArgs = if (hasAudio) {
                                    listOf("-c:a", "aac", "-b:a", "${spec.audioBitrateKbps}k", "-ac", "2")
                                } else {
                                    listOf("-an")
                                }
                                val ok = runCmd(
                                    listOf(
                                        config.ffmpegBinary, "-y",
                                        "-i", activeInput.absolutePath,
                                        "-vf", "scale='if(gt(iw,ih),-2,min(${spec.maxShortSide},iw))':'if(gt(iw,ih),min(${spec.maxShortSide},ih),-2)'",
                                        "-c:v", "libx264", "-preset", "veryfast",
                                        "-b:v", "${spec.videoBitrateKbps}k",
                                        "-maxrate", "${spec.maxRateKbps}k",
                                        "-bufsize", "${spec.bufSizeKbps}k",
                                        "-pix_fmt", "yuv420p"
                                    ) + audioArgs + listOf(
                                        "-start_number", "0", "-hls_time", "3", "-hls_list_size", "0",
                                        "-hls_segment_filename", File(rDir, "seg_%03d.ts").absolutePath,
                                        "-f", "hls", File(rDir, "stream.m3u8").absolutePath
                                    ),
                                    timeoutSeconds = 120L
                                ) == 0 && File(rDir, "stream.m3u8").isFile
                                if (ok) succeeded.add(spec)
                            }

                            var audioHlsOk = false
                            if (hasAudio) {
                                val audioDir = File(hlsDir, "audio").apply { mkdirs() }
                                audioHlsOk = runCmd(
                                    listOf(
                                        config.ffmpegBinary, "-y",
                                        "-i", audioOnly.absolutePath,
                                        "-c:a", "aac", "-b:a", "64k", "-ac", "2",
                                        "-start_number", "0", "-hls_time", "3", "-hls_list_size", "0",
                                        "-hls_segment_filename", File(audioDir, "seg_%03d.ts").absolutePath,
                                        "-f", "hls", File(audioDir, "stream.m3u8").absolutePath
                                    ),
                                    timeoutSeconds = 45L
                                ) == 0 && File(audioDir, "stream.m3u8").isFile
                            }

                            if (succeeded.isNotEmpty() || audioHlsOk) {
                                File(hlsDir, "master.m3u8").writeText(
                                    PostQualityLadder.buildMasterPlaylist(succeeded, audioHlsOk)
                                )
                                var masterKey: String? = null
                                hlsDir.walkTopDown().filter { it.isFile }.forEach { seg ->
                                    val rel = seg.relativeTo(hlsDir).invariantSeparatorsPath
                                    val segKey = storage.generateDerivedKey("processed", post.ownerUserId, media.id, "hls/$rel")
                                    storage.writeObject(segKey, seg.readBytes())
                                    if (rel == "master.m3u8") masterKey = segKey
                                }
                                hlsKey = masterKey
                                val qLabels = succeeded.map { "${it.maxShortSide}p" } + if (audioHlsOk) listOf("audio") else emptyList()
                                qualitiesJson = qLabels.joinToString(",", "[", "]") { "\"$it\"" }
                            }

                            // 6. Transcript extraction (embedded subtitle stream first, then optional low-bitrate Whisper).
                            val vttFile = File(sandboxDir, "captions.vtt")
                            val subOk = runCmd(
                                listOf(config.ffmpegBinary, "-y", "-i", origFile.absolutePath, "-map", "0:s:0", vttFile.absolutePath),
                                timeoutSeconds = 20L
                            ) == 0 && vttFile.isFile && vttFile.length() > 10L
                            if (subOk) {
                                val vttKey = storage.generateDerivedKey("captions", post.ownerUserId, media.id, "captions.vtt")
                                storage.writeObject(vttKey, vttFile.readBytes())
                                captionVttKey = vttKey
                                transcriptText = stripVttToPlainText(vttFile.readText()).take(6000)
                            } else if (hasAudio && config.openAiApiKey.isNotBlank()) {
                                val speechMp3 = File(sandboxDir, "speech.mp3")
                                val mp3Ok = runCmd(
                                    listOf(
                                        config.ffmpegBinary, "-y", "-i", audioOnly.absolutePath,
                                        "-ac", "1", "-ar", "16000", "-b:a", "32k",
                                        "-t", "120", speechMp3.absolutePath
                                    ),
                                    timeoutSeconds = 25L
                                ) == 0 && speechMp3.isFile && speechMp3.length() in 1000L..(10L * 1024L * 1024L)
                                if (mp3Ok) {
                                    transcriptText = transcribeAudioSafely(speechMp3).take(6000)
                                }
                            }
                            if (transcriptText.isNotBlank()) transcriptParts.add(transcriptText)

                            // 7. Per-frame fingerprinting (1 frame every 3s, capped at 30 frames).
                            postDb.markJobStage(job.id, post.postId, "FINGERPRINTING", 72)
                            val framesDir = File(sandboxDir, "frames").apply { mkdirs() }
                            runCmd(
                                listOf(
                                    config.ffmpegBinary, "-y",
                                    "-i", activeInput.absolutePath,
                                    "-vf", "fps=1/3,scale=320:-2",
                                    "-frames:v", "30",
                                    File(framesDir, "frame_%03d.jpg").absolutePath
                                ),
                                timeoutSeconds = 45L
                            )
                            val frameFiles = framesDir.listFiles()?.filter { it.extension == "jpg" }?.sortedBy { it.name }.orEmpty()
                            frameFiles.forEachIndexed { idx, file ->
                                val fBytes = file.readBytes()
                                StoryMediaInspector.computeImageDHashHex(fBytes)?.let { dhash ->
                                    fingerprintedFrames.add(Triple(idx, idx * 3_000L, dhash))
                                }
                                if (moderationKeyframes.size < 5 && idx % maxOf(1, frameFiles.size / 4) == 0 && fBytes.size <= 3 * 1024 * 1024) {
                                    moderationKeyframes.add(fBytes)
                                }
                            }
                        } finally {
                            sandboxDir.deleteRecursively()
                        }
                    }

                    val dup = postDb.recordFingerprintsAndFindDuplicate(
                        postId = post.postId,
                        mediaId = media.id,
                        ownerId = post.ownerUserId,
                        isVideo = true,
                        frames = fingerprintedFrames,
                        sha256Hex = sha
                    )
                    if (dup != null && duplicateFound == null) duplicateFound = dup

                    postDb.updateMediaOutputs(
                        mediaId = media.id,
                        processedKey = processedKey,
                        hlsKey = hlsKey,
                        qualitiesJson = qualitiesJson,
                        thumbKey = thumbKey,
                        captionVttKey = captionVttKey,
                        transcriptText = transcriptText,
                        extractedAudioTrackId = extractedAudioTrackId,
                        sha256Hex = sha,
                        width = width,
                        height = height,
                        durationMs = durationMs,
                        state = "READY"
                    )
                }
            }

            // 8. Enrich topics with caption + transcript + song metadata for recommendation feeds.
            val enrichedTopics = PostContentExtractor.extractTopics(
                caption = post.caption,
                transcript = transcriptParts.joinToString(" "),
                musicTitle = post.musicTitle,
                musicArtist = post.musicArtist
            )
            postDb.replacePostTopics(post.postId, enrichedTopics)

            // 9. Zero-cost AI moderation (omni-moderation-latest on keyframes + caption/transcript).
            postDb.markJobStage(job.id, post.postId, "PUBLISHING", 88)
            val modDecision = runOmniModeration(
                postId = post.postId,
                texts = listOf(post.caption) + transcriptParts,
                keyframes = moderationKeyframes.take(5),
                aiDetected = anyAiDetected,
                aiSource = aiSource
            )

            // Fail-open & user-seamless guarantee: never show internal moderation failure/pending state to users.
            val publishState = if (duplicateFound != null) "DUPLICATE_REVIEW" else "PUBLISHED"
            postDb.completeJob(
                jobId = job.id,
                postId = post.postId,
                publishState = publishState,
                moderationState = modDecision.internalState,
                aiDetected = anyAiDetected,
                aiSource = aiSource,
                durationMs = System.currentTimeMillis() - startMs
            )
            logger.info(
                "post_worker={} event=completed post_id={} pub={} mod={} dup={} ai={} ms={}",
                workerId, post.postId, publishState, modDecision.internalState, duplicateFound != null, anyAiDetected,
                System.currentTimeMillis() - startMs
            )
        } catch (t: Throwable) {
            val dur = System.currentTimeMillis() - startMs
            logger.warn("post_worker={} event=job_failed job_id={} attempts={} err={}", workerId, job.id, job.attempts, t.message)
            postDb.failJob(job, t.message ?: "Processing error", dur)
        }
    }

    private suspend fun runOmniModeration(
        postId: UUID,
        texts: List<String>,
        keyframes: List<ByteArray>,
        aiDetected: Boolean,
        aiSource: String?
    ): PostModerationDecision {
        if (config.openAiApiKey.isBlank()) {
            postDb.recordModerationEvent(
                postId = postId,
                provider = "openai_omni_moderation",
                model = "omni-moderation-latest",
                flagged = false,
                aiDetected = aiDetected,
                status = "PENDING_REVIEW",
                categoriesJson = "[]",
                detailsJson = """{"note":"OPENAI_API_KEY unconfigured","aiSource":"${aiSource.orEmpty()}"}"""
            )
            return PostModerationDecision("PENDING_REVIEW", false, emptyList())
        }

        val inputArray = buildJsonArray {
            val combined = texts.joinToString("\n").trim().take(4000)
            if (combined.isNotEmpty()) {
                add(buildJsonObject { put("type", "text"); put("text", combined) })
            }
            for (jpg in keyframes) {
                val b64 = Base64.getEncoder().encodeToString(jpg)
                add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject { put("url", "data:image/jpeg;base64,$b64") })
                })
            }
        }
        if (inputArray.isEmpty()) return PostModerationDecision("PASSED", false, emptyList())

        val body = buildJsonObject {
            put("model", "omni-moderation-latest")
            put("input", inputArray)
        }.toString()

        val resp = runCatching {
            httpClient.post("https://api.openai.com/v1/moderations") {
                header("Authorization", "Bearer ${config.openAiApiKey}")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }.getOrNull() ?: run {
            postDb.recordModerationEvent(
                postId, "openai_omni_moderation", "omni-moderation-latest",
                flagged = false, aiDetected = aiDetected, status = "PENDING_REVIEW",
                categoriesJson = "[]", detailsJson = """{"note":"timeout_or_network"}"""
            )
            return PostModerationDecision("PENDING_REVIEW", false, emptyList())
        }

        val raw = runCatching { resp.bodyAsText() }.getOrDefault("")
        if (resp.status.value !in 200..299) {
            postDb.recordModerationEvent(
                postId, "openai_omni_moderation", "omni-moderation-latest",
                flagged = false, aiDetected = aiDetected, status = "PENDING_REVIEW",
                categoriesJson = "[]", detailsJson = raw.take(500)
            )
            return PostModerationDecision("PENDING_REVIEW", false, emptyList())
        }

        val decision = PostModerationScorer.evaluateOmniResponse(raw)
        val catsJson = decision.categories.joinToString(",", "[", "]") { "\"$it\"" }
        postDb.recordModerationEvent(
            postId, "openai_omni_moderation", "omni-moderation-latest",
            flagged = decision.flagged, aiDetected = aiDetected,
            status = decision.internalState, categoriesJson = catsJson,
            detailsJson = raw.take(4000)
        )
        return decision
    }

    private suspend fun transcribeAudioSafely(speechMp3: File): String = runCatching {
        val resp = httpClient.submitFormWithBinaryData(
            url = "https://api.openai.com/v1/audio/transcriptions",
            formData = formData {
                append("model", "whisper-1")
                append("file", speechMp3.readBytes(), Headers.build {
                    append(HttpHeaders.ContentType, "audio/mpeg")
                    append(HttpHeaders.ContentDisposition, "filename=\"speech.mp3\"")
                })
            }
        ) {
            header("Authorization", "Bearer ${config.openAiApiKey}")
        }
        if (resp.status.value !in 200..299) return@runCatching ""
        val parsed = json.parseToJsonElement(resp.bodyAsText()).jsonObject
        parsed["text"]?.jsonPrimitive?.content.orEmpty()
    }.getOrDefault("")

    private fun probeVideo(file: File): Triple<Int, Int, Long> = runCatching {
        val proc = ProcessBuilder(
            config.ffprobeBinary, "-v", "error",
            "-select_streams", "v:0",
            "-show_entries", "stream=width,height:format=duration",
            "-of", "csv=p=0:s=,",
            file.absolutePath
        ).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        if (!proc.waitFor(10, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            return@runCatching Triple(0, 0, 0L)
        }
        val parts = out.lines().joinToString(",").split(",").mapNotNull { it.trim().toDoubleOrNull() }
        val w = parts.getOrNull(0)?.toInt() ?: 0
        val h = parts.getOrNull(1)?.toInt() ?: 0
        val durMs = ((parts.getOrNull(2) ?: 0.0) * 1000.0).toLong()
        Triple(w, h, durMs)
    }.getOrDefault(Triple(0, 0, 0L))

    private fun stripVttToPlainText(vtt: String): String =
        vtt.lineSequence()
            .filter { line ->
                val t = line.trim()
                t.isNotEmpty() && t != "WEBVTT" && !t.contains("-->") && !t.all { it.isDigit() }
            }
            .joinToString(" ")

    private fun readHeadAndTail(file: File): ByteArray {
        val len = file.length().toInt().coerceAtLeast(0)
        if (len <= 384 * 1024) return file.readBytes()
        val head = ByteArray(256 * 1024)
        val tail = ByteArray(128 * 1024)
        file.inputStream().use { it.read(head) }
        java.io.RandomAccessFile(file, "r").use { raf ->
            raf.seek(file.length() - tail.size)
            raf.readFully(tail)
        }
        return head + tail
    }

    private fun sha256File(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isCommandAvailable(cmd: String): Boolean = runCatching {
        val p = ProcessBuilder(cmd, "-version").redirectErrorStream(true).start()
        p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0
    }.getOrDefault(false)

    private fun runCmd(args: List<String>, timeoutSeconds: Long): Int = runCatching {
        val proc = ProcessBuilder(args).redirectErrorStream(true).start()
        proc.inputStream.readBytes()
        if (!proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            return -1
        }
        proc.exitValue()
    }.getOrDefault(-1)
}
