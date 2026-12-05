package dev.paceguard.app.health

import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.engine.ZoneTimeSlice
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.FootwearItem
import dev.paceguard.shared.model.TorsionalFeel
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCoachPromptFormatterTest {

    @Test
    fun `formats clinical markdown prompt with athlete zones, footwear, and json summary`() {
        val profile = AthleteProfile(
            age = 34,
            heightCm = 178,
            weightKg = 72.5,
            restingHr = 54,
            maxHr = 186,
            targetCadenceFloorSpm = 152,
            strideLengthCeilingMeters = 1.10,
            injuryNotes = "Mild right achilles history"
        )
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(profile.restingHr, profile.maxHr)
        val shoe = FootwearItem(
            id = "s1",
            modelName = "Superblast 2",
            stackHeightMm = 45,
            heelDropMm = 8,
            torsionalFeel = TorsionalFeel.STIFF,
            initialKm = 50.0,
            loggedKm = 10.0
        )
        val run = RunTelemetryForExport(
            runId = "r1",
            sourceAppLabel = "Via OHealth",
            runMode = "SIDECAR",
            workoutName = "Aerobic Base Z2",
            startEpochMs = 1_700_000_000_000L,
            endEpochMs = 1_700_001_800_000L,
            distanceMeters = 4500.0,
            avgPaceSecPerKm = 400,
            avgHrBpm = 144,
            maxHrBpm = 152,
            avgCadenceSpm = 156,
            efficiencyFactor = 1.04,
            cardiacDriftPct = 2.1,
            estimatedStrideMeters = 0.96,
            zoneSlices = listOf(
                ZoneTimeSlice(1, "RECOVERY", 300, 16.7f),
                ZoneTimeSlice(2, "AEROBIC BASE", 1500, 83.3f)
            ),
            splits = emptyList(),
            alerts = emptyList(),
            painTags = listOf("NONE"),
            rpe = 4,
            notes = "Felt controlled"
        )

        val prompt = AiCoachPromptFormatter.formatPrompt(profile, zones, shoe, run)
        assertTrue(prompt.contains("# PaceGuard Post-Run Coaching Telemetry"))
        assertTrue(prompt.contains("Superblast 2"))
        assertTrue(prompt.contains("Via OHealth"))
        assertTrue(prompt.contains("Mild right achilles history"))
        assertTrue(prompt.contains("```json"))
        assertTrue(prompt.contains("\"overstridingFlag\": false"))
    }
}
