package dev.paceguard.app.intervals

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.data.local.WorkoutEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.wearsync.WatchSyncRepository
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.intervals.IntervalsIcuMapper
import dev.paceguard.shared.model.SOURCE_INTERVALS_ICU
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class IntervalsSyncResult(
    val syncedWorkoutsCount: Int,
    val profileUpdated: Boolean,
    val pushedToWatch: Boolean,
    val summary: String
)

object IntervalsReconciliation {
    fun staleWorkoutIds(existingIds: Collection<String>, syncedIds: Collection<String>): List<String> {
        val syncedSet = syncedIds.toSet()
        return existingIds.filter { it !in syncedSet }
    }
}

@Singleton
class IntervalsIcuSyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiClient: IntervalsIcuApiClient,
    private val prefsRepo: AthletePreferencesRepository,
    private val workoutDao: WorkoutDao,
    private val watchSyncRepository: WatchSyncRepository,
    private val json: Json
) {
    private val syncMutex = Mutex()

    suspend fun syncNow(): Result<IntervalsSyncResult> = syncMutex.withLock {
        val config = prefsRepo.getIntervalsIcuConfig()
        val apiKey = config.apiKey.trim()
        if (apiKey.isEmpty()) {
            val msg = "API key required"
            prefsRepo.updateIntervalsSyncStatus(0L, config.lastSyncSummary, msg)
            return@withLock Result.failure(IllegalStateException(msg))
        }

        val athleteId = config.athleteId.trim().ifBlank { "0" }
        val nowMs = System.currentTimeMillis()
        val today = LocalDate.now()

        return@withLock runCatching {
            val athlete = apiClient.getAthlete(athleteId, apiKey)
            val wellness = apiClient.getWellness(athleteId, apiKey, today.toString())

            var activeProfile = prefsRepo.getProfile()
            var activeZones = prefsRepo.getZones()
            var profileUpdated = false

            if (config.syncProfileAndZones) {
                val (mappedProfile, mappedZones) = IntervalsIcuMapper.mapProfileAndZones(
                    currentProfile = activeProfile,
                    currentZones = activeZones,
                    athlete = athlete,
                    wellness = wellness,
                    nowEpochMs = nowMs
                )
                prefsRepo.saveProfile(mappedProfile)
                prefsRepo.saveZones(mappedZones)
                activeProfile = mappedProfile
                activeZones = mappedZones
                profileUpdated = true
            }

            val oldestIso = "${today.minusDays(1)}T00:00:00"
            val newestIso = "${today.plusDays(config.syncDaysAhead.coerceIn(1, 30).toLong())}T23:59:59"
            val events = apiClient.getPlannedWorkouts(athleteId, apiKey, oldestIso, newestIso)

            val scheduledPlans = events.mapNotNull { event ->
                IntervalsIcuMapper.mapEventToWorkoutPlan(
                    event = event,
                    profile = activeProfile,
                    zones = activeZones,
                    nowEpochMs = nowMs
                )
            }

            val libraryPlans = if (config.syncLibraryWorkouts) {
                val rootLibrary = runCatching { apiClient.getLibraryWorkouts(athleteId, apiKey) }.getOrDefault(emptyList())
                val folders = apiClient.getLibraryFolders(athleteId, apiKey)
                val folderNames = folders.mapNotNull { folder ->
                    folder.name?.trim()?.takeIf { it.isNotEmpty() }?.let { folder.id to it }
                }.toMap()
                val folderChildren = folders.flatMap { folder ->
                    folder.children.orEmpty().map { child ->
                        child.copy(folder_id = child.folder_id ?: folder.id)
                    }
                }
                val combinedById = (rootLibrary + folderChildren)
                    .groupBy { it.id }
                    .values
                    .map { group ->
                        group.firstOrNull { !it.workout_doc?.steps.isNullOrEmpty() } ?: group.first()
                    }
                combinedById.mapNotNull { libWorkout ->
                    IntervalsIcuMapper.mapLibraryWorkoutToWorkoutPlan(
                        workout = libWorkout,
                        profile = activeProfile,
                        zones = activeZones,
                        folderName = libWorkout.folder_id?.let { folderNames[it] },
                        nowEpochMs = nowMs
                    )
                }
            } else {
                emptyList()
            }

            val mappedPlans = (scheduledPlans + libraryPlans).distinctBy { it.id }

            val existingExternal = workoutDao.getByExternalSource(SOURCE_INTERVALS_ICU)
            val staleIds = IntervalsReconciliation.staleWorkoutIds(
                existingIds = existingExternal.map { it.id },
                syncedIds = mappedPlans.map { it.id }
            )
            staleIds.forEach { workoutDao.deleteById(it) }

            if (mappedPlans.isNotEmpty()) {
                val entities = mappedPlans.map { plan ->
                    WorkoutEntity(
                        id = plan.id,
                        name = plan.name,
                        planJson = json.encodeToString(plan),
                        updatedAtEpochMs = nowMs,
                        isStarterTemplate = false,
                        scheduledDateIso = plan.scheduledDateIso,
                        externalSource = plan.externalSource,
                        externalId = plan.externalId
                    )
                }
                workoutDao.upsertAll(entities)
            }

            var pushedToWatch = false
            if (config.autoPushToWatch) {
                val allPlans = workoutDao.getAll().mapNotNull { entity ->
                    runCatching { json.decodeFromString<WorkoutPlan>(entity.planJson) }.getOrNull()
                }
                val pushRes = watchSyncRepository.pushAllToWatch(
                    profile = activeProfile,
                    zones = activeZones,
                    rules = prefsRepo.getAlertRules(),
                    workouts = allPlans
                )
                pushedToWatch = pushRes.getOrNull()?.isConnected == true
            }

            val summary = buildString {
                if (config.syncLibraryWorkouts) {
                    append("${scheduledPlans.size} SCHEDULED • ${libraryPlans.size} LIBRARY")
                } else {
                    append("${scheduledPlans.size} RUN WORKOUT${if (scheduledPlans.size == 1) "" else "S"}")
                }
                if (profileUpdated) append(" • ZONES SYNCED")
                if (pushedToWatch) append(" • WATCH UPDATED")
            }
            prefsRepo.updateIntervalsSyncStatus(
                epochMs = nowMs,
                summary = summary,
                error = null
            )
            PaceGuardWidgetUpdater.requestRefreshAsync(context)

            IntervalsSyncResult(
                syncedWorkoutsCount = mappedPlans.size,
                profileUpdated = profileUpdated,
                pushedToWatch = pushedToWatch,
                summary = summary
            )
        }.onFailure { err ->
            prefsRepo.updateIntervalsSyncStatus(
                epochMs = config.lastSyncedEpochMs,
                summary = config.lastSyncSummary,
                error = err.message ?: "Sync failed"
            )
        }
    }
}
