package com.telefam.forrum.ui.screens

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.posts.AttachedPhotoItem
import com.telefam.forrum.data.posts.AttachedVideoItem
import com.telefam.forrum.data.posts.CommentAudience
import com.telefam.forrum.data.posts.CreatePostRequest
import com.telefam.forrum.data.posts.PostCatalog
import com.telefam.forrum.data.posts.PostComposerLogic
import com.telefam.forrum.data.posts.PostMentionCandidateDto
import com.telefam.forrum.data.posts.PostUploadWorker
import com.telefam.forrum.data.posts.PostVisibility
import com.telefam.forrum.data.posts.QueuedPostDraft
import com.telefam.forrum.data.posts.QueuedPostMediaSpec
import com.telefam.forrum.data.posts.SelectedSongTrack
import com.telefam.forrum.data.posts.TelefamPostApi
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Create Post screen matching reference Image 1:
 * Exact layout order: Header -> Author+Visibility -> Composer (auto-typing placeholder,
 * emoji, 0/5000 counter, #hashtags, @mentions) -> Side-by-side Add Photos / Add Video ->
 * Attached Media / Video Trimmer -> Background (text-only <= 280 chars) -> Fonts ->
 * Settings (visibility, comments, downloads, AI content, song) -> Bottom pill Post button.
 */
@Composable
fun CreatePostScreen(
    displayName: String,
    avatarUrl: String?,
    isVerified: Boolean,
    postApi: TelefamPostApi?,
    onBack: () -> Unit,
    onPostEnqueued: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    var composerFocused by remember { mutableStateOf(false) }
    var selectedBgId by remember { mutableStateOf("none") }
    var selectedFontId by remember { mutableStateOf("inter") }
    var visibility by remember { mutableStateOf(PostVisibility.PUBLIC) }
    var allowComments by remember { mutableStateOf(true) }
    var commentAudience by remember { mutableStateOf(CommentAudience.EVERYONE) }
    var allowDownloads by remember { mutableStateOf(true) }
    var aiContent by remember { mutableStateOf(false) }
    var attachedPhotos by remember { mutableStateOf<List<AttachedPhotoItem>>(emptyList()) }
    var attachedVideo by remember { mutableStateOf<AttachedVideoItem?>(null) }
    var selectedSong by remember { mutableStateOf<SelectedSongTrack?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var bgLimitNotice by remember { mutableStateOf(false) }

    var showVisibilitySheet by remember { mutableStateOf(false) }
    var showCommentAudienceSheet by remember { mutableStateOf(false) }
    var showEmojiSheet by remember { mutableStateOf(false) }
    var showSongSheet by remember { mutableStateOf(false) }

    // Mention @ autocomplete state
    var mentionCandidates by remember { mutableStateOf<List<PostMentionCandidateDto>>(emptyList()) }
    val activeMention = remember(textFieldValue) {
        PostComposerLogic.detectActiveMention(textFieldValue.text, textFieldValue.selection.end)
    }

    LaunchedEffect(activeMention?.query, postApi) {
        if (activeMention == null || postApi == null) {
            mentionCandidates = emptyList()
            return@LaunchedEffect
        }
        delay(180)
        mentionCandidates = runCatching {
            postApi.searchMentions(activeMention.query).users
        }.getOrDefault(emptyList())
    }

    // Auto-typing & deleting placeholder animation (pauses immediately when typing or focused)
    var animatedPlaceholder by remember { mutableStateOf(PostCatalog.AUTO_TYPING_PROMPTS.first()) }
    LaunchedEffect(textFieldValue.text.isEmpty(), composerFocused) {
        if (textFieldValue.text.isNotEmpty() || composerFocused) {
            animatedPlaceholder = "What's on your mind?"
            return@LaunchedEffect
        }
        var promptIdx = 0
        while (true) {
            val target = PostCatalog.AUTO_TYPING_PROMPTS[promptIdx % PostCatalog.AUTO_TYPING_PROMPTS.size]
            for (len in 1..target.length) {
                animatedPlaceholder = target.substring(0, len)
                delay(55)
            }
            delay(1_400)
            for (len in target.length downTo 1) {
                animatedPlaceholder = target.substring(0, len)
                delay(28)
            }
            delay(280)
            promptIdx++
        }
    }

    val hasMedia = attachedPhotos.isNotEmpty() || attachedVideo != null
    val effectiveBgId = PostComposerLogic.resolveEffectiveBackgroundId(
        selectedBgId = selectedBgId,
        caption = textFieldValue.text,
        hasMedia = hasMedia
    )
    val effectiveBg = remember(effectiveBgId) { PostCatalog.backgroundById(effectiveBgId) }
    val activeFontSpec = remember(selectedFontId) { PostCatalog.fontById(selectedFontId) }
    val activeFontFamily = remember(activeFontSpec.fontResId) {
        FontFamily(Font(activeFontSpec.fontResId))
    }

    // Auto-revert background to normal text if character limit exceeded
    LaunchedEffect(textFieldValue.text.length, selectedBgId) {
        if (selectedBgId != "none" && textFieldValue.text.length > PostCatalog.MAX_BG_CAPTION_LENGTH) {
            selectedBgId = "none"
            bgLimitNotice = true
        } else if (textFieldValue.text.length <= PostCatalog.MAX_BG_CAPTION_LENGTH) {
            bgLimitNotice = false
        }
    }

    // Zero-permission Photo Picker (up to 20 photos)
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(PostCatalog.MAX_PHOTOS)
    ) { uris ->
        if (uris.isNotEmpty()) {
            attachedVideo = null
            selectedBgId = "none"
            scope.launch {
                val mapped = withContext(Dispatchers.IO) {
                    uris.take(PostCatalog.MAX_PHOTOS).map { uri ->
                        val (size, mime) = queryUriMeta(context, uri, fallbackMime = "image/jpeg")
                        AttachedPhotoItem(uri.toString(), mimeType = mime, sizeBytes = size)
                    }
                }
                attachedPhotos = (attachedPhotos + mapped).distinctBy { it.uriString }.take(PostCatalog.MAX_PHOTOS)
            }
        }
    }

    // Zero-permission Video Picker (auto-trims trailing seconds if > 200 MB)
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedPhotos = emptyList()
            selectedBgId = "none"
            scope.launch {
                val item = withContext(Dispatchers.IO) {
                    val (size, mime) = queryUriMeta(context, uri, fallbackMime = "video/mp4")
                    val (durMs, w, h) = probeLocalVideo(context, uri)
                    val (trimEnd, autoTrimmed) = PostComposerLogic.computeAutoTrimEndMs(size, durMs)
                    AttachedVideoItem(
                        uriString = uri.toString(),
                        mimeType = mime,
                        sizeBytes = size,
                        width = w,
                        height = h,
                        durationMs = durMs,
                        trimStartMs = 0L,
                        trimEndMs = trimEnd,
                        autoTrimmed = autoTrimmed,
                        coverFrameMs = 0L
                    )
                }
                attachedVideo = item
            }
        }
    }

    BackHandler(onBack = onBack)

    val canPost = !isSubmitting && (textFieldValue.text.isNotBlank() || attachedPhotos.isNotEmpty() || attachedVideo != null)

    fun submitPost() {
        if (!canPost) return
        isSubmitting = true
        scope.launch {
            val draft = withContext(Dispatchers.IO) {
                val draftId = UUID.randomUUID().toString()
                val stageDir = File(context.filesDir, "post_upload_queue/$draftId").apply { mkdirs() }
                val mediaSpecs = mutableListOf<QueuedPostMediaSpec>()

                attachedPhotos.forEachIndexed { idx, p ->
                    val dest = File(stageDir, "photo_$idx.jpg")
                    runCatching { PostUploadWorker.copyUriToFile(context, Uri.parse(p.uriString), dest) }
                    mediaSpecs.add(
                        QueuedPostMediaSpec(
                            mediaKind = "PHOTO",
                            originalUri = p.uriString,
                            localPath = dest.absolutePath,
                            mimeType = p.mimeType,
                            sizeBytes = dest.length().takeIf { it > 0L } ?: p.sizeBytes,
                            width = p.width,
                            height = p.height
                        )
                    )
                }

                attachedVideo?.let { v ->
                    val dest = File(stageDir, "video.mp4")
                    runCatching { PostUploadWorker.copyUriToFile(context, Uri.parse(v.uriString), dest) }
                    var manualThumbPath: String? = null
                    v.manualThumbnailUri?.let { tUri ->
                        val tDest = File(stageDir, "custom_thumb.jpg")
                        runCatching { PostUploadWorker.copyUriToFile(context, Uri.parse(tUri), tDest) }
                        if (tDest.exists() && tDest.length() > 0L) manualThumbPath = tDest.absolutePath
                    }
                    mediaSpecs.add(
                        QueuedPostMediaSpec(
                            mediaKind = "VIDEO",
                            originalUri = v.uriString,
                            localPath = dest.absolutePath,
                            mimeType = v.mimeType,
                            sizeBytes = dest.length().takeIf { it > 0L } ?: v.sizeBytes,
                            width = v.width,
                            height = v.height,
                            durationMs = v.durationMs,
                            trimStartMs = v.trimStartMs,
                            trimEndMs = v.trimEndMs,
                            autoTrimmed = v.autoTrimmed,
                            coverFrameMs = v.coverFrameMs,
                            manualThumbnailLocalPath = manualThumbPath
                        )
                    )
                }

                val req = CreatePostRequest(
                    caption = textFieldValue.text.trim(),
                    backgroundId = effectiveBgId,
                    fontId = selectedFontId,
                    visibility = visibility.wireValue,
                    allowComments = allowComments,
                    commentAudience = if (allowComments) commentAudience.wireValue else "NONE",
                    allowDownloads = allowDownloads,
                    aiLabeledByOwner = aiContent,
                    musicTrackId = selectedSong?.trackId,
                    musicTitle = selectedSong?.title,
                    musicArtist = selectedSong?.artist,
                    musicPreviewUrl = selectedSong?.previewUrl,
                    musicArtworkUrl = selectedSong?.artworkUrl,
                    musicSource = selectedSong?.source
                )
                QueuedPostDraft(draftId = draftId, baseRequest = req, media = mediaSpecs)
            }
            PostUploadWorker.enqueue(context, draft)
            isSubmitting = false
            onPostEnqueued()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("create_post_screen")
    ) {
        // 1. Top bar matching Image 1: back arrow + "Create Post"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("create_post_back_button")
            ) {
                Icon(
                    LucideIcons.ArrowLeft,
                    contentDescription = "Back",
                    tint = colors.onBackground,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Create Post",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = colors.onBackground
            )
        }

        // Scrollable body
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 2. Author row matching Image 1
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .border(1.dp, colors.outline, CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(TelefamRed.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            displayName.take(1).uppercase(),
                            color = TelefamRed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = displayName.ifBlank { "Telefam" },
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            color = colors.onBackground
                        )
                        if (isVerified) {
                            Icon(
                                LucideIcons.BadgeCheck,
                                contentDescription = "Verified",
                                tint = TelefamRed,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showVisibilitySheet = true }
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                            .testTag("create_post_visibility_chip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = visibility.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Icon(
                            when (visibility) {
                                PostVisibility.PUBLIC -> LucideIcons.Globe
                                PostVisibility.FRIENDS -> LucideIcons.Users
                                PostVisibility.PRIVATE -> LucideIcons.Lock
                                PostVisibility.SUBSCRIBERS -> LucideIcons.CrownFilled
                            },
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Icon(
                            LucideIcons.ChevronDown,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // 3. Composer box matching Image 1 (switches smoothly to styled background card for text-only <= 280)
            val composerShape = RoundedCornerShape(16.dp)
            val bgModifier = if (!effectiveBg.isNone) {
                Modifier
                    .clip(composerShape)
                    .background(Brush.linearGradient(effectiveBg.colors))
                    .border(1.dp, colors.outline.copy(alpha = 0.4f), composerShape)
            } else {
                Modifier
                    .clip(composerShape)
                    .background(colors.surface)
                    .border(1.dp, colors.outline.copy(alpha = 0.7f), composerShape)
            }

            val textColor = if (!effectiveBg.isNone) effectiveBg.textColor else colors.onSurface
            val hintColor = if (!effectiveBg.isNone) effectiveBg.textColor.copy(alpha = 0.72f) else colors.onSurfaceVariant

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (!effectiveBg.isNone) 190.dp else 142.dp)
                    .then(bgModifier)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (!effectiveBg.isNone) 128.dp else 82.dp),
                        contentAlignment = if (!effectiveBg.isNone) Alignment.Center else Alignment.TopStart
                    ) {
                        if (textFieldValue.text.isEmpty()) {
                            Text(
                                text = animatedPlaceholder,
                                style = TextStyle(
                                    fontFamily = activeFontFamily,
                                    fontSize = if (!effectiveBg.isNone) 22.sp else 17.sp,
                                    fontWeight = if (!effectiveBg.isNone) FontWeight.Bold else FontWeight.Normal,
                                    color = hintColor,
                                    textAlign = if (!effectiveBg.isNone) TextAlign.Center else TextAlign.Start
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { incoming ->
                                if (incoming.text.length <= PostCatalog.MAX_CAPTION_LENGTH) {
                                    textFieldValue = incoming
                                }
                            },
                            textStyle = TextStyle(
                                fontFamily = activeFontFamily,
                                fontSize = if (!effectiveBg.isNone) 22.sp else 16.5.sp,
                                fontWeight = if (!effectiveBg.isNone) FontWeight.Bold else FontWeight.Normal,
                                lineHeight = if (!effectiveBg.isNone) 29.sp else 23.sp,
                                color = textColor,
                                textAlign = if (!effectiveBg.isNone) TextAlign.Center else TextAlign.Start
                            ),
                            cursorBrush = SolidColor(if (!effectiveBg.isNone) effectiveBg.textColor else TelefamRed),
                            visualTransformation = remember(textColor) { HashtagAndMentionTransformation(textColor) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { composerFocused = it.isFocused }
                                .testTag("create_post_composer_input")
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { showEmojiSheet = true },
                            modifier = Modifier.testTag("create_post_emoji_button")
                        ) {
                            Icon(
                                LucideIcons.Smile,
                                contentDescription = "Emoji",
                                tint = hintColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (bgLimitNotice) {
                            Text(
                                "Plain text mode (>280)",
                                fontSize = 11.sp,
                                color = TelefamRed,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        val limit = if (!effectiveBg.isNone) PostCatalog.MAX_BG_CAPTION_LENGTH else PostCatalog.MAX_CAPTION_LENGTH
                        Text(
                            text = "${textFieldValue.text.length}/$limit",
                            style = MaterialTheme.typography.bodySmall,
                            color = hintColor,
                            modifier = Modifier.testTag("create_post_char_counter")
                        )
                    }
                }
            }

            // Live @mention friends dropdown
            AnimatedVisibility(visible = activeMention != null && mentionCandidates.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        mentionCandidates.take(5).forEach { friend ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        val active = activeMention ?: return@clickable
                                        val (updated, cursor) = PostComposerLogic.replaceMention(
                                            textFieldValue.text,
                                            active,
                                            friend.username
                                        )
                                        textFieldValue = TextFieldValue(updated, TextRange(cursor))
                                        mentionCandidates = emptyList()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!friend.avatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = friend.avatarUrl,
                                        contentDescription = friend.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(32.dp).clip(CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(TelefamRed.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(friend.displayName.take(1).uppercase(), color = TelefamRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(friend.displayName, color = colors.onSurface, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Spacer(Modifier.width(6.dp))
                                Text("@${friend.username}", color = colors.onSurfaceVariant, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // 4. Side-by-side Add Photos & Add Video buttons matching Image 1 EXACTLY
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .testTag("create_post_add_photos_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(LucideIcons.ImageIcon, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (attachedPhotos.isEmpty()) "Add Photos" else "Photos (${attachedPhotos.size}/20)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            videoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        }
                        .testTag("create_post_add_video_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(LucideIcons.Play, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (attachedVideo == null) "Add Video" else "Replace Video",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface
                        )
                    }
                }
            }

            // Attached photo strip (up to 20 photos below composer)
            AnimatedVisibility(visible = attachedPhotos.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    itemsIndexed(attachedPhotos, key = { _, p -> p.uriString }) { idx, photo ->
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, colors.outline, RoundedCornerShape(12.dp))
                        ) {
                            AsyncImage(
                                model = photo.uriString,
                                contentDescription = "Photo ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .clickable {
                                        attachedPhotos = attachedPhotos.filterNot { it.uriString == photo.uriString }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(LucideIcons.X, contentDescription = "Remove photo", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            // Attached video card with per-frame trimmer + cover picker + custom thumbnail
            attachedVideo?.let { video ->
                VideoTrimAndThumbnailCard(
                    video = video,
                    onUpdateVideo = { attachedVideo = it },
                    onRemove = { attachedVideo = null }
                )
            }

            // Selected song chip
            selectedSong?.let { song ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, TelefamRed.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.Music, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "${song.title} · ${song.artist}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { selectedSong = null }) {
                            Icon(LucideIcons.X, contentDescription = "Remove song", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // 5. Background section matching Image 1 (hidden when photos/video attached)
            AnimatedVisibility(
                visible = !hasMedia,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(LucideIcons.Palette, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Background",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(LucideIcons.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(PostCatalog.BACKGROUNDS) { _, bg ->
                                val isSelected = selectedBgId == bg.id
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(
                                            if (bg.isNone) {
                                                Modifier.background(colors.background)
                                            } else {
                                                Modifier.background(Brush.linearGradient(bg.colors))
                                            }
                                        )
                                        .border(
                                            width = if (isSelected) 2.2.dp else 1.dp,
                                            color = if (isSelected) TelefamRed else colors.outline,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            selectedBgId = if (bg.isNone || textFieldValue.text.length <= PostCatalog.MAX_BG_CAPTION_LENGTH) {
                                                bg.id
                                            } else {
                                                bgLimitNotice = true
                                                "none"
                                            }
                                        }
                                        .testTag("post_bg_${bg.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bg.isNone && isSelected) {
                                        Icon(LucideIcons.Check, contentDescription = "None", tint = colors.onSurface, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Fonts section matching Image 1 (always visible for text posts AND captions)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "T",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Serif,
                            color = colors.onSurface
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Fonts",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(LucideIcons.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(PostCatalog.FONTS) { _, spec ->
                            val isSelected = selectedFontId == spec.id
                            val family = remember(spec.fontResId) { FontFamily(Font(spec.fontResId)) }
                            Box(
                                modifier = Modifier
                                    .size(width = 62.dp, height = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) TelefamRed.copy(alpha = 0.14f) else colors.background)
                                    .border(
                                        width = if (isSelected) 1.8.dp else 1.dp,
                                        color = if (isSelected) TelefamRed else colors.outline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { selectedFontId = spec.id }
                                    .testTag("post_font_${spec.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Aa",
                                    fontFamily = family,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // 7. Settings card matching Image 1 (+ AI content + Song search)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.Settings, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Settings",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(LucideIcons.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }

                    // Who can see this post?
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showVisibilitySheet = true }
                            .testTag("post_setting_visibility"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.Lock, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Who can see this post?", color = colors.onSurface, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                        Text(visibility.label, color = colors.onSurfaceVariant, fontSize = 14.sp)
                        Icon(LucideIcons.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }

                    // Allow comments
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { if (allowComments) showCommentAudienceSheet = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.MessageCircleMore, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (allowComments && commentAudience != CommentAudience.EVERYONE) {
                                "Allow comments · ${commentAudience.label}"
                            } else {
                                "Allow comments"
                            },
                            color = colors.onSurface,
                            fontSize = 14.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = allowComments,
                            onCheckedChange = {
                                allowComments = it
                                commentAudience = if (it) CommentAudience.EVERYONE else CommentAudience.NONE
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = TelefamRed
                            ),
                            modifier = Modifier.testTag("post_setting_comments_switch")
                        )
                    }

                    // Allow downloads
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.Download, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Allow downloads", color = colors.onSurface, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = allowDownloads,
                            onCheckedChange = { allowDownloads = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = TelefamRed
                            ),
                            modifier = Modifier.testTag("post_setting_downloads_switch")
                        )
                    }

                    // AI-generated content toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.Sparkles, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("AI-generated content", color = colors.onSurface, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = aiContent,
                            onCheckedChange = { aiContent = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = TelefamRed
                            ),
                            modifier = Modifier.testTag("post_setting_ai_switch")
                        )
                    }

                    HorizontalDivider(color = colors.outline.copy(alpha = 0.3f), modifier = Modifier.padding(vertical = 4.dp))

                    // Add song
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showSongSheet = true }
                            .testTag("post_setting_song_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.Music, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Add song", color = colors.onSurface, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                        Text(
                            text = selectedSong?.title ?: "Search",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                        Icon(LucideIcons.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }

        // 8. Pinned bottom full-width red pill Post button matching Image 1
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.background)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = ::submitPost,
                enabled = canPost,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TelefamRed,
                    disabledContainerColor = TelefamRed.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("create_post_submit_button")
            ) {
                Text(
                    text = if (isSubmitting) "Starting..." else "Post",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }

    if (showVisibilitySheet) {
        PostVisibilitySheet(
            selected = visibility,
            onSelect = { visibility = it },
            onDismiss = { showVisibilitySheet = false }
        )
    }
    if (showCommentAudienceSheet) {
        PostCommentAudienceSheet(
            selected = commentAudience,
            onSelect = { commentAudience = it },
            onDismiss = { showCommentAudienceSheet = false }
        )
    }
    if (showEmojiSheet) {
        PostEmojiPickerSheet(
            onPickEmoji = { emoji ->
                val cursor = textFieldValue.selection.end.coerceIn(0, textFieldValue.text.length)
                val updated = textFieldValue.text.substring(0, cursor) + emoji + textFieldValue.text.substring(cursor)
                if (updated.length <= PostCatalog.MAX_CAPTION_LENGTH) {
                    textFieldValue = TextFieldValue(updated, TextRange(cursor + emoji.length))
                }
            },
            onDismiss = { showEmojiSheet = false }
        )
    }
    if (showSongSheet) {
        PostSongPickerSheet(
            postApi = postApi,
            selectedSong = selectedSong,
            onSelectSong = { selectedSong = it },
            onDismiss = { showSongSheet = false }
        )
    }
}

private class HashtagAndMentionTransformation(
    private val baseColor: Color
) : VisualTransformation {
    private val tokenRegex = Regex("([#@][A-Za-z0-9._]+)")

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val builder = AnnotatedString.Builder(raw)
        builder.addStyle(SpanStyle(color = baseColor), 0, raw.length)
        tokenRegex.findAll(raw).forEach { match ->
            builder.addStyle(
                SpanStyle(color = TelefamRedBright, fontWeight = FontWeight.SemiBold),
                match.range.first,
                match.range.last + 1
            )
        }
        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }
}

private fun queryUriMeta(context: Context, uri: Uri, fallbackMime: String): Pair<Long, String> {
    val mime = context.contentResolver.getType(uri) ?: fallbackMime
    var size = 0L
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !c.isNull(idx)) size = c.getLong(idx)
            }
        }
    }
    return size to mime
}

private fun probeLocalVideo(context: Context, uri: Uri): Triple<Long, Int, Int> {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5_000L
        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        Triple(dur, w, h)
    } catch (_: Throwable) {
        Triple(5_000L, 0, 0)
    } finally {
        runCatching { retriever.release() }
    }
}
