package com.example.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BoomApplication
import com.example.core.security.RedactedLogger
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job that creates a fresh AES-256-GCM encrypted backup
 * using the Keystore-wrapped auto-backup DEK and uploads it to the user's
 * Google Drive appDataFolder on unmetered Wi-Fi + healthy battery.
 */
class BoomAutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? BoomApplication ?: return Result.failure()
        val settings = app.preferences.snapshot()
        if (!settings.backupEnabled || !settings.autoBackupEnabled || !settings.recoveryKeyConfirmed) {
            return Result.success()
        }

        val token = app.backupManager.requestDriveAccessTokenSilently()
        if (token.isNullOrBlank()) {
            RedactedLogger.w("AutoBackupWorker", "Drive OAuth token unavailable for background run")
            return Result.retry()
        }

        val outcome = app.backupManager.runScheduledAutoBackup(token)
        return if (outcome.isSuccess) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "boom_periodic_encrypted_backup"

        fun buildRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true)
                .build()

            return PeriodicWorkRequestBuilder<BoomAutoBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
        }

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                buildRequest()
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
