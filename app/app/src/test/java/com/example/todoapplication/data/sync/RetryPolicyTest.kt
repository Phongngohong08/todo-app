package com.example.todoapplication.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryPolicyTest {

    @Test
    fun `isTransientHttpCode classifies retryable vs permanent codes accurately`() {
        assertTrue(RetryPolicy.isTransientHttpCode(-1))
        assertTrue(RetryPolicy.isTransientHttpCode(404))
        assertTrue(RetryPolicy.isTransientHttpCode(408))
        assertTrue(RetryPolicy.isTransientHttpCode(500))
        assertTrue(RetryPolicy.isTransientHttpCode(503))

        assertFalse(RetryPolicy.isTransientHttpCode(400))
        assertFalse(RetryPolicy.isTransientHttpCode(401))
        assertFalse(RetryPolicy.isTransientHttpCode(403))
        assertFalse(RetryPolicy.isTransientHttpCode(409))
        assertFalse(RetryPolicy.isTransientHttpCode(422))
    }

    @Test
    fun `nextDelayMillis applies exponential backoff with equal jitter bounds`() {
        // attempt = 0 -> base = 10_000 -> [5_000, 10_000]
        assertEquals(5_000L, RetryPolicy.nextDelayMillis(attempt = 0, jitterRandom = 0.0))
        assertEquals(10_000L, RetryPolicy.nextDelayMillis(attempt = 0, jitterRandom = 1.0))

        // attempt = 2 -> exp = 40_000 -> [20_000, 40_000]
        assertEquals(20_000L, RetryPolicy.nextDelayMillis(attempt = 2, jitterRandom = 0.0))
        assertEquals(40_000L, RetryPolicy.nextDelayMillis(attempt = 2, jitterRandom = 1.0))

        // attempt = 20 -> capped at MAX_DELAY_MS (30 min = 1_800_000ms)
        assertEquals(900_000L, RetryPolicy.nextDelayMillis(attempt = 20, jitterRandom = 0.0))
        assertEquals(1_800_000L, RetryPolicy.nextDelayMillis(attempt = 20, jitterRandom = 1.0))
    }

    @Test
    fun `nextDelayMillis respects Retry-After floor from HTTP 429`() {
        val delayMin = RetryPolicy.nextDelayMillis(attempt = 0, retryAfterSeconds = 45, jitterRandom = 0.0)
        val delayMax = RetryPolicy.nextDelayMillis(attempt = 0, retryAfterSeconds = 45, jitterRandom = 1.0)
        assertEquals(45_000L, delayMin)
        assertEquals(46_500L, delayMax)
    }
}
