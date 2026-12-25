package com.telefam.forrum.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.telefam.forrum.data.chat.ChatConversationEntity
import com.telefam.forrum.data.chat.ChatMessageEntity
import com.telefam.forrum.data.chat.ChatPrivacyUiHelpers
import com.telefam.forrum.data.chat.KlipdropItem
import com.telefam.forrum.data.chat.KlipdropRepository
import com.telefam.forrum.data.chat.MessageContentKind
import com.telefam.forrum.data.chat.MessageTickState
import com.telefam.forrum.data.chat.SafetyNumberInfo
import com.telefam.forrum.data.chat.VoiceAudioController
import com.telefam.forrum.ui.components.ChatBackgroundLayer
import com.telefam.forrum.ui.components.ChatMediaHistorySheet
import com.telefam.forrum.ui.components.DisappearingMessagesDialog
import com.telefam.forrum.ui.components.KlipdropPickerSheet
import com.telefam.forrum.ui.components.SafetyNumberDialog
import com.telefam.forrum.ui.components.rememberAnimatedImageLoader
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.ChatThemeColors
import com.telefam.forrum.ui.theme.ChatThemeId
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatRoomScreen(
    conversation: ChatConversationEntity,
    messages: List<ChatMessageEntity>,
    isPeerTyping: Boolean,
    chatTheme: ChatThemeId = ChatThemeId.CLASSIC,
    klipdrop: KlipdropRepository,
    voiceController: VoiceAudioController,
    onBack: () -> Unit,
    onOpenPeerProfile: () -> Unit,
    onSendText: (String, ChatMessageEntity?) -> Unit,
    onSendKlipdrop: (KlipdropItem, ChatMessageEntity?) -> Unit,
    onSendVoice: (File, Long, Boolean) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onLoadOlder: () -> Unit,
    onToggleMute: (Boolean) -> Unit,
    onSetDisappearingTtl: (Int) -> Unit,
    onToggleBlock: (Boolean) -> Unit,
    onOpenReport: () -> Unit,
    onFetchSafetyNumber: suspend () -> SafetyNumberInfo,
    onConsumeViewOnce: (ChatMessageEntity) -> Unit,
    onRetryMessage: (ChatMessageEntity) -> Unit = {},
    onFeedback: (String) -> Unit = {},
    onComingSoon: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val themeColors = remember(chatTheme, isDark) { chatTheme.colors(isDark) }
    val imageLoader = rememberAnimatedImageLoader()

    // Enforce screenshot & screen-recording restriction dynamically based on effective chat privacy
    DisposableEffect(conversation.canScreenshot) {
        val window = (view.context as? Activity)?.window
        if (!conversation.canScreenshot) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceController.stopPlayback()
            voiceController.stopRecording(discard = true)
        }
    }

    BackHandler(onBack = onBack)

    var draftText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showKlipdrop by remember { mutableStateOf(false) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var showDisappearingDialog by remember { mutableStateOf(false) }
    var safetyInfo by remember { mutableStateOf<SafetyNumberInfo?>(null) }
    var greetingSticker by remember { mutableStateOf<KlipdropItem?>(null) }

    // Voice note composer state
    var isRecording by remember { mutableStateOf(false) }
    var pendingVoice by remember { mutableStateOf<Pair<File, Long>?>(null) }
    var voiceViewOnce by remember { mutableStateOf(false) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }

    var viewportHeightPx by remember { mutableFloatStateOf(1800f) }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            voiceController.startRecording(conversation.ownerUserId).onSuccess { isRecording = true }
        }
    }

    LaunchedEffect(Unit) {
        greetingSticker = klipdrop.getGreetingSticker()
    }

    val listState = rememberLazyListState()
    val showScrollDown by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex < (messages.size - 3).coerceAtLeast(0)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    // Root Box keeps ChatBackgroundLayer stationary outside IME padding!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { viewportHeightPx = it.size.height.toFloat().coerceAtLeast(1f) }
    ) {
        ChatBackgroundLayer(
            modifier = Modifier.fillMaxSize(),
            chatTheme = chatTheme
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Floating capsule top bar (centered on tablets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.90f else 0.94f),
                    contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 2.dp
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_room_back_button")) {
                        Icon(LucideIcons.ChevronLeft, contentDescription = "Back", tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.90f else 0.94f),
                    contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenPeerProfile)
                        .testTag("chat_room_peer_capsule")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(36.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!conversation.isBlocked && !conversation.peerAvatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = conversation.peerAvatarUrl,
                                        contentDescription = conversation.effectiveDisplayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = conversation.effectiveDisplayName.take(1).uppercase(),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        ),
                                        color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            if (!conversation.isBlocked && conversation.showOnline && conversation.peerOnline) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = conversation.effectiveDisplayName,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.1).sp
                                ),
                                color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            val showTypingNow = conversation.showTyping && isPeerTyping
                            val showOnlineNow = conversation.showOnline && conversation.peerOnline
                            val status = when {
                                conversation.isBlocked -> ""
                                showTypingNow -> "typing…"
                                showOnlineNow -> "online"
                                conversation.showLastSeen && conversation.peerLastActiveAtEpochMs > 0L ->
                                    "last seen ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(conversation.peerLastActiveAtEpochMs))}"
                                else -> ""
                            }
                            if (status.isNotEmpty()) {
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (showTypingNow || showOnlineNow) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.90f else 0.94f),
                    contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 2.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onComingSoon) {
                            Icon(LucideIcons.Phone, contentDescription = "Call", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(19.dp))
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.testTag("chat_room_menu_button")) {
                                Icon(LucideIcons.MoreVertical, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(text = { Text("Media, Links, Docs") }, leadingIcon = { Icon(LucideIcons.FolderOpen, null, Modifier.size(18.dp)) }, onClick = { menuExpanded = false; showMediaSheet = true })
                                DropdownMenuItem(text = { Text("Verify E2EE") }, leadingIcon = { Icon(LucideIcons.ShieldCheckOutline, null, Modifier.size(18.dp)) }, onClick = { menuExpanded = false; scope.launch { safetyInfo = onFetchSafetyNumber() } })
                                DropdownMenuItem(text = { Text(if (conversation.isMuted) "Unmute" else "Mute") }, leadingIcon = { Icon(if (conversation.isMuted) LucideIcons.Bell else LucideIcons.BellOff, null, Modifier.size(18.dp)) }, onClick = { menuExpanded = false; onToggleMute(!conversation.isMuted) })
                                DropdownMenuItem(text = { Text("Disappearing messages") }, leadingIcon = { Icon(LucideIcons.Timer, null, Modifier.size(18.dp)) }, onClick = { menuExpanded = false; showDisappearingDialog = true })
                                DropdownMenuItem(text = { Text("Report") }, leadingIcon = { Icon(LucideIcons.Flag, null, Modifier.size(18.dp)) }, onClick = { menuExpanded = false; onOpenReport() })
                                DropdownMenuItem(text = { Text(if (conversation.isBlockedByViewer) "Unblock" else "Block", color = TelefamRed) }, leadingIcon = { Icon(LucideIcons.Ban, null, Modifier.size(18.dp), tint = TelefamRed) }, onClick = { menuExpanded = false; onToggleBlock(!conversation.isBlockedByViewer) })
                            }
                        }
                    }
                }
            }

            // Messages or empty greeting sticker card
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.84f else 0.90f),
                            contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.widthIn(max = 260.dp).padding(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "No messages here yet...",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                                    color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Send a message or tap the greeting below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                greetingSticker?.let { sticker ->
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(sticker.previewUrl).crossfade(true).build(),
                                        imageLoader = imageLoader,
                                        contentDescription = "Greeting sticker",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(120.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onSendKlipdrop(sticker, null) }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                            .align(Alignment.Center)
                    ) {
                        val bubbleMaxWidth = if (maxWidth >= 600.dp) 340.dp else 285.dp
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(messages, key = { it.clientMessageId }) { msg ->
                                ChatMessageBubble(
                                    msg = msg,
                                    conversation = conversation,
                                    viewportHeightPx = viewportHeightPx,
                                    themeColors = themeColors,
                                    bubbleMaxWidth = bubbleMaxWidth,
                                    imageLoader = imageLoader,
                                    isPlaying = playingMessageId == msg.clientMessageId,
                                    onTogglePlay = {
                                        val path = msg.localMediaPath ?: return@ChatMessageBubble
                                        voiceController.togglePlayback(
                                            messageId = msg.clientMessageId,
                                            file = File(path),
                                            onCompleted = {
                                                if (msg.isViewOnce && !msg.isOutgoing && !msg.viewOnceConsumed) {
                                                    onConsumeViewOnce(msg)
                                                }
                                            },
                                            onStateChanged = { playingMessageId = it }
                                        )
                                    },
                                    onReply = { replyTarget = msg },
                                    onCopy = {
                                        if (conversation.canCopyMessage && msg.bodyText.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(msg.bodyText))
                                            onFeedback("Copied")
                                        }
                                    },
                                    onShare = {
                                        if (conversation.canShareChats && !msg.isViewOnce) {
                                            val shareContent = msg.bodyText.ifBlank { msg.mediaUrl.orEmpty() }
                                            if (shareContent.isNotBlank()) {
                                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, shareContent)
                                                }
                                                runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share")) }
                                            }
                                        }
                                    },
                                    onSaveMedia = {
                                        if (conversation.canSaveMedia && !msg.isViewOnce) {
                                            scope.launch {
                                                val saved = saveChatMediaToDownloads(context, msg)
                                                onFeedback(if (saved) "Saved" else "Save failed")
                                            }
                                        }
                                    },
                                    onRetry = { onRetryMessage(msg) }
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollDown,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                            shadowElevation = 3.dp
                        ) {
                            IconButton(onClick = { scope.launch { listState.animateScrollToItem(messages.lastIndex) } }) {
                                Icon(
                                    LucideIcons.ChevronDown,
                                    contentDescription = "Scroll to bottom",
                                    tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Reply quote bar
            AnimatedVisibility(visible = replyTarget != null) {
                replyTarget?.let { rt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp)
                            .align(Alignment.CenterHorizontally)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(LucideIcons.Reply, contentDescription = null, tint = themeColors.accent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = rt.bodyText.ifBlank { rt.contentKind.uppercase() },
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(onClick = { replyTarget = null }) {
                            Icon(
                                LucideIcons.X,
                                contentDescription = "Cancel reply",
                                tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Bottom composer OR Unblock bar when blocked
            if (conversation.isBlockedByViewer) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Button(
                        onClick = { onToggleBlock(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("chat_unblock_button")
                    ) {
                        Text("Unblock", fontWeight = FontWeight.Bold)
                    }
                }
            } else if (pendingVoice != null) {
                val (file, durMs) = pendingVoice!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { voiceController.shredFile(file.absolutePath); pendingVoice = null; voiceViewOnce = false }) {
                                Icon(LucideIcons.Trash2, contentDescription = "Discard voice", tint = TelefamRed, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "${(durMs / 1000L).coerceAtLeast(1)}s",
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { voiceViewOnce = !voiceViewOnce },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(if (voiceViewOnce) TelefamRed else Color.Transparent)
                                        .border(1.5.dp, if (voiceViewOnce) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("1", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (voiceViewOnce) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = themeColors.accent,
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(onClick = {
                            onSendVoice(file, durMs, voiceViewOnce)
                            pendingVoice = null
                            voiceViewOnce = false
                        }) {
                            Icon(LucideIcons.PaperPlaneFilled, contentDescription = "Send voice", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.92f else 0.96f),
                        contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 2.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { showKlipdrop = true }, modifier = Modifier.testTag("chat_gif_button")) {
                                Text("GIF", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                                if (draftText.isEmpty()) {
                                    Text(if (isRecording) "Recording…" else "Message", color = if (isRecording) themeColors.accent else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                                }
                                BasicTextField(
                                    value = draftText,
                                    onValueChange = {
                                        draftText = it
                                        if (conversation.showTyping) {
                                            onTypingChanged(it.isNotBlank())
                                        }
                                    },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(themeColors.accent),
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth().testTag("chat_message_input")
                                )
                            }
                            // Gift and Attachment auto-collapse while typing!
                            if (draftText.isEmpty() && !isRecording) {
                                IconButton(onClick = onComingSoon) {
                                    Icon(LucideIcons.Gift, contentDescription = "Gift", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = onComingSoon) {
                                    Icon(LucideIcons.Paperclip, contentDescription = "Attach", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }

                    // Mic (hold to record) morphing to Send when text is present
                    if (draftText.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = themeColors.accent,
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val txt = draftText.trim()
                                    if (txt.isNotEmpty()) {
                                        onSendText(txt, replyTarget)
                                        draftText = ""
                                        replyTarget = null
                                        if (conversation.showTyping) onTypingChanged(false)
                                    }
                                },
                                modifier = Modifier.testTag("chat_send_button")
                            ) {
                                Icon(LucideIcons.PaperPlaneFilled, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (isRecording) TelefamRed else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                return@detectTapGestures
                                            }
                                            voiceController.startRecording(conversation.ownerUserId).onSuccess { isRecording = true }
                                            tryAwaitRelease()
                                            val recorded = voiceController.stopRecording(discard = false)
                                            isRecording = false
                                            if (recorded != null) pendingVoice = recorded
                                        }
                                    )
                                }
                                .testTag("chat_mic_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isRecording) LucideIcons.Square else LucideIcons.Mic,
                                contentDescription = "Hold to record voice",
                                tint = if (isRecording) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showKlipdrop) {
        KlipdropPickerSheet(
            repository = klipdrop,
            onSelect = { item ->
                showKlipdrop = false
                onSendKlipdrop(item, replyTarget)
                replyTarget = null
            },
            onDismiss = { showKlipdrop = false }
        )
    }

    if (showMediaSheet) {
        ChatMediaHistorySheet(messages = messages, onDismiss = { showMediaSheet = false })
    }

    if (showDisappearingDialog) {
        DisappearingMessagesDialog(
            currentTtlSec = conversation.disappearingTtlSec,
            onSelect = onSetDisappearingTtl,
            onDismiss = { showDisappearingDialog = false }
        )
    }

    safetyInfo?.let { info ->
        SafetyNumberDialog(info = info, onDismiss = { safetyInfo = null })
    }
}

@Composable
private fun ChatMessageBubble(
    msg: ChatMessageEntity,
    conversation: ChatConversationEntity,
    viewportHeightPx: Float,
    themeColors: ChatThemeColors,
    bubbleMaxWidth: androidx.compose.ui.unit.Dp,
    imageLoader: coil.ImageLoader,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSaveMedia: () -> Unit,
    onRetry: () -> Unit
) {
    var bubbleYFraction by remember { mutableFloatStateOf(0.5f) }
    var actionsMenuOpen by remember { mutableStateOf(false) }
    val topColor = themeColors.scrollColor(bubbleYFraction)
    val bottomColor = themeColors.scrollColor((bubbleYFraction + 0.14f).coerceAtMost(1f))
    val timeStr = remember(msg.timestampEpochMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampEpochMs))
    }
    val kind = MessageContentKind.fromWire(msg.contentKind)
    val tickState = remember(msg.deliveryState, msg.timestampEpochMs, conversation.peerLastReadAtEpochMs, conversation.peerLastDeliveredAtEpochMs, conversation.showReadReceipts, conversation.showDeliveryStatus) {
        ChatPrivacyUiHelpers.resolveTickState(
            deliveryState = msg.deliveryState,
            timestampEpochMs = msg.timestampEpochMs,
            peerLastReadAtEpochMs = conversation.peerLastReadAtEpochMs,
            peerLastDeliveredAtEpochMs = conversation.peerLastDeliveredAtEpochMs,
            showReadReceipts = conversation.showReadReceipts,
            showDeliveryStatus = conversation.showDeliveryStatus
        )
    }
    val hasMedia = !msg.mediaUrl.isNullOrBlank() || !msg.localMediaPath.isNullOrBlank()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                bubbleYFraction = (coords.positionInWindow().y / viewportHeightPx).coerceIn(0f, 1f)
            },
        horizontalArrangement = if (msg.isOutgoing) Arrangement.End else Arrangement.Start
    ) {
        Box {
            val isVisualSticker = kind == MessageContentKind.STICKER || kind == MessageContentKind.GIF || kind == MessageContentKind.CLIP
            if (isVisualSticker && !msg.mediaUrl.isNullOrBlank()) {
                Column(
                    horizontalAlignment = if (msg.isOutgoing) Alignment.End else Alignment.Start,
                    modifier = Modifier.pointerInput(msg.clientMessageId) {
                        detectTapGestures(onLongPress = { actionsMenuOpen = true })
                    }
                ) {
                    AsyncImage(
                        model = msg.mediaUrl,
                        imageLoader = imageLoader,
                        contentDescription = kind.wireValue,
                        contentScale = if (kind == MessageContentKind.STICKER) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier
                            .size(if (kind == MessageContentKind.STICKER) 150.dp else 200.dp)
                            .clip(RoundedCornerShape(18.dp))
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    MessageMetaRow(timeStr, msg.isOutgoing, tickState, Color.White.copy(alpha = 0.9f), inOverlay = true, onRetry = onRetry)
                }
            } else {
                val bubbleMod = if (msg.isOutgoing) {
                    Modifier.background(Brush.verticalGradient(listOf(topColor, bottomColor)), RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp))
                } else {
                    Modifier.background(themeColors.incomingSurface, RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp))
                }
                val textColor = if (msg.isOutgoing) themeColors.outgoingText else themeColors.incomingText
                Column(
                    modifier = Modifier
                        .widthIn(max = bubbleMaxWidth)
                        .then(bubbleMod)
                        .pointerInput(msg.clientMessageId) {
                            detectTapGestures(onLongPress = { actionsMenuOpen = true })
                        }
                        .padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    if (!msg.replyPreview.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 5.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = if (msg.isOutgoing) 0.18f else 0.06f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(msg.replyPreview, maxLines = 1, fontSize = 12.sp, color = textColor.copy(alpha = 0.85f))
                        }
                    }
                    if (kind == MessageContentKind.VOICE || kind == MessageContentKind.VOICE_VIEW_ONCE) {
                        if (msg.viewOnceConsumed) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier.size(18.dp).clip(CircleShape).border(1.2.dp, textColor.copy(alpha = 0.6f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("1", fontSize = 10.sp, color = textColor.copy(alpha = 0.6f))
                                }
                                Text("Opened", color = textColor.copy(alpha = 0.7f), fontSize = 14.sp)
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.clickable(onClick = onTogglePlay)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) LucideIcons.Pause else LucideIcons.Play,
                                    contentDescription = "Play voice",
                                    tint = textColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = if (msg.isViewOnce) "Voice • 1×" else "Voice • ${(msg.durationMs / 1000L).coerceAtLeast(1)}s",
                                    color = textColor,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    } else {
                        Text(text = msg.bodyText, color = textColor, fontSize = 15.sp, lineHeight = 20.sp)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(modifier = Modifier.align(Alignment.End)) {
                        MessageMetaRow(timeStr, msg.isOutgoing, tickState, textColor.copy(alpha = 0.78f), inOverlay = false, onRetry = onRetry)
                    }
                }
            }

            DropdownMenu(
                expanded = actionsMenuOpen,
                onDismissRequest = { actionsMenuOpen = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Reply") },
                    leadingIcon = { Icon(LucideIcons.Reply, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { actionsMenuOpen = false; onReply() }
                )
                if (conversation.canCopyMessage && msg.bodyText.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        leadingIcon = { Icon(LucideIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { actionsMenuOpen = false; onCopy() }
                    )
                }
                if (conversation.canShareChats && !msg.isViewOnce) {
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(LucideIcons.Share2, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { actionsMenuOpen = false; onShare() }
                    )
                }
                if (conversation.canSaveMedia && !msg.isViewOnce && hasMedia) {
                    DropdownMenuItem(
                        text = { Text("Save media") },
                        leadingIcon = { Icon(LucideIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = { actionsMenuOpen = false; onSaveMedia() }
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageMetaRow(
    timeStr: String,
    isOutgoing: Boolean,
    tickState: MessageTickState,
    tint: Color,
    inOverlay: Boolean,
    onRetry: () -> Unit = {}
) {
    val isFailed = isOutgoing && tickState == MessageTickState.FAILED
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = (if (inOverlay) {
            Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 7.dp, vertical = 2.dp)
        } else Modifier).let { base ->
            if (isFailed) {
                base
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onRetry)
            } else base
        }
    ) {
        Text(timeStr, fontSize = 10.sp, color = tint)
        if (isOutgoing) {
            when (tickState) {
                MessageTickState.FAILED -> {
                    Icon(
                        imageVector = LucideIcons.AlertCircle,
                        contentDescription = "Failed",
                        tint = Color(0xFFFFD1D6),
                        modifier = Modifier.size(13.dp)
                    )
                    Icon(
                        imageVector = LucideIcons.RefreshCw,
                        contentDescription = "Retry",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
                MessageTickState.PENDING_OFFLINE -> {
                    Icon(
                        imageVector = LucideIcons.Clock,
                        contentDescription = "Pending",
                        tint = tint,
                        modifier = Modifier.size(12.dp)
                    )
                }
                MessageTickState.READ -> {
                    Icon(
                        imageVector = LucideIcons.CheckCheck,
                        contentDescription = "Read",
                        tint = Color(0xFF7DD3FC),
                        modifier = Modifier.size(14.dp)
                    )
                }
                MessageTickState.DELIVERED -> {
                    Icon(
                        imageVector = LucideIcons.CheckCheck,
                        contentDescription = "Delivered",
                        tint = tint,
                        modifier = Modifier.size(14.dp)
                    )
                }
                MessageTickState.SENT -> {
                    Icon(
                        imageVector = LucideIcons.Check,
                        contentDescription = "Sent",
                        tint = tint,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

private suspend fun saveChatMediaToDownloads(context: Context, msg: ChatMessageEntity): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val localFile = msg.localMediaPath?.let { File(it) }?.takeIf { it.exists() }
        val bytes: ByteArray = when {
            localFile != null -> localFile.readBytes()
            !msg.mediaUrl.isNullOrBlank() && msg.mediaUrl.startsWith("https://") -> {
                val conn = (URL(msg.mediaUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 15_000
                }
                conn.inputStream.use { it.readBytes() }.also { conn.disconnect() }
            }
            else -> return@runCatching false
        }
        val ext = when {
            localFile != null -> localFile.extension.ifBlank { "m4a" }
            msg.contentKind.equals("gif", ignoreCase = true) -> "gif"
            msg.contentKind.equals("clip", ignoreCase = true) -> "mp4"
            else -> "webp"
        }
        val mime = when (ext.lowercase()) {
            "m4a" -> "audio/mp4"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            else -> "image/webp"
        }
        val fileName = "telefam_${System.currentTimeMillis()}.$ext"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Telefam")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: return@runCatching false
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            true
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return@runCatching false
            File(dir, fileName).writeBytes(bytes)
            true
        }
    }.getOrDefault(false)
}
