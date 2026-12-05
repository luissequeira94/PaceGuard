package dev.paceguard.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.paceguard.app.data.local.FootwearDao
import dev.paceguard.app.data.local.FootwearEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.data.prefs.ByokConfig
import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.TorsionalFeel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val prefsRepo: AthletePreferencesRepository,
    private val footwearDao: FootwearDao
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

    val footwear: StateFlow<List<FootwearEntity>> = footwearDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun saveProfile(updated: AthleteProfile) {
        viewModelScope.launch {
            prefsRepo.saveProfile(updated)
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

    fun addOrUpdateShoe(
        existingId: String? = null,
        modelName: String,
        stackHeightMm: Int,
        heelDropMm: Int,
        torsionalFeel: TorsionalFeel,
        initialKm: Double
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
