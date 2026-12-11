package dev.paceguard.app.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DailyHealthDeduplicatorTest {

    private val dayStart = 1_700_000_000_000L
    private val dayEnd = dayStart + 24L * 3_600_000L

    private fun h(hours: Int, mins: Int = 0, secs: Int = 0): Long =
        dayStart + hours * 3_600_000L + mins * 60_000L + secs * 1_000L

    @Test
    fun `empty zero NaN and inverted window inputs return null`() {
        assertNull(DailyHealthDeduplicator.computeDailyDistanceMeters(emptyList(), dayStart, dayEnd))
        assertNull(
            DailyHealthDeduplicator.computeDailyDistanceMeters(
                listOf(DailyDistanceSample("com.heytap.health", h(8), h(9), 1_000.0)),
                dayStart,
                dayStart
            )
        )
        assertNull(
            DailyHealthDeduplicator.computeDailyDistanceMeters(
                listOf(
                    DailyDistanceSample("com.heytap.health", h(8), h(9), 0.0),
                    DailyDistanceSample("com.heytap.health", h(9), h(10), -50.0),
                    DailyDistanceSample("com.heytap.health", h(10), h(11), Double.NaN)
                ),
                dayStart,
                dayEnd
            )
        )
    }

    @Test
    fun `single origin non-overlapping hourly buckets with boundary jitter sum accurately`() {
        val samples = listOf(
            DailyDistanceSample("com.heytap.health", h(8), h(9), 650.0),
            // 1-second boundary overlap with previous hour must still count as consecutive bucket
            DailyDistanceSample("com.heytap.health", h(8, 59, 59), h(10), 1_200.0),
            DailyDistanceSample("com.heytap.health", h(10), h(11), 800.0)
        )

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(2_650.0, result, 0.01)
    }

    @Test
    fun `same origin cumulative daily snapshots take max instead of summing`() {
        val samples = listOf(
            DailyDistanceSample("com.heytap.health", h(0), h(9), 1_200.0),
            DailyDistanceSample("com.heytap.health", h(0), h(11), 3_400.0),
            DailyDistanceSample("com.heytap.health", h(0), h(14), 7_150.0)
        )

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(7_150.0, result, 0.01)
    }

    @Test
    fun `same origin hourly buckets plus overlapping workout does not double count`() {
        // Case A: workout GPS distance inside/across hourly buckets exceeds step buckets
        val workoutHigher = listOf(
            DailyDistanceSample("com.heytap.health", h(8), h(9), 500.0),
            DailyDistanceSample("com.heytap.health", h(9), h(10), 400.0),
            DailyDistanceSample("com.heytap.health", h(10), h(11), 600.0),
            // Overlapping workout spans 09:30..10:30 with 5000m GPS distance
            DailyDistanceSample("com.heytap.health", h(9, 30), h(10, 30), 5_000.0)
        )
        val resultHigher = DailyHealthDeduplicator.computeDailyDistanceMeters(workoutHigher, dayStart, dayEnd)!!
        assertEquals(5_500.0, resultHigher, 0.01)

        // Case B: hourly buckets sum to more than overlapping single-bucket workout
        val bucketsHigher = listOf(
            DailyDistanceSample("com.heytap.health", h(9), h(10), 800.0),
            DailyDistanceSample("com.heytap.health", h(10), h(11), 700.0),
            DailyDistanceSample("com.heytap.health", h(9, 30), h(10, 30), 500.0)
        )
        val resultBuckets = DailyHealthDeduplicator.computeDailyDistanceMeters(bucketsHigher, dayStart, dayEnd)!!
        assertEquals(1_500.0, resultBuckets, 0.01)
    }

    @Test
    fun `same origin daily summary plus hourly buckets and workout does not multiply total`() {
        val samples = buildList {
            add(DailyDistanceSample("com.heytap.health", h(0), h(18), 7_000.0))
            for (hr in 8 until 18) {
                add(DailyDistanceSample("com.heytap.health", h(hr), h(hr + 1), 650.0))
            }
            add(DailyDistanceSample("com.heytap.health", h(10), h(11), 5_000.0))
        }

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(7_000.0, result, 0.01)
    }

    @Test
    fun `multi origin competing trackers pick primary OHealth without adding Google Fit or Strava fragments`() {
        val samples = listOf(
            // OHealth covers morning walk + evening commute = 4200m
            DailyDistanceSample("com.heytap.health", h(8), h(9), 1_200.0),
            DailyDistanceSample("com.heytap.health", h(18), h(19), 3_000.0),
            // Google Fit writes shifted non-overlapping fragments covering different hours
            DailyDistanceSample("com.google.android.apps.fitness", h(10), h(11), 1_500.0),
            DailyDistanceSample("com.google.android.apps.fitness", h(14), h(15), 2_000.0),
            // Strava writes another shifted run
            DailyDistanceSample("com.strava", h(12), h(13), 5_000.0)
        )

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(4_200.0, result, 0.01)
    }

    @Test
    fun `ohealth plus overlapping PaceGuard workout does not double count`() {
        val samples = listOf(
            DailyDistanceSample("com.heytap.health", h(7), h(8), 6_200.0),
            DailyDistanceSample(DailyHealthDeduplicator.PACEGUARD_PACKAGE, h(7, 10), h(7, 50), 6_150.0)
        )

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(6_200.0, result, 0.01)
    }

    @Test
    fun `ohealth afternoon activity plus disjoint morning PaceGuard workout sums cleanly`() {
        val samples = listOf(
            DailyDistanceSample("com.heytap.health", h(13), h(14), 1_400.0),
            DailyDistanceSample("com.heytap.health", h(17), h(18), 1_600.0),
            // Disjoint morning run logged via PaceGuard Phone Run while watch wasn't worn
            DailyDistanceSample(DailyHealthDeduplicator.PACEGUARD_PACKAGE, h(6, 30), h(7, 15), 5_200.0)
        )

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(8_200.0, result, 0.01)
    }

    @Test
    fun `full day record ending at 23_59_59 retains 100 percent of its distance`() {
        val samples = listOf(
            DailyDistanceSample("com.heytap.health", h(0), h(23, 59, 59), 9_450.0)
        )

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(9_450.0, result, 0.01)
    }

    @Test
    fun `midnight boundary drops yesterday UTC summary bleed and subsecond leaks while scaling overnight run`() {
        val yesterdayStart = dayStart - 23L * 3_600_000L
        val samples = listOf(
            // 24h record starting yesterday at 01:00 and bleeding 1h into today -> 1/24 <= 0.15 -> dropped
            DailyDistanceSample("com.heytap.health", yesterdayStart, h(1), 12_000.0),
            // Tiny 500ms midnight leak -> dropped
            DailyDistanceSample("com.heytap.health", dayStart - 500L, dayStart + 500L, 400.0),
            // Genuine 40-min overnight run: 20m before midnight, 20m after midnight -> 50% of 6000m = 3000m today
            DailyDistanceSample("com.heytap.health", dayStart - 20L * 60_000L, dayStart + 20L * 60_000L, 6_000.0)
        )

        val result = DailyHealthDeduplicator.computeDailyDistanceMeters(samples, dayStart, dayEnd)!!
        assertEquals(3_000.0, result, 0.01)
    }
}
