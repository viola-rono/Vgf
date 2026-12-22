package com.telefam.forrum.data.contacts

import android.content.Context
import android.content.SharedPreferences
import com.squareup.moshi.Moshi
import com.telefam.forrum.data.security.TelefamKeystoreCipher

/**
 * Encrypted offline-first local store for Contacts cache and pending follow mutations.
 * Scoped strictly to the signed-in userId so account switches never expose another user's cache.
 */
class ContactsLocalStore(
    context: Context,
    private val cipher: TelefamKeystoreCipher = TelefamKeystoreCipher(),
    moshi: Moshi = Moshi.Builder().build()
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val adapter = moshi.adapter(ContactsCachePayload::class.java)

    @Synchronized
    fun read(ownerUserId: String): ContactsCachePayload? {
        if (ownerUserId.isBlank()) return null
        val encrypted = prefs.getString(cacheKey(ownerUserId), null) ?: return null
        val json = cipher.decrypt(encrypted) ?: run {
            prefs.edit().remove(cacheKey(ownerUserId)).apply()
            return null
        }
        val parsed = runCatching { adapter.fromJson(json) }.getOrNull() ?: return null
        return parsed.takeIf { it.ownerUserId == ownerUserId }
    }

    @Synchronized
    fun saveUsers(
        ownerUserId: String,
        items: List<ContactUser>,
        mergePending: Boolean = true
    ) {
        if (ownerUserId.isBlank()) return
        val existing = read(ownerUserId)
        val pending = if (mergePending) existing?.pendingMutations.orEmpty() else emptyList()
        val payload = ContactsCachePayload(
            ownerUserId = ownerUserId,
            updatedAtEpochMs = System.currentTimeMillis(),
            items = items.take(MAX_CACHED_USERS),
            pendingMutations = pending
        )
        writePayload(ownerUserId, payload)
    }

    @Synchronized
    fun enqueueFollowMutation(
        ownerUserId: String,
        mutation: PendingFollowMutation,
        optimisticRelationship: RelationshipState
    ) {
        if (ownerUserId.isBlank()) return
        val current = read(ownerUserId) ?: ContactsCachePayload(
            ownerUserId = ownerUserId,
            updatedAtEpochMs = System.currentTimeMillis(),
            items = emptyList(),
            pendingMutations = emptyList()
        )
        // Deduplicate per targetUserId keeping the latest intended action and a fresh idempotency key.
        val filteredPending = current.pendingMutations
            .filterNot { it.targetUserId == mutation.targetUserId }
            .plus(mutation)
            .takeLast(MAX_PENDING_MUTATIONS)

        val updatedItems = current.items.map { user ->
            if (user.userId == mutation.targetUserId) {
                user.copy(relationship = optimisticRelationship.wireValue)
            } else {
                user
            }
        }
        writePayload(
            ownerUserId,
            current.copy(
                updatedAtEpochMs = System.currentTimeMillis(),
                items = updatedItems,
                pendingMutations = filteredPending
            )
        )
    }

    @Synchronized
    fun removePendingMutation(
        ownerUserId: String,
        idempotencyKey: String,
        serverRelationship: RelationshipState? = null,
        targetUserId: String? = null
    ) {
        if (ownerUserId.isBlank()) return
        val current = read(ownerUserId) ?: return
        val remaining = current.pendingMutations.filterNot { it.idempotencyKey == idempotencyKey }
        val updatedItems = if (serverRelationship != null && targetUserId != null) {
            current.items.map { user ->
                if (user.userId == targetUserId) {
                    user.copy(relationship = serverRelationship.wireValue)
                } else {
                    user
                }
            }
        } else {
            current.items
        }
        writePayload(
            ownerUserId,
            current.copy(
                items = updatedItems,
                pendingMutations = remaining
            )
        )
    }

    @Synchronized
    fun pendingMutations(ownerUserId: String): List<PendingFollowMutation> {
        return read(ownerUserId)?.pendingMutations.orEmpty()
    }

    @Synchronized
    fun clearForUser(ownerUserId: String) {
        if (ownerUserId.isBlank()) return
        prefs.edit().remove(cacheKey(ownerUserId)).apply()
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun writePayload(ownerUserId: String, payload: ContactsCachePayload) {
        val json = adapter.toJson(payload)
        val encrypted = runCatching { cipher.encrypt(json) }.getOrElse {
            cipher.deleteKey()
            runCatching { cipher.encrypt(json) }.getOrNull()
        } ?: return
        prefs.edit().putString(cacheKey(ownerUserId), encrypted).apply()
    }

    private fun cacheKey(ownerUserId: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(ownerUserId.toByteArray(Charsets.UTF_8))
        return "enc_contacts_" + digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    companion object {
        const val PREFS_NAME = "telefam_secure_contacts_cache"
        private const val MAX_CACHED_USERS = 200
        private const val MAX_PENDING_MUTATIONS = 100
    }
}
