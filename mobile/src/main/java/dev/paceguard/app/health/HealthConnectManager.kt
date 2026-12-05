package dev.paceguard.app.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.changes.DeletionChange
import androidx.health.connect.client.changes.UpsertionChange
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseLap
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseSegment
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Velocity
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.local.FootwearDao
import dev.paceguard.app.data.local.PendingSidecarLogDao
import dev.paceguard.app.data.local.RunSessionDao
import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.CadenceSample
import dev.paceguard.shared.model.DataSourceTag
import dev.paceguard.shared.model.HrSample
import dev.paceguard.shared.model.RunMode
import dev.paceguard.shared.model.SidecarSessionLog
import dev.paceguard.shared.model.SpeedSample
import dev.paceguard.shared.model.StandaloneSessionBundle
import dev.paceguard.shared.sync.DeterministicIdGenerator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlin.reflect.KClass

enum class HcAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

data class HcSyncSummary(
    val importedCount: Int,
    val mergedSidecarCount: Int,
    val statusMessage: String
)

@Singleton
class HealthConnectManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val runSessionDao: RunSessionDao,
    private val pendingSidecarLogDao: PendingSidecarLogDao,
    private val footwearDao: FootwearDao,
    private val prefsRepo: AthletePreferencesRepository,
    private val json: Json
) {
    companion object {
        private const val HC_PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
        private const val CURRENT_SYNC_REPAIR_VERSION = 2

        val CORE_READ_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(SpeedRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            HealthPermission.getReadPermission(StepsCadenceRecord::class),
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(WeightRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class)
        )

        val HISTORY_PERMISSION: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
        val BACKGROUND_READ_PERMISSION: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

        val WRITE_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getWritePermission(ExerciseSessionRecord::class),
            HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE,
            HealthPermission.getWritePermission(HeartRateRecord::class),
            HealthPermission.getWritePermission(SpeedRecord::class),
            HealthPermission.getWritePermission(DistanceRecord::class),
            HealthPermission.getWritePermission(StepsCadenceRecord::class)
        )

        val ALL_REQUESTABLE_PERMISSIONS: Set<String> =
            CORE_READ_PERMISSIONS + WRITE_PERMISSIONS + HISTORY_PERMISSION + BACKGROUND_READ_PERMISSION
    }

    fun checkAvailability(): HcAvailability {
        return when (HealthConnectClient.getSdkStatus(context, HC_PROVIDER_PACKAGE)) {
            HealthConnectClient.SDK_AVAILABLE -> HcAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HcAvailability.UPDATE_REQUIRED
            else -> HcAvailability.UNAVAILABLE
        }
    }

    fun buildInstallOrUpdateIntent(): Intent {
        val uriString = "market://details?id=$HC_PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding"
        return Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
            setPackage("com.android.vending")
            putExtra("overlay", true)
            putExtra("callerId", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun clientOrNull(): HealthConnectClient? {
        return if (checkAvailability() == HcAvailability.AVAILABLE) {
            HealthConnectClient.getOrCreate(context, HC_PROVIDER_PACKAGE)
        } else {
            null
        }
    }

    suspend fun getGrantedPermissions(): Set<String> {
        val client = clientOrNull() ?: return emptySet()
        return runCatching { client.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())
    }

    suspend fun syncIncremental(forceFullResync: Boolean = false): HcSyncSummary {
        val client = clientOrNull()
            ?: return HcSyncSummary(0, 0, "HEALTH CONNECT UNAVAILABLE")

        val granted = getGrantedPermissions()
        val canReadExercise = HealthPermission.getReadPermission(ExerciseSessionRecord::class) in granted
        if (!canReadExercise) {
            return HcSyncSummary(0, 0, "READ PERMISSION REQUIRED")
        }

        // 1. Sync latest Weight & Resting HR into AthleteProfile if permitted
        syncBiometricBaselines(client, granted)

        // 2. Check one-time repair / forced full re-sync
        val needsRepair = forceFullResync ||
            prefsRepo.getHcSyncRepairVersion() < CURRENT_SYNC_REPAIR_VERSION
        if (needsRepair) {
            prefsRepo.saveHcChangesToken(null)
        }

        var imported = 0
        var merged = 0
        val token = prefsRepo.getHcChangesToken()
        val sessionsToProcess = mutableListOf<ExerciseSessionRecord>()

        if (token != null) {
            var nextToken: String? = token
            var tokenExpired = false
            do {
                val currentToken = nextToken ?: break
                val resp = client.getChanges(currentToken)
                if (resp.changesTokenExpired) {
                    tokenExpired = true
                    break
                }
                resp.changes.forEach { change ->
                    when (change) {
                        is UpsertionChange -> {
                            val record = change.record as? ExerciseSessionRecord
                            if (record != null && isRunningType(record.exerciseType)) {
                                sessionsToProcess += record
                            }
                        }
                        is DeletionChange -> {
                            handleHcDeletion(change.recordId)
                        }
                    }
                }
                nextToken = resp.nextChangesToken
            } while (resp.hasMore)

            if (!tokenExpired && nextToken != null) {
                prefsRepo.saveHcChangesToken(nextToken)
            } else if (tokenExpired) {
                sessionsToProcess += readWindowedSessions(client, granted)
                refreshChangesToken(client)
            }
        } else {
            sessionsToProcess += readWindowedSessions(client, granted)
            refreshChangesToken(client)
        }

        // Process higher-priority sources first (e.g., PaceGuard / OHealth before Strava / Google Fit)
        val orderedSessions = sessionsToProcess
            .distinctBy { it.metadata.id }
            .sortedByDescending { RunDeduplicator.sourcePriority(it.metadata.dataOrigin.packageName) }

        for (session in orderedSessions) {
            val wasMerged = ingestExerciseSession(client, session, granted)
            imported++
            if (wasMerged) merged++
        }

        // Deduplicate any pre-existing duplicate rows and clean stale footwear sums
        deduplicateExistingRuns()
        merged += runPendingSidecarMergePass()
        recomputeAllFootwearMileage()

        if (needsRepair) {
            prefsRepo.setHcSyncRepairVersion(CURRENT_SYNC_REPAIR_VERSION)
        }
        prefsRepo.setLastHcSyncMs(System.currentTimeMillis())

        val label = when {
            needsRepair -> "REPAIRED & SYNCED $imported RUNS"
            imported > 0 -> "SYNCED $imported RUNS"
            else -> "UP TO DATE"
        }
        return HcSyncSummary(imported, merged, label)
    }

    private suspend fun handleHcDeletion(deletedRecordId: String) {
        val matching = runSessionDao.getAll().filter {
            deletedRecordId in RunDeduplicator.allLinkedHcIds(it)
        }
        for (run in matching) {
            val remaining = RunDeduplicator.allLinkedHcIds(run) - deletedRecordId
            if (remaining.isEmpty()) {
                runSessionDao.deleteById(run.id)
            } else {
                runSessionDao.upsert(
                    run.copy(
                        healthConnectId = if (run.healthConnectId == deletedRecordId) remaining.first() else run.healthConnectId,
                        linkedHcIdsCsv = remaining.joinToString(",")
                    )
                )
            }
        }
    }

    private suspend fun deduplicateExistingRuns() {
        val all = runSessionDao.getAll()
        val result = RunDeduplicator.deduplicateList(all)
        for (staleId in result.idsToDelete) {
            runSessionDao.deleteById(staleId)
        }
        for (canonical in result.canonicalRuns) {
            runSessionDao.upsert(canonical)
        }
    }

    private suspend fun recomputeAllFootwearMileage() {
        val shoes = footwearDao.getAll()
        for (shoe in shoes) {
            val meters = runSessionDao.sumDistanceForFootwear(shoe.id)
            footwearDao.upsert(shoe.copy(loggedKm = meters / 1000.0))
        }
    }

    private suspend fun refreshChangesToken(client: HealthConnectClient) {
        val freshToken = client.getChangesToken(
            ChangesTokenRequest(recordTypes = setOf(ExerciseSessionRecord::class))
        )
        prefsRepo.saveHcChangesToken(freshToken)
    }

    private suspend fun readWindowedSessions(
        client: HealthConnectClient,
        granted: Set<String>
    ): List<ExerciseSessionRecord> {
        val daysBack = if (HISTORY_PERMISSION in granted) 365L else 30L
        val end = Instant.now()
        val start = end.minus(daysBack, ChronoUnit.DAYS)
        return readAllRecords(
            client = client,
            recordType = ExerciseSessionRecord::class,
            timeRange = TimeRangeFilter.between(start, end)
        ).filter { isRunningType(it.exerciseType) }
    }

    private suspend fun <T : Record> readAllRecords(
        client: HealthConnectClient,
        recordType: KClass<T>,
        timeRange: TimeRangeFilter,
        dataOriginFilter: Set<DataOrigin> = emptySet()
    ): List<T> {
        val results = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = timeRange,
                    dataOriginFilter = dataOriginFilter,
                    pageToken = pageToken
                )
            )
            results += response.records
            pageToken = response.pageToken
        } while (pageToken != null)
        return results
    }

    private suspend fun syncBiometricBaselines(
        client: HealthConnectClient,
        granted: Set<String>
    ) {
        var profile = prefsRepo.getProfile()
        var changed = false
        val end = Instant.now()
        val start = end.minus(30, ChronoUnit.DAYS)

        if (HealthPermission.getReadPermission(WeightRecord::class) in granted) {
            runCatching {
                val weights = readAllRecords(client, WeightRecord::class, TimeRangeFilter.between(start, end))
                val latest = weights.maxByOrNull { it.time }
                if (latest != null) {
                    val kg = latest.weight.inKilograms
                    if (kg in 30.0..250.0) {
                        profile = profile.copy(
                            weightKg = kg,
                            weightSource = DataSourceTag.HEALTH_CONNECT
                        )
                        changed = true
                    }
                }
            }
        }

        if (HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted) {
            runCatching {
                val rhrs = readAllRecords(client, RestingHeartRateRecord::class, TimeRangeFilter.between(start, end))
                val latest = rhrs.maxByOrNull { it.time }
                if (latest != null) {
                    val bpm = latest.beatsPerMinute.toInt()
                    if (bpm in 30..110) {
                        profile = profile.copy(
                            restingHr = bpm,
                            restingHrSource = DataSourceTag.HEALTH_CONNECT
                        )
                        changed = true
                    }
                }
            }
        }

        if (changed) {
            prefsRepo.saveProfile(profile)
        }
    }

    private suspend fun ingestExerciseSession(
        client: HealthConnectClient,
        session: ExerciseSessionRecord,
        granted: Set<String>
    ): Boolean {
        val timeRange = TimeRangeFilter.between(session.startTime, session.endTime)
        val startMs = session.startTime.toEpochMilli()
        val endMs = session.endTime.toEpochMilli()
        val origin = session.metadata.dataOrigin
        val originPackage = origin.packageName
        val originFilter = setOf(origin)

        // Active Exercise Duration (excludes paused intervals when reported by Health Connect)
        val activeDurationSec = runCatching {
            val agg = client.aggregate(
                AggregateRequest(
                    metrics = setOf(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL),
                    timeRangeFilter = timeRange,
                    dataOriginFilter = originFilter
                )
            )
            agg[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.seconds ?: 0L
        }.getOrDefault(0L).let { aggSec ->
            if (aggSec > 0L) aggSec else ((endMs - startMs) / 1000L).coerceAtLeast(1L)
        }

        // Single-origin HR samples (fallback to best single origin if session origin didn't write HR directly)
        val hrSamples = if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) {
            val originRecords = runCatching {
                readAllRecords(client, HeartRateRecord::class, timeRange, originFilter)
            }.getOrDefault(emptyList())
            val selectedRecords = originRecords.ifEmpty {
                pickBestSingleOriginRecords(
                    runCatching { readAllRecords(client, HeartRateRecord::class, timeRange) }.getOrDefault(emptyList())
                )
            }
            selectedRecords
                .flatMap { rec -> rec.samples }
                .map { HrSample(it.time.toEpochMilli(), it.beatsPerMinute.toInt()) }
                .filter { it.bpm in 30..240 }
                .sortedBy { it.timestampEpochMs }
                .distinctBy { it.timestampEpochMs }
        } else {
            emptyList()
        }

        // Single-origin Speed samples
        val speedSamples = if (HealthPermission.getReadPermission(SpeedRecord::class) in granted) {
            val originRecords = runCatching {
                readAllRecords(client, SpeedRecord::class, timeRange, originFilter)
            }.getOrDefault(emptyList())
            val selectedRecords = originRecords.ifEmpty {
                pickBestSingleOriginRecords(
                    runCatching { readAllRecords(client, SpeedRecord::class, timeRange) }.getOrDefault(emptyList())
                )
            }
            selectedRecords
                .flatMap { rec -> rec.samples }
                .map { SpeedSample(it.time.toEpochMilli(), it.speed.inMetersPerSecond) }
                .filter { it.metersPerSec in 0.0..12.0 }
                .sortedBy { it.timestampEpochMs }
                .distinctBy { it.timestampEpochMs }
        } else {
            emptyList()
        }

        // Authoritative Distance (origin aggregate -> session laps -> Health Connect deduplicated aggregate -> moving speed)
        val canReadDistance = HealthPermission.getReadPermission(DistanceRecord::class) in granted
        val originAggDist = if (canReadDistance) {
            runCatching {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(DistanceRecord.DISTANCE_TOTAL),
                        timeRangeFilter = timeRange,
                        dataOriginFilter = originFilter
                    )
                )[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0
            }.getOrDefault(0.0)
        } else 0.0

        val lapsDist = session.laps.sumOf { it.length?.inMeters ?: 0.0 }

        val hcDedupAggDist = if (originAggDist <= 0.0 && lapsDist <= 0.0 && canReadDistance) {
            runCatching {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(DistanceRecord.DISTANCE_TOTAL),
                        timeRangeFilter = timeRange
                    )
                )[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0
            }.getOrDefault(0.0)
        } else 0.0

        val movingSpeeds = speedSamples.map { it.metersPerSec }.filter { it >= 0.5 }
        val effectiveDist = when {
            originAggDist > 0.0 -> originAggDist
            lapsDist > 0.0 -> lapsDist
            hcDedupAggDist > 0.0 -> hcDedupAggDist
            movingSpeeds.isNotEmpty() -> movingSpeeds.average() * activeDurationSec.toDouble()
            else -> 0.0
        }

        // Single-origin Cadence samples + StepsRecord fallback
        val cadenceSamples = if (HealthPermission.getReadPermission(StepsCadenceRecord::class) in granted) {
            val originRecords = runCatching {
                readAllRecords(client, StepsCadenceRecord::class, timeRange, originFilter)
            }.getOrDefault(emptyList())
            val selectedRecords = originRecords.ifEmpty {
                pickBestSingleOriginRecords(
                    runCatching { readAllRecords(client, StepsCadenceRecord::class, timeRange) }.getOrDefault(emptyList())
                )
            }
            selectedRecords
                .flatMap { rec -> rec.samples }
                .map { CadenceSample(it.time.toEpochMilli(), it.rate.roundToInt()) }
                .filter { it.spm in 60..240 }
                .sortedBy { it.timestampEpochMs }
                .distinctBy { it.timestampEpochMs }
        } else {
            emptyList()
        }

        val avgCadenceFromSeries = if (cadenceSamples.isNotEmpty()) {
            cadenceSamples.map { it.spm }.average().roundToInt()
        } else null

        val avgCadence = avgCadenceFromSeries ?: computeCadenceFromSteps(client, timeRange, originFilter, activeDurationSec, granted)

        val avgSpeedMps = if (effectiveDist > 0.0) {
            effectiveDist / activeDurationSec.toDouble()
        } else if (movingSpeeds.isNotEmpty()) {
            movingSpeeds.average()
        } else {
            0.0
        }
        val avgPaceSecPerKm = RunningAnalyticsMath.speedToSecPerKm(avgSpeedMps)

        val hrAggregateFallback = if (hrSamples.isEmpty() && HealthPermission.getReadPermission(HeartRateRecord::class) in granted) {
            runCatching {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MAX),
                        timeRangeFilter = timeRange,
                        dataOriginFilter = originFilter
                    )
                )
            }.getOrNull()
        } else null

        val avgHr = if (hrSamples.isNotEmpty()) {
            hrSamples.map { it.bpm }.average().roundToInt()
        } else {
            hrAggregateFallback?.get(HeartRateRecord.BPM_AVG)?.toInt()
        }

        val maxHr = if (hrSamples.isNotEmpty()) {
            hrSamples.maxOfOrNull { it.bpm }
        } else {
            hrAggregateFallback?.get(HeartRateRecord.BPM_MAX)?.toInt()
        }

        val ef = if (avgSpeedMps > 0.0 && avgHr != null) {
            RunningAnalyticsMath.computeEfficiencyFactor(avgSpeedMps * 60.0, avgHr.toDouble())
        } else null

        val drift = computeHalfSplitDrift(startMs, endMs, hrSamples, speedSamples)
        val stride = if (avgSpeedMps > 0.0 && avgCadence != null) {
            RunningAnalyticsMath.estimateStrideLengthMeters(avgSpeedMps, avgCadence.toDouble())
        } else null

        val zones = prefsRepo.getZones()
        val zoneSlices = RunningAnalyticsMath.computeHrZoneDistribution(hrSamples, zones, endMs)

        val incoming = RunSessionEntity(
            id = "hc_${session.metadata.id}",
            healthConnectId = session.metadata.id,
            sidecarSessionId = null,
            sourceAppLabel = mapSourceAppLabel(originPackage),
            runMode = if (originPackage == context.packageName) RunMode.STANDALONE.name else RunMode.SIDECAR.name,
            workoutName = session.title?.takeIf { it.isNotBlank() } ?: "Outdoor Run",
            startEpochMs = startMs,
            endEpochMs = endMs,
            distanceMeters = effectiveDist,
            avgPaceSecPerKm = avgPaceSecPerKm,
            avgHrBpm = avgHr,
            maxHrBpm = maxHr,
            avgCadenceSpm = avgCadence,
            efficiencyFactor = ef,
            cardiacDriftPct = drift,
            estimatedStrideMeters = stride,
            zoneSlicesJson = json.encodeToString(zoneSlices),
            hrSeriesJson = json.encodeToString(downsampleHr(hrSamples)),
            speedSeriesJson = json.encodeToString(downsampleSpeed(speedSamples)),
            splitsJson = "[]",
            alertsJson = "[]",
            isSyncedToHealthConnect = true,
            activeDurationSec = activeDurationSec,
            sourcePackage = originPackage,
            linkedHcIdsCsv = session.metadata.id
        )

        // Match existing run by HC ID, linked HC IDs, OR same physical run window (cross-app dedup)
        val allExisting = runSessionDao.getAll()
        val existingMatch = allExisting.firstOrNull { existing ->
            session.metadata.id in RunDeduplicator.allLinkedHcIds(existing) ||
                RunDeduplicator.isSamePhysicalRun(existing, incoming)
        }

        var entity = if (existingMatch != null) {
            RunDeduplicator.mergeDuplicates(existingMatch, incoming)
        } else {
            incoming
        }

        var wasMerged = false
        if (entity.sidecarSessionId == null) {
            val unmerged = pendingSidecarLogDao.getUnmerged()
            val candidates = unmerged.mapNotNull {
                runCatching { json.decodeFromString<SidecarSessionLog>(it.logJson) }.getOrNull()
            }
            val match = RunMergeCoordinator.findBestMatch(entity.startEpochMs, entity.endEpochMs, candidates)
            if (match != null) {
                entity = mergeSidecarIntoEntity(entity, match)
                pendingSidecarLogDao.markMerged(match.sessionId, entity.id)
                wasMerged = true
            }
        }

        runSessionDao.upsert(entity)
        return wasMerged
    }

    private fun <T : Record> pickBestSingleOriginRecords(records: List<T>): List<T> {
        if (records.isEmpty()) return emptyList()
        val grouped = records.groupBy { it.metadata.dataOrigin.packageName }
        return grouped.entries.maxByOrNull { (pkg, list) ->
            RunDeduplicator.sourcePriority(pkg) * 10_000 + list.size
        }?.value ?: emptyList()
    }

    private suspend fun computeCadenceFromSteps(
        client: HealthConnectClient,
        timeRange: TimeRangeFilter,
        originFilter: Set<DataOrigin>,
        activeDurationSec: Long,
        granted: Set<String>
    ): Int? {
        if (HealthPermission.getReadPermission(StepsRecord::class) !in granted || activeDurationSec < 30L) {
            return null
        }
        val originSteps = runCatching {
            client.aggregate(
                AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), timeRange, originFilter)
            )[StepsRecord.COUNT_TOTAL]
        }.getOrNull()

        val totalSteps = originSteps ?: runCatching {
            client.aggregate(
                AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), timeRange)
            )[StepsRecord.COUNT_TOTAL]
        }.getOrNull() ?: return null

        val spm = (totalSteps.toDouble() / (activeDurationSec.toDouble() / 60.0)).roundToInt()
        return spm.takeIf { it in 100..220 }
    }

    suspend fun runPendingSidecarMergePass(): Int {
        val unmerged = pendingSidecarLogDao.getUnmerged()
        if (unmerged.isEmpty()) return 0
        val runs = runSessionDao.getAll()
        var mergedCount = 0

        for (pending in unmerged) {
            val log = runCatching { json.decodeFromString<SidecarSessionLog>(pending.logJson) }.getOrNull()
                ?: continue
            val matchRun = runs.firstOrNull { run ->
                run.sidecarSessionId == null && RunMergeCoordinator.isMatch(run.startEpochMs, run.endEpochMs, log)
            }
            if (matchRun != null) {
                val updated = mergeSidecarIntoEntity(matchRun, log)
                runSessionDao.upsert(updated)
                pendingSidecarLogDao.markMerged(pending.sessionId, updated.id)
                mergedCount++
            }
        }
        return mergedCount
    }

    private fun mergeSidecarIntoEntity(
        entity: RunSessionEntity,
        sidecar: SidecarSessionLog
    ): RunSessionEntity {
        val mergedCadence = entity.avgCadenceSpm ?: sidecar.avgCadenceSpm
        val mergedAvgHr = entity.avgHrBpm ?: sidecar.avgHrBpm
        val mergedMaxHr = entity.maxHrBpm ?: sidecar.maxHrBpm
        return entity.copy(
            sidecarSessionId = sidecar.sessionId,
            workoutName = if (entity.workoutName == "Outdoor Run" && sidecar.workoutName.isNotBlank()) {
                sidecar.workoutName
            } else entity.workoutName,
            avgHrBpm = mergedAvgHr,
            maxHrBpm = mergedMaxHr,
            avgCadenceSpm = mergedCadence,
            splitsJson = json.encodeToString(sidecar.splits),
            alertsJson = json.encodeToString(sidecar.alerts)
        )
    }

    suspend fun writeStandaloneSession(bundle: StandaloneSessionBundle): Result<String> = runCatching {
        val client = clientOrNull() ?: error("Health Connect unavailable")
        val granted = getGrantedPermissions()
        val canWriteExercise = HealthPermission.getWritePermission(ExerciseSessionRecord::class) in granted
        if (!canWriteExercise) {
            error("Health Connect WRITE_EXERCISE permission not granted")
        }

        val start = Instant.ofEpochMilli(bundle.startEpochMs)
        val end = Instant.ofEpochMilli(bundle.endEpochMs.coerceAtLeast(bundle.startEpochMs + 1000L))
        val offset = ZoneOffset.systemDefault().rules.getOffset(start)
        val watchDevice = Device(type = Device.TYPE_WATCH)

        val segments = bundle.splits.map { split ->
            val segStart = Instant.ofEpochMilli(split.startEpochMs.coerceIn(bundle.startEpochMs, bundle.endEpochMs))
            val segEnd = Instant.ofEpochMilli(split.endEpochMs.coerceIn(segStart.toEpochMilli() + 1L, end.toEpochMilli()))
            ExerciseSegment(
                startTime = segStart,
                endTime = segEnd,
                segmentType = when (split.blockType) {
                    BlockType.WARMUP -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_OTHER_WORKOUT
                    BlockType.RUN -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_RUNNING
                    BlockType.WALK -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_WALKING
                    BlockType.RECOVERY -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_REST
                    BlockType.COOLDOWN -> ExerciseSegment.EXERCISE_SEGMENT_TYPE_STRETCHING
                }
            )
        }

        val laps = bundle.splits.map { split ->
            val lapStart = Instant.ofEpochMilli(split.startEpochMs.coerceIn(bundle.startEpochMs, bundle.endEpochMs))
            val lapEnd = Instant.ofEpochMilli(split.endEpochMs.coerceIn(lapStart.toEpochMilli() + 1L, end.toEpochMilli()))
            ExerciseLap(
                startTime = lapStart,
                endTime = lapEnd,
                length = Length.meters(split.distanceMeters.coerceAtLeast(0.0))
            )
        }

        val route = if (
            bundle.routePoints.isNotEmpty() &&
            HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in granted
        ) {
            ExerciseRoute(
                bundle.routePoints.map { pt ->
                    ExerciseRoute.Location(
                        time = Instant.ofEpochMilli(pt.timestampEpochMs.coerceIn(bundle.startEpochMs, bundle.endEpochMs)),
                        latitude = pt.lat,
                        longitude = pt.lon,
                        horizontalAccuracy = Length.meters(pt.accuracyMeters.toDouble().coerceAtLeast(0.0)),
                        altitude = pt.altitudeMeters?.let { Length.meters(it) }
                    )
                }
            )
        } else null

        val records = mutableListOf<Record>()

        records += ExerciseSessionRecord(
            startTime = start,
            startZoneOffset = offset,
            endTime = end,
            endZoneOffset = offset,
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
            title = bundle.workoutName,
            metadata = Metadata.activelyRecorded(
                device = watchDevice,
                clientRecordId = DeterministicIdGenerator.sessionRecordId(bundle.sessionId)
            ),
            segments = segments,
            laps = laps,
            exerciseRoute = route
        )

        if (bundle.hrSamples.isNotEmpty() && HealthPermission.getWritePermission(HeartRateRecord::class) in granted) {
            records += HeartRateRecord(
                startTime = start,
                startZoneOffset = offset,
                endTime = end,
                endZoneOffset = offset,
                samples = bundle.hrSamples.map {
                    HeartRateRecord.Sample(
                        time = Instant.ofEpochMilli(it.timestampEpochMs.coerceIn(bundle.startEpochMs, bundle.endEpochMs)),
                        beatsPerMinute = it.bpm.toLong().coerceIn(30L, 240L)
                    )
                },
                metadata = Metadata.activelyRecorded(
                    device = watchDevice,
                    clientRecordId = DeterministicIdGenerator.hrRecordId(bundle.sessionId)
                )
            )
        }

        if (bundle.speedSamples.isNotEmpty() && HealthPermission.getWritePermission(SpeedRecord::class) in granted) {
            records += SpeedRecord(
                startTime = start,
                startZoneOffset = offset,
                endTime = end,
                endZoneOffset = offset,
                samples = bundle.speedSamples.map {
                    SpeedRecord.Sample(
                        time = Instant.ofEpochMilli(it.timestampEpochMs.coerceIn(bundle.startEpochMs, bundle.endEpochMs)),
                        speed = Velocity.metersPerSecond(it.metersPerSec.coerceAtLeast(0.0))
                    )
                },
                metadata = Metadata.activelyRecorded(
                    device = watchDevice,
                    clientRecordId = DeterministicIdGenerator.speedRecordId(bundle.sessionId)
                )
            )
        }

        if (bundle.totalDistanceMeters > 0.0 && HealthPermission.getWritePermission(DistanceRecord::class) in granted) {
            records += DistanceRecord(
                startTime = start,
                startZoneOffset = offset,
                endTime = end,
                endZoneOffset = offset,
                distance = Length.meters(bundle.totalDistanceMeters),
                metadata = Metadata.activelyRecorded(
                    device = watchDevice,
                    clientRecordId = DeterministicIdGenerator.distanceRecordId(bundle.sessionId)
                )
            )
        }

        if (bundle.cadenceSamples.isNotEmpty() && HealthPermission.getWritePermission(StepsCadenceRecord::class) in granted) {
            records += StepsCadenceRecord(
                startTime = start,
                startZoneOffset = offset,
                endTime = end,
                endZoneOffset = offset,
                samples = bundle.cadenceSamples.map {
                    StepsCadenceRecord.Sample(
                        time = Instant.ofEpochMilli(it.timestampEpochMs.coerceIn(bundle.startEpochMs, bundle.endEpochMs)),
                        rate = it.spm.toDouble().coerceAtLeast(0.0)
                    )
                },
                metadata = Metadata.activelyRecorded(
                    device = watchDevice,
                    clientRecordId = DeterministicIdGenerator.cadenceRecordId(bundle.sessionId)
                )
            )
        }

        val response = client.insertRecords(records)
        response.recordIdsList.firstOrNull() ?: DeterministicIdGenerator.sessionRecordId(bundle.sessionId)
    }

    private fun isRunningType(exerciseType: Int): Boolean =
        exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING ||
            exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL

    private fun mapSourceAppLabel(pkg: String): String = when {
        pkg.contains("heytap.health", ignoreCase = true) ||
            pkg.contains("oneplus.health", ignoreCase = true) ||
            pkg.contains("oplus.health", ignoreCase = true) -> "Via OHealth"
        pkg == context.packageName -> "Via PaceGuard"
        pkg.contains("strava", ignoreCase = true) -> "Via Strava"
        pkg.contains("fitbit", ignoreCase = true) -> "Via Fitbit"
        pkg.contains("shealth", ignoreCase = true) -> "Via Samsung Health"
        pkg.contains("garmin", ignoreCase = true) -> "Via Garmin"
        pkg.contains("coros", ignoreCase = true) -> "Via Coros"
        pkg.contains("suunto", ignoreCase = true) -> "Via Suunto"
        pkg.contains("polar", ignoreCase = true) -> "Via Polar"
        pkg.contains("zepp", ignoreCase = true) || pkg.contains("huami", ignoreCase = true) -> "Via Zepp"
        pkg.contains("google.android.apps.fitness", ignoreCase = true) -> "Via Google Fit"
        pkg.contains("healthsync", ignoreCase = true) -> "Via Health Sync"
        else -> "Via Health Connect"
    }

    private fun computeHalfSplitDrift(
        startMs: Long,
        endMs: Long,
        hr: List<HrSample>,
        speed: List<SpeedSample>
    ): Double? {
        val movingSpeeds = speed.filter { it.metersPerSec >= 0.5 }
        if (hr.size < 4 || movingSpeeds.size < 4 || endMs <= startMs) return null
        val mid = startMs + (endMs - startMs) / 2L
        val hr1 = hr.filter { it.timestampEpochMs <= mid }.map { it.bpm }
        val hr2 = hr.filter { it.timestampEpochMs > mid }.map { it.bpm }
        val sp1 = movingSpeeds.filter { it.timestampEpochMs <= mid }.map { it.metersPerSec }
        val sp2 = movingSpeeds.filter { it.timestampEpochMs > mid }.map { it.metersPerSec }
        if (hr1.isEmpty() || hr2.isEmpty() || sp1.isEmpty() || sp2.isEmpty()) return null

        val ef1 = RunningAnalyticsMath.computeEfficiencyFactor(sp1.average() * 60.0, hr1.average())
        val ef2 = RunningAnalyticsMath.computeEfficiencyFactor(sp2.average() * 60.0, hr2.average())
        return RunningAnalyticsMath.computeCardiacDriftPercent(ef1, ef2)
    }

    private fun downsampleHr(samples: List<HrSample>, maxPoints: Int = 180): List<HrSample> {
        if (samples.size <= maxPoints) return samples
        val step = (samples.size / maxPoints).coerceAtLeast(1)
        return samples.filterIndexed { index, _ -> index % step == 0 }
    }

    private fun downsampleSpeed(samples: List<SpeedSample>, maxPoints: Int = 180): List<SpeedSample> {
        if (samples.size <= maxPoints) return samples
        val step = (samples.size / maxPoints).coerceAtLeast(1)
        return samples.filterIndexed { index, _ -> index % step == 0 }
    }
}
