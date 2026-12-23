package com.telefam.forrum.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.BuildConfig
import com.example.R
import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.data.contacts.ContactUser
import com.telefam.forrum.data.contacts.ContactsSort
import com.telefam.forrum.data.contacts.ContactsTab
import com.telefam.forrum.data.contacts.RelationshipState
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.StatusSuccess
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.theme.TelefamRedDeep
import com.telefam.forrum.ui.viewmodel.TelefamUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    uiState: TelefamUiState,
    onSelectTab: (ContactsTab) -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectSort: (ContactsSort) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleFollow: (ContactUser) -> Unit,
    onUserClick: (ContactUser) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val screenBg = if (isDark) Color(0xFF060608) else Color(0xFFFFFFFF)
    val cardFill = if (isDark) Color(0xFF111115) else Color(0xFFF4F5F8)
    val cardBorder = if (isDark) Color(0xFF282830) else Color(0xFFDADDE5)
    val mutedText = if (isDark) Color(0xFFA0A0AC) else Color(0xFF5F636E)
    val activeRed = TelefamRed
    val focusManager = LocalFocusManager.current
    var sortSheetOpen by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 4
        }
    }

    LaunchedEffect(shouldLoadMore, uiState.contactsHasMore, uiState.isContactsLoadingMore, uiState.contactsTab) {
        if (shouldLoadMore &&
            uiState.contactsHasMore &&
            !uiState.isContactsLoadingMore &&
            !uiState.isContactsRefreshing &&
            !uiState.contactsTab.isComingSoon
        ) {
            onLoadMore()
        }
    }

    val pullState = rememberPullToRefreshState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        // Horizontal filter tab strip matching reference screenshot exactly
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ContactsFilterTile(
                label = stringResource(R.string.contacts_tab_all),
                icon = LucideIcons.Users,
                selected = uiState.contactsTab == ContactsTab.ALL,
                isDark = isDark,
                cardFill = cardFill,
                cardBorder = cardBorder,
                testTag = "contacts_tab_all",
                onClick = { onSelectTab(ContactsTab.ALL) }
            )
            ContactsFilterTile(
                label = stringResource(R.string.contacts_tab_followers),
                icon = LucideIcons.Star,
                selected = uiState.contactsTab == ContactsTab.FOLLOWERS,
                isDark = isDark,
                cardFill = cardFill,
                cardBorder = cardBorder,
                testTag = "contacts_tab_followers",
                onClick = { onSelectTab(ContactsTab.FOLLOWERS) }
            )
            ContactsFilterTile(
                label = stringResource(R.string.contacts_tab_following),
                icon = LucideIcons.UserPlus,
                selected = uiState.contactsTab == ContactsTab.FOLLOWING,
                isDark = isDark,
                cardFill = cardFill,
                cardBorder = cardBorder,
                testTag = "contacts_tab_following",
                onClick = { onSelectTab(ContactsTab.FOLLOWING) }
            )
            ContactsFilterTile(
                label = stringResource(R.string.contacts_tab_groups),
                icon = LucideIcons.Users,
                selected = uiState.contactsTab == ContactsTab.GROUPS,
                isDark = isDark,
                cardFill = cardFill,
                cardBorder = cardBorder,
                testTag = "contacts_tab_groups",
                onClick = { onSelectTab(ContactsTab.GROUPS) }
            )
            ContactsFilterTile(
                label = stringResource(R.string.contacts_tab_channels),
                icon = LucideIcons.Send,
                selected = uiState.contactsTab == ContactsTab.CHANNELS,
                isDark = isDark,
                cardFill = cardFill,
                cardBorder = cardBorder,
                testTag = "contacts_tab_channels",
                onClick = { onSelectTab(ContactsTab.CHANNELS) }
            )
        }

        AnimatedContent(
            targetState = uiState.contactsTab.isComingSoon,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "contacts_tab_mode",
            modifier = Modifier.weight(1f)
        ) { isComingSoon ->
            if (isComingSoon) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val (title, icon) = if (uiState.contactsTab == ContactsTab.GROUPS) {
                        stringResource(R.string.contacts_tab_groups) to LucideIcons.Users
                    } else {
                        stringResource(R.string.contacts_tab_channels) to LucideIcons.Send
                    }
                    ContactsComingSoonView(title = title, icon = icon, isDark = isDark)
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Search bar + circular filter button row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .background(cardFill)
                                .border(1.dp, cardBorder, CircleShape)
                                .padding(start = 16.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = LucideIcons.Search,
                                contentDescription = null,
                                tint = mutedText,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (uiState.contactsSearchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.contacts_search_placeholder),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                        color = mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = uiState.contactsSearchQuery,
                                    onValueChange = onSearchChanged,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onBackground
                                    ),
                                    cursorBrush = SolidColor(activeRed),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("contacts_search_input")
                                )
                            }
                            if (uiState.contactsSearchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchChanged("") },
                                    modifier = Modifier.testTag("contacts_search_clear")
                                ) {
                                    Icon(
                                        imageVector = LucideIcons.X,
                                        contentDescription = stringResource(R.string.cd_clear_search),
                                        tint = mutedText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Circular filter/sort button matching screenshot
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(cardFill)
                                .border(1.dp, cardBorder, CircleShape)
                                .clickable(role = Role.Button, onClick = { sortSheetOpen = true })
                                .semantics { contentDescription = "Sort and filter" }
                                .testTag("contacts_filter_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LucideIcons.SlidersHorizontal,
                                contentDescription = stringResource(R.string.cd_contacts_filter),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Section header: Discover People + Sort by dropdown trigger
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val sectionTitle = when (uiState.contactsTab) {
                            ContactsTab.ALL -> stringResource(R.string.contacts_discover_people)
                            ContactsTab.FOLLOWERS -> stringResource(R.string.contacts_tab_followers)
                            ContactsTab.FOLLOWING -> stringResource(R.string.contacts_tab_following)
                            ContactsTab.GROUPS -> stringResource(R.string.contacts_tab_groups)
                            ContactsTab.CHANNELS -> stringResource(R.string.contacts_tab_channels)
                        }
                        Text(
                            text = sectionTitle,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onBackground
                        )

                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.DropdownList, onClick = { sortSheetOpen = true })
                                .padding(horizontal = 10.dp)
                                .testTag("contacts_sort_trigger"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${stringResource(R.string.contacts_sort_prefix)} ${sortLabel(uiState.contactsSort)}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = mutedText
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = LucideIcons.ChevronDown,
                                contentDescription = null,
                                tint = mutedText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Compact error banner for rate limit or unexpected failure (masked)
                    val contactsError = uiState.contactsError
                    if (contactsError != null && contactsError != AuthErrorKind.NO_INTERNET) {
                        val errorText = when (contactsError) {
                            AuthErrorKind.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
                            AuthErrorKind.SESSION_EXPIRED -> stringResource(R.string.error_session_expired)
                            else -> stringResource(R.string.error_generic)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(activeRed.copy(alpha = if (isDark) 0.16f else 0.09f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = errorText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = if (isDark) Color(0xFFFFB3BC) else TelefamRedDeep,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRefresh,
                                modifier = Modifier.testTag("contacts_error_retry")
                            ) {
                                Text(
                                    text = stringResource(R.string.action_retry),
                                    color = activeRed,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Pull-to-refresh user list
                    PullToRefreshBox(
                        isRefreshing = uiState.isContactsRefreshing,
                        onRefresh = onRefresh,
                        state = pullState,
                        indicator = {
                            PullToRefreshDefaults.Indicator(
                                state = pullState,
                                isRefreshing = uiState.isContactsRefreshing,
                                containerColor = cardFill,
                                color = activeRed,
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when {
                            uiState.isContactsLoading && uiState.contactsList.isEmpty() -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = activeRed,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            uiState.contactsList.isEmpty() -> {
                                // Still scrollable so pull-to-refresh always works on empty states.
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(vertical = 72.dp, horizontal = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    item {
                                        ContactsEmptyState(
                                            isDark = isDark,
                                            isOffline = !uiState.isOnline,
                                            onRetry = onRefresh
                                        )
                                    }
                                }
                            }
                            else -> {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("contacts_list"),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 6.dp,
                                        bottom = 24.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(
                                        items = uiState.contactsList,
                                        key = { it.userId }
                                    ) { user ->
                                        ContactUserRow(
                                            user = user,
                                            isDark = isDark,
                                            mutedText = mutedText,
                                            isBusy = user.userId in uiState.followPendingUserIds,
                                            onUserClick = { onUserClick(user) },
                                            onFollowClick = { onToggleFollow(user) }
                                        )
                                    }

                                    if (uiState.isContactsLoadingMore) {
                                        item(key = "loading_more") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CircularProgressIndicator(
                                                    color = activeRed,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(22.dp)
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
        }
    }

    if (sortSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sortSheetOpen = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF121216) else Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.contacts_sort_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                ContactsSort.entries.forEach { option ->
                    val selected = option == uiState.contactsSort
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) activeRed.copy(alpha = if (isDark) 0.16f else 0.08f)
                                else Color.Transparent
                            )
                            .clickable {
                                onSelectSort(option)
                                sortSheetOpen = false
                            }
                            .padding(horizontal = 14.dp)
                            .testTag("contacts_sort_option_${option.wireValue}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (option == ContactsSort.NEARBY) LucideIcons.MapPin else LucideIcons.SlidersHorizontal,
                                contentDescription = null,
                                tint = if (selected) activeRed else mutedText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = sortLabel(option),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) activeRed else MaterialTheme.colorScheme.onBackground
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = LucideIcons.Check,
                                contentDescription = null,
                                tint = activeRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactsFilterTile(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isDark: Boolean,
    cardFill: Color,
    cardBorder: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val bg = if (selected) TelefamRed else cardFill
    val borderColor = if (selected) TelefamRed else cardBorder
    val fg = if (selected) Color.White else if (isDark) Color.White else Color(0xFF1A1A20)

    Column(
        modifier = Modifier
            .widthIn(min = 66.dp)
            .heightIn(min = 62.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Displays a single registered user row matching the uploaded reference.
 * Intentionally non-clickable (no profile navigation yet per specification);
 * only the Follow / Follow Back / Friends / Following action pill is interactive.
 */
@Composable
private fun ContactUserRow(
    user: ContactUser,
    isDark: Boolean,
    mutedText: Color,
    isBusy: Boolean,
    onUserClick: () -> Unit,
    onFollowClick: () -> Unit
) {
    val context = LocalContext.current
    val safeUrl = remember(user.avatarUrl, user.avatarExpiresAtEpochSec) {
        user.usableSignedAvatarUrl(allowHttpInDebug = BuildConfig.DEBUG)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onUserClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag("contact_row_${user.userId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Circular signed-URL avatar with crimson initial fallback
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(TelefamRedBright, TelefamRed, TelefamRedDeep)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (safeUrl != null) {
                SubcomposeAsyncImage(
                    model = remember(safeUrl) {
                        ImageRequest.Builder(context)
                            .data(safeUrl)
                            .crossfade(true)
                            .build()
                    },
                    contentDescription = stringResource(R.string.cd_contacts_avatar),
                    contentScale = ContentScale.Crop,
                    loading = { InitialAvatarLetter(user.initialLetter) },
                    error = { InitialAvatarLetter(user.initialLetter) },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                InitialAvatarLetter(user.initialLetter)
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = user.effectiveDisplayName,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!user.nickname.isNullOrBlank()) {
                    Icon(
                        imageVector = LucideIcons.Tag,
                        contentDescription = "Private nickname",
                        tint = mutedText,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "@${user.username}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        FollowActionPill(
            relationship = user.relationshipState,
            isDark = isDark,
            isBusy = isBusy,
            testTag = "contact_follow_btn_${user.userId}",
            onClick = onFollowClick
        )
    }
}

@Composable
private fun InitialAvatarLetter(letter: String) {
    Text(
        text = letter,
        style = MaterialTheme.typography.titleMedium.copy(
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        ),
        color = Color.White
    )
}

@Composable
private fun FollowActionPill(
    relationship: RelationshipState,
    isDark: Boolean,
    isBusy: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val (label, icon, bg, fg, border) = when (relationship) {
        RelationshipState.FOLLOW_BACK -> PillStyle(
            label = stringResource(R.string.contacts_action_follow_back),
            icon = LucideIcons.UserPlus,
            bg = TelefamRed,
            fg = Color.White,
            border = null
        )
        RelationshipState.NONE -> PillStyle(
            label = stringResource(R.string.contacts_action_follow),
            icon = LucideIcons.UserPlus,
            bg = TelefamRed,
            fg = Color.White,
            border = null
        )
        RelationshipState.FRIENDS -> PillStyle(
            label = stringResource(R.string.contacts_action_friends),
            icon = LucideIcons.UserCheck,
            bg = StatusSuccess,
            fg = Color.White,
            border = null
        )
        RelationshipState.FOLLOWING -> PillStyle(
            label = stringResource(R.string.contacts_action_following),
            icon = LucideIcons.UserCheck,
            bg = if (isDark) Color(0xFF1A1A22) else Color(0xFFF2F3F7),
            fg = if (isDark) Color.White else Color(0xFF1D1D24),
            border = BorderStroke(1.dp, if (isDark) Color(0xFF343440) else Color(0xFFD1D5DE))
        )
    }

    // Reserve >= 48dp vertical touch target while keeping visual pill crisp like reference screenshot.
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = !isBusy, role = Role.Button, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = bg,
            border = border
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = fg,
                    maxLines = 1
                )
            }
        }
    }
}

private data class PillStyle(
    val label: String,
    val icon: ImageVector,
    val bg: Color,
    val fg: Color,
    val border: BorderStroke?
)

@Composable
private fun ContactsComingSoonView(
    title: String,
    icon: ImageVector,
    isDark: Boolean
) {
    Column(
        modifier = Modifier
            .widthIn(max = 300.dp)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(68.dp),
            shape = CircleShape,
            color = TelefamRed.copy(alpha = if (isDark) 0.14f else 0.10f),
            border = BorderStroke(1.dp, TelefamRed.copy(alpha = 0.28f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TelefamRed,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.coming_soon_title),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ContactsEmptyState(
    isDark: Boolean,
    isOffline: Boolean,
    onRetry: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(64.dp),
            shape = CircleShape,
            color = if (isDark) Color(0xFF14141A) else Color(0xFFF3F4F7)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isOffline) LucideIcons.WifiOff else LucideIcons.Users,
                    contentDescription = null,
                    tint = if (isDark) Color(0xFF8A8A98) else Color(0xFF6B707B),
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.contacts_empty_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(
            onClick = onRetry,
            modifier = Modifier.testTag("contacts_empty_retry")
        ) {
            Text(
                text = stringResource(R.string.action_retry),
                color = TelefamRed,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun sortLabel(sort: ContactsSort): String = when (sort) {
    ContactsSort.DEFAULT -> stringResource(R.string.contacts_sort_default)
    ContactsSort.NEARBY -> stringResource(R.string.contacts_sort_nearby)
    ContactsSort.RECENT -> stringResource(R.string.contacts_sort_recent)
    ContactsSort.NAME -> stringResource(R.string.contacts_sort_name)
}
