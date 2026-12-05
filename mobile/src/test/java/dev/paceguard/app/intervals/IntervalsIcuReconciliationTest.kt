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
}
