package dev.paceguard.shared.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsPaceSmootherTest {

    // Roughly ~11.11 meters per 0.0001 deg latitude
    private val baseLat = 37.7749
    private val baseLon = -122.4194

    @Test
    fun `computes accurate steady running pace over 15s window`() {
        val smoother = GpsPaceSmoother()
        // Move ~3.0 m/s (approx 5:33 /km -> 333 sec/km)
        // 0.000027 deg lat ≈ 3.002 m per second
        val stepLat = 0.000027
        var snapshot = PaceSnapshot(null, 0.0, 0.0, 0, 0)

        for (sec in 0..10) {
            snapshot = smoother.onFix(
                GpsFix(
                    lat = baseLat + sec * stepLat,
                    lon = baseLon,
                    accuracyMeters = 6f,
                    timestampMs = sec * 1000L
                )
            )
        }

        assertEquals(11, snapshot.acceptedFixes)
        assertEquals(0, snapshot.rejectedFixes)
        assertTrue(snapshot.cumulativeDistanceMeters in 28.0..32.0)
        assertNotNull(snapshot.smoothedPaceSecPerKm)
        assertTrue(snapshot.smoothedPaceSecPerKm!! in 320..345)
    }

    @Test
    fun `rejects poor accuracy fixes and GPS teleport spikes`() {
        val smoother = GpsPaceSmoother()
        smoother.onFix(GpsFix(baseLat, baseLon, accuracyMeters = 5f, timestampMs = 0L))
        // Move 3 m/s at t=1s
        smoother.onFix(GpsFix(baseLat + 0.000027, baseLon, accuracyMeters = 5f, timestampMs = 1_000L))

        // Poor accuracy fix (> 15m) should be rejected
        val poorAcc = smoother.onFix(
            GpsFix(baseLat + 0.001, baseLon, accuracyMeters = 24f, timestampMs = 2_000L)
        )
        assertEquals(2, poorAcc.acceptedFixes)
        assertEquals(1, poorAcc.rejectedFixes)

        // Teleport spike: 200 meters in 1 second (200 m/s > 7.5 m/s) should be rejected
        val spike = smoother.onFix(
            GpsFix(baseLat + 0.002, baseLon, accuracyMeters = 5f, timestampMs = 3_000L)
        )
        assertEquals(2, spike.acceptedFixes)
        assertEquals(2, spike.rejectedFixes)

        // Next genuine fix near previous valid anchor at t=4s (approx 9m over 3s = 3.0 m/s) succeeds
        val recovered = smoother.onFix(
            GpsFix(baseLat + 0.000108, baseLon, accuracyMeters = 5f, timestampMs = 4_000L)
        )
        assertEquals(3, recovered.acceptedFixes)
        assertEquals(2, recovered.rejectedFixes)
    }

    @Test
    fun `rolling window evicts old segments and returns null pace when stationary`() {
        val smoother = GpsPaceSmoother(windowMs = 15_000L)
        smoother.onFix(GpsFix(baseLat, baseLon, accuracyMeters = 5f, timestampMs = 0L))
        smoother.onFix(GpsFix(baseLat + 0.000027, baseLon, accuracyMeters = 5f, timestampMs = 1_000L))

        // 20 seconds later at same spot -> rolling window is empty/stationary -> null pace
        val stationary = smoother.onFix(
            GpsFix(baseLat + 0.000027, baseLon, accuracyMeters = 5f, timestampMs = 20_000L)
        )
        assertNull(stationary.smoothedPaceSecPerKm)
    }

    @Test
    fun `reanchors after 3 consecutive consistent fixes following stale initial anchor`() {
        val smoother = GpsPaceSmoother()
        // Initial stale anchor ~1.1km away
        smoother.onFix(GpsFix(baseLat, baseLon, accuracyMeters = 8f, timestampMs = 0L))

        val jumpedLat = baseLat + 0.01 // ~1.1km jump
        val stepLat = 0.000027 // ~3.0 m/s
        // First 2 fixes at true location look like spikes from stale anchor
        val spike1 = smoother.onFix(GpsFix(jumpedLat, baseLon, accuracyMeters = 5f, timestampMs = 1_000L))
        val spike2 = smoother.onFix(GpsFix(jumpedLat + stepLat, baseLon, accuracyMeters = 5f, timestampMs = 2_000L))
        assertEquals(0.0, spike1.cumulativeDistanceMeters, 0.001)
        assertEquals(0.0, spike2.cumulativeDistanceMeters, 0.001)

        // 3rd consistent fix at true location re-anchors without adding the 1.1km jump
        val reanchored = smoother.onFix(GpsFix(jumpedLat + 2 * stepLat, baseLon, accuracyMeters = 5f, timestampMs = 3_000L))
        assertEquals(0.0, reanchored.cumulativeDistanceMeters, 0.001)
        assertEquals(2, reanchored.acceptedFixes)

        // Subsequent fix accumulates distance cleanly (~3m)
        val moving = smoother.onFix(GpsFix(jumpedLat + 3 * stepLat, baseLon, accuracyMeters = 5f, timestampMs = 4_000L))
        assertTrue(moving.cumulativeDistanceMeters in 2.5..3.5)
    }

    @Test
    fun `doppler speed provides immediate live pace and blends with haversine`() {
        val smoother = GpsPaceSmoother()
        val first = smoother.onFix(
            GpsFix(baseLat, baseLon, accuracyMeters = 6f, timestampMs = 0L, speedMps = 3.33f)
        )
        assertNotNull(first.smoothedPaceSecPerKm)
        assertTrue(first.smoothedPaceSecPerKm!! in 295..305)

        val stepLat = 0.00003 // ~3.33 m/s
        for (sec in 1..4) {
            smoother.onFix(
                GpsFix(baseLat + sec * stepLat, baseLon, accuracyMeters = 6f, timestampMs = sec * 1_000L, speedMps = 3.33f)
            )
        }
        val snap = smoother.currentSnapshot(4_000L)
        assertNotNull(snap.smoothedPaceSecPerKm)
        assertTrue(snap.smoothedPaceSecPerKm!! in 295..310)
    }

    @Test
    fun `clearAnchor preserves cumulative distance without post-pause teleport jump`() {
        val smoother = GpsPaceSmoother()
        val stepLat = 0.000027
        smoother.onFix(GpsFix(baseLat, baseLon, accuracyMeters = 5f, timestampMs = 0L))
        val beforePause = smoother.onFix(GpsFix(baseLat + stepLat, baseLon, accuracyMeters = 5f, timestampMs = 1_000L))
        val distBeforePause = beforePause.cumulativeDistanceMeters
        assertTrue(distBeforePause in 2.5..3.5)

        smoother.clearAnchor()
        // Resume 500m away after pausing/relocating
        val resume = smoother.onFix(GpsFix(baseLat + 0.005, baseLon, accuracyMeters = 5f, timestampMs = 30_000L))
        assertEquals(distBeforePause, resume.cumulativeDistanceMeters, 0.001)
    }

    @Test
    fun `zero doppler speed does not suppress valid haversine running pace`() {
        val smoother = GpsPaceSmoother(maxAccuracyMeters = 65f, maxPlausibleSpeedMps = 9.0)
        val stepLat = 0.000027 // ~3.0 m/s
        for (sec in 0..5) {
            smoother.onFix(
                GpsFix(
                    lat = baseLat + sec * stepLat,
                    lon = baseLon,
                    accuracyMeters = 12f,
                    timestampMs = sec * 1_000L,
                    speedMps = 0.0f
                )
            )
        }
        val snap = smoother.currentSnapshot(5_000L)
        assertTrue(snap.cumulativeDistanceMeters in 13.5..16.5)
        assertNotNull(snap.smoothedPaceSecPerKm)
        assertTrue(snap.smoothedPaceSecPerKm!! in 320..345)
    }

    @Test
    fun `accepts typical wrist GPS accuracy up to 65m and accumulates distance and pace`() {
        val smoother = GpsPaceSmoother(maxAccuracyMeters = 65f, maxPlausibleSpeedMps = 9.0)
        val stepLat = 0.00003 // ~3.33 m/s
        for (sec in 0..5) {
            smoother.onFix(
                GpsFix(
                    lat = baseLat + sec * stepLat,
                    lon = baseLon,
                    accuracyMeters = 45f,
                    timestampMs = sec * 1_000L
                )
            )
        }
        val snap = smoother.currentSnapshot(5_000L)
        assertEquals(6, snap.acceptedFixes)
        assertEquals(0, snap.rejectedFixes)
        assertTrue(snap.cumulativeDistanceMeters in 15.0..18.5)
        assertNotNull(snap.smoothedPaceSecPerKm)
    }

    @Test
    fun `replays OnePlus Watch 3 125m accuracy log coordinates with valid distance and pace`() {
        val smoother = GpsPaceSmoother(maxAccuracyMeters = 250f, maxPlausibleSpeedMps = 12.0)
        val fixes = listOf(
            Triple(37.03390, -7.82829, 1.96f),
            Triple(37.03388, -7.82828, 1.90f),
            Triple(37.03387, -7.82827, 1.90f),
            Triple(37.03385, -7.82828, 1.90f),
            Triple(37.03383, -7.82828, 1.96f),
            Triple(37.03382, -7.82830, 1.85f),
            Triple(37.03380, -7.82830, 1.90f),
            Triple(37.03378, -7.82831, 1.90f),
            Triple(37.03377, -7.82832, 1.96f),
            Triple(37.03376, -7.82834, 1.90f),
            Triple(37.03376, -7.82836, 1.90f),
            Triple(37.03375, -7.82837, 1.85f),
            Triple(37.03375, -7.82839, 1.75f),
            Triple(37.03374, -7.82841, 1.80f),
            Triple(37.03372, -7.82842, 1.80f),
            Triple(37.03370, -7.82843, 1.96f),
            Triple(37.03368, -7.82843, 1.96f),
            Triple(37.03366, -7.82845, 1.96f)
        )
        fixes.forEachIndexed { idx, (lat, lon, spd) ->
            smoother.onFix(
                GpsFix(
                    lat = lat,
                    lon = lon,
                    accuracyMeters = 125.0f,
                    timestampMs = (idx + 1) * 1_000L,
                    speedMps = spd
                )
            )
        }
        val snap = smoother.currentSnapshot(fixes.size * 1_000L)
        assertEquals(fixes.size, snap.acceptedFixes)
        assertEquals(0, snap.rejectedFixes)
        assertTrue(snap.cumulativeDistanceMeters in 25.0..40.0)
        assertNotNull(snap.smoothedPaceSecPerKm)
        assertTrue(snap.smoothedPaceSecPerKm!! in 480..580)
    }

    @Test
    fun `suppresses indoor stationary drift with low nonzero doppler speed`() {
        val smoother = GpsPaceSmoother(maxAccuracyMeters = 250f, maxPlausibleSpeedMps = 12.0)
        // Replay indoor tail pattern from document-62439ba63a526a08.txt (acc 13..20m, spd 0.05..0.44 m/s)
        val anchor = GpsFix(37.03511, -7.83243, accuracyMeters = 13.3f, timestampMs = 1_000L, speedMps = 0.05f)
        smoother.onFix(anchor)

        val indoorFixes = listOf(
            GpsFix(37.03506, -7.83249, accuracyMeters = 17.1f, timestampMs = 2_000L, speedMps = 0.44f), // ~7.7m wander
            GpsFix(37.03507, -7.83248, accuracyMeters = 15.2f, timestampMs = 3_000L, speedMps = 0.17f), // ~6.3m wander
            GpsFix(37.03509, -7.83245, accuracyMeters = 14.0f, timestampMs = 4_000L, speedMps = 0.12f), // ~2.8m wander
            GpsFix(37.03505, -7.83250, accuracyMeters = 19.0f, timestampMs = 5_000L, speedMps = 0.30f)  // ~9.1m wander
        )
        var lastSnap = smoother.currentSnapshot(1_000L)
        for (fix in indoorFixes) {
            lastSnap = smoother.onFix(fix)
            assertEquals("STATIONARY_DRIFT", lastSnap.lastDecision)
        }
        assertEquals(0.0, lastSnap.cumulativeDistanceMeters, 0.001)
        assertNull(lastSnap.smoothedPaceSecPerKm)
    }

    @Test
    fun `suppresses sub-3m stationary jitter without doppler while accepting genuine slow walk displacement`() {
        val smoother = GpsPaceSmoother(maxAccuracyMeters = 65f, maxPlausibleSpeedMps = 9.0)
        // Anchor pinned at baseLat
        smoother.onFix(GpsFix(baseLat, baseLon, accuracyMeters = 8f, timestampMs = 0L, speedMps = null))

        // Tiny < 3m jitter within 5s window at < 0.5 m/s -> suppressed, anchor stays pinned
        val jitter1 = smoother.onFix(GpsFix(baseLat + 0.000008, baseLon, accuracyMeters = 8f, timestampMs = 2_000L, speedMps = 0.0f))
        assertEquals("STATIONARY_DRIFT", jitter1.lastDecision)
        assertEquals(0.0, jitter1.cumulativeDistanceMeters, 0.001)

        val jitter2 = smoother.onFix(GpsFix(baseLat + 0.000015, baseLon, accuracyMeters = 8f, timestampMs = 4_000L, speedMps = null))
        assertEquals("STATIONARY_DRIFT", jitter2.lastDecision)
        assertEquals(0.0, jitter2.cumulativeDistanceMeters, 0.001)

        // Genuine displacement > 3m from pinned anchor -> accepted with full distance (~5.5m)
        val walk = smoother.onFix(GpsFix(baseLat + 0.000050, baseLon, accuracyMeters = 8f, timestampMs = 6_000L, speedMps = null))
        assertEquals("ACCEPTED", walk.lastDecision)
        assertTrue(walk.cumulativeDistanceMeters in 5.0..6.0)
    }
}
