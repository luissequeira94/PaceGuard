package dev.paceguard.shared.engine

import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.RepeatGroup
import dev.paceguard.shared.model.StarterWorkouts
import dev.paceguard.shared.model.WorkoutPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalStateMachineTest {

    @Test
    fun `flattener expands nested repeat groups with iteration labels`() {
        val plan = StarterWorkouts.progressiveRunWalkIntervals()
        val steps = WorkoutFlattener.flatten(plan)

        // 1 warmup + 6*(run + walk) + 1 cooldown = 14 steps
        assertEquals(14, steps.size)
        assertEquals("WARMUP", steps[0].block.type.name)
        assertEquals("RUN 1/6", steps[1].repeatLabel)
        assertEquals("WALK 1/6", steps[2].repeatLabel)
        assertEquals("RUN 6/6", steps[11].repeatLabel)
        assertEquals("COOLDOWN", steps[13].block.type.name)
    }

    @Test
    fun `duration trigger auto-advances and excludes paused time`() {
        val plan = WorkoutPlan(
            id = "p1",
            name = "Test",
            elements = listOf(
                IntervalBlock("b1", BlockType.WARMUP, "WU", BlockTrigger.DurationTrigger(10)),
                IntervalBlock("b2", BlockType.RUN, "RUN", BlockTrigger.DurationTrigger(20))
            )
        )
        val sm = IntervalStateMachine(plan)
        sm.start(nowMs = 1_000L)

        // Tick at +5s -> still on step 0
        val r1 = sm.tick(nowMs = 6_000L, cumulativeDistanceMeters = 10.0, currentHrBpm = 120, currentCadenceSpm = 140)
        assertFalse(r1.transitioned)
        assertEquals(5L, r1.snapshot.blockElapsedSec)

        // Pause at +5s for 30s
        sm.pause(nowMs = 6_000L)
        val paused = sm.tick(nowMs = 36_000L, cumulativeDistanceMeters = 10.0, currentHrBpm = 110, currentCadenceSpm = 0)
        assertFalse(paused.transitioned)
        assertEquals(5L, paused.snapshot.totalActiveElapsedSec)

        // Resume at 36s, tick at 41s (total active = 10s) -> transitions to RUN
        sm.resume(nowMs = 36_000L)
        val r2 = sm.tick(nowMs = 41_000L, cumulativeDistanceMeters = 25.0, currentHrBpm = 135, currentCadenceSpm = 152)
        assertTrue(r2.transitioned)
        assertFalse(r2.finished)
        assertEquals("RUN", r2.newStep?.block?.label)
        assertEquals(1, sm.getCompletedSplits().size)
        assertEquals(25.0, r2.completedSplit!!.distanceMeters, 0.01)
    }

    @Test
    fun `distance trigger auto-advances and open trigger advances via skip`() {
        val plan = WorkoutPlan(
            id = "p2",
            name = "Dist",
            elements = listOf(
                IntervalBlock("b1", BlockType.RUN, "400M", BlockTrigger.DistanceTrigger(400.0)),
                RepeatGroup(
                    id = "rg",
                    repetitions = 1,
                    blocks = listOf(
                        IntervalBlock("b2", BlockType.COOLDOWN, "OPEN CD", BlockTrigger.OpenTrigger)
                    )
                )
            )
        )
        val sm = IntervalStateMachine(plan)
        sm.start(nowMs = 0L)

        val before = sm.tick(nowMs = 60_000L, cumulativeDistanceMeters = 399.0, currentHrBpm = 150, currentCadenceSpm = 160)
        assertFalse(before.transitioned)

        val at400 = sm.tick(nowMs = 90_000L, cumulativeDistanceMeters = 401.0, currentHrBpm = 155, currentCadenceSpm = 162)
        assertTrue(at400.transitioned)
        assertEquals("OPEN CD", at400.newStep?.block?.label)

        // Open trigger shouldn't auto-advance on time or distance
        val openTick = sm.tick(nowMs = 600_000L, cumulativeDistanceMeters = 2000.0, currentHrBpm = 130, currentCadenceSpm = 140)
        assertFalse(openTick.transitioned)

        // Manual skip finishes workout
        val skipped = sm.skipToNextBlock(nowMs = 605_000L, cumulativeDistanceMeters = 2010.0)
        assertTrue(skipped.transitioned)
        assertTrue(skipped.finished)
        assertEquals(2, sm.getCompletedSplits().size)
    }
}
