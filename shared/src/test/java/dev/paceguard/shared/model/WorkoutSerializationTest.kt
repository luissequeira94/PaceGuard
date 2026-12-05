package dev.paceguard.shared.model

import dev.paceguard.shared.engine.HeartRateZoneCalculator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Test
    fun `starter workout templates round-trip cleanly without discriminator conflict`() {
        val templates = StarterWorkouts.defaultTemplates(1700000000000L)
        for (plan in templates) {
            val encoded = json.encodeToString(plan)
            val decoded = json.decodeFromString<WorkoutPlan>(encoded)
            assertEquals(plan, decoded)
        }

        val syncPayload = WorkoutSyncPayload(workouts = templates, syncedAtEpochMs = 1700000000000L)
        val decodedPayload = json.decodeFromString<WorkoutSyncPayload>(json.encodeToString(syncPayload))
        assertEquals(syncPayload, decodedPayload)
    }

    @Test
    fun `athlete sync payload and session upload envelopes round-trip cleanly`() {
        val profile = AthleteProfile()
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(profile.restingHr, profile.maxHr)
        val athletePayload = AthleteSyncPayload(
            profile = profile,
            zones = zones,
            alertRules = AlertRules(),
            syncedAtEpochMs = 1700000000000L
        )
        assertEquals(athletePayload, json.decodeFromString<AthleteSyncPayload>(json.encodeToString(athletePayload)))

        val split = SplitRecord(
            blockIndex = 0,
            blockLabel = "RUN 1/6",
            blockType = BlockType.RUN,
            startEpochMs = 1000L,
            endEpochMs = 61000L,
            distanceMeters = 250.0,
            avgPaceSecPerKm = 240,
            avgHrBpm = 148,
            avgCadenceSpm = 156
        )
        val sidecar = SessionUploadEnvelope(
            mode = RunMode.SIDECAR,
            sidecarLog = SidecarSessionLog(
                sessionId = "s1",
                workoutName = "Test",
                startEpochMs = 1000L,
                endEpochMs = 61000L,
                totalDistanceMeters = 250.0,
                splits = listOf(split)
            )
        )
        assertEquals(sidecar, json.decodeFromString<SessionUploadEnvelope>(json.encodeToString(sidecar)))

        val standalone = SessionUploadEnvelope(
            mode = RunMode.STANDALONE,
            standaloneBundle = StandaloneSessionBundle(
                sessionId = "s2",
                workoutName = "Test Standalone",
                startEpochMs = 1000L,
                endEpochMs = 61000L,
                totalDistanceMeters = 250.0,
                splits = listOf(split)
            )
        )
        assertEquals(standalone, json.decodeFromString<SessionUploadEnvelope>(json.encodeToString(standalone)))
    }
}
