package com.telefam.forrum.data.profile

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.data.auth.AuthResult
import com.telefam.forrum.data.network.NetworkMonitor
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import java.util.concurrent.TimeUnit

/**
 * OS-scheduled background worker that flushes queued owner profile avatar/background
 * mutations and refreshes the encrypted owner profile snapshot once online.
 */
class OwnerProfileSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionStore = SecureSessionStore.getInstance(applicationContext)
        val userId = sessionStore.reloadFromDisk()?.userId ?: return Result.success()
        val localStore = OwnerProfileLocalStore(applicationContext)
        val networkMonitor = NetworkMonitor(applicationContext)
        if (!networkMonitor.checkCurrentlyOnline()) return Result.retry()

        val apiClient = TelefamApiClient(sessionStore)
        val refreshOutcome = apiClient.refreshSessionIfNeededBlocking(minRemainingSeconds = 120L)
        if (refreshOutcome is com.telefam.forrum.data.network.RefreshOutcome.Revoked ||
            refreshOutcome is com.telefam.forrum.data.network.RefreshOutcome.NoSession
        ) {
            return Result.success()
        }
        if (refreshOutcome is com.telefam.forrum.data.network.RefreshOutcome.TransientFailure) {
            return Result.retry()
        }

        val repo = ProfileRepository(apiClient.authApi, networkMonitor)

        val pending = localStore.pendingMutations(userId)
        for (mutation in pending) {
            val outcome = when (mutation.type) {
                OwnerProfileLocalStore.MUTATION_UPLOAD_AVATAR -> {
                    val bytes = mutation.localBlobKey?.let { localStore.readEncryptedBlob(userId, it) }
                    if (bytes == null) {
                        localStore.removeMutation(userId, mutation.id)
                        continue
                    }
                    when (val res = repo.uploadAvatar(bytes)) {
                        is AuthResult.Success -> {
                            localStore.removeMutation(userId, mutation.id, deleteBlob = false)
                            true
                        }
                        is AuthResult.Error -> {
                            if (res.kind == AuthErrorKind.NO_INTERNET || res.kind == AuthErrorKind.RATE_LIMITED) {
                                return Result.retry()
                            }
                            if (res.kind == AuthErrorKind.SESSION_EXPIRED) {
                                return Result.success()
                            }
                            localStore.removeMutation(userId, mutation.id, deleteBlob = false)
                            false
                        }
                    }
                }
                OwnerProfileLocalStore.MUTATION_ADD_BACKGROUND -> {
                    val bytes = mutation.localBlobKey?.let { localStore.readEncryptedBlob(userId, it) }
                    if (bytes == null) {
                        localStore.removeMutation(userId, mutation.id)
                        continue
                    }
                    val existingIds = localStore.read(userId)?.profile?.backgrounds?.map { it.id }?.toSet().orEmpty()
                    when (val res = repo.uploadBackground(bytes)) {
                        is AuthResult.Success -> {
                            val newBg = res.data.items.firstOrNull { it.id !in existingIds } ?: res.data.items.lastOrNull()
                            if (newBg != null) {
                                localStore.saveEncryptedBlob(
                                    userId,
                                    OwnerProfileLocalStore.newBgBlobKey(newBg.id),
                                    bytes
                                )
                            }
                            localStore.removeMutation(userId, mutation.id, deleteBlob = true)
                            true
                        }
                        is AuthResult.Error -> {
                            if (res.kind == AuthErrorKind.NO_INTERNET || res.kind == AuthErrorKind.RATE_LIMITED) {
                                return Result.retry()
                            }
                            if (res.kind == AuthErrorKind.SESSION_EXPIRED) {
                                return Result.success()
                            }
                            localStore.removeMutation(userId, mutation.id, deleteBlob = true)
                            false
                        }
                    }
                }
                OwnerProfileLocalStore.MUTATION_DELETE_BACKGROUND -> {
                    val targetId = mutation.targetId ?: run {
                        localStore.removeMutation(userId, mutation.id)
                        continue
                    }
                    when (val res = repo.deleteBackground(targetId)) {
                        is AuthResult.Success -> {
                            localStore.deleteEncryptedBlob(userId, OwnerProfileLocalStore.newBgBlobKey(targetId))
                            localStore.removeMutation(userId, mutation.id)
                            true
                        }
                        is AuthResult.Error -> {
                            if (res.kind == AuthErrorKind.NO_INTERNET || res.kind == AuthErrorKind.RATE_LIMITED) {
                                return Result.retry()
                            }
                            if (res.kind == AuthErrorKind.SESSION_EXPIRED) {
                                return Result.success()
                            }
                            localStore.removeMutation(userId, mutation.id)
                            false
                        }
                    }
                }
                OwnerProfileLocalStore.MUTATION_REORDER_BACKGROUNDS -> {
                    if (mutation.orderedIds.isEmpty()) {
                        localStore.removeMutation(userId, mutation.id)
                        continue
                    }
                    when (val res = repo.reorderBackgrounds(mutation.orderedIds)) {
                        is AuthResult.Success -> {
                            localStore.removeMutation(userId, mutation.id)
                            true
                        }
                        is AuthResult.Error -> {
                            if (res.kind == AuthErrorKind.NO_INTERNET || res.kind == AuthErrorKind.RATE_LIMITED) {
                                return Result.retry()
                            }
                            if (res.kind == AuthErrorKind.SESSION_EXPIRED) {
                                return Result.success()
                            }
                            localStore.removeMutation(userId, mutation.id)
                            false
                        }
                    }
                }
                else -> {
                    localStore.removeMutation(userId, mutation.id)
                    true
                }
            }
            if (!outcome) {
                continue
            }
        }

        // Refresh encrypted owner snapshot with fresh server counts, verified flag, and signed URLs.
        when (val profileRes = repo.fetchProfile()) {
            is AuthResult.Success -> {
                val cached = profileRes.data.toCachedOwnerProfile()
                localStore.saveProfile(userId, cached)
                sessionStore.updateProfileCompleted(cached.profileCompleted)
                // Download any missing signed background blobs so offline rendering stays intact immediately after sync.
                cached.backgrounds.forEach { bg ->
                    val key = OwnerProfileLocalStore.newBgBlobKey(bg.id)
                    if (localStore.readEncryptedBlob(userId, key) == null &&
                        ProfileSecurityUtil.isSafeSignedHttpsUrl(bg.url)
                    ) {
                        downloadBoundedImage(bg.url!!, maxBytes = 2 * 1024 * 1024)?.let { bytes ->
                            localStore.saveEncryptedBlob(userId, key, bytes)
                        }
                    }
                }
                val serverAvatarKey = OwnerProfileLocalStore.avatarObjectKey(cached.avatarUrl)
                val cachedAvatarKey = localStore.readAvatarObjectKey(userId)
                val localAvatarMissing = localStore.readEncryptedBlob(userId, OwnerProfileLocalStore.AVATAR_BLOB_KEY) == null
                if (ProfileSecurityUtil.isSafeSignedHttpsUrl(cached.avatarUrl) &&
                    (localAvatarMissing || serverAvatarKey == null || serverAvatarKey != cachedAvatarKey)
                ) {
                    downloadBoundedImage(cached.avatarUrl!!, maxBytes = 1024 * 1024)?.let { bytes ->
                        if (localStore.saveEncryptedBlob(userId, OwnerProfileLocalStore.AVATAR_BLOB_KEY, bytes)) {
                            localStore.saveAvatarObjectKey(userId, cached.avatarUrl)
                        }
                    }
                } else if (cached.avatarUrl.isNullOrBlank()) {
                    localStore.deleteEncryptedBlob(userId, OwnerProfileLocalStore.AVATAR_BLOB_KEY)
                    localStore.saveAvatarObjectKey(userId, null)
                }
                localStore.pruneOrphanBackgroundBlobs(userId, cached.backgrounds.map { it.id }.toSet())
            }
            is AuthResult.Error -> {
                if (profileRes.kind == AuthErrorKind.NO_INTERNET) return Result.retry()
            }
        }
        return Result.success()
    }

    private fun downloadBoundedImage(url: String, maxBytes: Int): ByteArray? {
        if (!ProfileSecurityUtil.isSafeSignedHttpsUrl(url)) return null
        val client = okhttp3.OkHttpClient.Builder()
            .followRedirects(false)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        return runCatching {
            val req = okhttp3.Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > maxBytes) return null
                        out.write(buffer, 0, read)
                    }
                }
                val bytes = out.toByteArray()
                if (bytes.isEmpty() || ProfileImageProcessor.detectMagicByteMime(bytes) == null) null else bytes
            }
        }.getOrNull()
    }

    companion object {
        private const val WORK_NAME = "telefam_owner_profile_sync"

        fun enqueueConnectedSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<OwnerProfileSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }
    }
}
