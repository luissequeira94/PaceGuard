package dev.paceguard.app.widget

import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.app.health.HealthConnectStatsSnapshot
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.SOURCE_INTERVALS_ICU
import dev.paceguard.shared.model.WorkoutPlan
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

data class TodayWorkoutWidgetModel(
    val badgeText: String,
    val isTodayHighlighted: Boolean,
    val title: String,
    val details: String,
    val nextUpLine: String?
)

data class LastRunWidgetModel(
    val metaPill: String,
    val title: String,
    val distanceText: String,
    val paceText: String,
    val hrText: String,
    val footerText: String
)

data class WeeklySummaryWidgetModel(
    val runCountPill: String,
    val totalDistanceText: String,
    val totalTimeText: String,
    val avgPaceHrText: String
)

enum class WidgetTone {
    LIME,
    CYAN,
    AMBER,
    PRIMARY,
    MUTED
}

data class HcRecoveryWidgetModel(
    val statusPill: String,
    val statusTone: WidgetTone,
    val sleepText: String,
    val sleepTone: WidgetTone,
    val rhrText: String,
    val rhrTone: WidgetTone,
    val thirdLabel: String,
    val thirdText: String,
    val thirdTone: WidgetTone,
    val footerText: String
)

data class HcDailyActivityWidgetModel(
    val goalPill: String,
    val goalTone: WidgetTone,
    val stepsText: String,
    val secondaryLine: String,
    val footerText: String
)

data class HcSleepWidgetModel(
    val pillText: String,
    val pillTone: WidgetTone,
    val durationText: String,
    val stagesOrAvgText: String,
    val footerText: String
)

data class HcHubWidgetModel(
    val statusPill: String,
    val statusTone: WidgetTone,
    val stepsLabel: String,
    val stepsText: String,
    val stepsTone: WidgetTone,
    val todayDistText: String,
    val activityThirdLabel: String,
    val activityThirdText: String,
    val sleepText: String,
    val sleepTone: WidgetTone,
    val rhrText: String,
    val rhrTone: WidgetTone,
    val recoveryThirdLabel: String,
    val recoveryThirdText: String,
    val recoveryThirdTone: WidgetTone,
    val workoutHeader: String,
    val workoutHeaderTone: WidgetTone,
    val workoutTitle: String,
    val workoutDetails: String,
    val weekHeader: String,
    val weekDistanceText: String,
    val weekPaceHrText: String,
    val footerText: String
)

object WidgetDataFormatter {

    fun formatTodayWorkout(
        workouts: List<WorkoutPlan>,
        today: LocalDate = LocalDate.now(),
        distanceUnit: DistanceUnit = DistanceUnit.KM
    ): TodayWorkoutWidgetModel {
        val todayIso = today.toString()
        val tomorrowIso = today.plusDays(1).toString()

        val scheduled = workouts
            .filter { !it.scheduledDateIso.isNullOrBlank() }
            .sortedBy { it.scheduledDateIso }

        val todayWorkout = scheduled.firstOrNull { it.scheduledDateIso == todayIso }
        val upcoming = scheduled.filter { it.scheduledDateIso!! > todayIso }

        val featured = todayWorkout ?: upcoming.firstOrNull()
        if (featured == null) {
            return if (workouts.isNotEmpty()) {
                TodayWorkoutWidgetModel(
                    badgeText = "LIBRARY",
                    isTodayHighlighted = false,
                    title = "${workouts.size} WORKOUT${if (workouts.size == 1) "" else "S"} READY",
                    details = "No session scheduled for today • Tap to pick or sync Intervals.icu",
                    nextUpLine = null
                )
            } else {
                TodayWorkoutWidgetModel(
                    badgeText = "IDLE",
                    isTodayHighlighted = false,
                    title = "NO WORKOUT SCHEDULED",
                    details = "Tap to create a workout or configure Intervals.icu",
                    nextUpLine = null
                )
            }
        }

        val isToday = featured.scheduledDateIso == todayIso
        val badgeText = when {
            isToday && featured.externalSource == SOURCE_INTERVALS_ICU -> "TODAY • ICU"
            isToday -> "TODAY"
            featured.scheduledDateIso == tomorrowIso -> "TOMORROW"
            else -> formatShortDate(featured.scheduledDateIso)
        }

        val steps = WorkoutFlattener.flatten(featured)
        val totalTimedSec = steps.sumOf {
            when (val t = it.block.trigger) {
                is BlockTrigger.DurationTrigger -> t.durationSec.toLong()
                else -> 0L
            }
        }
        val totalDistMeters = steps.sumOf {
            when (val t = it.block.trigger) {
                is BlockTrigger.DistanceTrigger -> t.distanceMeters
                else -> 0.0
            }
        }
        val firstTargetPace = steps.firstNotNullOfOrNull { it.block.paceWindow }
        val maxHrCap = steps.mapNotNull { it.block.hrCeilingBpm }.maxOrNull()
        val firstZone = steps.firstNotNullOfOrNull { it.block.targetZone }

        val unitLabel = RunningAnalyticsMath.unitLabel(distanceUnit)
        val paceLabel = RunningAnalyticsMath.paceUnitLabel(distanceUnit)
        val detailParts = buildList {
            add("${steps.size} STEP${if (steps.size == 1) "" else "S"}")
            if (totalTimedSec > 0L) {
                add(RunningAnalyticsMath.formatDuration(totalTimedSec))
            } else if (totalDistMeters > 0.0) {
                add("${RunningAnalyticsMath.formatDistance(totalDistMeters, distanceUnit, decimals = 1)} $unitLabel")
            }
            firstTargetPace?.let { pw ->
                add("${RunningAnalyticsMath.formatPace(pw.minSecPerKm, distanceUnit)}–${RunningAnalyticsMath.formatPace(pw.maxSecPerKm, distanceUnit)} $paceLabel")
            }
            if (maxHrCap != null) {
                add("CAP $maxHrCap BPM")
            } else if (firstZone != null) {
                add("Z$firstZone")
            }
        }

        val nextPlan = if (isToday) {
            upcoming.firstOrNull()
        } else {
            upcoming.drop(1).firstOrNull()
        }
        val nextUpLine = nextPlan?.let { np ->
            val whenStr = if (np.scheduledDateIso == tomorrowIso) "TOMORROW" else formatShortDate(np.scheduledDateIso)
            "NEXT: $whenStr • ${np.name}"
        }

        return TodayWorkoutWidgetModel(
            badgeText = badgeText,
            isTodayHighlighted = isToday,
            title = featured.name.uppercase(),
            details = detailParts.joinToString(" • "),
            nextUpLine = nextUpLine
        )
    }

    fun formatLastRun(
        runs: List<RunSessionEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        distanceUnit: DistanceUnit = DistanceUnit.KM
    ): LastRunWidgetModel {
        val unitLabel = RunningAnalyticsMath.unitLabel(distanceUnit)
        val paceLabel = RunningAnalyticsMath.paceUnitLabel(distanceUnit)
        val latest = runs.maxByOrNull { it.startEpochMs }
            ?: return LastRunWidgetModel(
                metaPill = "NO DATA",
                title = "NO RUNS LOGGED",
                distanceText = "-- $unitLabel",
                paceText = "--:--",
                hrText = "-- BPM",
                footerText = "Tap to sync Health Connect or run on Watch"
            )

        val dateFmt = DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.getDefault()).withZone(zoneId)
        val dateStr = dateFmt.format(Instant.ofEpochMilli(latest.startEpochMs)).uppercase()
        val durSec = if (latest.activeDurationSec > 0L) {
            latest.activeDurationSec
        } else {
            ((latest.endEpochMs - latest.startEpochMs) / 1000L).coerceAtLeast(0L)
        }

        val footerParts = buildList {
            add("TIME ${RunningAnalyticsMath.formatDuration(durSec)}")
            latest.avgCadenceSpm?.let { add("$it SPM") }
            latest.efficiencyFactor?.let { add("EF %.2f".format(Locale.US, it)) }
            if (size == 1 && latest.sourceAppLabel.isNotBlank()) {
                add(latest.sourceAppLabel.uppercase())
            }
        }

        return LastRunWidgetModel(
            metaPill = dateStr,
            title = latest.workoutName.uppercase(),
            distanceText = "${RunningAnalyticsMath.formatDistance(latest.distanceMeters, distanceUnit)} $unitLabel",
            paceText = "${RunningAnalyticsMath.formatPace(latest.avgPaceSecPerKm, distanceUnit)} $paceLabel",
            hrText = latest.avgHrBpm?.let { "$it BPM" } ?: "-- BPM",
            footerText = footerParts.joinToString(" • ")
        )
    }

    fun formatWeeklySummary(
        runs: List<RunSessionEntity>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        distanceUnit: DistanceUnit = DistanceUnit.KM
    ): WeeklySummaryWidgetModel {
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEndExclusive = weekStart.plusDays(7)
        val startMs = weekStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMs = weekEndExclusive.atStartOfDay(zoneId).toInstant().toEpochMilli()

        val weekRuns = runs.filter { it.startEpochMs in startMs until endMs }
        val count = weekRuns.size
        val totalDistMeters = weekRuns.sumOf { it.distanceMeters }
        val totalDurSec = weekRuns.sumOf { r ->
            if (r.activeDurationSec > 0L) {
                r.activeDurationSec
            } else {
                ((r.endEpochMs - r.startEpochMs) / 1000L).coerceAtLeast(0L)
            }
        }
        val avgPaceSec = if (totalDistMeters >= 100.0 && totalDurSec > 0L) {
            RunningAnalyticsMath.speedToSecPerKm(totalDistMeters / totalDurSec.toDouble())
        } else {
            null
        }
        val hrValues = weekRuns.mapNotNull { it.avgHrBpm }
        val avgHr = if (hrValues.isNotEmpty()) hrValues.average().roundToInt() else null

        val unitLabel = RunningAnalyticsMath.unitLabel(distanceUnit)
        val paceLabel = RunningAnalyticsMath.paceUnitLabel(distanceUnit)
        val countPill = "$count RUN${if (count == 1) "" else "S"}"
        val distText = "${RunningAnalyticsMath.formatDistance(totalDistMeters, distanceUnit)} $unitLabel"
        val timeText = "TIME ${RunningAnalyticsMath.formatDuration(totalDurSec)}"
        val paceStr = RunningAnalyticsMath.formatPace(avgPaceSec, distanceUnit)
        val hrStr = avgHr?.let { "$it BPM" } ?: "-- BPM"

        return WeeklySummaryWidgetModel(
            runCountPill = countPill,
            totalDistanceText = distText,
            totalTimeText = timeText,
            avgPaceHrText = "AVG $paceStr $paceLabel • $hrStr"
        )
    }

    fun formatHcRecovery(
        snapshot: HealthConnectStatsSnapshot?,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HcRecoveryWidgetModel {
        if (snapshot == null || !snapshot.hasAnyHealthPermission) {
            return HcRecoveryWidgetModel(
                statusPill = "NO DATA",
                statusTone = WidgetTone.MUTED,
                sleepText = "--",
                sleepTone = WidgetTone.MUTED,
                rhrText = "-- BPM",
                rhrTone = WidgetTone.MUTED,
                thirdLabel = "WEIGHT",
                thirdText = "-- KG",
                thirdTone = WidgetTone.MUTED,
                footerText = "Tap to sync Health Connect"
            )
        }

        val sleepMin = snapshot.lastSleepDurationMinutes
        val sleepText = sleepMin?.let(::formatMinutesCompact) ?: "--"
        val sleepTone = when {
            sleepMin == null -> WidgetTone.MUTED
            sleepMin >= 420L -> WidgetTone.LIME
            sleepMin >= 360L -> WidgetTone.CYAN
            else -> WidgetTone.AMBER
        }

        val rhr = snapshot.latestRhrBpm
        val rhrAvg = snapshot.sevenDayAvgRhrBpm
        val rhrText = rhr?.let { "$it BPM" } ?: "-- BPM"
        val rhrTone = when {
            rhr == null -> WidgetTone.MUTED
            rhrAvg != null && (rhr - rhrAvg) >= 5 -> WidgetTone.AMBER
            rhrAvg != null && rhr <= rhrAvg + 1 -> WidgetTone.LIME
            rhrAvg != null -> WidgetTone.CYAN
            else -> WidgetTone.CYAN
        }

        val hrv = snapshot.latestHrvRmssdMs
        val hrvAvg = snapshot.sevenDayAvgHrvRmssdMs
        val thirdLabel: String
        val thirdText: String
        val thirdTone: WidgetTone
        if (hrv != null) {
            thirdLabel = "HRV"
            thirdText = "${hrv.roundToInt()} MS"
            thirdTone = when {
                hrvAvg != null && hrv < hrvAvg * 0.85 -> WidgetTone.AMBER
                hrvAvg != null && hrv >= hrvAvg * 0.95 -> WidgetTone.LIME
                else -> WidgetTone.CYAN
            }
        } else {
            thirdLabel = "WEIGHT"
            val wt = snapshot.latestWeightKg
            thirdText = wt?.let { "%.1f KG".format(Locale.US, it) } ?: "-- KG"
            thirdTone = if (wt != null) WidgetTone.PRIMARY else WidgetTone.MUTED
        }

        val hasAnyMetric = sleepMin != null || rhr != null || hrv != null || snapshot.latestWeightKg != null
        val anyAmber = sleepTone == WidgetTone.AMBER ||
            rhrTone == WidgetTone.AMBER ||
            (hrv != null && thirdTone == WidgetTone.AMBER)
        val hasPositiveReadiness = sleepTone == WidgetTone.LIME ||
            rhrTone == WidgetTone.LIME ||
            (hrv != null && thirdTone == WidgetTone.LIME)
        val noConflicts = sleepTone != WidgetTone.AMBER &&
            rhrTone != WidgetTone.AMBER &&
            !(hrv != null && thirdTone == WidgetTone.AMBER)

        val (statusPill, statusTone) = when {
            !hasAnyMetric -> "NO DATA" to WidgetTone.MUTED
            anyAmber -> "LOW" to WidgetTone.AMBER
            hasPositiveReadiness && noConflicts && (sleepTone != WidgetTone.CYAN || rhrTone == WidgetTone.LIME) ->
                "READY" to WidgetTone.LIME
            else -> "MODERATE" to WidgetTone.CYAN
        }

        val footerParts = buildList {
            snapshot.sevenDayAvgSleepMinutes?.let { add("7D SLEEP ${formatMinutesCompact(it)}") }
            if (rhr != null && rhrAvg != null) {
                val delta = rhr - rhrAvg
                val sign = if (delta >= 0) "+" else ""
                add("RHR $rhr ($sign$delta)")
            } else if (rhr != null) {
                add("RHR $rhr BPM")
            }
            if (snapshot.syncedAtEpochMs > 0L) {
                val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()).withZone(zoneId)
                add(fmt.format(Instant.ofEpochMilli(snapshot.syncedAtEpochMs)))
            }
        }

        return HcRecoveryWidgetModel(
            statusPill = statusPill,
            statusTone = statusTone,
            sleepText = sleepText,
            sleepTone = sleepTone,
            rhrText = rhrText,
            rhrTone = rhrTone,
            thirdLabel = thirdLabel,
            thirdText = thirdText,
            thirdTone = thirdTone,
            footerText = footerParts.joinToString(" • ").ifEmpty { "Synced from Health Connect" }
        )
    }

    fun formatHcDailyActivity(
        snapshot: HealthConnectStatsSnapshot?,
        stepGoal: Int = 10_000,
        distanceUnit: DistanceUnit = DistanceUnit.KM
    ): HcDailyActivityWidgetModel {
        val safeGoal = stepGoal.coerceAtLeast(1_000)
        val unitLabel = RunningAnalyticsMath.unitLabel(distanceUnit)

        if (snapshot == null || !snapshot.hasAnyHealthPermission) {
            return HcDailyActivityWidgetModel(
                goalPill = "NO DATA",
                goalTone = WidgetTone.MUTED,
                stepsText = "--",
                secondaryLine = "-- $unitLabel",
                footerText = "GOAL %,d • Tap to sync".format(Locale.US, safeGoal)
            )
        }

        val steps = snapshot.todaySteps
        val pct = steps?.let { ((it.toDouble() * 100.0) / safeGoal.toDouble()).roundToInt() }
        val (goalPill, goalTone) = when {
            pct == null -> "0%" to WidgetTone.MUTED
            pct >= 100 -> "$pct%" to WidgetTone.LIME
            pct > 0 -> "$pct%" to WidgetTone.CYAN
            else -> "0%" to WidgetTone.MUTED
        }

        val stepsText = steps?.let { "%,d".format(Locale.US, it) } ?: "--"
        val distStr = snapshot.todayDistanceMeters?.let {
            "${RunningAnalyticsMath.formatDistance(it, distanceUnit)} $unitLabel"
        } ?: "-- $unitLabel"

        val secondaryParts = buildList {
            add(distStr)
            val kcal = snapshot.todayActiveKcal
            val minHr = snapshot.todayMinHrBpm
            val maxHr = snapshot.todayMaxHrBpm
            when {
                kcal != null && kcal >= 1.0 -> add("${kcal.roundToInt()} KCAL")
                minHr != null && maxHr != null -> add("HR $minHr–$maxHr")
            }
        }

        val footerParts = buildList {
            add("GOAL %,d".format(Locale.US, safeGoal))
            snapshot.sevenDayAvgSteps?.let { add("7D AVG %,d".format(Locale.US, it)) }
        }

        return HcDailyActivityWidgetModel(
            goalPill = goalPill,
            goalTone = goalTone,
            stepsText = stepsText,
            secondaryLine = secondaryParts.joinToString(" • "),
            footerText = footerParts.joinToString(" • ")
        )
    }

    fun formatHcSleep(
        snapshot: HealthConnectStatsSnapshot?,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HcSleepWidgetModel {
        if (snapshot == null || !snapshot.hasAnyHealthPermission) {
            return HcSleepWidgetModel(
                pillText = "NO DATA",
                pillTone = WidgetTone.MUTED,
                durationText = "--",
                stagesOrAvgText = "Tap to sync Health Connect",
                footerText = "RHR -- BPM"
            )
        }

        val durationMin = snapshot.lastSleepDurationMinutes
        val durationText = durationMin?.let(::formatMinutesCompact) ?: "--"
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()).withZone(zoneId)
        val pillText = if (snapshot.lastSleepStartEpochMs != null && snapshot.lastSleepEndEpochMs != null) {
            val startStr = timeFmt.format(Instant.ofEpochMilli(snapshot.lastSleepStartEpochMs))
            val endStr = timeFmt.format(Instant.ofEpochMilli(snapshot.lastSleepEndEpochMs))
            "$startStr–$endStr"
        } else if (durationMin != null) {
            when {
                durationMin >= 420L -> "GOOD"
                durationMin >= 360L -> "FAIR"
                else -> "SHORT"
            }
        } else {
            "NO SLEEP"
        }

        val pillTone = when {
            durationMin == null -> WidgetTone.MUTED
            durationMin >= 420L -> WidgetTone.LIME
            durationMin >= 360L -> WidgetTone.CYAN
            else -> WidgetTone.AMBER
        }

        val deep = snapshot.lastSleepDeepMinutes ?: 0L
        val rem = snapshot.lastSleepRemMinutes ?: 0L
        val stagesOrAvgText = when {
            deep > 0L || rem > 0L -> "DEEP ${formatMinutesCompact(deep)} • REM ${formatMinutesCompact(rem)}"
            snapshot.sevenDayAvgSleepMinutes != null -> "7D AVG ${formatMinutesCompact(snapshot.sevenDayAvgSleepMinutes)}"
            else -> "No stage breakdown logged"
        }

        val rhr = snapshot.latestRhrBpm
        val rhrAvg = snapshot.sevenDayAvgRhrBpm
        val footerText = when {
            rhr != null && rhrAvg != null -> "RHR $rhr BPM • 7D $rhrAvg"
            rhr != null -> "RHR $rhr BPM"
            else -> "RHR -- BPM"
        }

        return HcSleepWidgetModel(
            pillText = pillText,
            pillTone = pillTone,
            durationText = durationText,
            stagesOrAvgText = stagesOrAvgText,
            footerText = footerText
        )
    }

    fun formatHcHub(
        snapshot: HealthConnectStatsSnapshot?,
        workouts: List<WorkoutPlan>,
        runs: List<RunSessionEntity>,
        stepGoal: Int = 10_000,
        distanceUnit: DistanceUnit = DistanceUnit.KM,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HcHubWidgetModel {
        val recovery = formatHcRecovery(snapshot, zoneId)
        val activity = formatHcDailyActivity(snapshot, stepGoal = stepGoal, distanceUnit = distanceUnit)
        val workout = formatTodayWorkout(workouts, today = today, distanceUnit = distanceUnit)
        val week = formatWeeklySummary(runs, today = today, zoneId = zoneId, distanceUnit = distanceUnit)

        val unitLabel = RunningAnalyticsMath.unitLabel(distanceUnit)
        val stepsLabel = if (snapshot?.hasAnyHealthPermission == true && snapshot.todaySteps != null) {
            "STEPS • ${activity.goalPill}"
        } else {
            "STEPS"
        }

        val todayDistText = if (snapshot?.hasAnyHealthPermission == true && snapshot.todayDistanceMeters != null) {
            "${RunningAnalyticsMath.formatDistance(snapshot.todayDistanceMeters, distanceUnit)} $unitLabel"
        } else {
            "-- $unitLabel"
        }

        val kcal = snapshot?.todayActiveKcal
        val minHr = snapshot?.todayMinHrBpm
        val maxHr = snapshot?.todayMaxHrBpm
        val (activityThirdLabel, activityThirdText) = when {
            kcal != null && kcal >= 1.0 -> "ACTIVE" to "${kcal.roundToInt()} KCAL"
            minHr != null && maxHr != null -> "HR RANGE" to "$minHr–$maxHr"
            else -> "ACTIVE" to "-- KCAL"
        }

        val workoutHeader = workout.badgeText
        val workoutHeaderTone = if (workout.isTodayHighlighted) WidgetTone.LIME else WidgetTone.CYAN

        val weekHeader = "WEEK • ${week.runCountPill}"
        val weekSub = "${week.totalTimeText} • ${week.avgPaceHrText.removePrefix("AVG ")}"

        val footerParts = buildList {
            if (snapshot?.hasAnyHealthPermission == true) {
                snapshot.sevenDayAvgSteps?.let { add("7D STEPS %,d".format(Locale.US, it)) }
                snapshot.sevenDayAvgSleepMinutes?.let { add("SLEEP ${formatMinutesCompact(it)}") }
                if (snapshot.syncedAtEpochMs > 0L) {
                    val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()).withZone(zoneId)
                    add("SYNC ${fmt.format(Instant.ofEpochMilli(snapshot.syncedAtEpochMs))}")
                }
            } else {
                add("Tap to sync Health Connect")
            }
        }

        return HcHubWidgetModel(
            statusPill = recovery.statusPill,
            statusTone = recovery.statusTone,
            stepsLabel = stepsLabel,
            stepsText = activity.stepsText,
            stepsTone = if (activity.goalTone == WidgetTone.MUTED) WidgetTone.PRIMARY else activity.goalTone,
            todayDistText = todayDistText,
            activityThirdLabel = activityThirdLabel,
            activityThirdText = activityThirdText,
            sleepText = recovery.sleepText,
            sleepTone = recovery.sleepTone,
            rhrText = recovery.rhrText,
            rhrTone = recovery.rhrTone,
            recoveryThirdLabel = recovery.thirdLabel,
            recoveryThirdText = recovery.thirdText,
            recoveryThirdTone = recovery.thirdTone,
            workoutHeader = workoutHeader,
            workoutHeaderTone = workoutHeaderTone,
            workoutTitle = workout.title,
            workoutDetails = workout.details,
            weekHeader = weekHeader,
            weekDistanceText = week.totalDistanceText,
            weekPaceHrText = weekSub,
            footerText = footerParts.joinToString(" • ").ifEmpty { recovery.footerText }
        )
    }

    fun formatMinutesCompact(totalMinutes: Long): String {
        val safe = totalMinutes.coerceAtLeast(0L)
        val h = safe / 60L
        val m = safe % 60L
        return if (h > 0L) "${h}H %02dM".format(Locale.US, m) else "${m}M"
    }

    private fun formatShortDate(iso: String?): String {
        if (iso.isNullOrBlank()) return "UPCOMING"
        return runCatching {
            LocalDate.parse(iso)
                .format(DateTimeFormatter.ofPattern("EEE dd MMM", Locale.getDefault()))
                .uppercase()
        }.getOrElse { iso }
    }
}
