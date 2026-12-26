package com.telefam.forrum.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.posts.AttachedVideoItem
import com.telefam.forrum.data.posts.CommentAudience
import com.telefam.forrum.data.posts.PostAudioTrackDto
import com.telefam.forrum.data.posts.PostVisibility
import com.telefam.forrum.data.posts.SelectedSongTrack
import com.telefam.forrum.data.posts.TelefamPostApi
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostVisibilitySheet(
    selected: PostVisibility,
    onSelect: (PostVisibility) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surface) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(
                "Who can see this post?",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface
            )
            Spacer(Modifier.height(10.dp))
            PostVisibility.entries.forEach { opt ->
                val icon = when (opt) {
                    PostVisibility.PUBLIC -> LucideIcons.Globe
                    PostVisibility.FRIENDS -> LucideIcons.Users
                    PostVisibility.PRIVATE -> LucideIcons.Lock
                    PostVisibility.SUBSCRIBERS -> LucideIcons.CrownFilled
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSelect(opt)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("post_visibility_${opt.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, contentDescription = null, tint = if (opt == selected) TelefamRed else colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(
                        opt.label,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (opt == selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (opt == selected) {
                        Icon(LucideIcons.Check, contentDescription = "Selected", tint = TelefamRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostCommentAudienceSheet(
    selected: CommentAudience,
    onSelect: (CommentAudience) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surface) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(
                "Who can comment?",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface
            )
            Spacer(Modifier.height(10.dp))
            CommentAudience.entries.forEach { opt ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSelect(opt)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(opt.label, color = colors.onSurface, modifier = Modifier.weight(1f))
                    if (opt == selected) {
                        Icon(LucideIcons.Check, contentDescription = "Selected", tint = TelefamRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostEmojiPickerSheet(
    onPickEmoji: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val emojis = remember {
        listOf(
            "😀", "😂", "🥰", "😍", "🔥", "❤️", "👍", "👏",
            "🎉", "✨", "💯", "🙌", "😎", "🥳", "🤩", "😘",
            "😮", "😢", "🙏", "🤝", "💪", "⭐", "🚀", "🌍",
            "🎵", "📸", "🎬", "💡", "💬", "👀", "😇", "🫶"
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.padding(16.dp)) {
            emojis.chunked(8).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { emoji ->
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onPickEmoji(emoji)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(emoji, fontSize = 24.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

/**
 * Unified Song Picker searching BOTH Telefam's extracted audio library
 * and the cached external songs API, with live audio preview.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostSongPickerSheet(
    postApi: TelefamPostApi?,
    selectedSong: SelectedSongTrack?,
    onSelectSong: (SelectedSongTrack?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf<List<PostAudioTrackDto>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var playingId by remember { mutableStateOf<String?>(null) }

    val mediaPlayer = remember { MediaPlayer() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { mediaPlayer.stop() }
            runCatching { mediaPlayer.release() }
        }
    }

    LaunchedEffect(query, postApi) {
        if (postApi == null) return@LaunchedEffect
        loading = true
        delay(280)
        tracks = runCatching { postApi.searchAudio(query.trim()).tracks }.getOrDefault(emptyList())
        loading = false
    }

    fun togglePreview(track: PostAudioTrackDto) {
        if (playingId == track.trackId) {
            runCatching { mediaPlayer.stop() }
            playingId = null
            return
        }
        playingId = track.trackId
        runCatching {
            mediaPlayer.reset()
            mediaPlayer.setDataSource(track.previewUrl)
            mediaPlayer.setOnPreparedListener { it.start() }
            mediaPlayer.setOnCompletionListener { playingId = null }
            mediaPlayer.prepareAsync()
        }.onFailure { playingId = null }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Add song",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (selectedSong != null) {
                    OutlinedButton(
                        onClick = { onSelectSong(null); onDismiss() },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Remove", color = TelefamRed) }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search songs or sounds") },
                leadingIcon = { Icon(LucideIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("post_song_search_input")
            )
            Spacer(Modifier.height(12.dp))
            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TelefamRed, modifier = Modifier.size(28.dp))
                }
            } else if (tracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("No songs found", color = colors.onSurfaceVariant)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(tracks, key = { "${it.source}:${it.trackId}" }) { track ->
                        val isPlaying = playingId == track.trackId
                        val isSelected = selectedSong?.trackId == track.trackId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) TelefamRed.copy(alpha = 0.1f) else Color.Transparent)
                                .clickable {
                                    onSelectSong(
                                        SelectedSongTrack(
                                            trackId = track.trackId,
                                            title = track.title,
                                            artist = track.artist,
                                            previewUrl = track.previewUrl,
                                            artworkUrl = track.artworkUrl,
                                            durationMs = track.durationMs,
                                            source = track.source
                                        )
                                    )
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!track.artworkUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = track.artworkUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(LucideIcons.Music, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.onSurface
                                )
                                Text(
                                    text = if (track.isOriginalSound) "${track.artist} · Telefam sound" else track.artist,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { togglePreview(track) }) {
                                Icon(
                                    if (isPlaying) LucideIcons.Pause else LucideIcons.Play,
                                    contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                                    tint = TelefamRed,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = colors.outline.copy(alpha = 0.25f))
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

/**
 * Per-frame video trimmer & cover thumbnail picker (plus manual custom thumbnail upload).
 */
@Composable
fun VideoTrimAndThumbnailCard(
    video: AttachedVideoItem,
    onUpdateVideo: (AttachedVideoItem) -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var frames by remember(video.uriString) { mutableStateOf<List<Pair<Long, Bitmap>>>(emptyList()) }

    val customThumbLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUpdateVideo(video.copy(manualThumbnailUri = uri.toString()))
        }
    }

    LaunchedEffect(video.uriString, video.durationMs) {
        frames = extractFilmstripFrames(context, Uri.parse(video.uriString), video.durationMs)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LucideIcons.Scissors, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatDurationMs(video.trimEndMs - video.trimStartMs),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (video.autoTrimmed) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = TelefamRed.copy(alpha = 0.14f)
                    ) {
                        Text(
                            "Auto-trimmed to 200 MB",
                            fontSize = 11.sp,
                            color = TelefamRed,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                IconButton(onClick = onRemove) {
                    Icon(LucideIcons.X, contentDescription = "Remove video", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }

            // Filmstrip frame timeline (tap a frame to set cover thumbnail)
            if (frames.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(frames) { _, (tsMs, bmp) ->
                        val isCover = video.manualThumbnailUri == null && kotlin.math.abs(video.coverFrameMs - tsMs) < 1_000L
                        Box(
                            modifier = Modifier
                                .size(width = 52.dp, height = 64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (isCover) 2.5.dp else 0.dp,
                                    color = if (isCover) TelefamRed else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    onUpdateVideo(video.copy(coverFrameMs = tsMs, manualThumbnailUri = null))
                                }
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Video frame",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                    }
                }
            }

            // Per-frame trim range slider
            val totalSec = (video.durationMs / 1000f).coerceAtLeast(1f)
            val startSec = (video.trimStartMs / 1000f).coerceIn(0f, totalSec - 0.5f)
            val endSec = (video.trimEndMs / 1000f).coerceIn(startSec + 0.5f, totalSec)

            RangeSlider(
                value = startSec..endSec,
                onValueChange = { range ->
                    onUpdateVideo(
                        video.copy(
                            trimStartMs = (range.start * 1000f).toLong(),
                            trimEndMs = (range.endInclusive * 1000f).toLong(),
                            coverFrameMs = video.coverFrameMs.coerceIn(
                                (range.start * 1000f).toLong(),
                                (range.endInclusive * 1000f).toLong()
                            )
                        )
                    )
                },
                valueRange = 0f..totalSec,
                colors = SliderDefaults.colors(
                    thumbColor = TelefamRed,
                    activeTrackColor = TelefamRed
                ),
                modifier = Modifier.testTag("post_video_trim_slider")
            )

            // Cover frame fine-tune + custom manual thumbnail upload button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        customThumbLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("post_upload_custom_thumb_button")
                ) {
                    Icon(LucideIcons.ImagePlus, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (video.manualThumbnailUri != null) "Cover selected" else "Upload cover", fontSize = 13.sp)
                }
                if (video.manualThumbnailUri != null) {
                    AsyncImage(
                        model = video.manualThumbnailUri,
                        contentDescription = "Custom cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                    )
                }
            }
        }
    }
}

private suspend fun extractFilmstripFrames(
    context: Context,
    uri: Uri,
    durationMs: Long
): List<Pair<Long, Bitmap>> = withContext(Dispatchers.IO) {
    val retriever = MediaMetadataRetriever()
    val out = mutableListOf<Pair<Long, Bitmap>>()
    try {
        retriever.setDataSource(context, uri)
        val dur = if (durationMs > 0L) durationMs else {
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5_000L
        }
        val count = 8
        for (i in 0 until count) {
            val tsMs = (dur * i) / maxOf(1, count - 1)
            val bmp = retriever.getFrameAtTime(tsMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
            val scaled = Bitmap.createScaledBitmap(bmp, 120, 150, true)
            out.add(tsMs to scaled)
        }
    } catch (_: Throwable) {
    } finally {
        runCatching { retriever.release() }
    }
    out
}

private fun formatDurationMs(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    val m = sec / 60L
    val s = sec % 60L
    return "%d:%02d".format(m, s)
}
