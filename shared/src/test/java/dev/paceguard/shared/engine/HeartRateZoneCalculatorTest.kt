package dev.paceguard.shared.engine

import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.ZoneBound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRateZoneCalculatorTest {

    @Test
    fun `karvonen calculates exact zones from resting and max HR`() {
        // RHR = 60, MaxHR = 180 -> HRR = 120
        // Z1: 50-60% -> 120..132
        // Z2: 133..144 (70% = 144)
        // Z3: 145..156 (80% = 156)
        // Z4: 157..168 (90% = 168)
        // Z5: 169..180
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(restingHr = 60, maxHr = 180)

        assertFalse(zones.isManualOverride)
        assertEquals(120, zones.z1.minBpm)
        assertEquals(132, zones.z1.maxBpm)
        assertEquals(133, zones.z2.minBpm)
        assertEquals(144, zones.z2.maxBpm)
        assertEquals(145, zones.z3.minBpm)
        assertEquals(156, zones.z3.maxBpm)
        assertEquals(157, zones.z4.minBpm)
        assertEquals(168, zones.z4.maxBpm)
        assertEquals(169, zones.z5.minBpm)
        assertEquals(180, zones.z5.maxBpm)
    }

    @Test
    fun `resolveZones preserves manual override`() {
        val manual = HeartRateZones(
            z1 = ZoneBound(1, "RECOVERY", 100, 129),
            z2 = ZoneBound(2, "AEROBIC BASE", 130, 153),
            z3 = ZoneBound(3, "TEMPO", 154, 165),
            z4 = ZoneBound(4, "THRESHOLD", 166, 177),
            z5 = ZoneBound(5, "ANAEROBIC", 178, 190),
            isManualOverride = true
        )
        val profile = AthleteProfile(restingHr = 50, maxHr = 195)
        val resolved = HeartRateZoneCalculator.resolveZones(profile, manual)

        assertTrue(resolved.isManualOverride)
        assertEquals(153, resolved.z2.maxBpm)
    }

    @Test
    fun `classifyZone maps boundaries accurately`() {
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(restingHr = 60, maxHr = 180)
        assertEquals(0, HeartRateZoneCalculator.classifyZone(115, zones))
        assertEquals(1, HeartRateZoneCalculator.classifyZone(120, zones))
        assertEquals(1, HeartRateZoneCalculator.classifyZone(132, zones))
        assertEquals(2, HeartRateZoneCalculator.classifyZone(133, zones))
        assertEquals(2, HeartRateZoneCalculator.classifyZone(144, zones))
        assertEquals(3, HeartRateZoneCalculator.classifyZone(150, zones))
        assertEquals(4, HeartRateZoneCalculator.classifyZone(168, zones))
        assertEquals(5, HeartRateZoneCalculator.classifyZone(175, zones))
    }
}
