package dev.paceguard.shared.intervals

import kotlinx.serialization.Serializable

@Serializable
data class IntervalsAthleteDto(
    val id: String? = null,
    val name: String? = null,
    val icu_weight: Double? = null,
    val weight: Double? = null,
    val icu_resting_hr: Double? = null,
    val sportSettings: List<IntervalsSportSettingsDto>? = null
)

@Serializable
data class IntervalsSportSettingsDto(
    val id: Long? = null,
    val types: List<String>? = null,
    val type: String? = null,
    val lthr: Double? = null,
    val max_hr: Double? = null,
    val hr_zones: List<Int?>? = null,
    val hr_zone_names: List<String?>? = null,
    val threshold_pace: Double? = null,
    val pace_units: String? = null,
    val pace_zones: List<Double?>? = null
)

@Serializable
data class IntervalsWellnessDto(
    val id: String? = null,
    val weight: Double? = null,
    val restingHR: Double? = null
)

@Serializable
data class IntervalsEventDto(
    val id: Long,
    val category: String? = null,
    val type: String? = null,
    val start_date_local: String? = null,
    val name: String? = null,
    val description: String? = null,
    val moving_time: Double? = null,
    val distance: Double? = null,
    val workout_doc: IntervalsWorkoutDocDto? = null
)

@Serializable
data class IntervalsLibraryWorkoutDto(
    val id: Long,
    val folder_id: Long? = null,
    val type: String? = null,
    val name: String? = null,
    val description: String? = null,
    val moving_time: Double? = null,
    val distance: Double? = null,
    val day: Int? = null,
    val workout_doc: IntervalsWorkoutDocDto? = null
)

@Serializable
data class IntervalsFolderDto(
    val id: Long,
    val type: String? = null,
    val name: String? = null,
    val children: List<IntervalsLibraryWorkoutDto>? = null
)

@Serializable
data class IntervalsWorkoutDocDto(
    val description: String? = null,
    val duration: Double? = null,
    val distance: Double? = null,
    val lthr: Double? = null,
    val max_hr: Double? = null,
    val threshold_pace: Double? = null,
    val pace_units: String? = null,
    val steps: List<IntervalsStepDto>? = null
)

@Serializable
data class IntervalsStepDto(
    val text: String? = null,
    val duration: Double? = null,
    val distance: Double? = null,
    val reps: Int? = null,
    val steps: List<IntervalsStepDto>? = null,
    val warmup: Boolean? = null,
    val cooldown: Boolean? = null,
    val ramp: Boolean? = null,
    val hr: IntervalsTargetDto? = null,
    val _hr: IntervalsTargetDto? = null,
    val pace: IntervalsTargetDto? = null,
    val _pace: IntervalsTargetDto? = null,
    val cadence: IntervalsTargetDto? = null,
    val _cadence: IntervalsTargetDto? = null
)

@Serializable
data class IntervalsTargetDto(
    val value: Double? = null,
    val start: Double? = null,
    val end: Double? = null,
    val units: String? = null
)
