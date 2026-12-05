package dev.paceguard.shared.engine

import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.HrSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunningAnalyticsMathTest {

    @Test
    fun `efficiency factor and cardiac drift calculations`() {
        // 150 m/min at 150 bpm -> EF = 1.0
        val ef1 = RunningAnalyticsMath.computeEfficiencyFactor(150.0, 150.0)
        // 150 m/min at 158 bpm -> EF = 0.9493...
        val ef2 = RunningAnalyticsMath.computeEfficiencyFactor(150.0, 158.0)

        assertNotNull(ef1)
        assertEquals(1.0, ef1!!, 0.001)
        val drift = RunningAnalyticsMath.computeCardiacDriftPercent(ef1, ef2)
        assertNotNull(drift)
        assertTrue(drift!! > 4.5 && drift < 5.5)
    }

    @Test
    fun `stride length and overstride detection`() {
        // 3.0 m/s = 180 m/min; at 150 spm -> stride = 1.20 m
        val stride = RunningAnalyticsMath.estimateStrideLengthMeters(3.0, 150.0)
        assertNotNull(stride)
        assertEquals(1.20, stride!!, 0.001)
        assertTrue(RunningAnalyticsMath.isOverstriding(stride, ceilingMeters = 1.15))
        assertFalse(RunningAnalyticsMath.isOverstriding(stride, ceilingMeters = 1.25))
        assertNull(RunningAnalyticsMath.estimateStrideLengthMeters(0.0, 150.0))
    }

    @Test
    fun `zone distribution sums time across HR samples`() {
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(60, 180)
        val samples = listOf(
            HrSample(0L, 125),      // Z1 for 10s
            HrSample(10_000L, 138), // Z2 for 20s
            HrSample(30_000L, 150)  // Z3 for 10s (until end=40s)
        )
        val slices = RunningAnalyticsMath.computeHrZoneDistribution(samples, zones, 40_000L)
        assertEquals(10L, slices[0].durationSec)
        assertEquals(20L, slices[1].durationSec)
        assertEquals(10L, slices[2].durationSec)
        assertEquals(50f, slices[1].percentage, 0.5f)
    }

    @Test
    fun `formatPace and formatDuration handle valid and edge values`() {
        assertEquals("06:40", RunningAnalyticsMath.formatPace(400))
        assertEquals("--:--", RunningAnalyticsMath.formatPace(null))
        assertEquals("--:--", RunningAnalyticsMath.formatPace(2500))
        assertEquals("05:05", RunningAnalyticsMath.formatDuration(305))
        assertEquals("1:01:05", RunningAnalyticsMath.formatDuration(3665))
    }

    @Test
    fun `parseMmSsToSeconds and KM-MI conversions work accurately`() {
        assertEquals(555, RunningAnalyticsMath.parseMmSsToSeconds("9:15"))
        assertEquals(585, RunningAnalyticsMath.parseMmSsToSeconds("09:45"))
        assertEquals(180, RunningAnalyticsMath.parseMmSsToSeconds("180"))
        assertEquals(3665, RunningAnalyticsMath.parseMmSsToSeconds("1:01:05"))
        assertNull(RunningAnalyticsMath.parseMmSsToSeconds("9:75"))
        assertNull(RunningAnalyticsMath.parseMmSsToSeconds("0"))

        assertEquals("5.00", RunningAnalyticsMath.formatDistance(5000.0, DistanceUnit.KM))
        assertEquals("3.11", RunningAnalyticsMath.formatDistance(5000.0, DistanceUnit.MI))
        assertEquals("05:00", RunningAnalyticsMath.formatPace(300, DistanceUnit.KM))
        assertEquals("08:03", RunningAnalyticsMath.formatPace(300, DistanceUnit.MI))
        assertEquals(300, RunningAnalyticsMath.unitSecToSecPerKm(483, DistanceUnit.MI))
    }
}
