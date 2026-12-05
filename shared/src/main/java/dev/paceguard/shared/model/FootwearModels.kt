package dev.paceguard.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class TorsionalFeel {
    FLEXIBLE,
    MODERATE,
    STIFF
}

@Serializable
data class FootwearItem(
    val id: String,
    val modelName: String,
    val stackHeightMm: Int,
    val heelDropMm: Int,
    val torsionalFeel: TorsionalFeel = TorsionalFeel.MODERATE,
    val initialKm: Double = 0.0,
    val loggedKm: Double = 0.0,
    val isRetired: Boolean = false
) {
    val totalKm: Double get() = initialKm + loggedKm
}
