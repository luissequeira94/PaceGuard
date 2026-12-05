package dev.paceguard.app.ui.profile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.local.FootwearDao
import dev.paceguard.app.data.local.FootwearEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.data.prefs.ByokConfig
import dev.paceguard.app.data.prefs.IntervalsIcuConfig
import dev.paceguard.app.intervals.IntervalsIcuSyncRepository
import dev.paceguard.app.intervals.IntervalsIcuSyncWorker
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.TorsionalFeel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsRepo: AthletePreferencesRepository,
    private val footwearDao: FootwearDao,
    private val intervalsSyncRepo: IntervalsIcuSyncRepository
) : ViewModel() {

    val profile: StateFlow<AthleteProfile> = prefsRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AthleteProfile())

    val zones: StateFlow<HeartRateZones> = prefsRepo.zonesFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            HeartRateZoneCalculator.calculateKarvonenZones(56, 188)
        )

    val alertRules: StateFlow<AlertRules> = prefsRepo.alertRulesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlertRules())

    val byokConfig: StateFlow<ByokConfig> = prefsRepo.byokConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ByokConfig())

    val intervalsConfig: StateFlow<IntervalsIcuConfig> = prefsRepo.intervalsIcuConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IntervalsIcuConfig())

    private val _isSyncingIntervals = MutableStateFlow(false)
    val isSyncingIntervals: StateFlow<Boolean> = _isSyncingIntervals.asStateFlow()

    private val _intervalsStatusMessage = MutableStateFlow<String?>(null)
    val intervalsStatusMessage: StateFlow<String?> = _intervalsStatusMessage.asStateFlow()

    val footwear: StateFlow<List<FootwearEntity>> = footwearDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun saveProfile(updated: AthleteProfile) {
        viewModelScope.launch {
            prefsRepo.saveProfile(updated)
            PaceGuardWidgetUpdater.requestRefreshAsync(context)
        }
    }

    fun saveZones(updated: HeartRateZones) {
        viewModelScope.launch {
            prefsRepo.saveZones(updated)
        }
    }

    fun resetZonesToKarvonen() {
        viewModelScope.launch {
            prefsRepo.resetZonesToKarvonen()
        }
    }

    fun saveAlertRules(rules: AlertRules) {
        viewModelScope.launch {
            prefsRepo.saveAlertRules(rules)
        }
    }

    fun saveByokConfig(config: ByokConfig) {
        viewModelScope.launch {
            prefsRepo.saveByokConfig(config)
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

    fun addOrUpdateShoe(
        existingId: String? = null,
        modelName: String,
        stackHeightMm: Int,
        heelDropMm: Int,
        torsionalFeel: TorsionalFeel,
        initialKm: Double,
        maxKm: Double = 600.0
    ) {
        viewModelScope.launch {
            val prev = existingId?.let { footwearDao.getById(it) }
            footwearDao.upsert(
                FootwearEntity(
                    id = existingId ?: UUID.randomUUID().toString(),
                    modelName = modelName.trim(),
                    stackHeightMm = stackHeightMm,
                    heelDropMm = heelDropMm,
                    torsionalFeel = torsionalFeel.name,
                    initialKm = initialKm,
                    loggedKm = prev?.loggedKm ?: 0.0,
                    maxKm = maxKm.coerceAtLeast(100.0),
                    isRetired = prev?.isRetired ?: false,
                    createdAtEpochMs = prev?.createdAtEpochMs ?: System.currentTimeMillis()
                )
            )
        }
    }

    fun toggleRetireShoe(shoe: FootwearEntity) {
        viewModelScope.launch {
            footwearDao.upsert(shoe.copy(isRetired = !shoe.isRetired))
        }
    }

    fun deleteShoe(id: String) {
        viewModelScope.launch {
            footwearDao.deleteById(id)
        }
    }
}
