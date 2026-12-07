package dev.paceguard.shared.intervals

import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.DataSourceTag
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.PaceWindow
import dev.paceguard.shared.model.RepeatGroup
import dev.paceguard.shared.model.SOURCE_INTERVALS_ICU
import dev.paceguard.shared.model.WorkoutElement
import dev.paceguard.shared.model.WorkoutPlan
import dev.paceguard.shared.model.ZoneBound
import kotlin.math.roundToInt

object IntervalsIcuMapper {

    private val RUN_SPORT_TYPES = setOf(
        "RUN",
        "TRAILRUN",
        "VIRTUALRUN",
        "TRACKRUN",
        "TREADMILL"
    )

    private val DATE_REGEX = Regex("""\d{4}-\d{2}-\d{2}""")

    fun isRunningSportType(type: String?): Boolean {
        val normalized = type?.trim()?.uppercase() ?: return false
        return normalized in RUN_SPORT_TYPES
    }

    fun findRunSportSettings(athlete: IntervalsAthleteDto): IntervalsSportSettingsDto? {
        return athlete.sportSettings.orEmpty().firstOrNull { settings ->
            settings.types.orEmpty().any { isRunningSportType(it) } || isRunningSportType(settings.type)
        }
    }

    fun mapProfileAndZones(
        currentProfile: AthleteProfile,
        currentZones: HeartRateZones,
        athlete: IntervalsAthleteDto,
        wellness: IntervalsWellnessDto? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<AthleteProfile, HeartRateZones> {
        val runSettings = findRunSportSettings(athlete)

        val remoteWeight = wellness?.weight ?: athlete.icu_weight ?: athlete.weight
        val remoteRhr = (wellness?.restingHR ?: athlete.icu_resting_hr)?.roundToInt()
        val remoteMaxHr = runSettings?.max_hr?.roundToInt()?.takeIf { it > 100 }
        val remoteLthr = runSettings?.lthr?.roundToInt()?.takeIf { it > 80 }
        val remoteThresholdPaceSec = runSettings?.threshold_pace
            ?.takeIf { it in 0.5..10.0 }
            ?.let { (1000.0 / it).roundToInt() }

        val updatedProfile = currentProfile.copy(
            weightKg = remoteWeight?.takeIf { it in 25.0..250.0 } ?: currentProfile.weightKg,
            weightSource = if (remoteWeight != null && remoteWeight in 25.0..250.0) {
                DataSourceTag.INTERVALS_ICU
            } else {
                currentProfile.weightSource
            },
            restingHr = remoteRhr?.takeIf { it in 30..120 } ?: currentProfile.restingHr,
            restingHrSource = if (remoteRhr != null && remoteRhr in 30..120) {
                DataSourceTag.INTERVALS_ICU
            } else {
                currentProfile.restingHrSource
            },
            maxHr = remoteMaxHr ?: currentProfile.maxHr,
            lthrBpm = remoteLthr ?: currentProfile.lthrBpm,
            thresholdPaceSecPerKm = remoteThresholdPaceSec ?: currentProfile.thresholdPaceSecPerKm,
            updatedAtEpochMs = nowEpochMs
        )

        val hrZones = runSettings?.hr_zones.orEmpty().filterNotNull()
        val updatedZones = if (hrZones.size >= 5) {
            val z1Max = hrZones[0].coerceAtLeast(70)
            val z1Min = (z1Max - 18).coerceAtLeast(updatedProfile.restingHr).coerceAtMost(z1Max - 1)
            val z2Max = hrZones[1].coerceAtLeast(z1Max + 1)
            val z3Max = hrZones[2].coerceAtLeast(z2Max + 1)
            val z4Max = hrZones[3].coerceAtLeast(z3Max + 1)
            val z5Max = maxOf(hrZones.last(), updatedProfile.maxHr, z4Max + 1)

            HeartRateZones(
                z1 = ZoneBound(1, "RECOVERY", z1Min, z1Max),
                z2 = ZoneBound(2, "AEROBIC BASE", z1Max + 1, z2Max),
                z3 = ZoneBound(3, "TEMPO", z2Max + 1, z3Max),
                z4 = ZoneBound(4, "THRESHOLD", z3Max + 1, z4Max),
                z5 = ZoneBound(5, "ANAEROBIC", z4Max + 1, z5Max),
                isManualOverride = true,
                sourceLabel = "INTERVALS.ICU"
            )
        } else if (!currentZones.isManualOverride) {
            HeartRateZoneCalculator.calculateKarvonenZones(updatedProfile.restingHr, updatedProfile.maxHr)
        } else {
            currentZones
        }

        return updatedProfile to updatedZones
    }

    fun mapEventToWorkoutPlan(
        event: IntervalsEventDto,
        profile: AthleteProfile,
        zones: HeartRateZones,
        nowEpochMs: Long = System.currentTimeMillis()
    ): WorkoutPlan? {
        if (event.category != null && !event.category.equals("WORKOUT", ignoreCase = true)) {
            return null
        }
        if (!isRunningSportType(event.type)) {
            return null
        }

        val scheduledDate = event.start_date_local
            ?.take(10)
            ?.takeIf { DATE_REGEX.matches(it) }

        return mapWorkoutCore(
            planId = "icu_${event.id}",
            externalId = event.id.toString(),
            idPrefixBase = "icu_${event.id}",
            name = event.name,
            description = event.description,
            movingTimeSec = event.moving_time,
            distanceMeters = event.distance,
            doc = event.workout_doc,
            scheduledDateIso = scheduledDate,
            profile = profile,
            zones = zones,
            nowEpochMs = nowEpochMs
        )
    }

    fun mapLibraryWorkoutToWorkoutPlan(
        workout: IntervalsLibraryWorkoutDto,
        profile: AthleteProfile,
        zones: HeartRateZones,
        folderName: String? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): WorkoutPlan? {
        if (!isRunningSportType(workout.type)) {
            return null
        }
        val cleanFolder = folderName?.trim()?.takeIf { it.isNotEmpty() }
        val rawDesc = workout.description?.trim().orEmpty()
        val combinedDesc = when {
            cleanFolder != null && rawDesc.isNotEmpty() -> "[$cleanFolder] $rawDesc"
            cleanFolder != null -> "[$cleanFolder]"
            else -> rawDesc
        }

        return mapWorkoutCore(
            planId = "icu_lib_${workout.id}",
            externalId = "lib_${workout.id}",
            idPrefixBase = "icu_lib_${workout.id}",
            name = workout.name,
            description = combinedDesc,
            movingTimeSec = workout.moving_time,
            distanceMeters = workout.distance,
            doc = workout.workout_doc,
            scheduledDateIso = null,
            profile = profile,
            zones = zones,
            nowEpochMs = nowEpochMs
        )
    }

    private fun mapWorkoutCore(
        planId: String,
        externalId: String,
        idPrefixBase: String,
        name: String?,
        description: String?,
        movingTimeSec: Double?,
        distanceMeters: Double?,
        doc: IntervalsWorkoutDocDto?,
        scheduledDateIso: String?,
        profile: AthleteProfile,
        zones: HeartRateZones,
        nowEpochMs: Long
    ): WorkoutPlan {
        val effectiveLthr = doc?.lthr?.roundToInt()?.takeIf { it > 80 } ?: profile.lthrBpm
        val effectiveMaxHr = doc?.max_hr?.roundToInt()?.takeIf { it > 100 } ?: profile.maxHr
        val effectiveThresholdPaceMps = doc?.threshold_pace?.takeIf { it in 0.5..10.0 }
            ?: profile.thresholdPaceSecPerKm?.takeIf { it > 0 }?.let { 1000.0 / it.toDouble() }

        val elements = mutableListOf<WorkoutElement>()
        val steps = doc?.steps.orEmpty()
        steps.forEachIndexed { idx, step ->
            val reps = step.reps
            val childSteps = step.steps
            if (reps != null && reps > 0 && !childSteps.isNullOrEmpty()) {
                val flattenedChildren = mutableListOf<IntervalBlock>()
                collectBlocksFlattened(
                    steps = childSteps,
                    idPrefix = "${idPrefixBase}_r$idx",
                    effectiveLthr = effectiveLthr,
                    effectiveMaxHr = effectiveMaxHr,
                    effectiveThresholdPaceMps = effectiveThresholdPaceMps,
                    zones = zones,
                    out = flattenedChildren
                )
                if (flattenedChildren.isNotEmpty()) {
                    elements += RepeatGroup(
                        id = "${idPrefixBase}_rg_$idx",
                        repetitions = reps,
                        blocks = flattenedChildren
                    )
                }
            } else {
                mapSingleStep(
                    step = step,
                    id = "${idPrefixBase}_b_$idx",
                    effectiveLthr = effectiveLthr,
                    effectiveMaxHr = effectiveMaxHr,
                    effectiveThresholdPaceMps = effectiveThresholdPaceMps,
                    zones = zones
                )?.let { elements += it }
            }
        }

        if (elements.isEmpty()) {
            val fallbackTrigger = when {
                (movingTimeSec ?: 0.0) > 0.0 -> BlockTrigger.DurationTrigger(movingTimeSec!!.roundToInt())
                (distanceMeters ?: 0.0) > 0.0 -> BlockTrigger.DistanceTrigger(distanceMeters!!)
                else -> BlockTrigger.OpenTrigger
            }
            elements += IntervalBlock(
                id = "${idPrefixBase}_fallback",
                type = BlockType.RUN,
                label = name?.trim()?.take(40)?.ifBlank { null } ?: "RUN",
                trigger = fallbackTrigger
            )
        }

        return WorkoutPlan(
            id = planId,
            name = name?.trim()?.ifBlank { null } ?: "Intervals.icu Run",
            description = description?.trim().orEmpty(),
            elements = elements,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            scheduledDateIso = scheduledDateIso,
            externalSource = SOURCE_INTERVALS_ICU,
            externalId = externalId
        )
    }

    private fun collectBlocksFlattened(
        steps: List<IntervalsStepDto>,
        idPrefix: String,
        effectiveLthr: Int?,
        effectiveMaxHr: Int,
        effectiveThresholdPaceMps: Double?,
        zones: HeartRateZones,
        out: MutableList<IntervalBlock>
    ) {
        steps.forEachIndexed { idx, step ->
            val nestedReps = step.reps
            val nestedSteps = step.steps
            if (nestedReps != null && nestedReps > 0 && !nestedSteps.isNullOrEmpty()) {
                for (rep in 1..nestedReps) {
                    collectBlocksFlattened(
                        steps = nestedSteps,
                        idPrefix = "${idPrefix}_n${idx}_$rep",
                        effectiveLthr = effectiveLthr,
                        effectiveMaxHr = effectiveMaxHr,
                        effectiveThresholdPaceMps = effectiveThresholdPaceMps,
                        zones = zones,
                        out = out
                    )
                }
            } else {
                mapSingleStep(
                    step = step,
                    id = "${idPrefix}_$idx",
                    effectiveLthr = effectiveLthr,
                    effectiveMaxHr = effectiveMaxHr,
                    effectiveThresholdPaceMps = effectiveThresholdPaceMps,
                    zones = zones
                )?.let { out += it }
            }
        }
    }

    private fun mapSingleStep(
        step: IntervalsStepDto,
        id: String,
        effectiveLthr: Int?,
        effectiveMaxHr: Int,
        effectiveThresholdPaceMps: Double?,
        zones: HeartRateZones
    ): IntervalBlock? {
        val durSec = step.duration?.roundToInt()?.takeIf { it > 0 }
        val distMeters = step.distance?.takeIf { it > 0.0 }
        val trigger = when {
            durSec != null -> BlockTrigger.DurationTrigger(durSec)
            distMeters != null -> BlockTrigger.DistanceTrigger(distMeters)
            step.text.isNullOrBlank() && step.hr == null && step._hr == null && step.pace == null && step._pace == null -> return null
            else -> BlockTrigger.OpenTrigger
        }

        val blockType = inferBlockType(step)
        val (hrCeiling, targetZone) = resolveHrTarget(
            resolved = step._hr,
            raw = step.hr,
            lthr = effectiveLthr,
            maxHr = effectiveMaxHr,
            zones = zones
        )
        val paceWindow = resolvePaceWindow(
            resolved = step._pace,
            raw = step.pace,
            thresholdPaceMps = effectiveThresholdPaceMps
        )
        val cadenceFloor = resolveCadenceFloor(step._cadence ?: step.cadence)
        val label = step.text
            ?.trim()
            ?.replace(Regex("""\s+"""), " ")
            ?.take(40)
            ?.ifBlank { null }
            ?: blockType.name

        return IntervalBlock(
            id = id,
            type = blockType,
            label = label,
            trigger = trigger,
            paceWindow = paceWindow,
            hrCeilingBpm = hrCeiling,
            targetZone = targetZone,
            cadenceFloorSpm = cadenceFloor
        )
    }

    private fun inferBlockType(step: IntervalsStepDto): BlockType {
        if (step.warmup == true) return BlockType.WARMUP
        if (step.cooldown == true) return BlockType.COOLDOWN
        val t = step.text?.lowercase().orEmpty()
        return when {
            "warm" in t -> BlockType.WARMUP
            "cool" in t -> BlockType.COOLDOWN
            "walk" in t -> BlockType.WALK
            "recover" in t || "rest" in t || "jog" in t || "easy" in t && step.duration != null && step.duration <= 180.0 -> BlockType.RECOVERY
            else -> BlockType.RUN
        }
    }

    private fun resolveHrTarget(
        resolved: IntervalsTargetDto?,
        raw: IntervalsTargetDto?,
        lthr: Int?,
        maxHr: Int,
        zones: HeartRateZones
    ): Pair<Int?, Int?> {
        val rawUnits = raw?.units?.trim()?.lowercase().orEmpty()
        val zoneFromRaw = if (rawUnits == "hr_zone") {
            val zNum = (raw?.end ?: raw?.value ?: raw?.start)?.roundToInt()?.coerceIn(1, 5)
            zNum
        } else {
            null
        }

        val resolvedCeiling = extractHrBpmCeiling(resolved, lthr, maxHr, zones)
        val rawCeiling = extractHrBpmCeiling(raw, lthr, maxHr, zones)
        val ceiling = resolvedCeiling ?: rawCeiling

        val inferredZone = zoneFromRaw ?: ceiling?.let { bpm ->
            HeartRateZoneCalculator.classifyZone(bpm, zones).takeIf { it in 1..5 }
        }
        return ceiling to inferredZone
    }

    private fun extractHrBpmCeiling(
        target: IntervalsTargetDto?,
        lthr: Int?,
        maxHr: Int,
        zones: HeartRateZones
    ): Int? {
        if (target == null) return null
        val units = target.units?.trim()?.lowercase().orEmpty()
        val primaryVal = target.end ?: target.value ?: target.start ?: return null

        val bpm = when {
            units == "hr_zone" -> {
                val z = primaryVal.roundToInt().coerceIn(1, 5)
                HeartRateZoneCalculator.hrCeilingForZone(z, zones)
            }
            units == "%lthr" || units == "lthr" -> {
                val base = lthr ?: zones.z4.maxBpm
                (base * (primaryVal / 100.0)).roundToInt()
            }
            units == "%hr" || units == "%max_hr" || units == "max_hr" -> {
                (maxHr * (primaryVal / 100.0)).roundToInt()
            }
            units.isEmpty() || units == "bpm" -> {
                primaryVal.roundToInt()
            }
            else -> primaryVal.roundToInt()
        }
        return bpm.takeIf { it in 70..230 }
    }

    private fun resolvePaceWindow(
        resolved: IntervalsTargetDto?,
        raw: IntervalsTargetDto?,
        thresholdPaceMps: Double?
    ): PaceWindow? {
        return convertTargetToPaceWindow(resolved, thresholdPaceMps)
            ?: convertTargetToPaceWindow(raw, thresholdPaceMps)
    }

    private fun convertTargetToPaceWindow(
        target: IntervalsTargetDto?,
        thresholdPaceMps: Double?
    ): PaceWindow? {
        if (target == null) return null
        val units = target.units?.trim()?.lowercase().orEmpty()
        val v1 = target.start ?: target.value
        val v2 = target.end ?: target.value

        if (v1 == null && v2 == null) return null
        val rawA = v1 ?: v2!!
        val rawB = v2 ?: v1!!

        val secA = convertPaceValueToSecPerKm(rawA, units, thresholdPaceMps) ?: return null
        val secB = convertPaceValueToSecPerKm(rawB, units, thresholdPaceMps) ?: return null

        var minSec = minOf(secA, secB).coerceIn(120, 900)
        var maxSec = maxOf(secA, secB).coerceIn(120, 900)
        if (minSec == maxSec) {
            minSec = (minSec - 5).coerceAtLeast(120)
            maxSec = (maxSec + 5).coerceAtMost(900)
        }
        return PaceWindow(minSecPerKm = minSec, maxSecPerKm = maxSec)
    }

    private fun convertPaceValueToSecPerKm(
        value: Double,
        units: String,
        thresholdPaceMps: Double?
    ): Int? {
        if (value <= 0.0) return null
        val secPerKm = when {
            units == "%pace" -> {
                val baseMps = thresholdPaceMps ?: return null
                val targetMps = baseMps * (value / 100.0)
                if (targetMps <= 0.2) return null
                1000.0 / targetMps
            }
            units == "pace_zone" -> return null
            units == "m/s" || (units.isEmpty() && value in 0.8..12.0) -> {
                1000.0 / value
            }
            units == "secs/km" || units == "s/km" || (units.isEmpty() && value >= 120.0) -> {
                value
            }
            units == "mins/km" || units == "min/km" -> {
                value * 60.0
            }
            units == "secs/mile" || units == "s/mi" -> {
                value / 1.60934
            }
            units == "mins/mile" || units == "min/mi" -> {
                (value * 60.0) / 1.60934
            }
            else -> return null
        }
        return secPerKm.roundToInt().takeIf { it in 120..900 }
    }

    private fun resolveCadenceFloor(target: IntervalsTargetDto?): Int? {
        if (target == null) return null
        val v = target.start ?: target.value ?: target.end ?: return null
        val rounded = v.roundToInt()
        return when {
            rounded in 55..115 -> rounded * 2
            rounded in 120..240 -> rounded
            else -> null
        }
    }
}
