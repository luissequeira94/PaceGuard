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
}
