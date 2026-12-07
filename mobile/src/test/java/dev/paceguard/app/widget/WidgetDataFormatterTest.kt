package dev.paceguard.app.widget

import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.app.health.HealthConnectStatsSnapshot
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

    @Test
    fun `formatHcRecovery evaluates READY with HRV and falls back to WEIGHT`() {
        val zone = ZoneId.of("UTC")
        val empty = WidgetDataFormatter.formatHcRecovery(null, zone)
        assertEquals("NO DATA", empty.statusPill)
        assertEquals("--", empty.sleepText)

        val readySnap = HealthConnectStatsSnapshot(
            syncedAtEpochMs = LocalDate.of(2026, 12, 6).atTime(8, 15).atZone(zone).toInstant().toEpochMilli(),
            hasAnyHealthPermission = true,
            lastSleepDurationMinutes = 460L, // 7h 40m -> LIME
            sevenDayAvgSleepMinutes = 440L,
            latestRhrBpm = 53,
            sevenDayAvgRhrBpm = 55,
            latestHrvRmssdMs = 64.2,
            sevenDayAvgHrvRmssdMs = 60.0
        )
        val ready = WidgetDataFormatter.formatHcRecovery(readySnap, zone)
        assertEquals("READY", ready.statusPill)
        assertEquals(WidgetTone.LIME, ready.statusTone)
        assertEquals("7H 40M", ready.sleepText)
        assertEquals("53 BPM", ready.rhrText)
        assertEquals("HRV", ready.thirdLabel)
        assertEquals("64 MS", ready.thirdText)
        assertTrue(ready.footerText.contains("7D SLEEP 7H 20M"))
        assertTrue(ready.footerText.contains("RHR 53 (-2)"))

        val lowWeightSnap = HealthConnectStatsSnapshot(
            syncedAtEpochMs = LocalDate.of(2026, 12, 6).atTime(8, 15).atZone(zone).toInstant().toEpochMilli(),
            hasAnyHealthPermission = true,
            lastSleepDurationMinutes = 310L, // 5h 10m -> AMBER
            latestRhrBpm = 62,
            sevenDayAvgRhrBpm = 54,
            latestWeightKg = 71.4
        )
        val low = WidgetDataFormatter.formatHcRecovery(lowWeightSnap, zone)
        assertEquals("LOW", low.statusPill)
        assertEquals(WidgetTone.AMBER, low.statusTone)
        assertEquals("WEIGHT", low.thirdLabel)
        assertEquals("71.4 KG", low.thirdText)
    }

    @Test
    fun `formatHcDailyActivity uses configurable step goal and formats distance plus calories`() {
        val snap = HealthConnectStatsSnapshot(
            syncedAtEpochMs = 1_000L,
            hasAnyHealthPermission = true,
            todaySteps = 9_600L,
            sevenDayAvgSteps = 8_450L,
            todayDistanceMeters = 8046.72, // 5.00 mi
            todayActiveKcal = 542.4
        )

        val reached = WidgetDataFormatter.formatHcDailyActivity(
            snapshot = snap,
            stepGoal = 8_000,
            distanceUnit = DistanceUnit.MI
        )
        assertEquals("120%", reached.goalPill)
        assertEquals(WidgetTone.LIME, reached.goalTone)
        assertEquals("9,600", reached.stepsText)
        assertEquals("5.00 MI • 542 KCAL", reached.secondaryLine)
        assertEquals("GOAL 8,000 • 7D AVG 8,450", reached.footerText)

        val inProgress = WidgetDataFormatter.formatHcDailyActivity(
            snapshot = snap.copy(todayActiveKcal = null, todayMinHrBpm = 52, todayMaxHrBpm = 149),
            stepGoal = 12_000,
            distanceUnit = DistanceUnit.KM
        )
        assertEquals("80%", inProgress.goalPill)
        assertEquals(WidgetTone.CYAN, inProgress.goalTone)
        assertEquals("8.05 KM • HR 52–149", inProgress.secondaryLine)
    }

    @Test
    fun `formatHcSleep renders sleep window stages and RHR comparison`() {
        val zone = ZoneId.of("UTC")
        val startMs = LocalDate.of(2026, 12, 5).atTime(23, 15).atZone(zone).toInstant().toEpochMilli()
        val endMs = LocalDate.of(2026, 12, 6).atTime(6, 55).atZone(zone).toInstant().toEpochMilli()

        val withStages = HealthConnectStatsSnapshot(
            syncedAtEpochMs = endMs,
            hasAnyHealthPermission = true,
            lastSleepDurationMinutes = 450L,
            lastSleepStartEpochMs = startMs,
            lastSleepEndEpochMs = endMs,
            lastSleepDeepMinutes = 84L,
            lastSleepRemMinutes = 112L,
            sevenDayAvgSleepMinutes = 435L,
            latestRhrBpm = 54,
            sevenDayAvgRhrBpm = 56
        )
        val m1 = WidgetDataFormatter.formatHcSleep(withStages, zone)
        assertEquals("23:15–06:55", m1.pillText)
        assertEquals(WidgetTone.LIME, m1.pillTone)
        assertEquals("7H 30M", m1.durationText)
        assertEquals("DEEP 1H 24M • REM 1H 52M", m1.stagesOrAvgText)
        assertEquals("RHR 54 BPM • 7D 56", m1.footerText)

        val shortNoStages = withStages.copy(
            lastSleepDurationMinutes = 330L,
            lastSleepDeepMinutes = null,
            lastSleepRemMinutes = null
        )
        val m2 = WidgetDataFormatter.formatHcSleep(shortNoStages, zone)
        assertEquals(WidgetTone.AMBER, m2.pillTone)
        assertEquals("5H 30M", m2.durationText)
        assertEquals("7D AVG 7H 15M", m2.stagesOrAvgText)
    }

    @Test
    fun `formatHcHub combines activity recovery workout and weekly summary cleanly`() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 6)

        val empty = WidgetDataFormatter.formatHcHub(
            snapshot = null,
            workouts = emptyList(),
            runs = emptyList(),
            today = today,
            zoneId = zone
        )
        assertEquals("NO DATA", empty.statusPill)
        assertEquals("--", empty.stepsText)
        assertEquals("-- KM", empty.todayDistText)
        assertEquals("WEEK • 0 RUNS", empty.weekHeader)
        assertEquals("Tap to sync Health Connect", empty.footerText)

        val snap = HealthConnectStatsSnapshot(
            syncedAtEpochMs = today.atTime(9, 10).atZone(zone).toInstant().toEpochMilli(),
            hasAnyHealthPermission = true,
            todaySteps = 10_500L,
            sevenDayAvgSteps = 8_900L,
            todayDistanceMeters = 8_240.0,
            todayActiveKcal = 620.0,
            lastSleepDurationMinutes = 450L,
            sevenDayAvgSleepMinutes = 435L,
            latestRhrBpm = 53,
            sevenDayAvgRhrBpm = 55,
            latestHrvRmssdMs = 68.0,
            sevenDayAvgHrvRmssdMs = 62.0
        )
        val workouts = listOf(
            WorkoutPlan(
                id = "w_today",
                name = "Aerobic Base 45",
                elements = listOf(
                    IntervalBlock("b1", BlockType.RUN, "RUN", BlockTrigger.DurationTrigger(2700), hrCeilingBpm = 152)
                ),
                scheduledDateIso = "2026-12-06",
                externalSource = SOURCE_INTERVALS_ICU
            )
        )
        val runs = listOf(
            RunSessionEntity(
                id = "r1",
                sourceAppLabel = "PaceGuard",
                runMode = "SIDECAR",
                workoutName = "Morning Run",
                startEpochMs = today.atTime(7, 0).atZone(zone).toInstant().toEpochMilli(),
                endEpochMs = today.atTime(7, 45).atZone(zone).toInstant().toEpochMilli(),
                activeDurationSec = 2700L,
                distanceMeters = 8000.0,
                avgHrBpm = 148
            )
        )

        val hub = WidgetDataFormatter.formatHcHub(
            snapshot = snap,
            workouts = workouts,
            runs = runs,
            stepGoal = 10_000,
            distanceUnit = DistanceUnit.KM,
            today = today,
            zoneId = zone
        )
        assertEquals("READY", hub.statusPill)
        assertEquals("STEPS • 105%", hub.stepsLabel)
        assertEquals("10,500", hub.stepsText)
        assertEquals(WidgetTone.LIME, hub.stepsTone)
        assertEquals("8.24 KM", hub.todayDistText)
        assertEquals("ACTIVE", hub.activityThirdLabel)
        assertEquals("620 KCAL", hub.activityThirdText)
        assertEquals("7H 30M", hub.sleepText)
        assertEquals("53 BPM", hub.rhrText)
        assertEquals("HRV", hub.recoveryThirdLabel)
        assertEquals("68 MS", hub.recoveryThirdText)
        assertEquals("TODAY • ICU", hub.workoutHeader)
        assertEquals("AEROBIC BASE 45", hub.workoutTitle)
        assertEquals("WEEK • 1 RUN", hub.weekHeader)
        assertEquals("8.00 KM", hub.weekDistanceText)
        assertTrue(hub.footerText.contains("7D STEPS 8,900"))
        assertTrue(hub.footerText.contains("SLEEP 7H 15M"))
        assertTrue(hub.footerText.contains("SYNC 09:10"))
    }
}
