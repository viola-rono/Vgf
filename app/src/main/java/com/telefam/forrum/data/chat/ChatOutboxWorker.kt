package com.telefam.forrum.data.chat

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import java.util.concurrent.TimeUnit

/**
 * Reliable background WorkManager job that retries queued offline E2EE messages
 * even when the app is closed, until the server acknowledges every message.
 * Bound strictly to expectedOwnerId so a logged-out account's outbox can never
 * run under a different account's session token.
 */
class ChatOutboxWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionStore = SecureSessionStore.getInstance(applicationContext)
        val session = sessionStore.reloadFromDisk() ?: return Result.success()
        val expectedOwnerId = inputData.getString(KEY_OWNER_USER_ID)
        if (!expectedOwnerId.isNullOrBlank() && expectedOwnerId != session.userId) {
            // Account switched or logged out — never leak queued messages across accounts.
            return Result.success()
        }
        val apiClient = TelefamApiClient(sessionStore)
        val db = TelefamChatDatabase.getInstance(applicationContext)
        val signal = SignalProtocolManager(applicationContext)
        val repo = ChatRepository(
            context = applicationContext,
            chatApi = apiClient.chatApi,
            db = db,
            signal = signal,
            sessionStore = sessionStore,
            wsBaseUrl = apiClient.apiBaseUrl
        )
        val remaining = repo.flushOutboxBlocking(session.userId)
        return if (remaining > 0) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK = "telefam_chat_outbox_sync"
        private const val KEY_OWNER_USER_ID = "owner_user_id"

        fun enqueue(context: Context, ownerUserId: String) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<ChatOutboxWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_OWNER_USER_ID to ownerUserId))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
        }
    }
}
