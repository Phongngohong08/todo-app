package com.example.todoapplication.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.todoapplication.data.local.AppDatabase
import com.example.todoapplication.di.AdaptiveDispatcherProvider
import com.example.todoapplication.di.DispatcherProvider
import com.example.todoapplication.di.ExperimentConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

enum class SyncUrgency {
    NORMAL,
    IMMEDIATE,
    BACKGROUND_HEAVY
}

/**
 * [TẦNG DATA · SYNC] Facade lên WorkManager.
 *
 * - Ở chế độ BASELINE: luôn `ExistingWorkPolicy.REPLACE` với debounce cố định 1_000ms.
 * - Ở chế độ PROPOSED:
 *   + Request Coalescing: không REPLACE khi worker đang RUNNING (đánh dấu `resyncRequested` vào Room)
 *     hoặc khi đang trong cửa sổ backoff/cooldown HTTP 429.
 *   + Dynamic Micro-batching: tự nới cửa sổ gom nhóm theo `dirtyCount`.
 *   + Constraint-aware Scheduling: gắn `requiresBatteryNotLow` cho sync định kỳ và lô lớn.
 */
class SyncScheduler(
    context: Context,
    private val db: AppDatabase? = null,
    dispatchers: DispatcherProvider = AdaptiveDispatcherProvider(),
    private val useOptimizations: () -> Boolean = { ExperimentConfig.useCoalescingAndMicroBatching },
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val workManager = WorkManager.getInstance(context.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.syncIo)

    private val networkConstraint = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    private val batteryAwareConstraint = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    fun requestSync(delayMillis: Long = DEBOUNCE_MS, urgency: SyncUrgency = SyncUrgency.NORMAL) {
        if (!useOptimizations()) {
            enqueueOneTime(delayMillis, networkConstraint, ExistingWorkPolicy.REPLACE)
            return
        }

        scope.launch {
            val now = clock()
            val checkpoint = db?.syncCheckpointDao()?.get()
            val dirtyCount = db?.taskDao()?.dirtyCount() ?: 0
            val existingInfos = runCatching { workManager.getWorkInfosForUniqueWork(ONE_TIME).get() }.getOrDefault(emptyList())

            val isRunning = existingInfos.any { it.state == WorkInfo.State.RUNNING }
            if (isRunning) {
                // Không hủy worker đang chạy: đánh dấu resyncRequested để SyncWorker tự nối tiếp an toàn
                db?.syncCheckpointDao()?.setResyncRequested(true, now)
                return@launch
            }

            val isEnqueued = existingInfos.any { it.state == WorkInfo.State.ENQUEUED }
            val cooldownRemain = ((checkpoint?.cooldownUntil ?: 0L) - now).coerceAtLeast(0L)
            if (isEnqueued && (cooldownRemain > 0L || urgency != SyncUrgency.IMMEDIATE)) {
                // Request Coalescing: giữ lịch hiện có, tránh hủy & reset backoff
                return@launch
            }

            val dynamicDelay = computeDynamicDelay(delayMillis, dirtyCount, urgency, cooldownRemain)
            val constraints = if (urgency == SyncUrgency.BACKGROUND_HEAVY || (urgency == SyncUrgency.NORMAL && dirtyCount >= HEAVY_BATCH_THRESHOLD)) {
                batteryAwareConstraint
            } else {
                networkConstraint
            }
            val policy = if (urgency == SyncUrgency.IMMEDIATE) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            enqueueOneTime(dynamicDelay, constraints, policy)
        }
    }

    /** Lên lịch retry có chủ đích (Adaptive Backoff + Jitter hoặc Retry-After từ HTTP 429). */
    fun scheduleDelayedRetry(delayMillis: Long) {
        enqueueOneTime(delayMillis.coerceAtLeast(1_000L), networkConstraint, ExistingWorkPolicy.REPLACE)
    }

    private fun enqueueOneTime(delayMillis: Long, constraints: Constraints, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(ONE_TIME, policy, request)
    }

    fun schedulePeriodic() {
        val optimized = useOptimizations()
        val constraints = if (optimized) batteryAwareConstraint else networkConstraint
        val policy = if (optimized) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
        val request = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .addTag(TAG)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, policy, request)
    }

    fun cancelAll() {
        workManager.cancelAllWorkByTag(TAG)
    }

    /** true khi WorkManager đang chạy một lần đồng bộ — để UI hiện chỉ báo. */
    val isSyncing: Flow<Boolean> = workManager.getWorkInfosByTagFlow(TAG)
        .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
        .distinctUntilChanged()

    companion object {
        const val TAG = "task_sync"
        private const val ONE_TIME = "sync_once"
        private const val PERIODIC = "sync_periodic"
        private const val DEBOUNCE_MS = 1_000L
        private const val HEAVY_BATCH_THRESHOLD = 50

        internal fun computeDynamicDelay(
            requestedDelayMs: Long,
            dirtyCount: Int,
            urgency: SyncUrgency,
            cooldownRemainMs: Long
        ): Long {
            val baseWindow = when {
                urgency == SyncUrgency.IMMEDIATE -> requestedDelayMs
                dirtyCount > 15 -> 5_000L
                dirtyCount in 3..15 -> 3_000L
                else -> maxOf(requestedDelayMs, 1_500L)
            }
            return maxOf(baseWindow, cooldownRemainMs)
        }
    }
}
