package com.example.todoapplication.data.sync

import kotlin.math.min
import kotlin.random.Random

/**
 * Tính thời gian chờ thích ứng cho cơ chế tự phục hồi:
 * - Adaptive Exponential Backoff + Equal Jitter (tránh Thundering Herd khi nhiều máy cùng retry).
 * - Tôn trọng header `Retry-After` khi gặp HTTP 429 (Rate Limit).
 */
object RetryPolicy {
    const val BASE_DELAY_MS = 10_000L
    const val MAX_DELAY_MS = 30 * 60 * 1_000L // 30 phút

    fun isTransientHttpCode(code: Int): Boolean =
        code == -1 || code == 404 || code == 408 || code >= 500

    fun nextDelayMillis(
        attempt: Int,
        retryAfterSeconds: Long? = null,
        jitterRandom: Double = Random.nextDouble()
    ): Long {
        val clampedAttempt = attempt.coerceIn(0, 10)
        val exp = min(MAX_DELAY_MS, BASE_DELAY_MS * (1L shl clampedAttempt))
        val half = exp / 2L
        val r = jitterRandom.coerceIn(0.0, 1.0)
        val jittered = half + (half * r).toLong()

        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            val serverFloor = retryAfterSeconds * 1_000L + (1_500L * r).toLong()
            return maxOf(jittered, serverFloor).coerceAtMost(MAX_DELAY_MS)
        }
        return jittered.coerceAtLeast(1_000L)
    }
}
