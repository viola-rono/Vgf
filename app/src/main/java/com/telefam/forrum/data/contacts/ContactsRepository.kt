package com.telefam.forrum.data.contacts

import android.content.Context
import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.data.network.DeviceSignalsRequest
import com.telefam.forrum.data.network.FollowMutationRequest
import com.telefam.forrum.data.network.NetworkMonitor
import com.telefam.forrum.data.network.TelefamAuthApi
import java.io.IOException
import java.util.UUID

sealed interface ContactsFetchResult {
    data class Success(
        val items: List<ContactUser>,
        val fromCache: Boolean,
        val hasMore: Boolean,
        val nextOffset: Int?
    ) : ContactsFetchResult

    data class Error(
        val kind: AuthErrorKind,
        val cachedItems: List<ContactUser>,
        val retryAfterSeconds: Int? = null
    ) : ContactsFetchResult
}

sealed interface FollowToggleResult {
    data class Confirmed(val relationship: RelationshipState) : FollowToggleResult
    data class QueuedOffline(val optimisticRelationship: RelationshipState) : FollowToggleResult
    data class Rejected(val kind: AuthErrorKind) : FollowToggleResult
}

/**
 * Offline-first Contacts repository:
 * - Reads immediately from Keystore-encrypted cache (zero fake data).
 * - Fetches ranked users with coarse zero-permission device signals.
 * - Filters/sorts cached items seamlessly when offline.
 * - Persists follow/unfollow mutations into an idempotent outbox when offline or on transient errors.
 */
class ContactsRepository(
    private val context: Context,
    private val api: TelefamAuthApi,
    private val localStore: ContactsLocalStore,
    private val networkMonitor: NetworkMonitor,
    private val signalsProvider: () -> DeviceDiscoverySignals = { DeviceSignalsProvider.collect(context) }
) {
    fun loadCachedFiltered(
        ownerUserId: String,
        tab: ContactsTab,
        sort: ContactsSort,
        query: String
    ): List<ContactUser> {
        val raw = localStore.read(ownerUserId)?.items.orEmpty()
        return filterAndSortLocally(raw, tab, sort, query)
    }

    fun pendingMutationCount(ownerUserId: String): Int =
        localStore.pendingMutations(ownerUserId).size

    suspend fun fetchContacts(
        ownerUserId: String,
        tab: ContactsTab,
        sort: ContactsSort,
        query: String,
        offset: Int = 0,
        limit: Int = 30
    ): ContactsFetchResult {
        val sanitizedQuery = query.trim().removePrefix("@").take(64)
        val cachedAll = localStore.read(ownerUserId)?.items.orEmpty()
        val cachedFiltered = filterAndSortLocally(cachedAll, tab, sort, sanitizedQuery)

        if (!networkMonitor.checkCurrentlyOnline()) {
            return ContactsFetchResult.Error(
                kind = AuthErrorKind.NO_INTERNET,
                cachedItems = if (offset == 0) cachedFiltered else emptyList()
            )
        }

        val signals = signalsProvider()
        return try {
            val response = api.getContacts(
                tab = tab.wireValue,
                sort = sort.wireValue,
                query = sanitizedQuery.ifEmpty { null },
                limit = limit.coerceIn(1, 50),
                offset = offset.coerceIn(0, 2000),
                countryIso = signals.countryIso,
                timezoneId = signals.timezoneId,
                languageTag = signals.languageTag
            )
            if (response.isSuccessful) {
                val body = response.body() ?: return ContactsFetchResult.Error(
                    kind = AuthErrorKind.SERVER_MASKED,
                    cachedItems = cachedFiltered
                )
                val pendingMap = localStore.pendingMutations(ownerUserId)
                    .associateBy { it.targetUserId }
                val mapped = body.items.map { dto ->
                    val serverRel = RelationshipState.fromWire(dto.relationship)
                    val pending = pendingMap[dto.userId]
                    val finalRel = if (pending != null) {
                        val action = if (pending.action == FollowAction.FOLLOW.wireValue) {
                            FollowAction.FOLLOW
                        } else {
                            FollowAction.UNFOLLOW
                        }
                        serverRel.applyOptimistic(action)
                    } else {
                        serverRel
                    }
                    ContactUser(
                        userId = dto.userId,
                        displayName = dto.displayName,
                        username = dto.username,
                        avatarUrl = dto.avatarUrl,
                        avatarExpiresAtEpochSec = dto.avatarExpiresAtEpochSec,
                        relationship = finalRel.wireValue,
                        isNearby = dto.isNearby
                    )
                }

                // Cache clean unfiltered ALL page snapshots (merge pagination safely)
                if (tab == ContactsTab.ALL && sanitizedQuery.isEmpty() && sort == ContactsSort.DEFAULT) {
                    val merged = if (offset == 0) {
                        mapped
                    } else {
                        (cachedAll + mapped).distinctBy { it.userId }
                    }
                    localStore.saveUsers(ownerUserId, merged, mergePending = true)
                }

                ContactsFetchResult.Success(
                    items = mapped,
                    fromCache = false,
                    hasMore = body.hasMore,
                    nextOffset = body.nextOffset
                )
            } else {
                val retryAfter = response.headers()["Retry-After"]?.toIntOrNull()
                val errorKind = when (response.code()) {
                    401, 403 -> AuthErrorKind.SESSION_EXPIRED
                    429 -> AuthErrorKind.RATE_LIMITED
                    else -> AuthErrorKind.SERVER_MASKED
                }
                ContactsFetchResult.Error(
                    kind = errorKind,
                    cachedItems = if (offset == 0) cachedFiltered else emptyList(),
                    retryAfterSeconds = retryAfter
                )
            }
        } catch (_: IOException) {
            ContactsFetchResult.Error(
                kind = AuthErrorKind.NO_INTERNET,
                cachedItems = if (offset == 0) cachedFiltered else emptyList()
            )
        } catch (_: Throwable) {
            ContactsFetchResult.Error(
                kind = AuthErrorKind.SERVER_MASKED,
                cachedItems = if (offset == 0) cachedFiltered else emptyList()
            )
        }
    }

    suspend fun toggleFollow(
        ownerUserId: String,
        targetUser: ContactUser
    ): FollowToggleResult {
        val currentRel = targetUser.relationshipState
        val action = currentRel.nextAction()
        val optimistic = currentRel.applyOptimistic(action)
        val mutation = PendingFollowMutation(
            idempotencyKey = UUID.randomUUID().toString(),
            targetUserId = targetUser.userId,
            action = action.wireValue,
            createdAtEpochMs = System.currentTimeMillis()
        )

        // Always persist into local outbox first so abrupt kills or drops never lose the action.
        localStore.enqueueFollowMutation(ownerUserId, mutation, optimistic)

        if (!networkMonitor.checkCurrentlyOnline()) {
            return FollowToggleResult.QueuedOffline(optimistic)
        }

        return try {
            val response = api.mutateFollow(
                targetUserId = targetUser.userId,
                idempotencyKey = mutation.idempotencyKey,
                request = FollowMutationRequest(action = action.wireValue)
            )
            when {
                response.isSuccessful -> {
                    val body = response.body()
                    val serverRel = RelationshipState.fromWire(body?.relationship ?: optimistic.wireValue)
                    localStore.removePendingMutation(
                        ownerUserId = ownerUserId,
                        idempotencyKey = mutation.idempotencyKey,
                        serverRelationship = serverRel,
                        targetUserId = targetUser.userId
                    )
                    FollowToggleResult.Confirmed(serverRel)
                }
                response.code() in 400..499 && response.code() != 408 && response.code() != 429 -> {
                    // Explicit server rejection (e.g., blocked, missing target, invalid auth): roll back locally.
                    localStore.removePendingMutation(
                        ownerUserId = ownerUserId,
                        idempotencyKey = mutation.idempotencyKey,
                        serverRelationship = currentRel,
                        targetUserId = targetUser.userId
                    )
                    val kind = when (response.code()) {
                        401, 403 -> AuthErrorKind.SESSION_EXPIRED
                        else -> AuthErrorKind.SERVER_MASKED
                    }
                    FollowToggleResult.Rejected(kind)
                }
                else -> {
                    // 429 / 5xx / transient -> keep queued for background retry.
                    FollowToggleResult.QueuedOffline(optimistic)
                }
            }
        } catch (_: Throwable) {
            FollowToggleResult.QueuedOffline(optimistic)
        }
    }

    /**
     * Flushes all queued follow/unfollow mutations sequentially with their original
     * idempotency keys and pushes fresh coarse device signals.
     * Returns true if transient failures remain and WorkManager should retry later.
     */
    suspend fun flushPendingAndSyncSignals(ownerUserId: String): Boolean {
        if (!networkMonitor.checkCurrentlyOnline()) return true
        var needsRetry = false

        val pending = localStore.pendingMutations(ownerUserId)
        for (mutation in pending) {
            try {
                val res = api.mutateFollow(
                    targetUserId = mutation.targetUserId,
                    idempotencyKey = mutation.idempotencyKey,
                    request = FollowMutationRequest(action = mutation.action)
                )
                when {
                    res.isSuccessful -> {
                        val rel = RelationshipState.fromWire(res.body()?.relationship)
                        localStore.removePendingMutation(
                            ownerUserId = ownerUserId,
                            idempotencyKey = mutation.idempotencyKey,
                            serverRelationship = rel,
                            targetUserId = mutation.targetUserId
                        )
                    }
                    res.code() in 400..499 && res.code() != 408 && res.code() != 429 -> {
                        // Drop permanently invalid mutation so the queue never deadlocks.
                        localStore.removePendingMutation(
                            ownerUserId = ownerUserId,
                            idempotencyKey = mutation.idempotencyKey
                        )
                    }
                    else -> {
                        needsRetry = true
                        break
                    }
                }
            } catch (_: Throwable) {
                needsRetry = true
                break
            }
        }

        // Upload coarse device signals silently so nearby ranking stays accurate.
        runCatching {
            val signals = signalsProvider()
            api.updateDiscoverySignals(
                DeviceSignalsRequest(
                    countryIso = signals.countryIso,
                    timezoneId = signals.timezoneId,
                    languageTag = signals.languageTag
                )
            )
        }

        return needsRetry
    }

    companion object {
        fun filterAndSortLocally(
            items: List<ContactUser>,
            tab: ContactsTab,
            sort: ContactsSort,
            query: String
        ): List<ContactUser> {
            val normalizedQuery = query.trim().removePrefix("@").lowercase()
            val byTab = items.filter { user ->
                when (tab) {
                    ContactsTab.ALL -> true
                    ContactsTab.FOLLOWERS ->
                        user.relationshipState == RelationshipState.FOLLOW_BACK ||
                            user.relationshipState == RelationshipState.FRIENDS
                    ContactsTab.FOLLOWING ->
                        user.relationshipState == RelationshipState.FOLLOWING ||
                            user.relationshipState == RelationshipState.FRIENDS
                    ContactsTab.GROUPS, ContactsTab.CHANNELS -> false
                }
            }
            val byQuery = if (normalizedQuery.isEmpty()) {
                byTab
            } else {
                byTab.filter { user ->
                    user.displayName.lowercase().contains(normalizedQuery) ||
                        user.username.lowercase().contains(normalizedQuery)
                }
            }
            return when (sort) {
                ContactsSort.DEFAULT -> byQuery
                ContactsSort.NEARBY -> byQuery.sortedWith(
                    compareByDescending<ContactUser> { it.isNearby }
                        .thenBy { it.displayName.lowercase() }
                )
                ContactsSort.RECENT -> byQuery
                ContactsSort.NAME -> byQuery.sortedBy { it.displayName.lowercase() }
            }
        }
    }
}
