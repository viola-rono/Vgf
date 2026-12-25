package com.telefam.forrum.ui.stories

import android.media.AudioAttributes
import android.media.MediaPlayer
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.chat.KlipdropItem
import com.telefam.forrum.data.chat.KlipdropRepository
import com.telefam.forrum.data.stories.StoryAudienceMember
import com.telefam.forrum.data.stories.StoryCatalog
import com.telefam.forrum.data.stories.StoryMusicTrack
import com.telefam.forrum.data.stories.StoryVisibility
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverTextEditorSheet(
    initialText: String,
    initialFontId: String,
    initialTextColorHex: String,
    initialBgColorHex: String?,
    onApply: (text: String, fontId: String, textColorHex: String, bgColorHex: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var text by remember { mutableStateOf(initialText) }
    var fontId by remember { mutableStateOf(initialFontId) }
    var textColorHex by remember { mutableStateOf(initialTextColorHex) }
    var bgColorHex by remember { mutableStateOf(initialBgColorHex ?: "none") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (isDark) Color(0xFF141418) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Text", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Button(
                    onClick = {
                        val trimmed = text.trim()
                        if (trimmed.isNotEmpty()) {
                            onApply(trimmed, fontId, textColorHex, bgColorHex.takeIf { it != "none" })
                        } else {
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                    shape = CircleShape,
                    modifier = Modifier.testTag("cover_text_done_button")
                ) {
                    Text("Done", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 220) text = it },
                placeholder = { Text("Type") },
                singleLine = false,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cover_text_input")
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(StoryCatalog.FONTS) { font ->
                    val active = font.id == fontId
                    Surface(
                        shape = CircleShape,
                        color = if (active) TelefamRed else (if (isDark) Color(0xFF23232A) else Color(0xFFF3F4F6)),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable { fontId = font.id }
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = font.label,
                                fontFamily = storyFontFamily(font.id),
                                fontWeight = storyFontWeight(font.id),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            Text("Color", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(StoryCatalog.TEXT_COLORS) { argb ->
                    val hex = StoryCatalog.colorToHex(argb)
                    val selected = textColorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable { textColorHex = hex },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(Color(argb), CircleShape)
                                .border(if (selected) 3.dp else 1.dp, if (selected) TelefamRed else Color.Gray.copy(alpha = 0.4f), CircleShape)
                        )
                    }
                }
            }

            Text("Background", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    val selected = bgColorHex == "none"
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable { bgColorHex = "none" },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(Color.Transparent, CircleShape)
                                .border(if (selected) 3.dp else 1.dp, if (selected) TelefamRed else Color.Gray.copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LucideIcons.Ban, contentDescription = "None", modifier = Modifier.size(16.dp))
                        }
                    }
                }
                items(StoryCatalog.TEXT_COLORS) { argb ->
                    val hex = StoryCatalog.colorToHex(argb)
                    val selected = bgColorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable { bgColorHex = hex },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(Color(argb), CircleShape)
                                .border(if (selected) 3.dp else 1.dp, if (selected) TelefamRed else Color.Gray.copy(alpha = 0.4f), CircleShape)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryStickerPickerSheet(
    klipdrop: KlipdropRepository,
    onSelectSticker: (KlipdropItem) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var items by remember { mutableStateOf<List<KlipdropItem>>(emptyList()) }

    LaunchedEffect(query) {
        delay(220L)
        loading = true
        val res = klipdrop.search(category = "stickers", query = query.ifBlank { "trending" }, limit = 24)
        items = res.getOrNull()?.items.orEmpty()
        loading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (isDark) Color(0xFF141418) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Stickers", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search stickers") },
                leadingIcon = { Icon(LucideIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("story_sticker_search_input")
            )
            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TelefamRed)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectSticker(item) },
                            contentAlignment = Alignment.Center
                        ) {
                            // Transparent sticker preview with autoplay
                            AsyncImage(
                                model = item.previewUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(68.dp).background(Color.Transparent)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryMusicPickerSheet(
    selectedTrack: StoryMusicTrack?,
    onSearch: suspend (String) -> Result<List<StoryMusicTrack>>,
    onSelect: (StoryMusicTrack?) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var query by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf<List<StoryMusicTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var playingId by remember { mutableStateOf<String?>(null) }

    val mediaPlayer = remember { MediaPlayer() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
                mediaPlayer.release()
            }
        }
    }

    LaunchedEffect(query) {
        delay(280L)
        loading = true
        tracks = onSearch(query).getOrDefault(emptyList())
        loading = false
    }

    fun togglePreview(track: StoryMusicTrack) {
        if (playingId == track.trackId) {
            runCatching { if (mediaPlayer.isPlaying) mediaPlayer.stop() }
            playingId = null
            return
        }
        runCatching {
            mediaPlayer.reset()
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            mediaPlayer.setDataSource(track.previewUrl)
            mediaPlayer.setOnPreparedListener { it.start() }
            mediaPlayer.setOnCompletionListener { playingId = null }
            mediaPlayer.prepareAsync()
            playingId = track.trackId
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (isDark) Color(0xFF141418) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Add Music", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (selectedTrack != null) {
                    TextButton(onClick = { onSelect(null) }) {
                        Text("Remove", color = TelefamRed)
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search songs") },
                leadingIcon = { Icon(LucideIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("story_music_search_input")
            )
            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TelefamRed)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)
                ) {
                    items(tracks, key = { it.trackId }) { track ->
                        val isSelected = selectedTrack?.trackId == track.trackId
                        val isPlaying = playingId == track.trackId
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) TelefamRed.copy(alpha = 0.14f) else (if (isDark) Color(0xFF1E1E24) else Color(0xFFF5F5F7)),
                            border = if (isSelected) BorderStroke(1.5.dp, TelefamRed) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(track) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = track.artworkUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF27272A))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(track.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { togglePreview(track) }) {
                                    Icon(
                                        imageVector = if (isPlaying) LucideIcons.Pause else LucideIcons.Play,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = if (isPlaying) TelefamRed else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryPrivacySheet(
    visibility: StoryVisibility,
    customIds: Set<String>,
    mutualFriends: List<StoryAudienceMember>,
    onApply: (StoryVisibility, Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var selectedVis by remember { mutableStateOf(visibility) }
    var selectedIds by remember { mutableStateOf(customIds) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (isDark) Color(0xFF141418) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Share to", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Button(
                    onClick = { onApply(selectedVis, selectedIds) },
                    colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                    shape = CircleShape,
                    modifier = Modifier.testTag("story_privacy_done_button")
                ) {
                    Text("Done", color = Color.White)
                }
            }

            listOf(
                Triple(StoryVisibility.PUBLIC, LucideIcons.Globe, "Public"),
                Triple(StoryVisibility.FRIENDS, LucideIcons.Users, "Friends"),
                Triple(StoryVisibility.CUSTOM, LucideIcons.UserCheck, "Custom")
            ).forEach { (vis, icon, label) ->
                val active = selectedVis == vis
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) TelefamRed.copy(alpha = 0.14f) else (if (isDark) Color(0xFF1E1E24) else Color(0xFFF5F5F7)),
                    border = if (active) BorderStroke(1.5.dp, TelefamRed) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clickable { selectedVis = vis }
                        .testTag("story_privacy_${vis.wire.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, contentDescription = null, tint = if (active) TelefamRed else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (active) Icon(LucideIcons.Check, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (selectedVis == StoryVisibility.CUSTOM) {
                Spacer(Modifier.height(4.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                ) {
                    items(mutualFriends, key = { it.userId }) { member ->
                        val checked = member.userId in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedIds = if (checked) selectedIds - member.userId else selectedIds + member.userId
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = member.avatarUrl,
                                contentDescription = member.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF27272A))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(member.displayName, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Text("@${member.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                            Icon(
                                imageVector = if (checked) LucideIcons.CheckCircle2 else LucideIcons.Plus,
                                contentDescription = null,
                                tint = if (checked) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryLocationSheet(
    initialLocation: String,
    onApply: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var value by remember { mutableStateOf(initialLocation) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (isDark) Color(0xFF141418) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Add location", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.length <= 80) value = it },
                placeholder = { Text("City or place") },
                leadingIcon = { Icon(LucideIcons.MapPin, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("story_location_input")
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (initialLocation.isNotBlank()) {
                    TextButton(onClick = { onApply(null) }) { Text("Clear", color = TelefamRed) }
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onApply(value.trim().takeIf { it.isNotEmpty() }) },
                    colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                    shape = CircleShape,
                    modifier = Modifier.testTag("story_location_save_button")
                ) {
                    Text("Save", color = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorySettingsSheet(
    aiLabeled: Boolean,
    linkUrl: String,
    linkLabel: String,
    expiresHours: Int,
    onApply: (aiLabeled: Boolean, linkUrl: String, linkLabel: String, expiresHours: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var ai by remember { mutableStateOf(aiLabeled) }
    var url by remember { mutableStateOf(linkUrl) }
    var label by remember { mutableStateOf(linkLabel) }
    var hours by remember { mutableStateOf(expiresHours) }
    val urlError = url.isNotBlank() && !StoryCatalog.isValidHttpsLink(url)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (isDark) Color(0xFF141418) else Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Story Settings", fontSize = 18.sp, fontWeight = FontWeight.Bold)

            Row(
                modifier = Modifier.fillMaxWidth().height(52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(LucideIcons.Sparkles, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("AI content", fontWeight = FontWeight.Medium)
                }
                Switch(
                    checked = ai,
                    onCheckedChange = { ai = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = TelefamRed),
                    modifier = Modifier.testTag("story_ai_label_switch")
                )
            }

            OutlinedTextField(
                value = url,
                onValueChange = { url = it.trim() },
                placeholder = { Text("https://example.com") },
                leadingIcon = { Icon(LucideIcons.Link2, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                isError = urlError,
                supportingText = if (urlError) ({ Text("Must start with https://") }) else null,
                modifier = Modifier.fillMaxWidth().testTag("story_link_url_input")
            )

            OutlinedTextField(
                value = label,
                onValueChange = { if (it.length <= 40) label = it },
                placeholder = { Text("Button label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("story_link_label_input")
            )

            Text("Expires in", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StoryCatalog.EXPIRATION_HOURS_OPTIONS.forEach { option ->
                    val active = hours == option
                    Surface(
                        shape = CircleShape,
                        color = if (active) TelefamRed else (if (isDark) Color(0xFF23232A) else Color(0xFFF3F4F6)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable { hours = option }
                            .testTag("story_expire_${option}h")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${option}h",
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (!urlError) onApply(ai, url, label, hours)
                },
                enabled = !urlError,
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("story_settings_done_button")
            ) {
                Text("Done", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}
