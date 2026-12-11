package dev.paceguard.app.health

import android.content.Context
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import java.util.concurrent.TimeUnit

@HiltWorker
class HealthConnectSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val healthConnectManager: HealthConnectManager
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (healthConnectManager.checkAvailability() != HcAvailability.AVAILABLE) {
            return Result.success()
        }
        val granted = healthConnectManager.getGrantedPermissions()
        val canReadExercise = HealthPermission.getReadPermission(ExerciseSessionRecord::class) in granted
        val canReadStats = HealthConnectManager.STATS_READ_PERMISSIONS.any { it in granted }
        if (!canReadExercise && !canReadStats) {
            return Result.success()
        }

        return try {
            if (canReadExercise) {
                healthConnectManager.syncIncremental()
            } else {
                healthConnectManager.syncDailyHealthStats()
            }
            PaceGuardWidgetUpdater.updateAllWidgets(applicationContext)
            Result.success()
        } catch (_: SecurityException) {
            // Background Health Connect read permission not granted yet; avoid retry loop
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val DEFAULT_INTERVAL_HOURS = 3L
        private const val PERIODIC_WORK_NAME = "paceguard_hc_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "paceguard_hc_immediate_sync"

        fun schedulePeriodic(
            context: Context,
            intervalHours: Long = DEFAULT_INTERVAL_HOURS,
            policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP
        ) {
            val hours = intervalHours.coerceIn(1L, 24L)
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<HealthConnectSyncWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                policy,
                request
            )
        }

        fun triggerNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<HealthConnectSyncWorker>().build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
