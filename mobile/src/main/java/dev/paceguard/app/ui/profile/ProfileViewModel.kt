package dev.paceguard.app.ui.profile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.local.FootwearDao
import dev.paceguard.app.data.local.FootwearEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.health.HcAvailability
import dev.paceguard.app.health.HealthConnectManager
import dev.paceguard.app.health.HealthConnectStatsSnapshot
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.engine.HeartRateZoneCalculator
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
    private val healthConnectManager: HealthConnectManager
) : ViewModel() {

    val profile: StateFlow<AthleteProfile> = prefsRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AthleteProfile())

    val zones: StateFlow<HeartRateZones> = prefsRepo.zonesFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            HeartRateZoneCalculator.calculateKarvonenZones(56, 188)
        )

    val footwear: StateFlow<List<FootwearEntity>> = footwearDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hcStats: StateFlow<HealthConnectStatsSnapshot?> = prefsRepo.hcStatsSnapshotFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isSyncingHealth = MutableStateFlow(false)
    val isSyncingHealth: StateFlow<Boolean> = _isSyncingHealth.asStateFlow()

    val hcAvailability: HcAvailability
        get() = healthConnectManager.checkAvailability()

    init {
        refreshHealthStats(force = false)
    }

    fun refreshHealthStats(force: Boolean = true) {
        if (_isSyncingHealth.value) return
        viewModelScope.launch {
            if (!force) {
                val cached = prefsRepo.getHcStatsSnapshot()
                val staleMs = 15 * 60 * 1000L
                val isFresh = cached != null &&
                    cached.hasAnyHealthPermission &&
                    (System.currentTimeMillis() - cached.syncedAtEpochMs) <= staleMs
                if (isFresh) return@launch
            }
            _isSyncingHealth.value = true
            try {
                runCatching { healthConnectManager.syncDailyHealthStats() }
                PaceGuardWidgetUpdater.requestRefreshAsync(context)
            } finally {
                _isSyncingHealth.value = false
            }
        }
    }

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
