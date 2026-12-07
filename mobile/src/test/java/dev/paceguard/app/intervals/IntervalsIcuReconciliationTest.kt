package dev.paceguard.app.intervals

import org.junit.Assert.assertEquals
import org.junit.Test

class IntervalsIcuReconciliationTest {

    @Test
    fun `reconciliation identifies deleted or moved intervals events without touching retained ones`() {
        val existingExternalIds = listOf("icu_101", "icu_102", "icu_103")
        val newlySyncedIds = listOf("icu_102", "icu_104")

        val stale = IntervalsReconciliation.staleWorkoutIds(
            existingIds = existingExternalIds,
            syncedIds = newlySyncedIds
        )

        assertEquals(listOf("icu_101", "icu_103"), stale)
    }

    @Test
    fun `reconciliation handles scheduled and library workouts independently without ID collision`() {
        val existingExternalIds = listOf("icu_102", "icu_lib_501", "icu_lib_502")
        val newlySyncedIds = listOf("icu_102", "icu_lib_502", "icu_lib_503")

        val stale = IntervalsReconciliation.staleWorkoutIds(
            existingIds = existingExternalIds,
            syncedIds = newlySyncedIds
        )

        assertEquals(listOf("icu_lib_501"), stale)
    }
}
