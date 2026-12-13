package com.example.todoapplication.di

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExperimentConfigTest {

    @After
    fun tearDown() {
        ExperimentConfig.setMode(SchedulingMode.PROPOSED, persist = false)
    }

    @Test
    fun `toggling scheduling mode updates all feature flags consistently`() {
        ExperimentConfig.setMode(SchedulingMode.BASELINE, persist = false)
        assertEquals(SchedulingMode.BASELINE, ExperimentConfig.mode.value)
        assertFalse(ExperimentConfig.isProposed)
        assertFalse(ExperimentConfig.useCoalescingAndMicroBatching)
        assertFalse(ExperimentConfig.useCheckpointingAndAdaptiveRetry)
        assertFalse(ExperimentConfig.useLimitedParallelism)

        ExperimentConfig.setMode(SchedulingMode.PROPOSED, persist = false)
        assertEquals(SchedulingMode.PROPOSED, ExperimentConfig.mode.value)
        assertTrue(ExperimentConfig.isProposed)
        assertTrue(ExperimentConfig.useCoalescingAndMicroBatching)
        assertTrue(ExperimentConfig.useCheckpointingAndAdaptiveRetry)
        assertTrue(ExperimentConfig.useLimitedParallelism)
    }

    @Test
    fun `AdaptiveDispatcherProvider dispatches in both BASELINE and PROPOSED modes`() = runBlocking {
        val provider = AdaptiveDispatcherProvider()

        ExperimentConfig.setMode(SchedulingMode.BASELINE, persist = false)
        val baselineSum = withContext(provider.backgroundCompute) { 2 + 3 }
        assertEquals(5, baselineSum)

        ExperimentConfig.setMode(SchedulingMode.PROPOSED, persist = false)
        val proposedSum = withContext(provider.syncIo) { 7 + 8 }
        assertEquals(15, proposedSum)
    }
}
