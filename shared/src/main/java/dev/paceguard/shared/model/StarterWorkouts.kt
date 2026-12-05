package dev.paceguard.shared.model

object StarterWorkouts {

    fun defaultTemplates(nowEpochMs: Long = 1700000000000L): List<WorkoutPlan> = listOf(
        continuousAerobicBase(nowEpochMs),
        progressiveRunWalkIntervals(nowEpochMs),
        hrCappedEasyRun(nowEpochMs)
    )

    fun continuousAerobicBase(nowEpochMs: Long = 1700000000000L): WorkoutPlan = WorkoutPlan(
        id = "starter_aerobic_base",
        name = "Continuous Aerobic Base",
        description = "5m warmup + 30m Z2 aerobic run + 5m cooldown.",
        elements = listOf(
            IntervalBlock(
                id = "sab_wu",
                type = BlockType.WARMUP,
                label = "WARMUP",
                trigger = BlockTrigger.DurationTrigger(300),
                targetZone = 1,
                breathingCue = "3:3 nasal"
            ),
            IntervalBlock(
                id = "sab_run",
                type = BlockType.RUN,
                label = "AEROBIC Z2",
                trigger = BlockTrigger.DurationTrigger(1800),
                targetZone = 2,
                cadenceFloorSpm = 150,
                breathingCue = "3:2 rhythm"
            ),
            IntervalBlock(
                id = "sab_cd",
                type = BlockType.COOLDOWN,
                label = "COOLDOWN",
                trigger = BlockTrigger.DurationTrigger(300),
                targetZone = 1
            )
        ),
        createdAtEpochMs = nowEpochMs,
        updatedAtEpochMs = nowEpochMs
    )

    fun progressiveRunWalkIntervals(nowEpochMs: Long = 1700000000000L): WorkoutPlan = WorkoutPlan(
        id = "starter_run_walk",
        name = "Progressive Run/Walk Intervals",
        description = "5m warmup + 6x (3m run / 1m walk) + 5m cooldown.",
        elements = listOf(
            IntervalBlock(
                id = "srw_wu",
                type = BlockType.WARMUP,
                label = "BRISK WALK",
                trigger = BlockTrigger.DurationTrigger(300),
                targetZone = 1
            ),
            RepeatGroup(
                id = "srw_rep",
                repetitions = 6,
                blocks = listOf(
                    IntervalBlock(
                        id = "srw_run",
                        type = BlockType.RUN,
                        label = "RUN",
                        trigger = BlockTrigger.DurationTrigger(180),
                        paceWindow = PaceWindow(minSecPerKm = 390, maxSecPerKm = 435),
                        targetZone = 2,
                        cadenceFloorSpm = 152,
                        breathingCue = "3:2 rhythm"
                    ),
                    IntervalBlock(
                        id = "srw_walk",
                        type = BlockType.WALK,
                        label = "WALK",
                        trigger = BlockTrigger.DurationTrigger(60),
                        targetZone = 1
                    )
                )
            ),
            IntervalBlock(
                id = "srw_cd",
                type = BlockType.COOLDOWN,
                label = "COOLDOWN",
                trigger = BlockTrigger.DurationTrigger(300),
                targetZone = 1
            )
        ),
        createdAtEpochMs = nowEpochMs,
        updatedAtEpochMs = nowEpochMs
    )

    fun hrCappedEasyRun(nowEpochMs: Long = 1700000000000L): WorkoutPlan = WorkoutPlan(
        id = "starter_hr_capped",
        name = "HR-Capped Easy Run",
        description = "Open-ended run guarded strictly by Z2 heart rate ceiling.",
        elements = listOf(
            IntervalBlock(
                id = "shc_wu",
                type = BlockType.WARMUP,
                label = "WARMUP",
                trigger = BlockTrigger.DurationTrigger(300),
                targetZone = 1
            ),
            IntervalBlock(
                id = "shc_run",
                type = BlockType.RUN,
                label = "Z2 GUARDED RUN",
                trigger = BlockTrigger.OpenTrigger,
                targetZone = 2,
                cadenceFloorSpm = 148,
                breathingCue = "3:2 easy"
            )
        ),
        createdAtEpochMs = nowEpochMs,
        updatedAtEpochMs = nowEpochMs
    )
}
