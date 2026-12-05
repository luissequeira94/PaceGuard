package dev.paceguard.shared.engine

import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.HrSample
import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class ZoneTimeSlice(
    val zone: Int,
    val label: String,
    val durationSec: Long,
    val percentage: Float
)

object RunningAnalyticsMath {

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val MAX_DISPLAY_PACE_SEC_PER_KM = 1800 // 30:00 /km

    fun formatPace(secPerKm: Int?): String {
        if (secPerKm == null || secPerKm <= 0 || secPerKm > MAX_DISPLAY_PACE_SEC_PER_KM) {
            return "--:--"
        }
        val min = secPerKm / 60
        val sec = secPerKm % 60
        return "%02d:%02d".format(min, sec)
    }

    fun formatDuration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    fun speedToSecPerKm(metersPerSec: Double): Int? {
        if (metersPerSec <= 0.4) return null
        val secPerKm = (1000.0 / metersPerSec).roundToInt()
        return if (secPerKm in 120..MAX_DISPLAY_PACE_SEC_PER_KM) secPerKm else null
    }

    /**
     * Aerobic Efficiency Factor = speed (meters/min) / avg HR (bpm).
     */
    fun computeEfficiencyFactor(speedMetersPerMin: Double, avgHrBpm: Double): Double? {
        if (speedMetersPerMin <= 0.0 || avgHrBpm <= 30.0) return null
        return speedMetersPerMin / avgHrBpm
    }

    /**
     * Cardiac Drift (%) = ((EF_first_half - EF_second_half) / EF_first_half) * 100.
     * Positive drift indicates HR rose relative to pace in the second half.
     */
    fun computeCardiacDriftPercent(firstHalfEf: Double?, secondHalfEf: Double?): Double? {
        if (firstHalfEf == null || secondHalfEf == null || firstHalfEf <= 0.0) return null
        return ((firstHalfEf - secondHalfEf) / firstHalfEf) * 100.0
    }

    /**
     * Estimated stride length (meters) = (speed in m/s * 60) / cadence (spm).
     */
    fun estimateStrideLengthMeters(speedMetersPerSec: Double, cadenceSpm: Double): Double? {
        if (speedMetersPerSec <= 0.2 || cadenceSpm <= 60.0) return null
        return (speedMetersPerSec * 60.0) / cadenceSpm
    }

    fun isOverstriding(estimatedStrideMeters: Double?, ceilingMeters: Double): Boolean {
        if (estimatedStrideMeters == null || ceilingMeters <= 0.0) return false
        return estimatedStrideMeters > ceilingMeters
    }

    fun computeHrZoneDistribution(
        samples: List<HrSample>,
        zones: HeartRateZones,
        sessionEndEpochMs: Long
    ): List<ZoneTimeSlice> {
        val zoneMillis = LongArray(5)
        if (samples.isNotEmpty()) {
            val sorted = samples.sortedBy { it.timestampEpochMs }
            for (i in sorted.indices) {
                val curr = sorted[i]
                val nextTs = if (i + 1 < sorted.size) {
                    sorted[i + 1].timestampEpochMs
                } else {
                    sessionEndEpochMs.coerceAtLeast(curr.timestampEpochMs)
                }
                val dt = (nextTs - curr.timestampEpochMs).coerceIn(0L, 60_000L)
                val effectiveDt = if (dt == 0L && i == sorted.lastIndex) 1000L else dt
                val zone = HeartRateZoneCalculator.classifyZone(curr.bpm, zones)
                val bucket = (zone - 1).coerceIn(0, 4) // sub-Z1 grouped with Z1 recovery
                zoneMillis[bucket] += effectiveDt
            }
        }
        val totalMillis = zoneMillis.sum().coerceAtLeast(1L)
        val bounds = zones.asList()
        return bounds.mapIndexed { idx, bound ->
            val sec = (zoneMillis[idx] / 1000.0).roundToInt().toLong()
            val pct = if (zoneMillis.sum() == 0L) 0f else (zoneMillis[idx].toFloat() / totalMillis.toFloat()) * 100f
            ZoneTimeSlice(
                zone = bound.zone,
                label = bound.label,
                durationSec = sec,
                percentage = pct
            )
        }
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2.0).pow(2)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }
}
