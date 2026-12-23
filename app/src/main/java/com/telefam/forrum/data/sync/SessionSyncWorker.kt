package com.telefam.forrum.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.telefam.forrum.data.network.RefreshOutcome
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import java.util.concurrent.TimeUnit

/**
 * OS-scheduled background worker that rotates expired/near-expiry refresh tokens
 * safely when network connectivity is available, keeping users signed in offline.
 */
class SessionSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionStore = SecureSessionStore.getInstance(applicationContext)
        if (sessionStore.currentSession() == null) {
            return Result.success()
        }

        val apiClient = TelefamApiClient(sessionStore)
        return when (apiClient.refreshSessionIfNeededBlocking(minRemainingSeconds = 300L)) {
            is RefreshOutcome.Refreshed -> {
                // Keep local profileCompleted flag reconciled with the server when online.
                runCatching {
                    val profileResp = apiClient.authApi.getProfile()
                    if (profileResp.isSuccessful) {
                        val completed = profileResp.body()?.profileCompleted
                        if (completed != null) {
                            sessionStore.updateProfileCompleted(completed)
                        }
                    }
                }
                // Trigger contacts and owner profile outbox retries if pending offline actions exist.
                runCatching {
                    val userId = sessionStore.currentSession()?.userId
                    if (userId != null) {
                        val contactsStore = com.telefam.forrum.data.contacts.ContactsLocalStore(applicationContext)
                        if (contactsStore.pendingMutations(userId).isNotEmpty()) {
                            com.telefam.forrum.data.contacts.ContactsSyncWorker.enqueueConnectedSync(applicationContext)
                        }
                        val profileStore = com.telefam.forrum.data.profile.OwnerProfileLocalStore(applicationContext)
                        if (profileStore.pendingMutations(userId).isNotEmpty()) {
                            com.telefam.forrum.data.profile.OwnerProfileSyncWorker.enqueueConnectedSync(applicationContext)
                        }
                        val socialStore = com.telefam.forrum.data.profile.UserProfileLocalStore(applicationContext)
                        if (socialStore.pendingMutations(userId).isNotEmpty()) {
                            com.telefam.forrum.data.profile.SocialSafetySyncWorker.enqueueConnectedSync(applicationContext)
                        }
                    }
                }
                Result.success()
            }
            RefreshOutcome.Revoked,
            RefreshOutcome.NoSession -> Result.success()
            RefreshOutcome.TransientFailure -> Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "telefam_session_periodic_sync"
        private const val RECONNECT_WORK_NAME = "telefam_session_reconnect_sync"

        private val connectedConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun schedulePeriodicSync(context: Context) {
            val request = PeriodicWorkRequestBuilder<SessionSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(connectedConstraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun enqueueImmediateConnectedSync(context: Context) {
            val request = OneTimeWorkRequestBuilder<SessionSyncWorker>()
                .setConstraints(connectedConstraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                RECONNECT_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelAll(context: Context) {
            val manager = WorkManager.getInstance(context.applicationContext)
            manager.cancelUniqueWork(PERIODIC_WORK_NAME)
            manager.cancelUniqueWork(RECONNECT_WORK_NAME)
        }
    }
}
