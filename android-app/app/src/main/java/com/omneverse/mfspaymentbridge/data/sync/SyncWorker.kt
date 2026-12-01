package com.omneverse.mfspaymentbridge.data.sync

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
import com.omneverse.mfspaymentbridge.OmneApp
import java.util.concurrent.TimeUnit

/**
 * Durable background sync.
 * - Constraints: network connected (no charging/battery requirement, so a
 *   payment sync is not delayed by the charger state).
 * - Exponential backoff, starting at 30s, capped by WorkManager.
 * - Periodic 15-minute heartbeat/sync keeps the queue draining even if
 *   the app is killed; a one-time expedited request is enqueued on every
 *   newly parsed SMS.
 * - WorkManager persists the queue across process death and reboot
 *   (BootReceiver re-enqueues the periodic work after BOOT_COMPLETED).
 */
class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as OmneApp).container.syncRepository
        return when (val outcome = repo.syncPending()) {
            is SyncOutcome.Ok -> {
                (applicationContext as OmneApp).container.settingsStore
                    .setLastSync(System.currentTimeMillis())
                Result.success()
            }
            is SyncOutcome.Failed -> if (outcome.permanent) Result.failure() else Result.retry()
        }
    }

    companion object {
        const val UNIQUE_PERIODIC = "omne-periodic-sync"
        const val UNIQUE_IMMEDIATE = "omne-immediate-sync"

        fun enqueueImmediate(context: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_IMMEDIATE, ExistingWorkPolicy.REPLACE, req
            )
        }

        fun enqueuePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req
            )
        }
    }
}
