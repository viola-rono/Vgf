package com.telefam.forrum.ui.stories

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.chat.KlipdropRepository
import com.telefam.forrum.data.stories.StoryAudienceMember
import com.telefam.forrum.data.stories.StoryCatalog
import com.telefam.forrum.data.stories.StoryDraftSlide
import com.telefam.forrum.data.stories.StoryMode
import com.telefam.forrum.data.stories.StoryMusicTrack
import com.telefam.forrum.data.stories.StoryOverlay
import com.telefam.forrum.data.stories.StoryVisibility
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import java.util.UUID

/**
 * Create Story screen matching the approved Telefam reference layout:
 * - Top bar: X, Create Story, Settings gear
 * - 4 rounded mode pills: Photos, Videos, Text (Aa), Camera
 * - Large rounded preview with floating Aa sparkle + Sticker pills
 * - Thumbnail rail (up to 10 photos with red active outline, × remove, + add)
 * - Pill rows: Add Music, Share to (Public/Friends/Custom), Add location
 * - Full-width crimson Share Story CTA
 */
@Composable
fun StoryCreatorScreen(
    klipdrop: KlipdropRepository,
    mutualFriends: List<StoryAudienceMember>,
    onLoadMutualFriends: suspend () -> Unit,
    onSearchMusic: suspend (String) -> Result<List<StoryMusicTrack>>,
    onShare: (
        slides: List<StoryDraftSlide>,
        visibility: StoryVisibility,
        expiresHours: Int,
        aiLabeled: Boolean,
        locationLabel: String?,
        linkUrl: String?,
        linkLabel: String?,
        musicTrack: StoryMusicTrack?,
        customAudienceIds: List<String>
    ) -> Unit,
    onFeedback: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bg = if (isDark) Color(0xFF060608) else Color(0xFFFFFFFF)
    val surface = if (isDark) Color(0xFF141418) else Color(0xFFF3F4F6)
    val contentColor = if (isDark) Color.White else Color(0xFF111827)
    val secondaryColor = if (isDark) Color.White.copy(alpha = 0.65f) else Color(0xFF6B7280)

    var mode by remember { mutableStateOf(StoryMode.PHOTOS) }
    var photoSlides by remember { mutableStateOf<List<StoryDraftSlide>>(emptyList()) }
    var activePhotoIndex by remember { mutableIntStateOf(0) }
    var videoSlide by remember { mutableStateOf<StoryDraftSlide?>(null) }
    var textSlide by remember {
        mutableStateOf(
            StoryDraftSlide(
                id = UUID.randomUUID().toString(),
                mode = StoryMode.TEXT,
                textBgId = "crimson",
                textColorHex = "#FFFFFF",
                textFontId = "inter"
            )
        )
    }

    var visibility by remember { mutableStateOf(StoryVisibility.PUBLIC) }
    var customAudienceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var musicTrack by remember { mutableStateOf<StoryMusicTrack?>(null) }
    var locationLabel by remember { mutableStateOf<String?>(null) }
    var aiLabeled by remember { mutableStateOf(false) }
    var linkUrl by remember { mutableStateOf("") }
    var linkLabel by remember { mutableStateOf("") }
    var expiresHours by remember { mutableIntStateOf(24) }

    var showCoverTextSheet by remember { mutableStateOf(false) }
    var editingOverlay by remember { mutableStateOf<StoryOverlay?>(null) }
    var showStickerSheet by remember { mutableStateOf(false) }
    var showMusicSheet by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showCameraFull by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { onLoadMutualFriends() }

    BackHandler {
        when {
            showCameraFull -> showCameraFull = false
            else -> onClose()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(StoryCatalog.MAX_PHOTOS)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val remaining = (StoryCatalog.MAX_PHOTOS - photoSlides.size).coerceAtLeast(0)
        val added = uris.take(remaining).map { uri -> readImageSlide(context, uri) }
        if (added.isNotEmpty()) {
            photoSlides = photoSlides + added
            activePhotoIndex = (photoSlides.lastIndex).coerceAtLeast(0)
            mode = StoryMode.PHOTOS
        } else if (uris.isNotEmpty()) {
            onFeedback("Max 10 photos")
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val slide = readVideoSlide(context, uri)
        if (slide.fileSizeBytes > StoryCatalog.MAX_VIDEO_BYTES) {
            onFeedback("Max 50 MB video")
            return@rememberLauncherForActivityResult
        }
        videoSlide = slide
        mode = StoryMode.VIDEOS
    }

    val activeSlide: StoryDraftSlide? = when (mode) {
        StoryMode.PHOTOS -> photoSlides.getOrNull(activePhotoIndex)
        StoryMode.VIDEOS -> videoSlide
        StoryMode.TEXT -> textSlide
        StoryMode.CAMERA -> photoSlides.getOrNull(activePhotoIndex)
    }

    fun updateActiveOverlays(transform: (List<StoryOverlay>) -> List<StoryOverlay>) {
        when (mode) {
            StoryMode.PHOTOS -> {
                if (activePhotoIndex in photoSlides.indices) {
                    val cur = photoSlides[activePhotoIndex]
                    photoSlides = photoSlides.toMutableList().apply {
                        this[activePhotoIndex] = cur.copy(overlays = transform(cur.overlays))
                    }
                }
            }
            StoryMode.VIDEOS -> {
                videoSlide?.let { cur -> videoSlide = cur.copy(overlays = transform(cur.overlays)) }
            }
            StoryMode.TEXT -> {
                textSlide = textSlide.copy(overlays = transform(textSlide.overlays))
            }
            StoryMode.CAMERA -> Unit
        }
    }

    val canShare = when (mode) {
        StoryMode.PHOTOS -> photoSlides.isNotEmpty()
        StoryMode.VIDEOS -> videoSlide != null
        StoryMode.TEXT -> textSlide.textBody.isNotBlank() || textSlide.overlays.isNotEmpty()
        StoryMode.CAMERA -> false
    }

    if (showCameraFull) {
        StoryCameraPane(
            onPhotoCaptured = { uri ->
                val slide = readImageSlide(context, uri)
                if (photoSlides.size < StoryCatalog.MAX_PHOTOS) {
                    photoSlides = photoSlides + slide
                    activePhotoIndex = photoSlides.lastIndex
                }
                mode = StoryMode.PHOTOS
                showCameraFull = false
            },
            onVideoCaptured = { uri ->
                val slide = readVideoSlide(context, uri)
                if (slide.fileSizeBytes <= StoryCatalog.MAX_VIDEO_BYTES) {
                    videoSlide = slide
                    mode = StoryMode.VIDEOS
                } else {
                    onFeedback("Max 50 MB video")
                }
                showCameraFull = false
            },
            onClose = { showCameraFull = false }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("story_creator_screen")
    ) {
        // Top header matching reference: X | Create Story | Settings gear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("story_creator_close_button")
            ) {
                Icon(LucideIcons.X, contentDescription = "Close", tint = contentColor, modifier = Modifier.size(24.dp))
            }
            Text("Create Story", color = contentColor, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            IconButton(
                onClick = { showSettingsSheet = true },
                modifier = Modifier.testTag("story_creator_settings_button")
            ) {
                Icon(LucideIcons.Settings, contentDescription = "Settings", tint = contentColor, modifier = Modifier.size(22.dp))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 4 rounded mode pills: Photos, Videos, Text, Camera
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CreatorModePill("Photos", LucideIcons.ImageIcon, mode == StoryMode.PHOTOS, surface, contentColor, Modifier.weight(1f)) {
                    mode = StoryMode.PHOTOS
                }
                CreatorModePill("Videos", LucideIcons.Video, mode == StoryMode.VIDEOS, surface, contentColor, Modifier.weight(1f)) {
                    mode = StoryMode.VIDEOS
                }
                CreatorModePill("Text", null, mode == StoryMode.TEXT, surface, contentColor, Modifier.weight(1f), textGlyph = "Aa") {
                    mode = StoryMode.TEXT
                }
                CreatorModePill("Camera", LucideIcons.Camera, false, surface, contentColor, Modifier.weight(1f)) {
                    showCameraFull = true
                }
            }

            // Large rounded preview surface
            when (mode) {
                StoryMode.VIDEOS -> {
                    val vSlide = videoSlide
                    if (vSlide != null && !vSlide.localUri.isNullOrBlank()) {
                        StoryVideoTrimmerPane(
                            slide = vSlide,
                            onTrimChanged = { startMs, endMs ->
                                videoSlide = vSlide.copy(trimStartMs = startMs, trimEndMs = endMs)
                            },
                            onPickAnother = {
                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            },
                            onRemove = { videoSlide = null },
                            overlays = vSlide.overlays,
                            onUpdateOverlay = { updated ->
                                updateActiveOverlays { list -> list.map { if (it.id == updated.id) updated else it } }
                            },
                            onRemoveOverlay = { id ->
                                updateActiveOverlays { list -> list.filterNot { it.id == id } }
                            },
                            onOpenCoverText = {
                                editingOverlay = null
                                showCoverTextSheet = true
                            },
                            onOpenStickers = { showStickerSheet = true }
                        )
                    } else {
                        EmptyMediaPreviewCard(
                            icon = LucideIcons.Video,
                            label = "Select video",
                            surface = surface,
                            contentColor = contentColor,
                            onClick = {
                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            }
                        )
                    }
                }

                StoryMode.TEXT -> {
                    val bgSpec = StoryCatalog.textBackground(textSlide.textBgId)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Brush.linearGradient(listOf(Color(bgSpec.startHex), Color(bgSpec.endHex)))),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicTextField(
                                value = textSlide.textBody,
                                onValueChange = { if (it.length <= 280) textSlide = textSlide.copy(textBody = it) },
                                textStyle = TextStyle(
                                    color = StoryCatalog.hexToColor(textSlide.textColorHex, Color.White),
                                    fontFamily = storyFontFamily(textSlide.textFontId),
                                    fontWeight = storyFontWeight(textSlide.textFontId),
                                    fontSize = 26.sp,
                                    lineHeight = 32.sp,
                                    textAlign = TextAlign.Center
                                ),
                                cursorBrush = SolidColor(Color.White),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp)
                                    .testTag("story_text_mode_input"),
                                decorationBox = { inner ->
                                    if (textSlide.textBody.isEmpty()) {
                                        Text(
                                            text = "Type...",
                                            color = Color.White.copy(alpha = 0.6f),
                                            fontSize = 26.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    inner()
                                }
                            )

                            StoryOverlaysLayer(
                                overlays = textSlide.overlays,
                                editable = true,
                                onUpdateOverlay = { updated ->
                                    updateActiveOverlays { list -> list.map { if (it.id == updated.id) updated else it } }
                                },
                                onRemoveOverlay = { id ->
                                    updateActiveOverlays { list -> list.filterNot { it.id == id } }
                                },
                                onEditTextOverlay = { o ->
                                    editingOverlay = o
                                    showCoverTextSheet = true
                                }
                            )

                            // Floating Sticker pill top-right
                            FloatingToolPill(
                                icon = LucideIcons.Smile,
                                label = "",
                                onClick = { showStickerSheet = true },
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                            )
                        }

                        // 10 background swatches (default crimson first)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(StoryCatalog.TEXT_BACKGROUNDS) { swatch ->
                                val selected = swatch.id == textSlide.textBgId
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable { textSlide = textSlide.copy(textBgId = swatch.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(Color(swatch.startHex), Color(swatch.endHex))))
                                            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.Gray.copy(alpha = 0.35f), CircleShape)
                                    )
                                }
                            }
                        }

                        // Font + text color strip
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            items(StoryCatalog.FONTS) { f ->
                                val selected = f.id == textSlide.textFontId
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) TelefamRed else surface,
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(CircleShape)
                                        .clickable { textSlide = textSlide.copy(textFontId = f.id) }
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                        Text(f.label, fontFamily = storyFontFamily(f.id), color = if (selected) Color.White else contentColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(StoryCatalog.TEXT_COLORS) { argb ->
                                val hex = StoryCatalog.colorToHex(argb)
                                val selected = textSlide.textColorHex.equals(hex, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clickable { textSlide = textSlide.copy(textColorHex = hex) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .background(Color(argb), CircleShape)
                                            .border(if (selected) 3.dp else 1.dp, if (selected) TelefamRed else Color.Gray.copy(alpha = 0.35f), CircleShape)
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (activeSlide != null && !activeSlide.localUri.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(380.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.Black)
                        ) {
                            AsyncImage(
                                model = activeSlide.localUri,
                                contentDescription = "Story preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )

                            StoryOverlaysLayer(
                                overlays = activeSlide.overlays,
                                editable = true,
                                onUpdateOverlay = { updated ->
                                    updateActiveOverlays { list -> list.map { if (it.id == updated.id) updated else it } }
                                },
                                onRemoveOverlay = { id ->
                                    updateActiveOverlays { list -> list.filterNot { it.id == id } }
                                },
                                onEditTextOverlay = { o ->
                                    editingOverlay = o
                                    showCoverTextSheet = true
                                }
                            )

                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FloatingToolPill(
                                    icon = LucideIcons.Smile,
                                    label = "",
                                    onClick = { showStickerSheet = true },
                                    modifier = Modifier.testTag("story_add_sticker_button")
                                )
                                FloatingToolPill(
                                    icon = LucideIcons.Sparkles,
                                    label = "Aa",
                                    onClick = {
                                        editingOverlay = null
                                        showCoverTextSheet = true
                                    },
                                    modifier = Modifier.testTag("story_add_cover_text_button")
                                )
                            }
                        }
                    } else {
                        EmptyMediaPreviewCard(
                            icon = LucideIcons.ImagePlus,
                            label = "Add photos",
                            surface = surface,
                            contentColor = contentColor,
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                    }

                    // Horizontal thumbnail rail (up to 10 photos) with active crimson outline, × remove, + add
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(photoSlides, key = { _, item -> item.id }) { idx, slide ->
                            val selected = idx == activePhotoIndex
                            Box(
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) TelefamRed else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { activePhotoIndex = idx }
                            ) {
                                AsyncImage(
                                    model = slide.localUri,
                                    contentDescription = "Slide ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(20.dp)
                                            .background(Color.Black.copy(alpha = 0.72f), CircleShape)
                                            .clickable {
                                                photoSlides = photoSlides.toMutableList().apply { removeAt(idx) }
                                                activePhotoIndex = activePhotoIndex.coerceAtMost((photoSlides.size - 1).coerceAtLeast(0))
                                            }
                                            .testTag("remove_photo_slide_$idx"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(LucideIcons.X, contentDescription = "Remove photo", tint = Color.White, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                        }
                        if (photoSlides.size < StoryCatalog.MAX_PHOTOS) {
                            item(key = "add_more_photos_tile") {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = surface,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.0f)),
                                    modifier = Modifier
                                        .size(66.dp)
                                        .clickable {
                                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        }
                                        .testTag("add_more_photos_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(LucideIcons.Plus, contentDescription = "Add photos", tint = contentColor, modifier = Modifier.size(24.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Pill rows matching reference screenshot
            CreatorOptionRow(
                icon = LucideIcons.Music,
                title = musicTrack?.let { "${it.title} • ${it.artist}" } ?: "Add Music",
                subtitle = null,
                surface = surface,
                contentColor = contentColor,
                secondaryColor = secondaryColor,
                onClick = { showMusicSheet = true },
                testTag = "story_add_music_row"
            )
            CreatorOptionRow(
                icon = LucideIcons.Users,
                title = "Share to",
                subtitle = "Your story • ${visibility.label}",
                surface = surface,
                contentColor = contentColor,
                secondaryColor = secondaryColor,
                onClick = { showPrivacySheet = true },
                testTag = "story_share_to_row"
            )
            CreatorOptionRow(
                icon = LucideIcons.MapPin,
                title = locationLabel ?: "Add location",
                subtitle = null,
                surface = surface,
                contentColor = contentColor,
                secondaryColor = secondaryColor,
                onClick = { showLocationSheet = true },
                testTag = "story_add_location_row"
            )
            Spacer(Modifier.height(4.dp))
        }

        // Full-width crimson Share Story CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = {
                    val slidesToSend = when (mode) {
                        StoryMode.PHOTOS -> photoSlides
                        StoryMode.VIDEOS -> listOfNotNull(videoSlide)
                        StoryMode.TEXT -> listOf(textSlide)
                        StoryMode.CAMERA -> emptyList()
                    }
                    if (slidesToSend.isEmpty()) return@Button
                    onShare(
                        slidesToSend,
                        visibility,
                        expiresHours,
                        aiLabeled,
                        locationLabel,
                        linkUrl.takeIf { StoryCatalog.isValidHttpsLink(it) },
                        linkLabel.takeIf { it.isNotBlank() },
                        musicTrack,
                        customAudienceIds.toList()
                    )
                },
                enabled = canShare,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TelefamRed,
                    disabledContainerColor = TelefamRed.copy(alpha = 0.38f)
                ),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("story_share_submit_button")
            ) {
                Text("Share Story", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showCoverTextSheet) {
        val current = editingOverlay
        CoverTextEditorSheet(
            initialText = current?.text.orEmpty(),
            initialFontId = current?.fontId ?: "inter",
            initialTextColorHex = current?.textColorHex ?: "#FFFFFF",
            initialBgColorHex = current?.bgColorHex,
            onApply = { txt, fId, colorHex, bgHex ->
                if (current != null) {
                    val updated = current.copy(text = txt, fontId = fId, textColorHex = colorHex, bgColorHex = bgHex)
                    updateActiveOverlays { list -> list.map { if (it.id == updated.id) updated else it } }
                } else {
                    val newOverlay = StoryOverlay(
                        id = UUID.randomUUID().toString(),
                        type = "TEXT",
                        text = txt,
                        fontId = fId,
                        textColorHex = colorHex,
                        bgColorHex = bgHex,
                        x = 0.5f,
                        y = 0.5f,
                        scale = 1.0f
                    )
                    updateActiveOverlays { it + newOverlay }
                }
                showCoverTextSheet = false
                editingOverlay = null
            },
            onDismiss = {
                showCoverTextSheet = false
                editingOverlay = null
            }
        )
    }

    if (showStickerSheet) {
        StoryStickerPickerSheet(
            klipdrop = klipdrop,
            onSelectSticker = { item ->
                val newOverlay = StoryOverlay(
                    id = UUID.randomUUID().toString(),
                    type = "STICKER",
                    stickerUrl = item.fullUrl,
                    x = 0.5f,
                    y = 0.45f,
                    scale = 1.0f
                )
                updateActiveOverlays { it + newOverlay }
                showStickerSheet = false
            },
            onDismiss = { showStickerSheet = false }
        )
    }

    if (showMusicSheet) {
        StoryMusicPickerSheet(
            selectedTrack = musicTrack,
            onSearch = onSearchMusic,
            onSelect = {
                musicTrack = it
                showMusicSheet = false
            },
            onDismiss = { showMusicSheet = false }
        )
    }

    if (showPrivacySheet) {
        StoryPrivacySheet(
            visibility = visibility,
            customIds = customAudienceIds,
            mutualFriends = mutualFriends,
            onApply = { vis, ids ->
                visibility = vis
                customAudienceIds = ids
                showPrivacySheet = false
            },
            onDismiss = { showPrivacySheet = false }
        )
    }

    if (showLocationSheet) {
        StoryLocationSheet(
            initialLocation = locationLabel.orEmpty(),
            onApply = {
                locationLabel = it
                showLocationSheet = false
            },
            onDismiss = { showLocationSheet = false }
        )
    }

    if (showSettingsSheet) {
        StorySettingsSheet(
            aiLabeled = aiLabeled,
            linkUrl = linkUrl,
            linkLabel = linkLabel,
            expiresHours = expiresHours,
            onApply = { ai, url, lbl, hrs ->
                aiLabeled = ai
                linkUrl = url
                linkLabel = lbl
                expiresHours = hrs
                showSettingsSheet = false
            },
            onDismiss = { showSettingsSheet = false }
        )
    }
}

@Composable
private fun CreatorModePill(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    surface: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    textGlyph: String? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = surface,
        border = if (selected) BorderStroke(1.8.dp, TelefamRed) else null,
        modifier = modifier
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("story_mode_${label.lowercase()}")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (textGlyph != null) {
                Text(textGlyph, color = contentColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            } else if (icon != null) {
                Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(label, color = contentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun FloatingToolPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.62f),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.25f)),
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (label.isNotEmpty()) 14.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label.ifEmpty { "Tool" }, tint = Color.White, modifier = Modifier.size(18.dp))
            if (label.isNotEmpty()) {
                Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EmptyMediaPreviewCard(
    icon: ImageVector,
    label: String,
    surface: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = surface,
        modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = TelefamRed, modifier = Modifier.size(44.dp))
            Spacer(Modifier.height(10.dp))
            Text(label, color = contentColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CreatorOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    surface: Color,
    contentColor: Color,
    secondaryColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surface,
        modifier = Modifier
            .fillMaxWidth()
            .height(if (subtitle != null) 62.dp else 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = contentColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = secondaryColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(LucideIcons.ChevronRight, contentDescription = null, tint = secondaryColor, modifier = Modifier.size(20.dp))
        }
    }
}

private fun readImageSlide(context: Context, uri: Uri): StoryDraftSlide {
    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
    val size = queryFileSize(context, uri)
    var w = 1080
    var h = 1350
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(stream, null, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                w = opts.outWidth
                h = opts.outHeight
            }
        }
    }
    return StoryDraftSlide(
        id = UUID.randomUUID().toString(),
        mode = StoryMode.PHOTOS,
        localUri = uri.toString(),
        mimeType = mime,
        fileSizeBytes = size,
        naturalWidth = w,
        naturalHeight = h,
        durationMs = 5_000L
    )
}

private fun readVideoSlide(context: Context, uri: Uri): StoryDraftSlide {
    val mime = context.contentResolver.getType(uri) ?: "video/mp4"
    val size = queryFileSize(context, uri)
    var w = 1080
    var h = 1920
    var durationMs = 15_000L
    runCatching {
        val mmr = MediaMetadataRetriever()
        mmr.setDataSource(context, uri)
        durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 15_000L
        w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1080
        h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1920
        val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        if (rot == 90 || rot == 270) {
            val tmp = w; w = h; h = tmp
        }
        mmr.release()
    }
    val clampedEnd = durationMs.coerceAtMost(StoryCatalog.MAX_VIDEO_DURATION_MS)
    return StoryDraftSlide(
        id = UUID.randomUUID().toString(),
        mode = StoryMode.VIDEOS,
        localUri = uri.toString(),
        mimeType = mime,
        fileSizeBytes = size,
        naturalWidth = w,
        naturalHeight = h,
        durationMs = durationMs,
        trimStartMs = 0L,
        trimEndMs = clampedEnd
    )
}

private fun queryFileSize(context: Context, uri: Uri): Long = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getLong(0) else 0L
    } ?: 0L
}.getOrDefault(0L)
