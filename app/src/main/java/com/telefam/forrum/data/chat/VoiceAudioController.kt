package com.telefam.forrum.data.chat

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.util.UUID

/**
 * Handles M4A/AAC voice note recording, playback, and View-Once secure file shredding on completion.
 */
class VoiceAudioController(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartedAtMs: Long = 0L

    private var player: MediaPlayer? = null
    private var activeMessageId: String? = null

    fun startRecording(ownerUserId: String): Result<File> = runCatching {
        stopRecording(discard = true)
        val dir = voiceDirFor(context, ownerUserId)
        val file = File(dir, "vn_${UUID.randomUUID()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(64_000)
        mr.setAudioSamplingRate(24_000)
        mr.setMaxDuration(180_000)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        recordingFile = file
        recordingStartedAtMs = System.currentTimeMillis()
        file
    }

    fun stopRecording(discard: Boolean = false): Pair<File, Long>? {
        val mr = recorder ?: return null
        val file = recordingFile
        val durationMs = (System.currentTimeMillis() - recordingStartedAtMs).coerceAtLeast(300L)
        recorder = null
        recordingFile = null
        runCatching { mr.stop() }
        runCatching { mr.release() }
        if (file == null) return null
        if (discard || !file.exists() || file.length() == 0L) {
            runCatching { file.delete() }
            return null
        }
        return file to durationMs
    }

    fun togglePlayback(
        messageId: String,
        file: File,
        onCompleted: () -> Unit,
        onStateChanged: (playingId: String?) -> Unit
    ) {
        if (activeMessageId == messageId && player?.isPlaying == true) {
            stopPlayback()
            onStateChanged(null)
            return
        }
        stopPlayback()
        if (!file.exists()) {
            onStateChanged(null)
            return
        }
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                    onStateChanged(null)
                    onCompleted()
                }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    onStateChanged(null)
                    true
                }
                prepare()
                start()
            }
            player = mp
            activeMessageId = messageId
            onStateChanged(messageId)
        }.onFailure {
            stopPlayback()
            onStateChanged(null)
        }
    }

    fun stopPlayback() {
        val mp = player
        player = null
        activeMessageId = null
        if (mp != null) {
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
    }

    fun shredFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val f = File(path)
            if (f.exists()) {
                val len = f.length().coerceAtMost(2 * 1024 * 1024L).toInt()
                if (len > 0) f.writeBytes(ByteArray(len))
                f.delete()
            }
        }
    }

    fun shredOwnerVoiceNotes(ownerUserId: String) {
        runCatching {
            val dir = voiceDirFor(context, ownerUserId, createIfMissing = false)
            if (dir.exists()) {
                dir.listFiles()?.forEach { shredFile(it.absolutePath) }
                dir.deleteRecursively()
            }
        }
    }

    companion object {
        fun voiceDirFor(context: Context, ownerUserId: String, createIfMissing: Boolean = true): File {
            val safeOwner = ownerUserId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }
            return File(File(context.filesDir, "voice_notes"), safeOwner).apply {
                if (createIfMissing) mkdirs()
            }
        }
    }
}
