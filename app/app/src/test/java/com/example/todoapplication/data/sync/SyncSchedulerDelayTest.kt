package com.example.todoapplication.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncSchedulerDelayTest {

    @Test
    fun `computeDynamicDelay scales micro-batching window with dirty count`() {
        assertEquals(1_500L, SyncScheduler.computeDynamicDelay(1_000L, dirtyCount = 1, SyncUrgency.NORMAL, cooldownRemainMs = 0L))
        assertEquals(3_000L, SyncScheduler.computeDynamicDelay(1_000L, dirtyCount = 8, SyncUrgency.NORMAL, cooldownRemainMs = 0L))
        assertEquals(5_000L, SyncScheduler.computeDynamicDelay(1_000L, dirtyCount = 25, SyncUrgency.NORMAL, cooldownRemainMs = 0L))
    }

    @Test
    fun `computeDynamicDelay preserves immediate urgency and enforces cooldown`() {
        assertEquals(0L, SyncScheduler.computeDynamicDelay(0L, dirtyCount = 30, SyncUrgency.IMMEDIATE, cooldownRemainMs = 0L))
        assertEquals(12_000L, SyncScheduler.computeDynamicDelay(0L, dirtyCount = 30, SyncUrgency.IMMEDIATE, cooldownRemainMs = 12_000L))
    }
}
