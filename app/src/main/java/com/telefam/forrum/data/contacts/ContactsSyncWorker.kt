package com.telefam.forrum.data.contacts

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.telefam.forrum.data.network.NetworkMonitor
import com.telefam.forrum.data.network.RefreshOutcome
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import java.util.concurrent.TimeUnit

/**
 * Background worker with exponential backoff that flushes queued offline follow mutations,
 * updates coarse device discovery signals, and refreshes the encrypted Contacts cache
 * (including fresh signed avatar URLs) once connectivity returns.
 */
class ContactsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionStore = SecureSessionStore.getInstance(applicationContext)
        val session = sessionStore.currentSession() ?: return Result.success()

        val apiClient = TelefamApiClient(sessionStore)
        val refreshOutcome = apiClient.refreshSessionIfNeededBlocking(minRemainingSeconds = 120L)
        if (refreshOutcome is RefreshOutcome.Revoked || refreshOutcome is RefreshOutcome.NoSession) {
            return Result.success()
        }
        if (refreshOutcome is RefreshOutcome.TransientFailure) {
            return Result.retry()
        }

        val repo = ContactsRepository(
            context = applicationContext,
            api = apiClient.authApi,
            localStore = ContactsLocalStore(applicationContext),
            networkMonitor = NetworkMonitor(applicationContext)
        )

        val needsRetry = repo.flushPendingAndSyncSignals(session.userId)
        if (needsRetry) {
            return Result.retry()
        }

        // Silently refresh default ALL cache so fresh signed avatar URLs are ready offline.
        repo.fetchContacts(
            ownerUserId = session.userId,
            tab = ContactsTab.ALL,
            sort = ContactsSort.DEFAULT,
            query = "",
            offset = 0,
            limit = 30
        )
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "telefam_contacts_outbox_sync"

        private val connectedConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun enqueueConnectedSync(context: Context) {
            val request = OneTimeWorkRequestBuilder<ContactsSyncWorker>()
                .setConstraints(connectedConstraints)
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
