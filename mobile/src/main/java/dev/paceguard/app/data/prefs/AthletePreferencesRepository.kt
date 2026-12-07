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
import dev.paceguard.app.health.HealthConnectStatsSnapshot
import dev.paceguard.app.ui.theme.AppAppearanceConfig
import dev.paceguard.app.ui.theme.AppColorScheme
import dev.paceguard.app.ui.theme.AppThemeMode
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

data class IntervalsIcuConfig(
    val enabled: Boolean = true,
    val athleteId: String = "0",
    val apiKey: String = "",
    val syncDaysAhead: Int = 14,
    val syncIntervalHours: Int = 3,
    val syncProfileAndZones: Boolean = true,
    val syncLibraryWorkouts: Boolean = true,
    val autoPushToWatch: Boolean = true,
    val lastSyncedEpochMs: Long = 0L,
    val lastSyncSummary: String? = null,
    val lastSyncError: String? = null
)

@Singleton
class AthletePreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
    private val secretCipher: SecretCipher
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
        val INTERVALS_ENABLED = booleanPreferencesKey("intervals_enabled")
        val INTERVALS_ATHLETE_ID = stringPreferencesKey("intervals_athlete_id")
        val INTERVALS_API_KEY_ENC = stringPreferencesKey("intervals_api_key_enc")
        val INTERVALS_DAYS_AHEAD = intPreferencesKey("intervals_days_ahead")
        val INTERVALS_SYNC_INTERVAL_HOURS = intPreferencesKey("intervals_sync_interval_hours")
        val INTERVALS_SYNC_PROFILE = booleanPreferencesKey("intervals_sync_profile")
        val INTERVALS_SYNC_LIBRARY = booleanPreferencesKey("intervals_sync_library")
        val INTERVALS_AUTO_PUSH_WATCH = booleanPreferencesKey("intervals_auto_push_watch")
        val INTERVALS_LAST_SYNC_MS = longPreferencesKey("intervals_last_sync_ms")
        val INTERVALS_LAST_SUMMARY = stringPreferencesKey("intervals_last_summary")
        val INTERVALS_LAST_ERROR = stringPreferencesKey("intervals_last_error")
        val LAST_HC_SYNC_MS = longPreferencesKey("last_hc_sync_ms")
        val HC_STATS_SNAPSHOT_JSON = stringPreferencesKey("hc_stats_snapshot_json")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val APP_COLOR_SCHEME = stringPreferencesKey("app_color_scheme")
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

    val lastHcSyncMsFlow: Flow<Long> = context.paceGuardDataStore.data.map { prefs ->
        prefs[Keys.LAST_HC_SYNC_MS] ?: 0L
    }

    val hcStatsSnapshotFlow: Flow<HealthConnectStatsSnapshot?> = context.paceGuardDataStore.data.map { prefs ->
        prefs[Keys.HC_STATS_SNAPSHOT_JSON]?.let { raw ->
            runCatching { json.decodeFromString<HealthConnectStatsSnapshot>(raw) }.getOrNull()
        }
    }

    val appearanceFlow: Flow<AppAppearanceConfig> = context.paceGuardDataStore.data.map { prefs ->
        val mode = prefs[Keys.APP_THEME_MODE]?.let { raw ->
            runCatching { AppThemeMode.valueOf(raw) }.getOrNull()
        } ?: AppThemeMode.DARK
        val scheme = prefs[Keys.APP_COLOR_SCHEME]?.let { raw ->
            runCatching { AppColorScheme.valueOf(raw) }.getOrNull()
        } ?: AppColorScheme.SIGNAL_LIME
        AppAppearanceConfig(themeMode = mode, colorScheme = scheme)
    }

    val byokConfigFlow: Flow<ByokConfig> = context.paceGuardDataStore.data.map { prefs ->
        ByokConfig(
            enabled = prefs[Keys.BYOK_ENABLED] ?: false,
            endpoint = prefs[Keys.BYOK_ENDPOINT] ?: "",
            apiKey = prefs[Keys.BYOK_API_KEY] ?: ""
        )
    }

    val intervalsIcuConfigFlow: Flow<IntervalsIcuConfig> = context.paceGuardDataStore.data.map { prefs ->
        IntervalsIcuConfig(
            enabled = prefs[Keys.INTERVALS_ENABLED] ?: true,
            athleteId = prefs[Keys.INTERVALS_ATHLETE_ID]?.ifBlank { null } ?: "0",
            apiKey = prefs[Keys.INTERVALS_API_KEY_ENC]?.let { secretCipher.decrypt(it) } ?: "",
            syncDaysAhead = (prefs[Keys.INTERVALS_DAYS_AHEAD] ?: 14).coerceIn(1, 30),
            syncIntervalHours = (prefs[Keys.INTERVALS_SYNC_INTERVAL_HOURS] ?: 3).coerceIn(2, 12),
            syncProfileAndZones = prefs[Keys.INTERVALS_SYNC_PROFILE] ?: true,
            syncLibraryWorkouts = prefs[Keys.INTERVALS_SYNC_LIBRARY] ?: true,
            autoPushToWatch = prefs[Keys.INTERVALS_AUTO_PUSH_WATCH] ?: true,
            lastSyncedEpochMs = prefs[Keys.INTERVALS_LAST_SYNC_MS] ?: 0L,
            lastSyncSummary = prefs[Keys.INTERVALS_LAST_SUMMARY],
            lastSyncError = prefs[Keys.INTERVALS_LAST_ERROR]
        )
    }

    suspend fun getProfile(): AthleteProfile = profileFlow.first()

    suspend fun getZones(): HeartRateZones = zonesFlow.first()

    suspend fun getAlertRules(): AlertRules = alertRulesFlow.first()

    suspend fun getAppearance(): AppAppearanceConfig = appearanceFlow.first()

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

    suspend fun setLastHcSyncMs(epochMs: Long) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.LAST_HC_SYNC_MS] = epochMs
        }
    }

    suspend fun getHcStatsSnapshot(): HealthConnectStatsSnapshot? {
        val raw = context.paceGuardDataStore.data.first()[Keys.HC_STATS_SNAPSHOT_JSON] ?: return null
        return runCatching { json.decodeFromString<HealthConnectStatsSnapshot>(raw) }.getOrNull()
    }

    suspend fun saveHcStatsSnapshot(snapshot: HealthConnectStatsSnapshot) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.HC_STATS_SNAPSHOT_JSON] = json.encodeToString(snapshot)
        }
    }

    suspend fun saveThemeMode(mode: AppThemeMode) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.APP_THEME_MODE] = mode.name
        }
    }

    suspend fun saveColorScheme(scheme: AppColorScheme) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.APP_COLOR_SCHEME] = scheme.name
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

    suspend fun getIntervalsIcuConfig(): IntervalsIcuConfig = intervalsIcuConfigFlow.first()

    suspend fun saveIntervalsIcuConfig(config: IntervalsIcuConfig) {
        context.paceGuardDataStore.edit { prefs ->
            prefs[Keys.INTERVALS_ENABLED] = config.enabled
            prefs[Keys.INTERVALS_ATHLETE_ID] = config.athleteId.trim().ifBlank { "0" }
            val trimmedKey = config.apiKey.trim()
            if (trimmedKey.isEmpty()) {
                prefs.remove(Keys.INTERVALS_API_KEY_ENC)
            } else {
                prefs[Keys.INTERVALS_API_KEY_ENC] = secretCipher.encrypt(trimmedKey)
            }
            prefs[Keys.INTERVALS_DAYS_AHEAD] = config.syncDaysAhead.coerceIn(1, 30)
            prefs[Keys.INTERVALS_SYNC_INTERVAL_HOURS] = config.syncIntervalHours.coerceIn(2, 12)
            prefs[Keys.INTERVALS_SYNC_PROFILE] = config.syncProfileAndZones
            prefs[Keys.INTERVALS_SYNC_LIBRARY] = config.syncLibraryWorkouts
            prefs[Keys.INTERVALS_AUTO_PUSH_WATCH] = config.autoPushToWatch
        }
    }

    suspend fun updateIntervalsSyncStatus(
        epochMs: Long,
        summary: String?,
        error: String?
    ) {
        context.paceGuardDataStore.edit { prefs ->
            if (epochMs > 0L) {
                prefs[Keys.INTERVALS_LAST_SYNC_MS] = epochMs
            }
            if (summary != null) {
                prefs[Keys.INTERVALS_LAST_SUMMARY] = summary
            } else {
                prefs.remove(Keys.INTERVALS_LAST_SUMMARY)
            }
            if (error != null) {
                prefs[Keys.INTERVALS_LAST_ERROR] = error
            } else {
                prefs.remove(Keys.INTERVALS_LAST_ERROR)
            }
        }
    }
}
