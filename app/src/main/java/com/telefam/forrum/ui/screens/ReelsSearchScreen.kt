package com.telefam.forrum.ui.screens

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.telefam.forrum.data.reels.ReelItemDto
import com.telefam.forrum.data.reels.ReelSearchSuggestionDto
import com.telefam.forrum.data.reels.ReelsCachePolicy
import com.telefam.forrum.data.reels.ReelsMediaCache
import com.telefam.forrum.data.reels.TelefamReelsApi
import com.telefam.forrum.ui.icons.LucideIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Search screen with live keyword/hashtag/creator suggestions and
 * muted autoplaying video result cards. Tapping a card opens Reels at that video.
 */
@Composable
fun ReelsSearchScreen(
    reelsApi: TelefamReelsApi?,
    onBack: () -> Unit,
    onOpenReel: (postId: String) -> Unit,
    onOpenCreator: (userId: String, displayName: String, username: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<ReelSearchSuggestionDto>>(emptyList()) }
    var results by remember { mutableStateOf<List<ReelItemDto>>(emptyList()) }

    fun executeSearch(term: String) {
        submitted = true
        scope.launch {
            val api = reelsApi ?: return@launch
            runCatching {
                val resp = api.searchReels(query = term.trim(), limit = 24)
                if (resp.isSuccessful) results = resp.body()?.items.orEmpty()
            }
        }
    }

    LaunchedEffect(query) {
        val api = reelsApi ?: return@LaunchedEffect
        submitted = false
        delay(220L)
        runCatching {
            val sResp = api.getSearchSuggestions(query.trim())
            if (sResp.isSuccessful) suggestions = sResp.body()?.suggestions.orEmpty()
            if (query.isBlank()) {
                val rResp = api.searchReels("", 24)
                if (rResp.isSuccessful) results = rResp.body()?.items.orEmpty()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("reels_search_back")) {
                Icon(LucideIcons.ArrowLeft, contentDescription = "Back")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                leadingIcon = { Icon(LucideIcons.Search, null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; submitted = false }) {
                            Icon(LucideIcons.X, "Clear", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { executeSearch(query) }),
                modifier = Modifier.weight(1f).testTag("reels_search_input")
            )
            Spacer(Modifier.width(8.dp))
        }

        if (!submitted && query.isNotBlank() && suggestions.isNotEmpty()) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(suggestions) { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clickable {
                                if (item.kind == "CREATOR" && !item.targetUserId.isNullOrBlank()) {
                                    onOpenCreator(item.targetUserId, item.text, item.subtitle.removePrefix("@"))
                                } else {
                                    query = item.text
                                    executeSearch(item.text)
                                }
                            }
                            .padding(horizontal = 16.dp)
                    ) {
                        if (item.kind == "CREATOR" && !item.avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = item.avatarUrl,
                                contentDescription = item.text,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(34.dp).clip(CircleShape)
                            )
                        } else {
                            Icon(LucideIcons.Search, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.subtitle.isNotBlank()) {
                                Text(item.subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        } else if (results.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No videos found", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().testTag("reels_search_grid")
            ) {
                itemsIndexed(results, key = { _, it -> it.postId }) { idx, reel ->
                    SearchVideoAutoplayCard(
                        reel = reel,
                        autoplayMuted = idx == 0, // Muted autoplay on lead visible card for low-end device safety
                        onClick = { onOpenReel(reel.postId) }
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SearchVideoAutoplayCard(
    reel: ReelItemDto,
    autoplayMuted: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF141418))
            .clickable(onClick = onClick)
            .testTag("search_video_card_${reel.postId}")
    ) {
        if (autoplayMuted && !reel.bestPlayUrl.isNullOrBlank()) {
            val player = remember(reel.postId) {
                val factory = ReelsMediaCache.createCacheDataSourceFactory(context)
                ExoPlayer.Builder(context)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
                    .build()
                    .apply {
                        volume = 0f // Muted by default
                        repeatMode = Player.REPEAT_MODE_ONE
                        setMediaItem(MediaItem.fromUri(reel.bestPlayUrl!!))
                        prepare()
                        playWhenReady = true
                    }
            }
            DisposableEffect(player) { onDispose { player.release() } }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        this.player = player
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (!reel.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = reel.thumbnailUrl,
                contentDescription = reel.caption,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (reel.caption.isNotBlank()) {
                Text(reel.caption, color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(LucideIcons.Play, null, tint = Color.White, modifier = Modifier.size(12.dp))
                Text(
                    text = ReelsCachePolicy.formatCompactCount(reel.viewsCount),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (autoplayMuted) {
            Icon(
                LucideIcons.VolumeX,
                contentDescription = "Muted",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp)
            )
        }
    }
}
