package com.telefam.forrum.data.profile

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.squareup.moshi.Moshi
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * Keystore AES-GCM encrypted offline store for the signed-in owner's profile snapshot,
 * sanitized JPEG blobs (avatar + up to 5 backgrounds), and pending offline mutation outbox.
 * Strictly partitioned by SHA-256 hashed userId and wiped cleanly on sign-out.
 */
class OwnerProfileLocalStore(
    context: Context,
    private val cipher: TelefamKeystoreCipher = TelefamKeystoreCipher(),
    moshi: Moshi = Moshi.Builder().build()
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val adapter = moshi.adapter(OwnerProfileCachePayload::class.java)
    private val blobDir: File = File(appContext.filesDir, BLOB_DIR_NAME).apply { mkdirs() }

    @Synchronized
    fun read(ownerUserId: String): OwnerProfileCachePayload? {
        if (ownerUserId.isBlank()) return null
        val key = cacheKey(ownerUserId)
        val encrypted = prefs.getString(key, null) ?: return null
        val json = runCatching { cipher.decrypt(encrypted) }.getOrNull() ?: run {
            prefs.edit().remove(key).apply()
            return null
        }
        val parsed = runCatching { adapter.fromJson(json) }.getOrNull() ?: return null
        return parsed.takeIf { it.ownerUserId == ownerUserId }
    }

    @Synchronized
    fun saveProfile(ownerUserId: String, profile: CachedOwnerProfile, keepPending: Boolean = true) {
        if (ownerUserId.isBlank()) return
        val existing = read(ownerUserId)
        val pending = if (keepPending) existing?.pendingMutations.orEmpty() else emptyList()
        val payload = OwnerProfileCachePayload(
            ownerUserId = ownerUserId,
            profile = profile.copy(
                ownerUserId = ownerUserId,
                backgrounds = profile.backgrounds.take(ProfileRepository.MAX_BACKGROUNDS),
                updatedAtEpochMs = System.currentTimeMillis()
            ),
            pendingMutations = pending
        )
        writePayload(ownerUserId, payload)
    }

    @Synchronized
    fun saveEncryptedBlob(ownerUserId: String, blobKey: String, rawJpegBytes: ByteArray): Boolean {
        if (ownerUserId.isBlank() || !isSafeBlobKey(blobKey) || rawJpegBytes.isEmpty()) return false
        val encoded = Base64.encodeToString(rawJpegBytes, Base64.NO_WRAP)
        val encrypted = encryptSafely(encoded) ?: return false
        val userDir = userBlobDir(ownerUserId).apply { mkdirs() }
        val target = resolveSafeBlobFile(userDir, blobKey) ?: return false
        return runCatching {
            target.writeText(encrypted, Charsets.UTF_8)
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun readEncryptedBlob(ownerUserId: String, blobKey: String): ByteArray? {
        if (ownerUserId.isBlank() || !isSafeBlobKey(blobKey)) return null
        val target = resolveSafeBlobFile(userBlobDir(ownerUserId), blobKey) ?: return null
        if (!target.isFile) return null
        val encrypted = runCatching { target.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val b64 = runCatching { cipher.decrypt(encrypted) }.getOrNull() ?: run {
            runCatching { target.delete() }
            return null
        }
        return runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrNull()
    }

    @Synchronized
    fun deleteEncryptedBlob(ownerUserId: String, blobKey: String) {
        if (ownerUserId.isBlank() || !isSafeBlobKey(blobKey)) return
        resolveSafeBlobFile(userBlobDir(ownerUserId), blobKey)?.let { file ->
            runCatching { file.delete() }
        }
    }

    @Synchronized
    fun enqueueMutation(ownerUserId: String, mutation: PendingProfileMutation) {
        if (ownerUserId.isBlank()) return
        val current = read(ownerUserId) ?: OwnerProfileCachePayload(ownerUserId = ownerUserId)
        val updated = when (mutation.type) {
            MUTATION_UPLOAD_AVATAR -> current.pendingMutations.filterNot { it.type == MUTATION_UPLOAD_AVATAR } + mutation
            MUTATION_REORDER_BACKGROUNDS -> current.pendingMutations.filterNot { it.type == MUTATION_REORDER_BACKGROUNDS } + mutation
            else -> current.pendingMutations + mutation
        }.takeLast(MAX_PENDING_MUTATIONS)

        writePayload(ownerUserId, current.copy(pendingMutations = updated))
    }

    @Synchronized
    fun removeMutation(ownerUserId: String, mutationId: String, deleteBlob: Boolean = true) {
        if (ownerUserId.isBlank()) return
        val current = read(ownerUserId) ?: return
        val target = current.pendingMutations.firstOrNull { it.id == mutationId }
        if (deleteBlob && target?.localBlobKey != null) {
            deleteEncryptedBlob(ownerUserId, target.localBlobKey)
        }
        val remaining = current.pendingMutations.filterNot { it.id == mutationId }
        writePayload(ownerUserId, current.copy(pendingMutations = remaining))
    }

    @Synchronized
    fun pendingMutations(ownerUserId: String): List<PendingProfileMutation> {
        return read(ownerUserId)?.pendingMutations.orEmpty()
    }

    @Synchronized
    fun saveAvatarObjectKey(ownerUserId: String, avatarUrl: String?) {
        if (ownerUserId.isBlank()) return
        val key = avatarObjectKey(avatarUrl)
        val prefKey = avatarMetaKey(ownerUserId)
        if (key == null) {
            prefs.edit().remove(prefKey).apply()
        } else {
            prefs.edit().putString(prefKey, key).apply()
        }
    }

    @Synchronized
    fun readAvatarObjectKey(ownerUserId: String): String? {
        if (ownerUserId.isBlank()) return null
        return prefs.getString(avatarMetaKey(ownerUserId), null)
    }

    @Synchronized
    fun clearUser(ownerUserId: String) {
        if (ownerUserId.isBlank()) return
        prefs.edit()
            .remove(cacheKey(ownerUserId))
            .remove(avatarMetaKey(ownerUserId))
            .apply()
        runCatching {
            userBlobDir(ownerUserId).deleteRecursively()
        }
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().clear().apply()
        runCatching {
            blobDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    @Synchronized
    fun pruneOrphanBackgroundBlobs(ownerUserId: String, keepIds: Set<String>) {
        if (ownerUserId.isBlank()) return
        val keepKeys = keepIds.map { "${newBgBlobKey(it)}.enc" }.toSet()
        val pendingKeys = pendingMutations(ownerUserId)
            .mapNotNull { it.localBlobKey }
            .map { "$it.enc" }
            .toSet()
        val userDir = userBlobDir(ownerUserId)
        runCatching {
            userDir.listFiles()?.forEach { file ->
                val name = file.name
                if (name.startsWith("bg_") && name.endsWith(".enc") &&
                    name !in keepKeys && name !in pendingKeys
                ) {
                    file.delete()
                }
            }
        }
    }

    private fun encryptSafely(plaintext: String): String? {
        return runCatching { cipher.encrypt(plaintext) }.getOrElse {
            cipher.deleteKey()
            runCatching { cipher.encrypt(plaintext) }.getOrNull()
        }
    }

    private fun writePayload(ownerUserId: String, payload: OwnerProfileCachePayload) {
        val json = adapter.toJson(payload)
        val encrypted = encryptSafely(json) ?: return
        prefs.edit().putString(cacheKey(ownerUserId), encrypted).apply()
    }

    private fun userBlobDir(ownerUserId: String): File {
        val dir = File(blobDir, sha256Hex(ownerUserId).take(32))
        val rootCanonical = blobDir.canonicalPath
        val dirCanonical = dir.canonicalPath
        check(dirCanonical.startsWith("$rootCanonical${File.separator}")) { "Invalid cache dir" }
        return dir
    }

    private fun resolveSafeBlobFile(userDir: File, blobKey: String): File? {
        if (!isSafeBlobKey(blobKey)) return null
        val target = File(userDir, "$blobKey.enc")
        return runCatching {
            val parent = userDir.canonicalPath
            val filePath = target.canonicalPath
            if (filePath.startsWith("$parent${File.separator}")) target else null
        }.getOrNull()
    }

    private fun isSafeBlobKey(blobKey: String): Boolean {
        return BLOB_KEY_REGEX.matches(blobKey)
    }

    private fun cacheKey(ownerUserId: String): String {
        return "owner_profile_${sha256Hex(ownerUserId).take(32)}"
    }

    private fun avatarMetaKey(ownerUserId: String): String {
        return "owner_avatar_key_${sha256Hex(ownerUserId).take(32)}"
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "telefam_owner_profile_cache"
        private const val BLOB_DIR_NAME = "owner_profile_blobs"
        private const val MAX_PENDING_MUTATIONS = 20
        private val BLOB_KEY_REGEX = Regex("^[a-zA-Z0-9_-]{4,64}$")

        const val AVATAR_BLOB_KEY = "owner_avatar"
        const val MUTATION_UPLOAD_AVATAR = "UPLOAD_AVATAR"
        const val MUTATION_ADD_BACKGROUND = "ADD_BACKGROUND"
        const val MUTATION_DELETE_BACKGROUND = "DELETE_BACKGROUND"
        const val MUTATION_REORDER_BACKGROUNDS = "REORDER_BACKGROUNDS"

        fun avatarObjectKey(avatarUrl: String?): String? {
            if (avatarUrl.isNullOrBlank()) return null
            val path = avatarUrl.substringBefore('?').substringBefore('#')
            val key = path.substringAfterLast('/', "").trim()
            return key.takeIf { it.isNotEmpty() && it.length <= 128 }
        }

        fun newBgBlobKey(id: String = UUID.randomUUID().toString()): String {
            val clean = id.replace(Regex("[^a-zA-Z0-9_-]"), "").take(48)
            return "bg_$clean"
        }
    }
}
