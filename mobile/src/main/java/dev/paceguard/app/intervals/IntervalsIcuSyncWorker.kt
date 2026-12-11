package dev.paceguard.app.intervals

import android.content.Context
import androidx.hilt.work.HiltWorker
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
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import java.util.concurrent.TimeUnit

@HiltWorker
class IntervalsIcuSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val prefsRepo: AthletePreferencesRepository,
    private val syncRepository: IntervalsIcuSyncRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val config = prefsRepo.getIntervalsIcuConfig()
        if (!config.enabled || config.apiKey.isBlank()) {
            return Result.success()
        }
        return syncRepository.syncNow().fold(
            onSuccess = {
                PaceGuardWidgetUpdater.updateAllWidgets(applicationContext)
                Result.success()
            },
            onFailure = { err ->
                val msg = err.message.orEmpty()
                val isAuthOrConfigError = msg.contains("401") ||
                    msg.contains("403") ||
                    msg.contains("404") ||
                    msg.contains("API key", ignoreCase = true)
                if (isAuthOrConfigError) Result.success() else Result.retry()
            }
        )
    }

    companion object {
        const val DEFAULT_INTERVAL_HOURS = 3L
        private const val PERIODIC_WORK_NAME = "paceguard_intervals_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "paceguard_intervals_immediate_sync"

        fun schedulePeriodic(
            context: Context,
            intervalHours: Long = DEFAULT_INTERVAL_HOURS,
            policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.UPDATE
        ) {
            val hours = intervalHours.coerceIn(1L, 24L)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<IntervalsIcuSyncWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                policy,
                request
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_WORK_NAME)
        }

        fun triggerNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<IntervalsIcuSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
