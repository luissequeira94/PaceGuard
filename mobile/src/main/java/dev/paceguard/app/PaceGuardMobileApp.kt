package dev.paceguard.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import dagger.hilt.android.HiltAndroidApp
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.health.HealthConnectSyncWorker
import dev.paceguard.app.intervals.IntervalsIcuSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class PaceGuardMobileApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var prefsRepo: AthletePreferencesRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        HealthConnectSyncWorker.schedulePeriodic(this)
        appScope.launch {
            val config = runCatching { prefsRepo.getIntervalsIcuConfig() }.getOrNull()
            if (config != null && config.enabled && config.apiKey.isNotBlank()) {
                IntervalsIcuSyncWorker.schedulePeriodic(
                    this@PaceGuardMobileApp,
                    config.syncIntervalHours.toLong(),
                    policy = ExistingPeriodicWorkPolicy.KEEP
                )
            }
        }
    }
}
