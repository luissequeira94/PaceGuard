package dev.paceguard.app.widget

import dev.paceguard.app.data.local.RunSessionEntity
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

    private fun formatShortDate(iso: String?): String {
        if (iso.isNullOrBlank()) return "UPCOMING"
        return runCatching {
            LocalDate.parse(iso)
                .format(DateTimeFormatter.ofPattern("EEE dd MMM", Locale.getDefault()))
                .uppercase()
        }.getOrElse { iso }
    }
}
