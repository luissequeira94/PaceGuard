package dev.paceguard.app.widget

import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.PaceWindow
import dev.paceguard.shared.model.SOURCE_INTERVALS_ICU
import dev.paceguard.shared.model.WorkoutPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WidgetDataFormatterTest {

    @Test
    fun `formatTodayWorkout prioritizes today scheduled workout and shows next upcoming`() {
        val today = LocalDate.of(2026, 12, 5)
        val workouts = listOf(
            WorkoutPlan(
                id = "lib_1",
                name = "Library Easy",
                elements = listOf(
                    IntervalBlock("b0", BlockType.RUN, "RUN", BlockTrigger.DurationTrigger(1800))
                )
            ),
            WorkoutPlan(
                id = "icu_2",
                name = "Long Aerobic",
                elements = listOf(
                    IntervalBlock("b2", BlockType.RUN, "RUN", BlockTrigger.DurationTrigger(3600))
                ),
                scheduledDateIso = "2026-12-06",
                externalSource = SOURCE_INTERVALS_ICU
            ),
            WorkoutPlan(
                id = "icu_1",
                name = "Pace Guarded Cruise",
                elements = listOf(
                    IntervalBlock(
                        id = "b1",
                        type = BlockType.RUN,
                        label = "CRUISE",
                        trigger = BlockTrigger.DurationTrigger(2400),
                        paceWindow = PaceWindow(555, 585),
                        hrCeilingBpm = 165
                    )
                ),
                scheduledDateIso = "2026-12-05",
                externalSource = SOURCE_INTERVALS_ICU
            )
        )

        val model = WidgetDataFormatter.formatTodayWorkout(workouts, today)

        assertTrue(model.isTodayHighlighted)
        assertEquals("TODAY • ICU", model.badgeText)
        assertEquals("PACE GUARDED CRUISE", model.title)
        assertTrue(model.details.contains("1 STEP"))
        assertTrue(model.details.contains("40:00"))
        assertTrue(model.details.contains("09:15–09:45 /KM"))
        assertTrue(model.details.contains("CAP 165 BPM"))
        assertEquals("NEXT: TOMORROW • Long Aerobic", model.nextUpLine)
    }

    @Test
    fun `formatTodayWorkout falls back to library message when nothing scheduled`() {
        val today = LocalDate.of(2026, 12, 5)
        val libOnly = listOf(
            WorkoutPlan(
                id = "lib_1",
                name = "Starter",
                elements = listOf(IntervalBlock("b", BlockType.RUN, "RUN", BlockTrigger.OpenTrigger))
            )
        )

        val model = WidgetDataFormatter.formatTodayWorkout(libOnly, today)
        assertFalse(model.isTodayHighlighted)
        assertEquals("LIBRARY", model.badgeText)
        assertEquals("1 WORKOUT READY", model.title)
        assertNull(model.nextUpLine)
    }

    @Test
    fun `formatLastRun handles empty state and formats latest run telemetry`() {
        val zone = ZoneId.of("UTC")
        val empty = WidgetDataFormatter.formatLastRun(emptyList(), zone)
        assertEquals("NO RUNS LOGGED", empty.title)
        assertEquals("-- KM", empty.distanceText)

        val older = RunSessionEntity(
            id = "r1",
            sourceAppLabel = "OHealth",
            runMode = "SIDECAR",
            workoutName = "Old Run",
            startEpochMs = LocalDate.of(2026, 12, 1).atTime(7, 0).atZone(zone).toInstant().toEpochMilli(),
            endEpochMs = LocalDate.of(2026, 12, 1).atTime(7, 30).atZone(zone).toInstant().toEpochMilli(),
            distanceMeters = 4000.0
        )
        val latest = RunSessionEntity(
            id = "r2",
            sourceAppLabel = "Via PaceGuard",
            runMode = "STANDALONE",
            workoutName = "Tempo Run",
            startEpochMs = LocalDate.of(2026, 12, 5).atTime(8, 15).atZone(zone).toInstant().toEpochMilli(),
            endEpochMs = LocalDate.of(2026, 12, 5).atTime(8, 55).atZone(zone).toInstant().toEpochMilli(),
            activeDurationSec = 2400L,
            distanceMeters = 8000.0,
            avgPaceSecPerKm = 300,
            avgHrBpm = 158,
            avgCadenceSpm = 172,
            efficiencyFactor = 1.27
        )

        val model = WidgetDataFormatter.formatLastRun(listOf(older, latest), zone)
        assertEquals("TEMPO RUN", model.title)
        assertEquals("8.00 KM", model.distanceText)
        assertEquals("05:00 /KM", model.paceText)
        assertEquals("158 BPM", model.hrText)
        assertTrue(model.footerText.contains("TIME 40:00"))
        assertTrue(model.footerText.contains("172 SPM"))
        assertTrue(model.footerText.contains("EF 1.27"))
    }

    @Test
    fun `formatWeeklySummary aggregates only Monday through Sunday of current week`() {
        val zone = ZoneId.of("UTC")
        val saturday = LocalDate.of(2026, 12, 5) // ISO week: Mon Nov 30 .. Sun Dec 6

        val prevWeekSunday = RunSessionEntity(
            id = "prev",
            sourceAppLabel = "OHealth",
            runMode = "SIDECAR",
            workoutName = "Prev Week",
            startEpochMs = LocalDate.of(2026, 11, 29).atTime(20, 0).atZone(zone).toInstant().toEpochMilli(),
            endEpochMs = LocalDate.of(2026, 11, 29).atTime(21, 0).atZone(zone).toInstant().toEpochMilli(),
            activeDurationSec = 3600L,
            distanceMeters = 10_000.0,
            avgHrBpm = 150
        )
        val mondayRun = RunSessionEntity(
            id = "mon",
            sourceAppLabel = "OHealth",
            runMode = "SIDECAR",
            workoutName = "Monday Easy",
            startEpochMs = LocalDate.of(2026, 11, 30).atTime(7, 0).atZone(zone).toInstant().toEpochMilli(),
            endEpochMs = LocalDate.of(2026, 11, 30).atTime(7, 30).atZone(zone).toInstant().toEpochMilli(),
            activeDurationSec = 1800L,
            distanceMeters = 5_000.0,
            avgHrBpm = 140
        )
        val satRun = RunSessionEntity(
            id = "sat",
            sourceAppLabel = "PaceGuard",
            runMode = "STANDALONE",
            workoutName = "Saturday Long",
            startEpochMs = LocalDate.of(2026, 12, 5).atTime(8, 0).atZone(zone).toInstant().toEpochMilli(),
            endEpochMs = LocalDate.of(2026, 12, 5).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
            activeDurationSec = 3600L,
            distanceMeters = 10_000.0,
            avgHrBpm = 152
        )

        val model = WidgetDataFormatter.formatWeeklySummary(
            runs = listOf(prevWeekSunday, mondayRun, satRun),
            today = saturday,
            zoneId = zone
        )

        assertEquals("2 RUNS", model.runCountPill)
        assertEquals("15.00 KM", model.totalDistanceText)
        assertEquals("TIME 1:30:00", model.totalTimeText) // 5400s
        assertEquals("AVG 06:00 /KM • 146 BPM", model.avgPaceHrText)
    }

    @Test
    fun `formats widgets in miles when DistanceUnit MI is selected`() {
        val zone = ZoneId.of("UTC")
        val sat = LocalDate.of(2026, 12, 5)
        val run = RunSessionEntity(
            id = "r_mi",
            sourceAppLabel = "PaceGuard",
            runMode = "STANDALONE",
            workoutName = "Mile Tempo",
            startEpochMs = sat.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(),
            endEpochMs = sat.atTime(8, 40).atZone(zone).toInstant().toEpochMilli(),
            activeDurationSec = 2400L,
            distanceMeters = 8046.72, // 5.00 mi
            avgPaceSecPerKm = 300,
            avgHrBpm = 160
        )

        val lastModel = WidgetDataFormatter.formatLastRun(listOf(run), zone, DistanceUnit.MI)
        assertEquals("5.00 MI", lastModel.distanceText)
        assertEquals("08:03 /MI", lastModel.paceText)

        val weekModel = WidgetDataFormatter.formatWeeklySummary(listOf(run), sat, zone, DistanceUnit.MI)
        assertEquals("5.00 MI", weekModel.totalDistanceText)
        assertEquals("AVG 08:00 /MI • 160 BPM", weekModel.avgPaceHrText)
    }
}
