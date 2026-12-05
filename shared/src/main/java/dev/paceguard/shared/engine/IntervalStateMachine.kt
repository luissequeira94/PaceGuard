package dev.paceguard.shared.engine

import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.RepeatGroup
import dev.paceguard.shared.model.SplitRecord
import dev.paceguard.shared.model.WorkoutPlan
import kotlin.math.roundToInt

data class ExecutableStep(
    val index: Int,
    val totalSteps: Int,
    val block: IntervalBlock,
    val repeatLabel: String? = null
)

object WorkoutFlattener {
    fun flatten(plan: WorkoutPlan): List<ExecutableStep> {
        val expanded = mutableListOf<Pair<IntervalBlock, String?>>()
        for (element in plan.elements) {
            when (element) {
                is IntervalBlock -> expanded += element to null
                is RepeatGroup -> {
                    val reps = element.repetitions.coerceAtLeast(1)
                    for (rep in 1..reps) {
                        for (inner in element.blocks) {
                            expanded += inner to "${inner.label} $rep/$reps"
                        }
                    }
                }
            }
        }
        if (expanded.isEmpty()) {
            expanded += IntervalBlock(
                id = "fallback_open",
                type = BlockType.RUN,
                label = "FREE RUN",
                trigger = BlockTrigger.OpenTrigger
            ) to null
        }
        return expanded.mapIndexed { idx, (block, repLabel) ->
            ExecutableStep(
                index = idx,
                totalSteps = expanded.size,
                block = block,
                repeatLabel = repLabel
            )
        }
    }

    fun freeHrCappedPlan(hrCeilingBpm: Int): WorkoutPlan = WorkoutPlan(
        id = "free_hr_capped",
        name = "Free HR-Capped Run",
        description = "Open run with live HR guardrail at $hrCeilingBpm bpm.",
        elements = listOf(
            IntervalBlock(
                id = "free_hr_block",
                type = BlockType.RUN,
                label = "HR GUARDED",
                trigger = BlockTrigger.OpenTrigger,
                hrCeilingBpm = hrCeilingBpm,
                targetZone = 2
            )
        )
    )
}

data class IntervalStateSnapshot(
    val activeStep: ExecutableStep,
    val nextStep: ExecutableStep?,
    val blockElapsedSec: Long,
    val blockRemainingSec: Long?,
    val blockDistanceMeters: Double,
    val blockRemainingMeters: Double?,
    val blockProgressFraction: Float,
    val totalActiveElapsedSec: Long,
    val isPaused: Boolean,
    val isFinished: Boolean
)

data class IntervalTickResult(
    val snapshot: IntervalStateSnapshot,
    val transitioned: Boolean,
    val completedSplit: SplitRecord? = null,
    val newStep: ExecutableStep? = null,
    val finished: Boolean = false
)

class IntervalStateMachine(val plan: WorkoutPlan) {

    val steps: List<ExecutableStep> = WorkoutFlattener.flatten(plan)

    private var currentIndex = 0
    private var started = false
    private var finished = false
    private var paused = false

    private var runStartMs = 0L
    private var totalPausedMs = 0L
    private var pauseStartMs: Long? = null

    private var blockStartActiveMs = 0L
    private var blockStartEpochMs = 0L
    private var blockStartDistanceMeters = 0.0

    private val hrSamples = mutableListOf<Int>()
    private val cadenceSamples = mutableListOf<Int>()
    private var currentBlockAlertCount = 0

    private val completedSplits = mutableListOf<SplitRecord>()

    fun start(nowMs: Long, startDistanceMeters: Double = 0.0): IntervalStateSnapshot {
        started = true
        finished = false
        paused = false
        currentIndex = 0
        runStartMs = nowMs
        totalPausedMs = 0L
        pauseStartMs = null
        blockStartActiveMs = 0L
        blockStartEpochMs = nowMs
        blockStartDistanceMeters = startDistanceMeters
        hrSamples.clear()
        cadenceSamples.clear()
        currentBlockAlertCount = 0
        completedSplits.clear()
        return buildSnapshot(nowMs, startDistanceMeters)
    }

    fun recordAlertForCurrentBlock() {
        currentBlockAlertCount++
    }

    fun pause(nowMs: Long) {
        if (!started || finished || paused) return
        paused = true
        pauseStartMs = nowMs
    }

    fun resume(nowMs: Long) {
        if (!started || finished || !paused) return
        val pStart = pauseStartMs ?: nowMs
        totalPausedMs += (nowMs - pStart).coerceAtLeast(0L)
        pauseStartMs = null
        paused = false
    }

    fun tick(
        nowMs: Long,
        cumulativeDistanceMeters: Double,
        currentHrBpm: Int?,
        currentCadenceSpm: Int?
    ): IntervalTickResult {
        if (!started) {
            return IntervalTickResult(start(nowMs, cumulativeDistanceMeters), transitioned = false)
        }
        if (finished || paused) {
            return IntervalTickResult(buildSnapshot(nowMs, cumulativeDistanceMeters), transitioned = false)
        }

        if (currentHrBpm != null && currentHrBpm > 30) hrSamples += currentHrBpm
        if (currentCadenceSpm != null && currentCadenceSpm > 0) cadenceSamples += currentCadenceSpm

        val activeMs = activeElapsedMs(nowMs)
        val blockElapsedMs = (activeMs - blockStartActiveMs).coerceAtLeast(0L)
        val blockDist = (cumulativeDistanceMeters - blockStartDistanceMeters).coerceAtLeast(0.0)
        val step = steps[currentIndex]

        val shouldAdvance = when (val trigger = step.block.trigger) {
            is BlockTrigger.DurationTrigger -> blockElapsedMs >= trigger.durationSec * 1000L
            is BlockTrigger.DistanceTrigger -> blockDist >= trigger.distanceMeters
            is BlockTrigger.OpenTrigger -> false
        }

        return if (shouldAdvance) {
            advanceInternal(nowMs, cumulativeDistanceMeters)
        } else {
            IntervalTickResult(buildSnapshot(nowMs, cumulativeDistanceMeters), transitioned = false)
        }
    }

    fun skipToNextBlock(nowMs: Long, cumulativeDistanceMeters: Double): IntervalTickResult {
        if (!started || finished) {
            return IntervalTickResult(buildSnapshot(nowMs, cumulativeDistanceMeters), transitioned = false)
        }
        return advanceInternal(nowMs, cumulativeDistanceMeters)
    }

    fun finish(nowMs: Long, cumulativeDistanceMeters: Double): List<SplitRecord> {
        if (!started) return emptyList()
        if (!finished) {
            if (paused) resume(nowMs)
            val split = finalizeCurrentSplit(nowMs, cumulativeDistanceMeters)
            completedSplits += split
            finished = true
        }
        return completedSplits.toList()
    }

    fun getCompletedSplits(): List<SplitRecord> = completedSplits.toList()

    private fun advanceInternal(nowMs: Long, cumulativeDistanceMeters: Double): IntervalTickResult {
        val split = finalizeCurrentSplit(nowMs, cumulativeDistanceMeters)
        completedSplits += split

        return if (currentIndex + 1 < steps.size) {
            currentIndex++
            blockStartActiveMs = activeElapsedMs(nowMs)
            blockStartEpochMs = nowMs
            blockStartDistanceMeters = cumulativeDistanceMeters
            hrSamples.clear()
            cadenceSamples.clear()
            currentBlockAlertCount = 0
            val nextStep = steps[currentIndex]
            IntervalTickResult(
                snapshot = buildSnapshot(nowMs, cumulativeDistanceMeters),
                transitioned = true,
                completedSplit = split,
                newStep = nextStep,
                finished = false
            )
        } else {
            finished = true
            IntervalTickResult(
                snapshot = buildSnapshot(nowMs, cumulativeDistanceMeters),
                transitioned = true,
                completedSplit = split,
                newStep = null,
                finished = true
            )
        }
    }

    private fun finalizeCurrentSplit(nowMs: Long, cumulativeDistanceMeters: Double): SplitRecord {
        val step = steps[currentIndex]
        val activeMs = activeElapsedMs(nowMs)
        val blockDurationSec = ((activeMs - blockStartActiveMs).coerceAtLeast(0L)) / 1000.0
        val blockDist = (cumulativeDistanceMeters - blockStartDistanceMeters).coerceAtLeast(0.0)
        val avgPace = if (blockDist >= 10.0 && blockDurationSec >= 1.0) {
            RunningAnalyticsMath.speedToSecPerKm(blockDist / blockDurationSec)
        } else {
            null
        }
        return SplitRecord(
            blockIndex = step.index,
            blockLabel = step.repeatLabel ?: step.block.label,
            blockType = step.block.type,
            startEpochMs = blockStartEpochMs,
            endEpochMs = nowMs,
            distanceMeters = blockDist,
            avgPaceSecPerKm = avgPace,
            avgHrBpm = if (hrSamples.isNotEmpty()) hrSamples.average().roundToInt() else null,
            avgCadenceSpm = if (cadenceSamples.isNotEmpty()) cadenceSamples.average().roundToInt() else null,
            targetPaceWindow = step.block.paceWindow,
            targetHrCeilingBpm = step.block.hrCeilingBpm,
            alertCount = currentBlockAlertCount
        )
    }

    private fun activeElapsedMs(nowMs: Long): Long {
        if (!started) return 0L
        val pausedExtra = pauseStartMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        return (nowMs - runStartMs - totalPausedMs - pausedExtra).coerceAtLeast(0L)
    }

    private fun buildSnapshot(nowMs: Long, cumulativeDistanceMeters: Double): IntervalStateSnapshot {
        val step = steps[currentIndex]
        val next = steps.getOrNull(currentIndex + 1)
        val totalActiveMs = activeElapsedMs(nowMs)
        val blockElapsedMs = (totalActiveMs - blockStartActiveMs).coerceAtLeast(0L)
        val blockDist = (cumulativeDistanceMeters - blockStartDistanceMeters).coerceAtLeast(0.0)

        var remSec: Long? = null
        var remDist: Double? = null
        var progress = 0f

        when (val trigger = step.block.trigger) {
            is BlockTrigger.DurationTrigger -> {
                val targetMs = (trigger.durationSec * 1000L).coerceAtLeast(1000L)
                remSec = ((targetMs - blockElapsedMs).coerceAtLeast(0L) + 999L) / 1000L
                progress = (blockElapsedMs.toFloat() / targetMs.toFloat()).coerceIn(0f, 1f)
            }
            is BlockTrigger.DistanceTrigger -> {
                val targetM = trigger.distanceMeters.coerceAtLeast(1.0)
                remDist = (targetM - blockDist).coerceAtLeast(0.0)
                progress = (blockDist.toFloat() / targetM.toFloat()).coerceIn(0f, 1f)
            }
            is BlockTrigger.OpenTrigger -> {
                progress = 1f
            }
        }

        return IntervalStateSnapshot(
            activeStep = step,
            nextStep = next,
            blockElapsedSec = blockElapsedMs / 1000L,
            blockRemainingSec = remSec,
            blockDistanceMeters = blockDist,
            blockRemainingMeters = remDist,
            blockProgressFraction = progress,
            totalActiveElapsedSec = totalActiveMs / 1000L,
            isPaused = paused,
            isFinished = finished
        )
    }
}
