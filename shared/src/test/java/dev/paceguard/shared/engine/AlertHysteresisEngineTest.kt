package dev.paceguard.shared.engine

import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AlertType
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.PaceWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AlertHysteresisEngineTest {

    private val zones = HeartRateZoneCalculator.calculateKarvonenZones(restingHr = 60, maxHr = 180)
    private val testBlock = IntervalBlock(
        id = "b1",
        type = BlockType.RUN,
        label = "Z2 RUN",
        trigger = BlockTrigger.OpenTrigger,
        paceWindow = PaceWindow(minSecPerKm = 360, maxSecPerKm = 420), // 6:00 - 7:00 /km
        hrCeilingBpm = 150,
        cadenceFloorSpm = 150
    )

    @Test
    fun `boundary oscillation below 12s never fires`() {
        val engine = AlertHysteresisEngine(AlertRules(breachDurationSec = 12, cooldownSec = 45))

        // Breach HR for 11 seconds (t=0..11s)
        for (sec in 0..11) {
            val sig = engine.evaluate(sec * 1000L, testBlock, zones, currentHrBpm = 155, smoothedPaceSecPerKm = 390, cadenceSpm = 155, fallbackCadenceFloorSpm = 150)
            assertNull("Should not fire before 12s at sec=$sec", sig)
        }

        // Recover at t=12s -> resets breach timer
        val recovered = engine.evaluate(12_000L, testBlock, zones, currentHrBpm = 148, smoothedPaceSecPerKm = 390, cadenceSpm = 155, fallbackCadenceFloorSpm = 150)
        assertNull(recovered)

        // Breach again at t=13s..24s -> only 11s elapsed, still must not fire
        for (sec in 13..24) {
            val sig = engine.evaluate(sec * 1000L, testBlock, zones, currentHrBpm = 154, smoothedPaceSecPerKm = 390, cadenceSpm = 155, fallbackCadenceFloorSpm = 150)
            assertNull(sig)
        }

        // At t=25s (12s continuous since t=13s) -> fires once
        val fired = engine.evaluate(25_000L, testBlock, zones, currentHrBpm = 154, smoothedPaceSecPerKm = 390, cadenceSpm = 155, fallbackCadenceFloorSpm = 150)
        assertNotNull(fired)
        assertEquals(AlertType.HR_CEILING_BREACH, fired!!.type)
    }

    @Test
    fun `cooldown suppresses repeat alert for 45s then allows refire`() {
        val engine = AlertHysteresisEngine(AlertRules(breachDurationSec = 12, cooldownSec = 45))

        // Start breach at t=0, fires at t=12s
        assertNull(engine.evaluate(0L, testBlock, zones, 155, 390, 155, 150))
        val first = engine.evaluate(12_000L, testBlock, zones, 155, 390, 155, 150)
        assertEquals(AlertType.HR_CEILING_BREACH, first?.type)

        // Continue breaching through cooldown window (t=13s..56s) -> suppressed
        // Note: at t=13s breachStart restarts, reaches 12s at t=25s, still < 12+45=57s
        for (sec in 13..56) {
            assertNull(engine.evaluate(sec * 1000L, testBlock, zones, 156, 390, 155, 150))
        }

        // At t=57s (12s + 45s cooldown) -> fires again
        val second = engine.evaluate(57_000L, testBlock, zones, 156, 390, 155, 150)
        assertNotNull(second)
        assertEquals(AlertType.HR_CEILING_BREACH, second!!.type)
    }

    @Test
    fun `priority queue picks HR over Pace Too Fast over Pace Too Slow over Cadence`() {
        val engine = AlertHysteresisEngine(AlertRules(breachDurationSec = 12, cooldownSec = 45))

        // Start simultaneous breach of HR (>150), Pace too fast (<360), and Cadence low (<150) at t=0
        assertNull(engine.evaluate(0L, testBlock, zones, currentHrBpm = 160, smoothedPaceSecPerKm = 330, cadenceSpm = 140, fallbackCadenceFloorSpm = 150))

        // At t=12s -> HR must win
        val winner1 = engine.evaluate(12_000L, testBlock, zones, currentHrBpm = 160, smoothedPaceSecPerKm = 330, cadenceSpm = 140, fallbackCadenceFloorSpm = 150)
        assertEquals(AlertType.HR_CEILING_BREACH, winner1?.type)

        // Next tick (t=13s): HR is on cooldown, Pace Too Fast has already been breaching >=12s -> Pace Too Fast wins over Cadence
        val winner2 = engine.evaluate(13_000L, testBlock, zones, currentHrBpm = 160, smoothedPaceSecPerKm = 330, cadenceSpm = 140, fallbackCadenceFloorSpm = 150)
        assertEquals(AlertType.PACE_TOO_FAST, winner2?.type)

        // Next tick (t=14s): HR and Pace Too Fast on cooldown -> Cadence Low fires
        val winner3 = engine.evaluate(14_000L, testBlock, zones, currentHrBpm = 160, smoothedPaceSecPerKm = 330, cadenceSpm = 140, fallbackCadenceFloorSpm = 150)
        assertEquals(AlertType.CADENCE_LOW, winner3?.type)
    }

    @Test
    fun `ignores implausible low cadence below 90 spm from dropped steps while firing for real low cadence`() {
        val engine = AlertHysteresisEngine(AlertRules(breachDurationSec = 12, cooldownSec = 45))

        // Dropped step-detector reading (42 spm) must never fire CADENCE_LOW even after 20s
        for (sec in 0..20) {
            val sig = engine.evaluate(
                sec * 1_000L,
                testBlock,
                zones,
                currentHrBpm = 140,
                smoothedPaceSecPerKm = 390,
                cadenceSpm = 42,
                fallbackCadenceFloorSpm = 150
            )
            assertNull("Expected null for implausible 42 spm at sec=$sec", sig)
        }

        // Real low running cadence (138 spm < 150 spm) must fire after 12s continuous breach
        for (sec in 21..32) {
            assertNull(
                engine.evaluate(
                    sec * 1_000L,
                    testBlock,
                    zones,
                    currentHrBpm = 140,
                    smoothedPaceSecPerKm = 390,
                    cadenceSpm = 138,
                    fallbackCadenceFloorSpm = 150
                )
            )
        }
        val fired = engine.evaluate(
            33_000L,
            testBlock,
            zones,
            currentHrBpm = 140,
            smoothedPaceSecPerKm = 390,
            cadenceSpm = 138,
            fallbackCadenceFloorSpm = 150
        )
        assertNotNull(fired)
        assertEquals(AlertType.CADENCE_LOW, fired!!.type)
    }
}
