package dev.paceguard.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BlockType {
    WARMUP,
    RUN,
    WALK,
    RECOVERY,
    COOLDOWN
}

@Serializable
sealed interface BlockTrigger {
    @Serializable
    @SerialName("duration")
    data class DurationTrigger(val durationSec: Int) : BlockTrigger

    @Serializable
    @SerialName("distance")
    data class DistanceTrigger(val distanceMeters: Double) : BlockTrigger

    @Serializable
    @SerialName("open")
    data object OpenTrigger : BlockTrigger
}

@Serializable
data class PaceWindow(
    val minSecPerKm: Int,
    val maxSecPerKm: Int
) {
    init {
        require(minSecPerKm <= maxSecPerKm) {
            "Fastest pace ($minSecPerKm s/km) must be <= slowest pace ($maxSecPerKm s/km)"
        }
    }
}

@Serializable
sealed interface WorkoutElement {
    val id: String
}

@Serializable
@SerialName("block")
data class IntervalBlock(
    override val id: String,
    @SerialName("blockType")
    val type: BlockType,
    val label: String,
    val trigger: BlockTrigger,
    val paceWindow: PaceWindow? = null,
    val hrCeilingBpm: Int? = null,
    val targetZone: Int? = null,
    val cadenceFloorSpm: Int? = null,
    val breathingCue: String? = null
) : WorkoutElement

@Serializable
@SerialName("repeat")
data class RepeatGroup(
    override val id: String,
    val repetitions: Int,
    val blocks: List<IntervalBlock>
) : WorkoutElement

const val SOURCE_INTERVALS_ICU = "INTERVALS_ICU"

@Serializable
data class WorkoutPlan(
    val id: String,
    val name: String,
    val description: String = "",
    val elements: List<WorkoutElement>,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    val scheduledDateIso: String? = null,
    val externalSource: String? = null,
    val externalId: String? = null
)

@Serializable
data class WorkoutSyncPayload(
    val workouts: List<WorkoutPlan>,
    val syncedAtEpochMs: Long
)
