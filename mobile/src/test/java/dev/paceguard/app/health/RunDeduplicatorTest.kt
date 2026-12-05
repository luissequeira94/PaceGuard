package dev.paceguard.app.health

import dev.paceguard.app.data.local.RunSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunDeduplicatorTest {

    @Test
    fun `merges OHealth, Strava, and Google Fit duplicates into canonical OHealth run without summing distance`() {
        val ohealth = RunSessionEntity(
            id = "hc_ohealth_1",
            healthConnectId = "ohealth_1",
            sourceAppLabel = "Via OHealth",
            sourcePackage = "com.heytap.health",
            runMode = "SIDECAR",
            workoutName = "Outdoor Run",
            startEpochMs = 1_700_000_000_000L,
            endEpochMs = 1_700_001_800_000L, // 30m
            activeDurationSec = 1780L,
            distanceMeters = 5000.0,
            avgPaceSecPerKm = 356,
            avgHrBpm = 148,
            maxHrBpm = 162,
            avgCadenceSpm = 164,
            hrSeriesJson = "[{\"timestampEpochMs\":1700000000000,\"bpm\":145}]",
            speedSeriesJson = "[{\"timestampEpochMs\":1700000000000,\"metersPerSec\":2.8}]",
            painTagsCsv = "CALVES",
            rpe = 6,
            footwearId = "shoe_1",
            notes = "Felt strong",
            linkedHcIdsCsv = "ohealth_1"
        )

        val strava = RunSessionEntity(
            id = "hc_strava_1",
            healthConnectId = "strava_1",
            sourceAppLabel = "Via Strava",
            sourcePackage = "com.strava",
            runMode = "SIDECAR",
            workoutName = "Morning Aerobic Base",
            startEpochMs = 1_700_000_010_000L, // +10s
            endEpochMs = 1_700_001_810_000L,
            activeDurationSec = 1780L,
            distanceMeters = 5020.0,
            avgPaceSecPerKm = 355,
            avgHrBpm = 148,
            linkedHcIdsCsv = "strava_1"
        )

        val googleFit = RunSessionEntity(
            id = "hc_fit_1",
            healthConnectId = "fit_1",
            sourceAppLabel = "Via Google Fit",
            sourcePackage = "com.google.android.apps.fitness",
            runMode = "SIDECAR",
            workoutName = "Outdoor Run",
            startEpochMs = 1_700_000_005_000L,
            endEpochMs = 1_700_001_795_000L,
            distanceMeters = 4980.0,
            linkedHcIdsCsv = "fit_1"
        )

        assertTrue(RunDeduplicator.isSamePhysicalRun(ohealth, strava))
        assertTrue(RunDeduplicator.isSamePhysicalRun(ohealth, googleFit))

        val res = RunDeduplicator.deduplicateList(listOf(googleFit, strava, ohealth))
        assertEquals(1, res.canonicalRuns.size)
        assertEquals(2, res.idsToDelete.size)

        val canonical = res.canonicalRuns.first()
        assertEquals("Via OHealth", canonical.sourceAppLabel)
        // Distance must NOT be summed across the 3 apps
        assertEquals(5000.0, canonical.distanceMeters, 0.01)
        // Backfills specific title from Strava when OHealth title is generic "Outdoor Run"
        assertEquals("Morning Aerobic Base", canonical.workoutName)
        // Preserves user subjective fields
        assertEquals("CALVES", canonical.painTagsCsv)
        assertEquals(6, canonical.rpe)
        assertEquals("shoe_1", canonical.footwearId)
        assertEquals("Felt strong", canonical.notes)
        // Tracks all linked Health Connect IDs
        val linked = RunDeduplicator.allLinkedHcIds(canonical)
        assertTrue(linked.containsAll(listOf("ohealth_1", "strava_1", "fit_1")))
    }

    @Test
    fun `keeps distinct morning and evening runs on the same day separate`() {
        val morning = RunSessionEntity(
            id = "hc_am",
            healthConnectId = "am_1",
            sourceAppLabel = "Via OHealth",
            sourcePackage = "com.heytap.health",
            runMode = "SIDECAR",
            workoutName = "Morning Run",
            startEpochMs = 1_700_000_000_000L,
            endEpochMs = 1_700_001_800_000L,
            distanceMeters = 5000.0
        )
        val evening = RunSessionEntity(
            id = "hc_pm",
            healthConnectId = "pm_1",
            sourceAppLabel = "Via OHealth",
            sourcePackage = "com.heytap.health",
            runMode = "SIDECAR",
            workoutName = "Evening Shakeout",
            startEpochMs = 1_700_036_000_000L, // +10 hours later
            endEpochMs = 1_700_037_200_000L,
            distanceMeters = 3000.0
        )

        assertFalse(RunDeduplicator.isSamePhysicalRun(morning, evening))
        val res = RunDeduplicator.deduplicateList(listOf(morning, evening))
        assertEquals(2, res.canonicalRuns.size)
        assertTrue(res.idsToDelete.isEmpty())
    }
}
