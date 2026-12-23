package com.telefam.forrum.data.profile

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.squareup.moshi.Moshi
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import java.io.File
import java.security.MessageDigest

/**
 * Keystore AES-256-GCM encrypted LRU cache for visited public profiles (max 60),
 * offline encrypted JPEG blobs, and pending social safety mutations (nickname / block).
 * Strictly partitioned by hashed ownerUserId and wiped on sign-out.
 */
class UserProfileLocalStore(
    context: Context,
    private val cipher: TelefamKeystoreCipher = TelefamKeystoreCipher(),
    moshi: Moshi = Moshi.Builder().build()
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val adapter = moshi.adapter(VisitedProfilesCachePayload::class.java)
    private val blobDir: File = File(appContext.filesDir, BLOB_DIR_NAME).apply { mkdirs() }

    @Synchronized
    fun readPayload(ownerUserId: String): VisitedProfilesCachePayload? {
        if (ownerUserId.isBlank()) return null
        val key = cacheKey(ownerUserId)
        val encrypted = prefs.getString(key, null) ?: return null
        val json = runCatching { cipher.decrypt(encrypted) }.getOrNull() ?: run {
            prefs.edit().remove(key).apply()
            return null
        }
        val parsed = runCatching { adapter.fromJson(json) }.getOrNull() ?: run {
            prefs.edit().remove(key).apply()
            return null
        }
        return parsed.takeIf { it.ownerUserId == ownerUserId }
    }

    @Synchronized
    fun getProfile(ownerUserId: String, targetUserId: String): VisitedUserProfile? {
        return readPayload(ownerUserId)?.profiles?.firstOrNull { it.userId == targetUserId }
    }

    @Synchronized
    fun getProfileByUsername(ownerUserId: String, username: String): VisitedUserProfile? {
        val clean = UserProfileValidator.sanitizeUsernameCandidate(username)
        if (clean.isEmpty()) return null
        return readPayload(ownerUserId)?.profiles?.firstOrNull {
            it.username.equals(clean, ignoreCase = true)
        }
    }

    @Synchronized
    fun upsertProfile(ownerUserId: String, profile: VisitedUserProfile) {
        if (ownerUserId.isBlank() || profile.userId.isBlank()) return
        val current = readPayload(ownerUserId) ?: VisitedProfilesCachePayload(ownerUserId = ownerUserId)
        val mergedList = (current.profiles.filterNot { it.userId == profile.userId } +
            profile.copy(updatedAtEpochMs = System.currentTimeMillis()))
            .sortedByDescending { it.updatedAtEpochMs }

        val retained = mergedList.take(MAX_CACHED_PROFILES)
        val evicted = mergedList.drop(MAX_CACHED_PROFILES)
        evicted.forEach { old ->
            old.localAvatarBlobKey?.let { deleteEncryptedBlob(ownerUserId, it) }
            old.backgroundPhotos.forEach { bg -> bg.localBlobKey?.let { deleteEncryptedBlob(ownerUserId, it) } }
        }
        writePayload(ownerUserId, current.copy(profiles = retained))
    }

    @Synchronized
    fun updateProfileInPlace(
        ownerUserId: String,
        targetUserId: String,
        transform: (VisitedUserProfile) -> VisitedUserProfile
    ) {
        val current = readPayload(ownerUserId) ?: return
        val idx = current.profiles.indexOfFirst { it.userId == targetUserId }
        if (idx < 0) return
        val mutable = current.profiles.toMutableList()
        mutable[idx] = transform(mutable[idx]).copy(updatedAtEpochMs = System.currentTimeMillis())
        writePayload(ownerUserId, current.copy(profiles = mutable))
    }

    @Synchronized
    fun enqueueMutation(ownerUserId: String, mutation: PendingSocialSafetyMutation) {
        if (ownerUserId.isBlank() || mutation.targetUserId.isBlank()) return
        val current = readPayload(ownerUserId) ?: VisitedProfilesCachePayload(ownerUserId = ownerUserId)
        val isNickname = mutation.type == PendingSocialSafetyMutation.TYPE_NICKNAME_SET ||
            mutation.type == PendingSocialSafetyMutation.TYPE_NICKNAME_CLEAR
        val isBlock = mutation.type == PendingSocialSafetyMutation.TYPE_BLOCK ||
            mutation.type == PendingSocialSafetyMutation.TYPE_UNBLOCK

        val filtered = current.pendingMutations.filterNot { existing ->
            existing.targetUserId == mutation.targetUserId && (
                (isNickname && (existing.type == PendingSocialSafetyMutation.TYPE_NICKNAME_SET ||
                    existing.type == PendingSocialSafetyMutation.TYPE_NICKNAME_CLEAR)) ||
                    (isBlock && (existing.type == PendingSocialSafetyMutation.TYPE_BLOCK ||
                        existing.type == PendingSocialSafetyMutation.TYPE_UNBLOCK))
                )
        }
        val updated = (filtered + mutation).takeLast(MAX_PENDING_MUTATIONS)
        writePayload(ownerUserId, current.copy(pendingMutations = updated))
    }

    @Synchronized
    fun removeMutation(ownerUserId: String, mutationId: String) {
        if (ownerUserId.isBlank()) return
        val current = readPayload(ownerUserId) ?: return
        val remaining = current.pendingMutations.filterNot { it.id == mutationId }
        writePayload(ownerUserId, current.copy(pendingMutations = remaining))
    }

    @Synchronized
    fun pendingMutations(ownerUserId: String): List<PendingSocialSafetyMutation> {
        return readPayload(ownerUserId)?.pendingMutations.orEmpty()
    }

    @Synchronized
    fun saveEncryptedBlob(ownerUserId: String, blobKey: String, rawBytes: ByteArray): Boolean {
        if (ownerUserId.isBlank() || !isSafeBlobKey(blobKey) || rawBytes.isEmpty()) return false
        val encoded = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
        val encrypted = runCatching { cipher.encrypt(encoded) }.getOrNull() ?: return false
        val dir = userBlobDir(ownerUserId).apply { mkdirs() }
        val file = resolveSafeFile(dir, blobKey) ?: return false
        return runCatching {
            file.writeText(encrypted, Charsets.UTF_8)
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun readEncryptedBlob(ownerUserId: String, blobKey: String): ByteArray? {
        if (ownerUserId.isBlank() || !isSafeBlobKey(blobKey)) return null
        val file = resolveSafeFile(userBlobDir(ownerUserId), blobKey) ?: return null
        if (!file.isFile) return null
        val encrypted = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val decoded = runCatching { cipher.decrypt(encrypted) }.getOrNull() ?: run {
            runCatching { file.delete() }
            return null
        }
        return runCatching { Base64.decode(decoded, Base64.NO_WRAP) }.getOrNull()
    }

    @Synchronized
    fun deleteEncryptedBlob(ownerUserId: String, blobKey: String) {
        if (ownerUserId.isBlank() || !isSafeBlobKey(blobKey)) return
        resolveSafeFile(userBlobDir(ownerUserId), blobKey)?.let { file ->
            runCatching { file.delete() }
        }
    }

    @Synchronized
    fun clearUser(ownerUserId: String) {
        if (ownerUserId.isBlank()) return
        prefs.edit().remove(cacheKey(ownerUserId)).apply()
        runCatching { userBlobDir(ownerUserId).deleteRecursively() }
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().clear().apply()
        runCatching { blobDir.deleteRecursively() }
    }

    private fun writePayload(ownerUserId: String, payload: VisitedProfilesCachePayload) {
        val json = runCatching { adapter.toJson(payload) }.getOrNull() ?: return
        val encrypted = runCatching { cipher.encrypt(json) }.getOrNull() ?: return
        prefs.edit().putString(cacheKey(ownerUserId), encrypted).apply()
    }

    private fun cacheKey(userId: String): String = "profiles_${sha256Hex(userId).take(32)}"

    private fun userBlobDir(userId: String): File = File(blobDir, sha256Hex(userId).take(24))

    private fun isSafeBlobKey(key: String): Boolean {
        return key.length in 3..80 && key.matches(Regex("^[a-zA-Z0-9._-]+$"))
    }

    private fun resolveSafeFile(parent: File, key: String): File? {
        val canonicalParent = runCatching { parent.canonicalFile }.getOrNull() ?: return null
        val candidate = runCatching { File(canonicalParent, key).canonicalFile }.getOrNull() ?: return null
        return candidate.takeIf { it.parentFile == canonicalParent }
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PREFS_NAME = "telefam_visited_profiles_cache"
        private const val BLOB_DIR_NAME = "visited_profile_blobs"
        const val MAX_CACHED_PROFILES = 60
        private const val MAX_PENDING_MUTATIONS = 64
    }
}
