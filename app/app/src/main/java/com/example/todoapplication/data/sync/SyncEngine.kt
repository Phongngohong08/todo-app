package com.example.todoapplication.data.sync

import android.os.Trace
import android.util.Log
import androidx.room.withTransaction
import com.example.todoapplication.data.api.ApiService
import com.example.todoapplication.data.local.AppDatabase
import com.example.todoapplication.data.local.SubtaskEntity
import com.example.todoapplication.data.local.SyncCheckpointEntity
import com.example.todoapplication.data.local.TaskEntity
import com.example.todoapplication.data.local.subtaskEntities
import com.example.todoapplication.data.local.toEntity
import com.example.todoapplication.data.local.toInputDto
import com.example.todoapplication.data.model.CategoriesDto
import com.example.todoapplication.data.repository.TaskRepository
import com.example.todoapplication.di.AdaptiveDispatcherProvider
import com.example.todoapplication.di.DispatcherProvider
import com.example.todoapplication.di.ExperimentConfig
import com.example.todoapplication.di.SchedulingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.IOException

/** Kết quả một lần đồng bộ. */
sealed interface SyncResult {
    data object Success : SyncResult
    data object NotLoggedIn : SyncResult
    data object NetworkError : SyncResult
    data object AuthError : SyncResult
    data object Stopped : SyncResult
    data class RateLimited(val retryAfterSeconds: Long?) : SyncResult
    data class ServerError(val code: Int) : SyncResult

    /** WorkManager có nên thử lại sau (backoff) không. */
    val isRetryable: Boolean
        get() = when (this) {
            NetworkError, is RateLimited, Stopped -> true
            is ServerError -> RetryPolicy.isTransientHttpCode(code)
            Success, NotLoggedIn, AuthError -> false
        }
}

/** Số liệu thời gian của một lần đồng bộ (dùng để đối chiếu Baseline vs Proposed trên UI). */
data class SyncMetrics(
    val mode: SchedulingMode,
    val result: SyncResult,
    val pushDurationMs: Long,
    val totalDurationMs: Long,
    val pushedTasks: Int,
    val beforePending: Int
)

/** Được gọi sau khi dữ liệu từ server thay đổi task trên máy (để đặt lại nhắc việc, cập nhật widget). */
fun interface TaskChangeListener {
    suspend fun onTasksChanged(changedIds: Collection<String>, removedIds: Collection<String>)
}

/**
 * [TẦNG DATA · SYNC] Đồng bộ hai chiều giữa Room và server.
 *
 * Hỗ trợ 2 chế độ thực nghiệm:
 * - BASELINE: push tuần tự 1-1, một transaction lớn khi pull, không checkpoint lô / cooldown.
 * - PROPOSED:
 *   + Micro-batching theo chunk ([PUSH_CHUNK_SIZE]) với bounded concurrency ([PUSH_CONCURRENCY]) + prefetch subtasks.
 *   + Checkpointing bền vững qua [SyncCheckpointEntity] khi worker bị OS ngắt ngang (`shouldStop`).
 *   + Nhận diện HTTP 429 + `Retry-After` cooldown và phân loại lỗi thông minh.
 *   + Chạy trên [DispatcherProvider.syncIo] để giữ UI Main-safe.
 */
class SyncEngine(
    private val db: AppDatabase,
    private val api: ApiService,
    private val currentUserId: () -> String?,
    private val listener: TaskChangeListener,
    private val clock: () -> Long = System::currentTimeMillis,
    private val dispatchers: DispatcherProvider = AdaptiveDispatcherProvider(),
    private val useOptimizations: () -> Boolean = { ExperimentConfig.isProposed }
) {
    private val mutex = Mutex()
    private val taskDao = db.taskDao()
    private val subtaskDao = db.subtaskDao()
    private val categoryDao = db.categoryDao()
    private val syncStateDao = db.syncStateDao()
    private val checkpointDao = db.syncCheckpointDao()

    private val _lastMetrics = MutableStateFlow<SyncMetrics?>(null)
    val lastMetrics: StateFlow<SyncMetrics?> = _lastMetrics.asStateFlow()

    /** Chạy [block] khi không có lần đồng bộ nào đang chạy (vd xóa dữ liệu lúc đăng xuất). */
    suspend fun <T> exclusive(block: suspend () -> T): T = withContext(dispatchers.syncIo) {
        mutex.withLock { block() }
    }

    suspend fun sync(shouldStop: () -> Boolean = { false }): SyncResult = withContext(dispatchers.syncIo) {
        mutex.withLock {
            val userId = currentUserId() ?: return@withLock SyncResult.NotLoggedIn
            val optimized = useOptimizations()
            val mode = if (optimized) SchedulingMode.PROPOSED else SchedulingMode.BASELINE
            val totalStartNs = System.nanoTime()
            var pushDurationMs = 0L
            val beforePending = taskDao.dirtyCount()
            val result = traceSection("SyncEngine.sync") {
                try {
                    if (optimized) {
                        val cp = checkpointDao.get()
                        val now = clock()
                        if (cp != null && cp.cooldownUntil > now) {
                            val remainSec = ((cp.cooldownUntil - now) / 1_000L).coerceAtLeast(1L)
                            return@traceSection SyncResult.RateLimited(remainSec)
                        }
                    }

                    val pushStartNs = System.nanoTime()
                    val forceFullPull = try {
                        if (optimized) {
                            pushTasksCheckpointed(shouldStop)
                        } else {
                            pushTasksBaseline()
                        }
                    } finally {
                        pushDurationMs = (System.nanoTime() - pushStartNs) / 1_000_000L
                    }

                    if (optimized && shouldStop()) return@traceSection SyncResult.Stopped

                    pushCategories()
                    if (optimized && shouldStop()) return@traceSection SyncResult.Stopped

                    pullTasks(userId, forceFullPull, optimized, shouldStop)
                    if (optimized && shouldStop()) return@traceSection SyncResult.Stopped

                    pullCategories(userId)
                    taskDao.purgeTombstones(before = clock() - TOMBSTONE_TTL_MS)
                    syncStateDao.update { it.copy(lastSyncedAt = clock()) }

                    if (optimized) {
                        checkpointDao.resetAfterSuccess(clock())
                    }
                    SyncResult.Success
                } catch (e: SyncStoppedException) {
                    SyncResult.Stopped
                } catch (e: SyncFailure) {
                    e.result
                } catch (e: IOException) {
                    SyncResult.NetworkError
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // JSON hỏng, lỗi logic... — không làm sập WorkManager, thử lại sau
                    Log.e(TAG, "Sync failed", e)
                    SyncResult.ServerError(-1)
                }
            }
            val afterPending = taskDao.dirtyCount()
            val totalDurationMs = (System.nanoTime() - totalStartNs) / 1_000_000L
            _lastMetrics.value = SyncMetrics(
                mode = mode,
                result = result,
                pushDurationMs = pushDurationMs,
                totalDurationMs = totalDurationMs,
                pushedTasks = (beforePending - afterPending).coerceAtLeast(0),
                beforePending = beforePending
            )
            result
        }
    }

    // ── PUSH (Baseline vs Micro-batch Checkpointed) ──────────────────────────

    private suspend fun pushTasksBaseline(): Boolean {
        var rejected = false
        repeat(MAX_PUSH_ROUNDS) {
            val dirty = taskDao.getDirty()
            if (dirty.isEmpty()) return rejected
            dirty.forEach { task -> if (!pushTask(task, prefetchedSubtasks = null)) rejected = true }
        }
        return rejected
    }

    private suspend fun pushTasksCheckpointed(shouldStop: () -> Boolean): Boolean {
        var rejected = false
        val total = taskDao.dirtyCount()
        if (total == 0) return false

        val cp = checkpointDao.get()
        var afterId = cp?.takeIf { it.phase == SyncCheckpointEntity.PHASE_PUSH }?.lastProcessedTaskId
        var processed = cp?.takeIf { it.phase == SyncCheckpointEntity.PHASE_PUSH }?.processedCount ?: 0

        repeat(MAX_PUSH_ROUNDS) {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (shouldStop()) {
                    checkpointDao.saveProgress(SyncCheckpointEntity.PHASE_PUSH, afterId, processed, total, clock())
                    throw SyncStoppedException()
                }

                var chunk = taskDao.getDirtyChunk(afterId, PUSH_CHUNK_SIZE)
                if (chunk.isEmpty() && afterId != null) {
                    afterId = null
                    chunk = taskDao.getDirtyChunk(null, PUSH_CHUNK_SIZE)
                }
                if (chunk.isEmpty()) break

                val subtasksByTask = subtaskDao.getForTaskIds(chunk.map { it.id })
                    .groupBy { it.taskId }

                val gate = Semaphore(PUSH_CONCURRENCY)
                val results = coroutineScope {
                    chunk.map { task ->
                        async {
                            gate.withPermit {
                                currentCoroutineContext().ensureActive()
                                if (shouldStop()) throw SyncStoppedException()
                                pushTask(task, subtasksByTask[task.id].orEmpty())
                            }
                        }
                    }.awaitAll()
                }
                if (results.any { !it }) rejected = true

                afterId = chunk.last().id
                processed += chunk.size
                checkpointDao.saveProgress(SyncCheckpointEntity.PHASE_PUSH, afterId, processed, total, clock())
            }
            if (taskDao.dirtyCount() == 0) return rejected
            afterId = null
        }
        return rejected
    }

    /** Trả false nếu server từ chối thay đổi này (dữ liệu không hợp lệ). */
    private suspend fun pushTask(task: TaskEntity, prefetchedSubtasks: List<SubtaskEntity>?): Boolean {
        if (task.isDeleted) {
            val resp = api.deleteTask(task.id)
            // 404: server chưa từng có task này (tạo rồi xóa khi offline) — coi như đã xong
            if (resp.isSuccessful || resp.code() == 404) {
                taskDao.markSynced(task.id, task.localVersion) // giữ lại bia mộ để còn Hoàn tác được
                return true
            }
            throw failure(resp)
        }

        val subtasks = prefetchedSubtasks ?: subtaskDao.getForTask(task.id)
        val resp = api.saveTask(task.id, task.toInputDto(subtasks))
        val body = resp.body()
        return when {
            resp.isSuccessful && body != null -> {
                db.withTransaction {
                    // Chỉ nhận bản của server nếu người dùng không sửa thêm trong lúc chờ phản hồi
                    val current = taskDao.getById(task.id)
                    if (current != null && current.localVersion == task.localVersion && !current.isDeleted) {
                        taskDao.upsert(body.toEntity().copy(localVersion = current.localVersion))
                        subtaskDao.replaceForTask(task.id, body.subtaskEntities())
                    }
                }
                true
            }
            resp.code() in PERMANENT_REJECTIONS -> {
                Log.w(TAG, "Server rejected task ${task.id}: HTTP ${resp.code()}")
                taskDao.markSynced(task.id, task.localVersion)
                false
            }
            else -> throw failure(resp)
        }
    }

    private suspend fun pushCategories() {
        val state = syncStateDao.get() ?: return
        if (!state.categoriesDirty) return
        val resp = api.replaceCategories(CategoriesDto(categoryDao.getNames()))
        if (resp.isSuccessful || resp.code() in PERMANENT_REJECTIONS) {
            syncStateDao.markCategoriesSynced(state.categoriesVersion)
        } else {
            throw failure(resp)
        }
    }

    // ── PULL ─────────────────────────────────────────────────────────────────

    private suspend fun pullTasks(
        userId: String,
        forceFull: Boolean,
        optimized: Boolean,
        shouldStop: () -> Boolean
    ) {
        val cursor = if (forceFull) null else syncStateDao.get()?.tasksCursor
        val resp = api.syncTasks(cursor)
        val body = resp.body() ?: throw failure(resp)

        if (optimized && shouldStop()) {
            checkpointDao.saveProgress(SyncCheckpointEntity.PHASE_PULL, null, 0, body.tasks?.size ?: 0, clock())
            throw SyncStoppedException()
        }

        var changedIds: List<String> = emptyList()
        var removedIds: List<String> = emptyList()

        // Chuẩn bị mapping ngoài transaction để không giữ khóa ghi SQLite lâu gây chặn UI/Room Flow
        val dirtySnapshot = taskDao.getDirtyIds().toHashSet()
        val incomingDtos = body.tasks.orEmpty().filter { it.id !in dirtySnapshot }
        val preparedTasks = incomingDtos.map { it.toEntity() }
        val preparedSubtasks = incomingDtos.map { it.id to it.subtaskEntities() }

        if (optimized) {
            // Ghi theo từng micro-batch để Room InvalidationTracker phát cập nhật mượt, không nghẽn DB
            preparedTasks.chunked(PULL_DB_CHUNK_SIZE).forEachIndexed { batchIdx, taskChunk ->
                if (!currentCoroutineContext().isActive || shouldStop()) {
                    checkpointDao.saveProgress(
                        SyncCheckpointEntity.PHASE_PULL,
                        taskChunk.firstOrNull()?.id,
                        batchIdx * PULL_DB_CHUNK_SIZE,
                        preparedTasks.size,
                        clock()
                    )
                    throw SyncStoppedException()
                }
                val startIdx = batchIdx * PULL_DB_CHUNK_SIZE
                val subChunk = preparedSubtasks.subList(startIdx, minOf(startIdx + PULL_DB_CHUNK_SIZE, preparedSubtasks.size))
                db.withTransaction {
                    if (currentUserId() != userId) return@withTransaction
                    val currentDirty = taskDao.getDirtyIds().toHashSet()
                    val safeTasks = taskChunk.filter { it.id !in currentDirty }
                    if (safeTasks.isNotEmpty()) {
                        taskDao.upsertAll(safeTasks)
                        subChunk.filter { (id, _) -> id !in currentDirty }
                            .forEach { (id, subs) -> subtaskDao.replaceForTask(id, subs) }
                    }
                }
            }
        }

        db.withTransaction {
            // Người dùng đã đăng xuất (hoặc đổi tài khoản) trong lúc chờ mạng → bỏ dữ liệu vừa tải
            if (currentUserId() != userId) return@withTransaction

            val dirty = taskDao.getDirtyIds().toHashSet()
            val tombstones = taskDao.getTombstoneIds().toHashSet()

            if (!optimized && incomingDtos.isNotEmpty()) {
                val safe = incomingDtos.filter { it.id !in dirty }
                if (safe.isNotEmpty()) {
                    taskDao.upsertAll(safe.map { it.toEntity() })
                    safe.forEach { subtaskDao.replaceForTask(it.id, it.subtaskEntities()) }
                }
            }

            // Xóa ở thiết bị khác → thành bia mộ để hiện trong Thùng rác (khôi phục được), không xóa hẳn
            val deletedElsewhere = body.deletedIds.orEmpty().filter { it !in dirty && it !in tombstones }
            deletedElsewhere.chunked(SQL_BATCH).forEach { taskDao.markDeletedFromServer(it, clock()) }

            val gone = mutableListOf<String>()
            if (cursor == null) {
                // Lần tải toàn bộ: task sạch trên máy mà server không còn → đã bị xóa ở nơi khác từ lâu
                val onServer = body.tasks.orEmpty().mapTo(HashSet()) { it.id }
                gone += taskDao.getCleanIds().filter { it !in onServer && it !in tombstones }
            }
            gone.chunked(SQL_BATCH).forEach { taskDao.deleteByIds(it) }

            syncStateDao.update { it.copy(tasksCursor = body.serverTime) }
            changedIds = incomingDtos.map { it.id }
            removedIds = deletedElsewhere + gone
        }

        if (changedIds.isNotEmpty() || removedIds.isNotEmpty()) {
            listener.onTasksChanged(changedIds, removedIds)
        }
    }

    private suspend fun pullCategories(userId: String) {
        if (syncStateDao.get()?.categoriesDirty == true) return // thay đổi trên máy chưa gửi → giữ bản máy
        val resp = api.getCategories()
        val body = resp.body() ?: throw failure(resp)
        db.withTransaction {
            if (currentUserId() != userId) return@withTransaction
            if (syncStateDao.get()?.categoriesDirty == true) return@withTransaction
            categoryDao.replaceAll(body.categories)
        }
    }

    private fun failure(resp: Response<*>): SyncFailure = SyncFailure(
        when (resp.code()) {
            401 -> SyncResult.AuthError
            429 -> SyncResult.RateLimited(resp.headers()["Retry-After"]?.toLongOrNull())
            else -> SyncResult.ServerError(resp.code())
        }
    )

    private inline fun <T> traceSection(name: String, block: () -> T): T {
        val traced = runCatching { Trace.beginSection(name) }.isSuccess
        return try {
            block()
        } finally {
            if (traced) runCatching { Trace.endSection() }
        }
    }

    private class SyncFailure(val result: SyncResult) : Exception()
    private class SyncStoppedException : Exception()

    companion object {
        private const val TAG = "SyncEngine"
        private const val MAX_PUSH_ROUNDS = 3
        private const val PUSH_CHUNK_SIZE = 20
        private const val PUSH_CONCURRENCY = 3
        private const val PULL_DB_CHUNK_SIZE = 25
        private const val SQL_BATCH = 500 // giới hạn số tham số trong một câu SQL (SQLite cũ: 999)
        /** Giữ bia mộ bằng thời gian Thùng rác (khôi phục được trong 30 ngày), rồi mới dọn. */
        const val TOMBSTONE_TTL_MS = TaskRepository.TRASH_RETENTION_MS
        /**
         * Lỗi do dữ liệu — gửi lại cũng không khác, nên bỏ thay đổi thay vì thử mãi.
         * Cố ý KHÔNG gồm 404: server cũ (chưa hỗ trợ PUT tạo mới) trả 404 cho task mới — coi là lỗi tạm thời
         * và giữ thay đổi, thay vì âm thầm làm mất việc người dùng vừa tạo.
         */
        private val PERMANENT_REJECTIONS = setOf(400, 409, 413, 422)
    }
}
