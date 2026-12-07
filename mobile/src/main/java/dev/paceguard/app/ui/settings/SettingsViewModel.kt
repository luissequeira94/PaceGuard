package dev.paceguard.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.data.prefs.IntervalsIcuConfig
import dev.paceguard.app.intervals.IntervalsIcuSyncRepository
import dev.paceguard.app.intervals.IntervalsIcuSyncWorker
import dev.paceguard.app.ui.theme.AppAppearanceConfig
import dev.paceguard.app.ui.theme.AppColorScheme
import dev.paceguard.app.ui.theme.AppThemeMode
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.DistanceUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsRepo: AthletePreferencesRepository,
    private val intervalsSyncRepo: IntervalsIcuSyncRepository
) : ViewModel() {

    val appearance: StateFlow<AppAppearanceConfig> = prefsRepo.appearanceFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppAppearanceConfig())

    val profile: StateFlow<AthleteProfile> = prefsRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AthleteProfile())

    val alertRules: StateFlow<AlertRules> = prefsRepo.alertRulesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlertRules())

    val intervalsConfig: StateFlow<IntervalsIcuConfig> = prefsRepo.intervalsIcuConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IntervalsIcuConfig())

    private val _isSyncingIntervals = MutableStateFlow(false)
    val isSyncingIntervals: StateFlow<Boolean> = _isSyncingIntervals.asStateFlow()

    private val _intervalsStatusMessage = MutableStateFlow<String?>(null)
    val intervalsStatusMessage: StateFlow<String?> = _intervalsStatusMessage.asStateFlow()

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            prefsRepo.saveThemeMode(mode)
            PaceGuardWidgetUpdater.requestRefreshAsync(context)
        }
    }

    fun setColorScheme(scheme: AppColorScheme) {
        viewModelScope.launch {
            prefsRepo.saveColorScheme(scheme)
            PaceGuardWidgetUpdater.requestRefreshAsync(context)
        }
    }

    fun setDistanceUnit(unit: DistanceUnit) {
        viewModelScope.launch {
            val current = prefsRepo.getProfile()
            if (current.distanceUnit != unit) {
                prefsRepo.saveProfile(current.copy(distanceUnit = unit))
                PaceGuardWidgetUpdater.requestRefreshAsync(context)
            }
        }
    }

    fun setDailyStepGoal(goal: Int) {
        viewModelScope.launch {
            val clamped = goal.coerceIn(1_000, 100_000)
            val current = prefsRepo.getProfile()
            if (current.dailyStepGoal != clamped) {
                prefsRepo.saveProfile(current.copy(dailyStepGoal = clamped))
                PaceGuardWidgetUpdater.requestRefreshAsync(context)
            }
        }
    }

    fun saveAlertRules(rules: AlertRules) {
        viewModelScope.launch {
            prefsRepo.saveAlertRules(rules)
        }
    }

    fun saveIntervalsConfig(config: IntervalsIcuConfig) {
        viewModelScope.launch {
            prefsRepo.saveIntervalsIcuConfig(config)
            applyPeriodicSchedule(config)
            _intervalsStatusMessage.value = if (config.enabled && config.apiKey.isNotBlank()) {
                "INTERVALS.ICU SAVED • AUTO EVERY ${config.syncIntervalHours}H"
            } else {
                "INTERVALS.ICU CONFIG SAVED"
            }
        }
    }

    fun syncIntervalsNow(pendingConfig: IntervalsIcuConfig? = null) {
        if (_isSyncingIntervals.value) return
        viewModelScope.launch {
            _isSyncingIntervals.value = true
            _intervalsStatusMessage.value = "SYNCING INTERVALS.ICU..."
            if (pendingConfig != null) {
                prefsRepo.saveIntervalsIcuConfig(pendingConfig)
                applyPeriodicSchedule(pendingConfig)
            }
            val result = intervalsSyncRepo.syncNow()
            _intervalsStatusMessage.value = result.fold(
                onSuccess = { it.summary },
                onFailure = { "SYNC FAILED: ${it.message ?: "UNKNOWN ERROR"}" }
            )
            _isSyncingIntervals.value = false
        }
    }

    private fun applyPeriodicSchedule(config: IntervalsIcuConfig) {
        if (config.enabled && config.apiKey.isNotBlank()) {
            IntervalsIcuSyncWorker.schedulePeriodic(context, config.syncIntervalHours.toLong())
        } else {
            IntervalsIcuSyncWorker.cancelPeriodic(context)
        }
    }
}
