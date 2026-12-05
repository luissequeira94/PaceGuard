package dev.paceguard.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.HeartRateZones
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.paceGuardDataStore: DataStore<Preferences> by preferencesDataStore(name = "paceguard_prefs")

data class ByokConfig(
    val enabled: Boolean = false,
    val endpoint: String = "",
    val apiKey: String = ""
)

@Singleton
class AthletePreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private object Keys {
        val PROFILE_JSON = stringPreferencesKey("athlete_profile_json")
        val ZONES_JSON = stringPreferencesKey("hr_zones_json")
        val ALERT_RULES_JSON = stringPreferencesKey("alert_rules_json")
        val HC_CHANGES_TOKEN = stringPreferencesKey("hc_changes_token")
        val LAST_WATCH_SYNC_MS = longPreferencesKey("last_watch_sync_ms")
        val HAS_SEEDED_TEMPLATES = booleanPreferencesKey("has_seeded_templates")
        val BYOK_ENABLED = booleanPreferencesKey("byok_enabled")
        val BYOK_ENDPOINT = stringPreferencesKey("byok_endpoint")
        val BYOK_API_KEY = stringPreferencesKey("byok_api_key")
        val HC_SYNC_REPAIR_VERSION = intPreferencesKey("hc_sync_repair_version")
    }

    val profileFlow: Flow<AthleteProfile> = context.paceGuardDataStore.data.map { prefs ->
        prefs[Keys.PROFILE_JSON]?.let { raw ->
            runCatching { json.decodeFromString<AthleteProfile>(raw) }.getOrNull()
        } ?: AthleteProfile()
    }

    val zonesFlow: Flow<HeartRateZones> = context.paceGuardDataStore.data.map { prefs ->
        val profile = prefs[Keys.PROFILE_JSON]?.let { raw ->
            runCatching { json.decodeFromString<AthleteProfile>(raw) }.getOrNull()
        } ?: AthleteProfile()
        val existing = prefs[Keys.ZONES_JSON]?.let { raw ->
            runCatching { json.decodeFromString<HeartRateZones>(raw) }.getOrNull()
        }
        HeartRateZoneCalculator.resolveZones(profile, existing)
    }

    val alertRulesFlow: Flow<AlertRules> = context.paceGuardDataStore.data.map { prefs ->
        prefs[Keys.ALERT_RULES_JSON]?.let { raw ->
            runCatching { json.decodeFromString<AlertRules>(raw) }.getOrNull()
        } ?: AlertRules()
    }

    val lastWatchSyncMsFlow: Flow<Long> = context.paceGuardDataStore.data.map { prefs ->
        prefs[Keys.LAST_WATCH_SYNC_MS] ?: 0L
    }

    val byokConfigFlow: Flow<ByokConfig> = context.paceGuardDataStore.data.map { prefs ->
        ByokConfig(
            enabled = prefs[Keys.BYOK_ENABLED] ?: false,
            endpoint = prefs[Keys.BYOK_ENDPOINT] ?: "",
            apiKey = prefs[Keys.BYOK_API_KEY] ?: ""
        )
    }

    suspend fun getProfile(): AthleteProfile = profileFlow.first()

    suspend fun getZones(): HeartRateZones = zonesFlow.first()

    suspend fun getAlertRules(): AlertRules = alertRulesFlow.first()

    suspend fun saveProfile(profile: AthleteProfile) {
        val updated = profile.copy(updatedAtEpochMs = System.currentTimeMillis())
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.PROFILE_JSON] = json.encodeToString(updated)
            val existingZones = prefs[Keys.ZONES_JSON]?.let {
                runCatching { json.decodeFromString<HeartRateZones>(it) }.getOrNull()
            }
            if (existingZones == null || !existingZones.isManualOverride) {
                val computed = HeartRateZoneCalculator.calculateKarvonenZones(updated.restingHr, updated.maxHr)
                prefs[Keys.ZONES_JSON] = json.encodeToString(computed)
            }
        }
    }

    suspend fun saveZones(zones: HeartRateZones) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.ZONES_JSON] = json.encodeToString(zones)
        }
    }

    suspend fun resetZonesToKarvonen() {
        val profile = getProfile()
        val computed = HeartRateZoneCalculator.calculateKarvonenZones(profile.restingHr, profile.maxHr)
        saveZones(computed)
    }

    suspend fun saveAlertRules(rules: AlertRules) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.ALERT_RULES_JSON] = json.encodeToString(rules)
        }
    }

    suspend fun getHcChangesToken(): String? =
        context.paceGuardDataStore.data.first()[Keys.HC_CHANGES_TOKEN]

    suspend fun saveHcChangesToken(token: String?) {
        context.paceGuardDataStore.edit { prefs ->
            if (token == null) {
                prefs.remove(Keys.HC_CHANGES_TOKEN)
            } else {
                prefs[Keys.HC_CHANGES_TOKEN] = token
            }
        }
    }

    suspend fun setLastWatchSyncMs(epochMs: Long) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.LAST_WATCH_SYNC_MS] = epochMs
        }
    }

    suspend fun hasSeededTemplates(): Boolean =
        context.paceGuardDataStore.data.first()[Keys.HAS_SEEDED_TEMPLATES] ?: false

    suspend fun markSeededTemplates() {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.HAS_SEEDED_TEMPLATES] = true
        }
    }

    suspend fun saveByokConfig(config: ByokConfig) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.BYOK_ENABLED] = config.enabled
            prefs[Keys.BYOK_ENDPOINT] = config.endpoint
            prefs[Keys.BYOK_API_KEY] = config.apiKey
        }
    }

    suspend fun getHcSyncRepairVersion(): Int =
        context.paceGuardDataStore.data.first()[Keys.HC_SYNC_REPAIR_VERSION] ?: 0

    suspend fun setHcSyncRepairVersion(version: Int) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.HC_SYNC_REPAIR_VERSION] = version
        }
    }
}
