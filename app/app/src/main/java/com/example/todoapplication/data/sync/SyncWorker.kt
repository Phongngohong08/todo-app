package com.example.todoapplication.data.sync

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.todoapplication.di.ExperimentConfig
import com.example.todoapplication.di.ServiceLocator

/**
 * [TẦNG DATA · SYNC] Công việc nền của WorkManager: chạy SyncEngine khi có mạng.
 *
 * - Ở BASELINE: retry thuần bằng `Result.retry()`, không checkpoint/jitter/phân biệt 429.
 * - Ở PROPOSED:
 *   + Truyền `shouldStop = { isStopped }` để dừng hợp tác giữa các micro-batch và lưu checkpoint vào Room.
 *   + Ghi nhận `stopReason` khi OS ngắt ngang.
 *   + Tự tính Adaptive Exponential Backoff + Jitter và tôn trọng HTTP 429 `Retry-After`.
 *   + Kiểm tra `resyncRequested` để nối tiếp các thay đổi phát sinh trong lúc đang đồng bộ.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val optimized = ExperimentConfig.useCheckpointingAndAdaptiveRetry
        val checkpointDao = ServiceLocator.database.syncCheckpointDao()

        val result = ServiceLocator.syncEngine.sync(
            shouldStop = { optimized && isStopped }
        )

        if (!optimized) {
            return when (result) {
                SyncResult.Success, SyncResult.NotLoggedIn -> Result.success()
                SyncResult.AuthError -> Result.failure()
                else -> if (result.isRetryable && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
            }
        }

        val now = System.currentTimeMillis()
        if (isStopped || result == SyncResult.Stopped) {
            val reason = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) stopReason else -1
            Log.i(TAG, "SyncWorker stopped early by OS (reason=$reason)")
            checkpointDao.recordStopReason(reason, now)
            return if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }

        return when (result) {
            SyncResult.Success -> {
                val cp = checkpointDao.get()
                val dirtyLeft = ServiceLocator.database.taskDao().dirtyCount()
                if ((cp?.resyncRequested == true || dirtyLeft > 0) && !isStopped) {
                    checkpointDao.setResyncRequested(false, now)
                    ServiceLocator.syncScheduler.requestSync(delayMillis = 1_500L)
                }
                Result.success()
            }
            SyncResult.NotLoggedIn -> Result.success()
            SyncResult.AuthError -> Result.failure()
            SyncResult.Stopped -> Result.retry()
            SyncResult.NetworkError, is SyncResult.RateLimited, is SyncResult.ServerError -> {
                if (!result.isRetryable) {
                    Result.failure()
                } else {
                    val prevFailures = checkpointDao.get()?.consecutiveFailures ?: runAttemptCount
                    if (prevFailures >= MAX_ATTEMPTS) {
                        Result.failure()
                    } else {
                        val retryAfter = (result as? SyncResult.RateLimited)?.retryAfterSeconds
                        val delayMs = RetryPolicy.nextDelayMillis(prevFailures, retryAfter)
                        checkpointDao.recordFailure(cooldownUntil = now + delayMs, stopReason = null, now = now)
                        ServiceLocator.syncScheduler.scheduleDelayedRetry(delayMs)
                        Result.success()
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "SyncWorker"
        const val MAX_ATTEMPTS = 8
    }
}
