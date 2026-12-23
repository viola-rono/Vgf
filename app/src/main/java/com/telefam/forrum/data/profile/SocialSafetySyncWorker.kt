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
import com.example.BuildConfig
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import java.util.concurrent.TimeUnit

/**
 * Replays queued private nickname and block/unblock mutations automatically when online.
 */
class SocialSafetySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionStore = SecureSessionStore.getInstance(applicationContext)
        val ownerUserId = sessionStore.currentSession()?.userId ?: return Result.success()
        val localStore = UserProfileLocalStore(applicationContext)
        if (localStore.pendingMutations(ownerUserId).isEmpty()) {
            return Result.success()
        }
        val apiClient = TelefamApiClient(sessionStore)
        val repo = UserProfileRepository(
            authApi = apiClient.authApi,
            localStore = localStore,
            allowHttpInDebug = BuildConfig.DEBUG
        )
        return if (repo.flushPendingMutations(ownerUserId)) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "telefam_social_safety_sync"

        fun enqueueConnectedSync(context: Context) {
            val request = OneTimeWorkRequestBuilder<SocialSafetySyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }
    }
}
