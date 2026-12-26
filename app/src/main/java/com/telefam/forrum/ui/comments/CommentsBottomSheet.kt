package com.telefam.forrum.ui.comments

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.squareup.moshi.Moshi
import com.telefam.forrum.data.chat.KlipdropItem
import com.telefam.forrum.data.chat.KlipdropRepository
import com.telefam.forrum.data.comments.CommentItemDto
import com.telefam.forrum.data.comments.CommentUiItem
import com.telefam.forrum.data.comments.CommentsUiHelper
import com.telefam.forrum.data.comments.CreateCommentRequestDto
import com.telefam.forrum.data.comments.EditCommentRequestDto
import com.telefam.forrum.data.comments.LocalSendStatus
import com.telefam.forrum.data.comments.PinCommentRequestDto
import com.telefam.forrum.data.comments.PinConflictResponseDto
import com.telefam.forrum.data.comments.ReportCommentRequestDto
import com.telefam.forrum.data.comments.TelefamCommentsApi
import com.telefam.forrum.data.reels.ReelsCachePolicy
import com.telefam.forrum.data.reels.ReelsRealtimeClient
import com.telefam.forrum.data.reels.TelefamReelsApi
import com.telefam.forrum.ui.components.KlipdropPickerSheet
import com.telefam.forrum.ui.components.rememberAnimatedImageLoader
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID

/**
 * Full-height threaded Comments sheet matching the reference screenshot in both Dark & Light themes.
 * Supports:
 * - Realtime avatar `+` follow badges & WebSocket delta sync
 * - Crimson vertical + curved L-shaped thread connectors with 1 preview reply & "View X more replies"
 * - Frameless sticker-sized photos (zero-permission Photo Picker), GIFs, stickers, and clips (Klipdrop)
 * - Long-comment Read more / Read less, Pin (1 max with replace confirm), Edit, Cascade Delete, Copy, Report
 * - Optimistic Sending / Sent / Retry states, Skeleton loading, Error+Retry, Empty state, & Celebration burst
 */
@Composable
fun CommentsBottomSheet(
    postId: String,
    postOwnerUserId: String,
    currentUserId: String,
    currentDisplayName: String,
    currentUsername: String,
    currentAvatarUrl: String?,
    initialCommentsCount: Long,
    commentsApi: TelefamCommentsApi?,
    reelsApi: TelefamReelsApi?,
    realtimeClient: ReelsRealtimeClient?,
    klipdropRepository: KlipdropRepository?,
    onCommentsCountChanged: (Long) -> Unit,
    onFollowChanged: (targetUserId: String, isFollowing: Boolean) -> Unit,
    onOpenProfile: (userId: String, displayName: String, username: String) -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val animatedImageLoader = rememberAnimatedImageLoader()

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetBg = if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
    val inkPrimary = if (isDark) Color.White else Color(0xFF111114)
    val inkMuted = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val inputBg = if (isDark) Color(0xFF0E0E11) else Color(0xFFF3F4F6)
    val circleBtnBg = if (isDark) Color(0xFF151518) else Color(0xFFF3F4F6)

    var sortMode by remember { mutableStateOf("TOP") }
    var showSortMenu by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<CommentUiItem>>(emptyList()) }
    var totalCount by remember(postId) { mutableLongStateOf(initialCommentsCount) }
    var allowComments by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var nextCursor by remember { mutableStateOf<String?>(null) }
    var hasMore by remember { mutableStateOf(false) }

    // Per-root expanded replies state
    val expandedReplies = remember { mutableStateMapOf<String, List<CommentItemDto>>() }
    val expandedCursors = remember { mutableStateMapOf<String, String?>() }
    val expandedHasMore = remember { mutableStateMapOf<String, Boolean>() }
    val loadingReplyRoots = remember { mutableStateMapOf<String, Boolean>() }
    val expandedLongBodies = remember { mutableStateMapOf<String, Boolean>() }

    // Composer state
    var draftText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<CommentItemDto?>(null) }
    var editingTarget by remember { mutableStateOf<CommentItemDto?>(null) }
    var attachedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var attachedKlipdrop by remember { mutableStateOf<KlipdropItem?>(null) }
    var showKlipdropSheet by remember { mutableStateOf(false) }
    var isSending by remember { mutableStateOf(false) }

    // Contextual sheets & dialogs
    var menuComment by remember { mutableStateOf<CommentItemDto?>(null) }
    var reportComment by remember { mutableStateOf<CommentItemDto?>(null) }
    var deleteComment by remember { mutableStateOf<CommentItemDto?>(null) }
    var pinConflictPair by remember { mutableStateOf<Pair<CommentItemDto, PinConflictResponseDto>?>(null) }

    // Celebration overlay
    var celebrationTrigger by remember { mutableLongStateOf(0L) }
    var celebrationBurst by remember { mutableStateOf(false) }

    val pinConflictAdapter = remember { Moshi.Builder().build().adapter(PinConflictResponseDto::class.java) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedPhotoUri = uri
            attachedKlipdrop = null
        }
    }

    fun loadComments(reset: Boolean, mode: String = sortMode) {
        if (commentsApi == null) {
            loadError = "Comments unavailable"
            isLoading = false
            return
        }
        scope.launch {
            if (reset) {
                isLoading = true
                loadError = null
            } else {
                if (isLoadingMore || !hasMore) return@launch
                isLoadingMore = true
            }
            val result = runCatching {
                commentsApi.listComments(
                    postId = postId,
                    sort = mode,
                    cursor = if (reset) null else nextCursor,
                    limit = 20
                )
            }
            result.onSuccess { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body()
                    if (body != null) {
                        totalCount = body.totalCommentsCount
                        onCommentsCountChanged(body.totalCommentsCount)
                        allowComments = body.allowComments
                        val mapped = body.items.map { CommentUiItem(dto = it, sendStatus = LocalSendStatus.SENT) }
                        items = if (reset) {
                            expandedReplies.clear()
                            expandedCursors.clear()
                            expandedHasMore.clear()
                            mapped
                        } else {
                            val existingIds = items.map { it.dto.id }.toSet()
                            items + mapped.filterNot { it.dto.id in existingIds }
                        }
                        nextCursor = body.nextCursor
                        hasMore = body.hasMore
                        loadError = null
                    }
                } else if (reset) {
                    loadError = "Unable to load comments"
                }
            }.onFailure {
                if (reset) loadError = "No internet connection"
            }
            isLoading = false
            isLoadingMore = false
        }
    }

    fun loadMoreReplies(rootId: String, initial: Boolean) {
        if (commentsApi == null || loadingReplyRoots[rootId] == true) return
        scope.launch {
            loadingReplyRoots[rootId] = true
            val cursor = if (initial) null else expandedCursors[rootId]
            runCatching {
                commentsApi.listReplies(postId = postId, rootId = rootId, cursor = cursor, limit = 15)
            }.onSuccess { resp ->
                val body = resp.body()
                if (resp.isSuccessful && body != null) {
                    val current = if (initial) emptyList() else expandedReplies[rootId].orEmpty()
                    val existingIds = current.map { it.id }.toSet()
                    expandedReplies[rootId] = current + body.items.filterNot { it.id in existingIds }
                    expandedCursors[rootId] = body.nextCursor
                    expandedHasMore[rootId] = body.hasMore
                } else {
                    onShowMessage("Couldn't load replies")
                }
            }.onFailure {
                onShowMessage("No internet connection")
            }
            loadingReplyRoots[rootId] = false
        }
    }

    LaunchedEffect(postId, sortMode) { loadComments(reset = true, mode = sortMode) }

    // Infinite scroll trigger for top-level comments
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            hasMore && !isLoading && !isLoadingMore && items.isNotEmpty() && lastVisible >= items.size - 4
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) loadComments(reset = false)
    }

    // Real-time WebSocket delta sync
    LaunchedEffect(realtimeClient, postId) {
        realtimeClient?.deltas?.collect { delta ->
            when (delta.type) {
                "FOLLOW_UPDATE", "FOLLOW_UPDATED" -> {
                    val uid = delta.targetUserId ?: return@collect
                    val following = delta.isFollowing ?: return@collect
                    items = CommentsUiHelper.applyFollowUpdate(items, uid, following)
                    expandedReplies.keys.toList().forEach { rootId ->
                        expandedReplies[rootId] = expandedReplies[rootId].orEmpty().map { r ->
                            if (r.authorUserId == uid) r.copy(isFollowingAuthor = following) else r
                        }
                    }
                }
                "POST_COMMENTS_COUNT_UPDATED" -> {
                    if (delta.postId == postId && delta.totalCommentsCount != null) {
                        totalCount = delta.totalCommentsCount
                        onCommentsCountChanged(delta.totalCommentsCount)
                    }
                }
                "COMMENT_LIKE_UPDATED" -> {
                    if (delta.postId == postId && delta.commentId != null && delta.likesCount != null) {
                        val cid = delta.commentId
                        val cnt = delta.likesCount
                        items = items.map { item ->
                            val dto = if (item.dto.id == cid) item.dto.copy(likesCount = cnt)
                            else item.dto.copy(previewReplies = item.dto.previewReplies.map { if (it.id == cid) it.copy(likesCount = cnt) else it })
                            item.copy(dto = dto)
                        }
                        expandedReplies.keys.toList().forEach { rootId ->
                            expandedReplies[rootId] = expandedReplies[rootId].orEmpty().map { r ->
                                if (r.id == cid) r.copy(likesCount = cnt) else r
                            }
                        }
                    }
                }
                "COMMENT_DELETED" -> {
                    if (delta.postId == postId && delta.commentId != null) {
                        items = CommentsUiHelper.removeCommentCascade(items, delta.commentId)
                        expandedReplies.keys.toList().forEach { rootId ->
                            expandedReplies[rootId] = expandedReplies[rootId].orEmpty()
                                .filterNot { it.id == delta.commentId || it.parentCommentId == delta.commentId }
                        }
                    }
                }
                "COMMENT_PINNED" -> {
                    if (delta.postId == postId && delta.commentId != null && delta.isPinned != null) {
                        items = CommentsUiHelper.applyPinSwap(items, delta.commentId, delta.isPinned)
                    }
                }
                "COMMENT_CREATED", "COMMENT_UPDATED" -> {
                    if (delta.postId == postId && !isSending) {
                        // Refresh silently only if someone else updated this thread
                        if (items.none { it.dto.id == delta.commentId } || delta.type == "COMMENT_UPDATED") {
                            loadComments(reset = true)
                        }
                    }
                }
            }
        }
    }

    fun toggleFollow(targetUserId: String, currentlyFollowing: Boolean) {
        if (reelsApi == null || targetUserId == currentUserId) return
        val next = !currentlyFollowing
        items = CommentsUiHelper.applyFollowUpdate(items, targetUserId, next)
        expandedReplies.keys.toList().forEach { rootId ->
            expandedReplies[rootId] = expandedReplies[rootId].orEmpty().map { r ->
                if (r.authorUserId == targetUserId) r.copy(isFollowingAuthor = next) else r
            }
        }
        onFollowChanged(targetUserId, next)
        scope.launch {
            runCatching { reelsApi.toggleFollow(targetUserId) }.onFailure {
                // Revert on failure
                items = CommentsUiHelper.applyFollowUpdate(items, targetUserId, currentlyFollowing)
                onFollowChanged(targetUserId, currentlyFollowing)
                onShowMessage("Couldn't update follow")
            }
        }
    }

    fun toggleLike(target: CommentItemDto) {
        if (commentsApi == null) return
        val nextLiked = !target.isLiked
        val nextCount = (target.likesCount + if (nextLiked) 1 else -1).coerceAtLeast(0L)
        fun updateNode(c: CommentItemDto): CommentItemDto =
            if (c.id == target.id) c.copy(isLiked = nextLiked, likesCount = nextCount) else c

        items = items.map { it.copy(dto = updateNode(it.dto).copy(previewReplies = it.dto.previewReplies.map(::updateNode))) }
        expandedReplies.keys.toList().forEach { rootId ->
            expandedReplies[rootId] = expandedReplies[rootId].orEmpty().map(::updateNode)
        }
        scope.launch {
            runCatching { commentsApi.toggleLike(target.id) }.onSuccess { resp ->
                val body = resp.body()
                if (resp.isSuccessful && body != null) {
                    fun sync(c: CommentItemDto): CommentItemDto =
                        if (c.id == body.commentId) c.copy(isLiked = body.isLiked, likesCount = body.likesCount) else c
                    items = items.map { it.copy(dto = sync(it.dto).copy(previewReplies = it.dto.previewReplies.map(::sync))) }
                    expandedReplies.keys.toList().forEach { rootId ->
                        expandedReplies[rootId] = expandedReplies[rootId].orEmpty().map(::sync)
                    }
                }
            }
        }
    }

    fun sendOrRetryComment(
        retryItem: CommentUiItem? = null
    ) {
        if (commentsApi == null || isSending) return
        val editing = editingTarget
        if (editing != null && retryItem == null) {
            val newText = draftText.trim()
            if (newText.isBlank() && editing.mediaUrl == null) return
            isSending = true
            scope.launch {
                runCatching { commentsApi.editComment(editing.id, EditCommentRequestDto(newText)) }.onSuccess { resp ->
                    val updated = resp.body()
                    if (resp.isSuccessful && updated != null) {
                        fun replace(c: CommentItemDto): CommentItemDto = if (c.id == updated.id) updated else c
                        items = items.map { it.copy(dto = replace(it.dto).copy(previewReplies = it.dto.previewReplies.map(::replace))) }
                        expandedReplies.keys.toList().forEach { rootId ->
                            expandedReplies[rootId] = expandedReplies[rootId].orEmpty().map(::replace)
                        }
                        editingTarget = null
                        draftText = ""
                        onShowMessage("Updated")
                    } else {
                        onShowMessage("Couldn't edit comment")
                    }
                }.onFailure { onShowMessage("No internet connection") }
                isSending = false
            }
            return
        }

        val text = retryItem?.dto?.body ?: draftText.trim()
        val photoUri = retryItem?.localPreviewUri?.let { Uri.parse(it) } ?: attachedPhotoUri
        val klipdrop = if (retryItem != null && retryItem.dto.mediaKind in setOf("STICKER", "GIF", "CLIP")) {
            KlipdropItem(
                id = "retry",
                category = retryItem.dto.mediaKind?.lowercase() ?: "stickers",
                title = "",
                previewUrl = retryItem.dto.mediaPreviewUrl.orEmpty(),
                fullUrl = retryItem.dto.mediaUrl.orEmpty(),
                isTransparent = retryItem.dto.mediaKind == "STICKER"
            )
        } else {
            attachedKlipdrop
        }

        if (text.isBlank() && photoUri == null && klipdrop == null) return

        val parent = if (retryItem != null) null else replyTarget
        val mutationId = retryItem?.clientMutationId ?: UUID.randomUUID().toString()
        val tempId = retryItem?.dto?.id ?: "temp_$mutationId"
        val optimisticDto = retryItem?.dto ?: CommentItemDto(
            id = tempId,
            postId = postId,
            authorUserId = currentUserId,
            authorDisplayName = currentDisplayName.ifBlank { currentUsername },
            authorUsername = currentUsername.ifBlank { "you" },
            authorAvatarUrl = currentAvatarUrl,
            isFollowingAuthor = false,
            isPostOwner = currentUserId == postOwnerUserId,
            isCommentOwner = true,
            parentCommentId = parent?.id,
            rootCommentId = parent?.rootCommentId ?: parent?.id,
            depth = if (parent == null) 0 else (parent.depth + 1).coerceAtMost(2),
            body = text,
            mediaKind = when {
                photoUri != null -> "PHOTO"
                klipdrop != null -> when (klipdrop.category.lowercase()) {
                    "stickers", "sticker" -> "STICKER"
                    "clips", "clip" -> "CLIP"
                    else -> "GIF"
                }
                else -> null
            },
            mediaUrl = klipdrop?.fullUrl,
            mediaPreviewUrl = klipdrop?.previewUrl,
            createdAtEpochMs = System.currentTimeMillis()
        )
        val optimisticItem = CommentUiItem(
            dto = optimisticDto,
            sendStatus = LocalSendStatus.SENDING,
            localPreviewUri = photoUri?.toString(),
            clientMutationId = mutationId
        )

        if (retryItem != null) {
            items = items.map { if (it.dto.id == tempId) optimisticItem else it }
        } else if (parent == null) {
            // Insert after pinned comment if one exists
            val pinnedCount = items.count { it.dto.isPinned }
            items = items.toMutableList().apply { add(pinnedCount.coerceAtMost(size), optimisticItem) }
            draftText = ""
            attachedPhotoUri = null
            attachedKlipdrop = null
        } else {
            val rootId = parent.rootCommentId ?: parent.id
            val existingExpanded = expandedReplies[rootId]
            if (existingExpanded != null) {
                expandedReplies[rootId] = existingExpanded + optimisticDto
            } else {
                items = items.map { item ->
                    if (item.dto.id == rootId) {
                        item.copy(
                            dto = item.dto.copy(
                                repliesCount = item.dto.repliesCount + 1,
                                previewReplies = if (item.dto.previewReplies.isEmpty()) listOf(optimisticDto) else item.dto.previewReplies
                            )
                        )
                    } else item
                }
            }
            draftText = ""
            attachedPhotoUri = null
            attachedKlipdrop = null
            replyTarget = null
        }

        isSending = true
        scope.launch {
            var uploadedKey: String? = null
            var uploadedW: Int? = null
            var uploadedH: Int? = null

            if (photoUri != null) {
                val uploadOutcome = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(photoUri)?.use { it.readBytes() }
                            ?: error("Cannot read image")
                        val mime = context.contentResolver.getType(photoUri) ?: "image/jpeg"
                        val part = MultipartBody.Part.createFormData(
                            "photo",
                            "comment.jpg",
                            bytes.toRequestBody(mime.toMediaTypeOrNull())
                        )
                        commentsApi.uploadCommentPhoto(postId, part)
                    }
                }.getOrNull()
                val uploadBody = uploadOutcome?.body()
                if (uploadOutcome?.isSuccessful == true && uploadBody != null) {
                    uploadedKey = uploadBody.storageKey
                    uploadedW = uploadBody.width
                    uploadedH = uploadBody.height
                } else {
                    items = items.map { if (it.dto.id == tempId) it.copy(sendStatus = LocalSendStatus.FAILED) else it }
                    onShowMessage("Photo upload failed")
                    isSending = false
                    return@launch
                }
            }

            val req = CreateCommentRequestDto(
                parentCommentId = optimisticDto.parentCommentId,
                body = text,
                mediaKind = optimisticDto.mediaKind,
                mediaStorageKey = uploadedKey,
                mediaExternalUrl = klipdrop?.fullUrl,
                mediaPreviewUrl = klipdrop?.previewUrl,
                mediaWidth = uploadedW,
                mediaHeight = uploadedH,
                clientMutationId = mutationId
            )

            runCatching { commentsApi.createComment(postId, req) }.onSuccess { resp ->
                val body = resp.body()
                if (resp.isSuccessful && body != null) {
                    val saved = body.comment
                    totalCount = body.totalCommentsCount
                    onCommentsCountChanged(body.totalCommentsCount)
                    val rootId = saved.rootCommentId
                    if (rootId == null) {
                        items = items.map {
                            if (it.dto.id == tempId) CommentUiItem(dto = saved, sendStatus = LocalSendStatus.SENT)
                            else it
                        }
                    } else {
                        val existingExpanded = expandedReplies[rootId]
                        if (existingExpanded != null) {
                            expandedReplies[rootId] = existingExpanded.map { if (it.id == tempId) saved else it }
                        } else {
                            items = items.map { item ->
                                if (item.dto.id == rootId) {
                                    val updatedPreview = item.dto.previewReplies.map { if (it.id == tempId) saved else it }
                                    item.copy(dto = item.dto.copy(previewReplies = updatedPreview))
                                } else item
                            }
                        }
                    }
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    celebrationBurst = body.wasFirstComment
                    celebrationTrigger = System.currentTimeMillis()
                } else {
                    items = items.map { if (it.dto.id == tempId) it.copy(sendStatus = LocalSendStatus.FAILED) else it }
                    onShowMessage(if (resp.code() == 429) "Please wait before commenting again" else "Failed to send")
                }
            }.onFailure {
                items = items.map { if (it.dto.id == tempId) it.copy(sendStatus = LocalSendStatus.FAILED) else it }
                onShowMessage("No internet connection")
            }
            isSending = false
        }
    }

    fun executePin(target: CommentItemDto, pin: Boolean, replaceExisting: Boolean) {
        if (commentsApi == null) return
        scope.launch {
            runCatching {
                commentsApi.pinComment(postId, target.id, PinCommentRequestDto(pinned = pin, replaceExisting = replaceExisting))
            }.onSuccess { resp ->
                if (resp.isSuccessful) {
                    items = CommentsUiHelper.applyPinSwap(items, target.id, pin)
                    onShowMessage(if (pin) "Pinned" else "Unpinned")
                } else if (resp.code() == 409) {
                    val conflictJson = resp.errorBody()?.string().orEmpty()
                    val parsed = runCatching { pinConflictAdapter.fromJson(conflictJson) }.getOrNull()
                    if (parsed != null) {
                        pinConflictPair = target to parsed
                    }
                } else {
                    onShowMessage("Unable to update pin")
                }
            }.onFailure { onShowMessage("No internet connection") }
        }
    }

    fun executeDelete(target: CommentItemDto) {
        if (commentsApi == null) return
        scope.launch {
            runCatching { commentsApi.deleteComment(target.id) }.onSuccess { resp ->
                val body = resp.body()
                if (resp.isSuccessful && body != null) {
                    items = CommentsUiHelper.removeCommentCascade(items, target.id)
                    expandedReplies.keys.toList().forEach { rootId ->
                        expandedReplies[rootId] = expandedReplies[rootId].orEmpty()
                            .filterNot { it.id == target.id || it.parentCommentId == target.id }
                    }
                    totalCount = body.totalCommentsCount
                    onCommentsCountChanged(body.totalCommentsCount)
                    onShowMessage("Deleted")
                } else {
                    onShowMessage("Unable to delete")
                }
            }.onFailure { onShowMessage("No internet connection") }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(sheetBg)
            .drawBehind {
                // Subtle crimson top border arc matching the uploaded reference frame
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, TelefamRed.copy(alpha = 0.85f), Color.Transparent)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 3f
                )
            }
            .testTag("comments_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Header matching reference: Back (<), Chat icon + "Comments" + count/sort dropdown, Close (crimson X)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("comments_back_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(circleBtnBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LucideIcons.ChevronLeft, contentDescription = "Back", tint = inkPrimary, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    LucideIcons.MessageCircleMore,
                    contentDescription = null,
                    tint = inkPrimary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clickable { showSortMenu = true }
                        .testTag("comments_sort_button")
                ) {
                    Text(
                        text = "Comments",
                        color = inkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${ReelsCachePolicy.formatCompactCount(totalCount)} comments",
                            color = inkMuted,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.width(3.dp))
                        Icon(
                            LucideIcons.ChevronDown,
                            contentDescription = "Sort",
                            tint = TelefamRed,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        listOf("TOP" to "Top", "NEWEST" to "Newest", "MOST_REPLIES" to "Most replies").forEach { (key, label) ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        label,
                                        color = if (sortMode == key) TelefamRed else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (sortMode == key) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    showSortMenu = false
                                    if (sortMode != key) sortMode = key
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("comments_close_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(circleBtnBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(LucideIcons.X, contentDescription = "Close", tint = TelefamRed, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Content body: Skeleton | Error | Empty | Threaded LazyColumn
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    isLoading -> CommentsSkeletonList(isDark = isDark)
                    loadError != null -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(LucideIcons.WifiOff, contentDescription = null, tint = inkMuted, modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(loadError.orEmpty(), color = inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = { loadComments(reset = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("comments_retry_button")
                            ) {
                                Text("Retry", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    items.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(LucideIcons.MessageCircleMore, contentDescription = null, tint = TelefamRed.copy(alpha = 0.85f), modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(12.dp))
                            Text("Be the first to comment", color = inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(items, key = { _, it -> it.dto.id }) { _, uiItem ->
                                val root = uiItem.dto
                                val repliesList = expandedReplies[root.id] ?: root.previewReplies
                                val showMorePill = if (expandedReplies.containsKey(root.id)) {
                                    expandedHasMore[root.id] == true
                                } else {
                                    root.hasMoreReplies && root.remainingRepliesCount > 0L
                                }
                                val pillLabel = if (expandedReplies.containsKey(root.id)) {
                                    "View more replies"
                                } else {
                                    val cnt = root.remainingRepliesCount
                                    if (cnt == 1L) "View 1 more reply" else "View $cnt more replies"
                                }

                                CommentThreadBlock(
                                    rootUiItem = uiItem,
                                    replies = repliesList,
                                    showMorePill = showMorePill,
                                    pillLabel = pillLabel,
                                    isLoadingReplies = loadingReplyRoots[root.id] == true,
                                    currentUserId = currentUserId,
                                    inkPrimary = inkPrimary,
                                    inkMuted = inkMuted,
                                    isDark = isDark,
                                    animatedImageLoader = animatedImageLoader,
                                    expandedLongBodies = expandedLongBodies,
                                    onToggleLongBody = { id -> expandedLongBodies[id] = !(expandedLongBodies[id] ?: false) },
                                    onFollowClick = { uid, following -> toggleFollow(uid, following) },
                                    onProfileClick = { uid, name, uname -> onOpenProfile(uid, name, uname) },
                                    onLikeClick = { toggleLike(it) },
                                    onReplyClick = {
                                        editingTarget = null
                                        replyTarget = it
                                    },
                                    onMoreClick = { menuComment = it },
                                    onRetrySend = { sendOrRetryComment(retryItem = uiItem) },
                                    onExpandReplies = {
                                        loadMoreReplies(root.id, initial = !expandedReplies.containsKey(root.id))
                                    }
                                )
                            }
                            if (isLoadingMore) {
                                item {
                                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = TelefamRed, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Composer matching reference with subtle crimson hairline border
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawLine(
                            brush = Brush.horizontalGradient(
                                listOf(TelefamRed.copy(alpha = 0.25f), TelefamRed.copy(alpha = 0.9f), TelefamRed.copy(alpha = 0.25f))
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = 2.5f
                        )
                    }
                    .background(sheetBg)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // Active Reply / Edit context chip
                AnimatedVisibility(visible = replyTarget != null || editingTarget != null, enter = fadeIn(), exit = fadeOut()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (editingTarget != null) "Editing comment" else "Replying to @${replyTarget?.authorUsername.orEmpty()}",
                            color = inkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    replyTarget = null
                                    if (editingTarget != null) {
                                        editingTarget = null
                                        draftText = ""
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LucideIcons.X, contentDescription = "Cancel", tint = inkMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Frameless attachment preview above composer
                if (attachedPhotoUri != null || attachedKlipdrop != null) {
                    Box(modifier = Modifier.padding(bottom = 8.dp)) {
                        val previewModel: Any? = attachedPhotoUri ?: attachedKlipdrop?.previewUrl
                        AsyncImage(
                            model = previewModel,
                            imageLoader = animatedImageLoader,
                            contentDescription = "Attachment",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 8.dp, y = (-8).dp)
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    attachedPhotoUri = null
                                    attachedKlipdrop = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(TelefamRed),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(LucideIcons.X, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }

                if (!allowComments && currentUserId != postOwnerUserId) {
                    Text(
                        text = "Comments are turned off",
                        color = inkMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 10.dp).align(Alignment.CenterHorizontally)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Photo Picker button (zero-permission)
                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("comments_photo_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(circleBtnBg)
                                    .border(0.8.dp, TelefamRed.copy(alpha = 0.45f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(LucideIcons.ImageIcon, contentDescription = "Photo", tint = inkPrimary, modifier = Modifier.size(19.dp))
                            }
                        }

                        // Stickers / GIFs / Clips sheet button
                        if (klipdropRepository != null) {
                            IconButton(
                                onClick = { showKlipdropSheet = true },
                                modifier = Modifier.testTag("comments_sticker_button")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(circleBtnBg)
                                        .border(0.8.dp, TelefamRed.copy(alpha = 0.45f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(LucideIcons.Smile, contentDescription = "Stickers", tint = inkPrimary, modifier = Modifier.size(19.dp))
                                }
                            }
                        }

                        // Pill input matching "Add a comment..."
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp, max = 110.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(inputBg)
                                .border(0.8.dp, if (isDark) Color(0xFF2B2B30) else Color(0xFFD1D5DB), RoundedCornerShape(24.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (draftText.isEmpty()) {
                                Text("Add a comment...", color = inkMuted, fontSize = 14.sp)
                            }
                            BasicTextField(
                                value = draftText,
                                onValueChange = { if (it.length <= 2000) draftText = it },
                                textStyle = TextStyle(color = inkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(TelefamRed),
                                modifier = Modifier.fillMaxWidth().testTag("comments_input")
                            )
                        }

                        // Circular crimson Send button
                        val canSend = draftText.isNotBlank() || attachedPhotoUri != null || attachedKlipdrop != null
                        IconButton(
                            onClick = { sendOrRetryComment() },
                            enabled = canSend && !isSending,
                            modifier = Modifier.testTag("comments_send_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(if (canSend) TelefamRed else TelefamRed.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSending) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(LucideIcons.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Celebration overlay (pulse normally, burst on first comment)
        CommentsCelebrationOverlay(
            triggerId = celebrationTrigger,
            isFirstCommentBurst = celebrationBurst,
            onFinished = { celebrationTrigger = 0L }
        )
    }

    // Sticker / GIF / Clips searchable picker sheet (reusing KlipdropPickerSheet)
    if (showKlipdropSheet && klipdropRepository != null) {
        KlipdropPickerSheet(
            repository = klipdropRepository,
            onSelect = { item ->
                attachedKlipdrop = item
                attachedPhotoUri = null
                showKlipdropSheet = false
            },
            onDismiss = { showKlipdropSheet = false }
        )
    }

    // 3-dots contextual menu
    menuComment?.let { target ->
        CommentActionsSheet(
            comment = target,
            canPinAsPostOwner = currentUserId == postOwnerUserId,
            onCopy = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("comment", target.body))
                onShowMessage("Copied")
            },
            onReport = { reportComment = target },
            onEdit = {
                replyTarget = null
                editingTarget = target
                draftText = target.body
            },
            onDelete = { deleteComment = target },
            onTogglePin = { executePin(target, pin = !target.isPinned, replaceExisting = false) },
            onDismiss = { menuComment = null }
        )
    }

    reportComment?.let { target ->
        CommentReportSheet(
            onSubmit = { reason, details ->
                reportComment = null
                if (commentsApi != null) {
                    scope.launch {
                        runCatching { commentsApi.reportComment(target.id, ReportCommentRequestDto(reason, details)) }
                            .onSuccess { onShowMessage("Reported") }
                            .onFailure { onShowMessage("Couldn't submit report") }
                    }
                }
            },
            onDismiss = { reportComment = null }
        )
    }

    deleteComment?.let { target ->
        CommentDeleteConfirmDialog(
            hasReplies = target.repliesCount > 0L || target.previewReplies.isNotEmpty(),
            onConfirm = {
                deleteComment = null
                executeDelete(target)
            },
            onDismiss = { deleteComment = null }
        )
    }

    pinConflictPair?.let { (target, conflict) ->
        CommentPinReplaceDialog(
            conflict = conflict,
            onConfirmReplace = {
                pinConflictPair = null
                executePin(target, pin = true, replaceExisting = true)
            },
            onDismiss = { pinConflictPair = null }
        )
    }
}

@Composable
private fun CommentThreadBlock(
    rootUiItem: CommentUiItem,
    replies: List<CommentItemDto>,
    showMorePill: Boolean,
    pillLabel: String,
    isLoadingReplies: Boolean,
    currentUserId: String,
    inkPrimary: Color,
    inkMuted: Color,
    isDark: Boolean,
    animatedImageLoader: coil.ImageLoader,
    expandedLongBodies: Map<String, Boolean>,
    onToggleLongBody: (String) -> Unit,
    onFollowClick: (String, Boolean) -> Unit,
    onProfileClick: (String, String, String) -> Unit,
    onLikeClick: (CommentItemDto) -> Unit,
    onReplyClick: (CommentItemDto) -> Unit,
    onMoreClick: (CommentItemDto) -> Unit,
    onRetrySend: () -> Unit,
    onExpandReplies: () -> Unit
) {
    val root = rootUiItem.dto
    val hasThreadBranch = replies.isNotEmpty() || showMorePill

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            // Avatar + vertical crimson thread guide anchor
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CommentAvatarWithFollowBadge(
                    avatarUrl = root.authorAvatarUrl,
                    fallbackInitial = root.authorUsername.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    size = 42.dp,
                    showFollowPlus = root.authorUserId != currentUserId && !root.isFollowingAuthor,
                    isDark = isDark,
                    onAvatarClick = { onProfileClick(root.authorUserId, root.authorDisplayName, root.authorUsername) },
                    onFollowClick = { onFollowClick(root.authorUserId, root.isFollowingAuthor) }
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                CommentContentColumn(
                    comment = root,
                    sendStatus = rootUiItem.sendStatus,
                    localPreviewUri = rootUiItem.localPreviewUri,
                    inkPrimary = inkPrimary,
                    inkMuted = inkMuted,
                    animatedImageLoader = animatedImageLoader,
                    isExpanded = expandedLongBodies[root.id] == true,
                    onToggleExpand = { onToggleLongBody(root.id) },
                    onProfileClick = { onProfileClick(root.authorUserId, root.authorDisplayName, root.authorUsername) },
                    onLikeClick = { onLikeClick(root) },
                    onReplyClick = { onReplyClick(root) },
                    onMoreClick = { onMoreClick(root) },
                    onRetrySend = onRetrySend
                )
            }
        }

        // Threaded replies with curved crimson L-connectors matching reference screenshot
        if (hasThreadBranch) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val strokeW = 1.6.dp.toPx()
                            val endY = size.height - 18.dp.toPx()
                            if (endY > 0f) {
                                drawLine(
                                    color = TelefamRed.copy(alpha = 0.85f),
                                    start = Offset(0f, 0f),
                                    end = Offset(0f, endY),
                                    strokeWidth = strokeW,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                ) {
                    replies.forEach { reply ->
                        val extraIndent = if (reply.depth >= 2) 22.dp else 0.dp
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Curved crimson branch into child avatar
                            Canvas(
                                modifier = Modifier
                                    .width(20.dp + extraIndent)
                                    .height(22.dp)
                            ) {
                                val path = Path().apply {
                                    moveTo(0f, 0f)
                                    quadraticTo(0f, size.height, 14.dp.toPx(), size.height)
                                    lineTo(size.width, size.height)
                                }
                                drawPath(
                                    path = path,
                                    color = TelefamRed.copy(alpha = 0.85f),
                                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            CommentAvatarWithFollowBadge(
                                avatarUrl = reply.authorAvatarUrl,
                                fallbackInitial = reply.authorUsername.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                size = 34.dp,
                                showFollowPlus = reply.authorUserId != currentUserId && !reply.isFollowingAuthor,
                                isDark = isDark,
                                onAvatarClick = { onProfileClick(reply.authorUserId, reply.authorDisplayName, reply.authorUsername) },
                                onFollowClick = { onFollowClick(reply.authorUserId, reply.isFollowingAuthor) }
                            )
                            Spacer(Modifier.width(10.dp))
                            CommentContentColumn(
                                comment = reply,
                                sendStatus = LocalSendStatus.SENT,
                                localPreviewUri = null,
                                inkPrimary = inkPrimary,
                                inkMuted = inkMuted,
                                animatedImageLoader = animatedImageLoader,
                                isExpanded = expandedLongBodies[reply.id] == true,
                                onToggleExpand = { onToggleLongBody(reply.id) },
                                onProfileClick = { onProfileClick(reply.authorUserId, reply.authorDisplayName, reply.authorUsername) },
                                onLikeClick = { onLikeClick(reply) },
                                onReplyClick = { onReplyClick(reply) },
                                onMoreClick = { onMoreClick(reply) },
                                onRetrySend = {},
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Crimson-outlined "View X more replies ▾" pill
                    if (showMorePill) {
                        Row(
                            modifier = Modifier
                                .padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Canvas(modifier = Modifier.width(24.dp).height(18.dp)) {
                                val path = Path().apply {
                                    moveTo(0f, 0f)
                                    quadraticTo(0f, size.height, 14.dp.toPx(), size.height)
                                    lineTo(size.width, size.height)
                                }
                                drawPath(
                                    path = path,
                                    color = TelefamRed.copy(alpha = 0.85f),
                                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, TelefamRed.copy(alpha = 0.8f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable(enabled = !isLoadingReplies, onClick = onExpandReplies)
                                    .testTag("comment_view_more_replies_${root.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isLoadingReplies) {
                                        CircularProgressIndicator(color = TelefamRed, strokeWidth = 1.8.dp, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(pillLabel, color = TelefamRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.width(4.dp))
                                    Icon(LucideIcons.ChevronDown, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentAvatarWithFollowBadge(
    avatarUrl: String?,
    fallbackInitial: String,
    size: Dp,
    showFollowPlus: Boolean,
    isDark: Boolean,
    onAvatarClick: () -> Unit,
    onFollowClick: () -> Unit
) {
    Box(modifier = Modifier.size(size + 6.dp)) {
        Box(
            modifier = Modifier
                .size(size)
                .align(Alignment.TopStart)
                .clip(CircleShape)
                .background(if (isDark) Color(0xFF1F2937) else Color(0xFFE5E7EB))
                .clickable(onClick = onAvatarClick),
            contentAlignment = Alignment.Center
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = "Avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(fallbackInitial, color = if (isDark) Color.White else Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        if (showFollowPlus) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onFollowClick)
                    .testTag("comment_follow_plus"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(TelefamRed)
                        .border(1.5.dp, if (isDark) Color.Black else Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LucideIcons.Plus, contentDescription = "Follow", tint = Color.White, modifier = Modifier.size(11.dp))
                }
            }
        }
    }
}

@Composable
private fun CommentContentColumn(
    comment: CommentItemDto,
    sendStatus: LocalSendStatus,
    localPreviewUri: String?,
    inkPrimary: Color,
    inkMuted: Color,
    animatedImageLoader: coil.ImageLoader,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onProfileClick: () -> Unit,
    onLikeClick: () -> Unit,
    onReplyClick: () -> Unit,
    onMoreClick: () -> Unit,
    onRetrySend: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        if (comment.isPinned) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp)) {
                Icon(LucideIcons.Pin, contentDescription = "Pinned", tint = TelefamRed, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text("Pinned", color = TelefamRed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Username + verified check + relative age
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = comment.authorUsername.ifBlank { comment.authorDisplayName },
                color = inkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onProfileClick)
            )
            if (comment.authorIsVerified) {
                Spacer(Modifier.width(4.dp))
                Icon(LucideIcons.BadgeCheck, contentDescription = "Verified", tint = TelefamRed, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(7.dp))
            Text(
                text = when (sendStatus) {
                    LocalSendStatus.SENDING -> "Sending…"
                    LocalSendStatus.FAILED -> "Failed"
                    LocalSendStatus.SENT -> CommentsUiHelper.formatRelativeTime(comment.createdAtEpochMs)
                },
                color = if (sendStatus == LocalSendStatus.FAILED) TelefamRed else inkMuted,
                fontSize = 12.sp
            )
            if (comment.isEdited && sendStatus == LocalSendStatus.SENT) {
                Spacer(Modifier.width(5.dp))
                Text("Edited", color = inkMuted, fontSize = 11.sp)
            }
        }

        // Body text with inline Read more / Read less
        if (comment.body.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            val isLong = CommentsUiHelper.isLongComment(comment.body)
            Text(
                text = comment.body,
                color = inkPrimary,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                maxLines = if (isLong && !isExpanded) 4 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis
            )
            if (isLong) {
                Text(
                    text = if (isExpanded) "Read less" else "Read more",
                    color = inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable(onClick = onToggleExpand)
                )
            }
        }

        // Frameless media / sticker / GIF / clip (NO border, NO card background!)
        val mediaModel: Any? = localPreviewUri?.let { Uri.parse(it) } ?: comment.mediaUrl ?: comment.mediaPreviewUrl
        if (mediaModel != null) {
            Spacer(Modifier.height(6.dp))
            AsyncImage(
                model = mediaModel,
                imageLoader = animatedImageLoader,
                contentDescription = comment.mediaKind ?: "Sticker",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .heightIn(max = 128.dp)
                    .width(128.dp)
            )
        }

        // Action row: Heart + count, Reply, optional Retry / Sent check, and right-aligned 3-dots
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (sendStatus == LocalSendStatus.FAILED) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onRetrySend)
                        .testTag("comment_retry_send"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(LucideIcons.AlertCircle, contentDescription = "Retry", tint = TelefamRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Retry", color = TelefamRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onLikeClick)
                        .testTag("comment_like_${comment.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (comment.isLiked) LucideIcons.HeartFilled else LucideIcons.HeartOutline,
                        contentDescription = "Like",
                        tint = if (comment.isLiked) TelefamRed else inkMuted,
                        modifier = Modifier.size(17.dp)
                    )
                    if (comment.likesCount > 0L) {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = ReelsCachePolicy.formatCompactCount(comment.likesCount),
                            color = inkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onReplyClick)
                        .testTag("comment_reply_${comment.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Reply", color = inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                if (sendStatus == LocalSendStatus.SENDING) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(color = inkMuted, strokeWidth = 1.5.dp, modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            if (sendStatus == LocalSendStatus.SENT) {
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier.testTag("comment_more_${comment.id}")
                ) {
                    Icon(
                        LucideIcons.MoreHorizontal,
                        contentDescription = "More",
                        tint = inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
