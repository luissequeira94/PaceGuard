package dev.paceguard.app.health

import dev.paceguard.shared.model.SidecarSessionLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunMergeCoordinatorTest {

    @Test
    fun `matches sidecar log with at least 50 percent overlap`() {
        val log = SidecarSessionLog(
            sessionId = "sc_1",
            workoutName = "Aerobic Z2",
            startEpochMs = 1_000_000L,
            endEpochMs = 2_800_000L, // 30m
            totalDistanceMeters = 4000.0
        )
        // OHealth session starts 30s earlier and ends 1m later
        assertTrue(RunMergeCoordinator.isMatch(970_000L, 2_860_000L, log))
    }

    @Test
    fun `matches sidecar log within 5 min tolerance when overlapping`() {
        val log = SidecarSessionLog(
            sessionId = "sc_2",
            workoutName = "Run/Walk",
            startEpochMs = 1_200_000L,
            endEpochMs = 1_800_000L, // 10m
            totalDistanceMeters = 1500.0
        )
        // HC run starts 4m earlier (960_000L) and runs through 2_400_000L
        assertTrue(RunMergeCoordinator.isMatch(960_000L, 2_400_000L, log))
    }

    @Test
    fun `rejects non-overlapping session outside tolerance`() {
        val log = SidecarSessionLog(
            sessionId = "sc_3",
            workoutName = "Morning",
            startEpochMs = 1_000_000L,
            endEpochMs = 2_000_000L,
            totalDistanceMeters = 2000.0
        )
        assertFalse(RunMergeCoordinator.isMatch(5_000_000L, 6_000_000L, log))

        val best = RunMergeCoordinator.findBestMatch(5_000_000L, 6_000_000L, listOf(log))
        assertNull(best)

        val matched = RunMergeCoordinator.findBestMatch(1_010_000L, 2_020_000L, listOf(log))
        assertNotNull(matched)
        assertEquals("sc_3", matched!!.sessionId)
    }
}
