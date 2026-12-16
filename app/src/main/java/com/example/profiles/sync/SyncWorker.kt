package com.example.profiles.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.profiles.ProfilesApp
import com.example.profiles.domain.SyncMode
import java.util.concurrent.TimeUnit

/**
 * Background sync. Runs only with internet (constraint); on failure retries with exponential backoff,
 * and after the last try tells the user the backup failed.
 * Every 15 min in Always mode, every 2 h in Manual mode.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val manager = (applicationContext as ProfilesApp).data.value?.syncManager ?: return Result.success()
        val lastAttempt = runAttemptCount >= MAX_RETRIES
        return when {
            manager.backgroundRun(lastAttempt) -> Result.success()
            lastAttempt -> Result.failure()
            else -> Result.retry()
        }
    }

    companion object {
        private const val NAME = "sync"
        private const val MAX_RETRIES = 3

        fun schedule(context: Context, enabled: Boolean, mode: SyncMode) {
            val work = WorkManager.getInstance(context)
            if (!enabled) {
                work.cancelUniqueWork(NAME)
                return
            }
            val minutes = if (mode == SyncMode.ALWAYS) 15L else 120L
            val request = PeriodicWorkRequestBuilder<SyncWorker>(minutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }
}
