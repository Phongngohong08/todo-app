package com.example.todoapplication.data.repository

import androidx.room.withTransaction
import com.example.todoapplication.data.local.AppDatabase
import com.example.todoapplication.data.local.SubtaskEntity
import com.example.todoapplication.data.local.TaskEntity
import com.example.todoapplication.data.local.toDomain
import com.example.todoapplication.domain.RecurrenceRules
import com.example.todoapplication.domain.SortOrder
import com.example.todoapplication.domain.model.Recurrence
import com.example.todoapplication.domain.model.RecurrenceMode
import com.example.todoapplication.domain.model.Subtask
import com.example.todoapplication.domain.model.Task
import com.example.todoapplication.domain.model.TaskDraft
import com.example.todoapplication.domain.model.TaskStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.ZoneId
import java.util.UUID

/** Việc cần làm sau khi task trên máy thay đổi — tách ra để repository không phụ thuộc Android framework. */
fun interface LocalChangeEffects {
    /** [changed]: bản mới của các task vừa ghi; [removedIds]: task vừa bị xóa. */
    fun afterLocalWrite(changed: List<TaskEntity>, removedIds: List<String>)
}

/** Kết quả "Bỏ qua lần này" của việc lặp. */
enum class SkipResult { SKIPPED, NOT_RECURRING, SERIES_ENDED, NOT_FOUND }

/**
 * [TẦNG DATA · REPOSITORY] Nguồn dữ liệu duy nhất về công việc cho tầng UI — theo kiến trúc offline-first:
 *
 *  - ĐỌC: trả về Flow từ Room. Màn hình tự cập nhật khi dữ liệu đổi (do người dùng, do đồng bộ, do máy khác).
 *  - GHI: ghi thẳng vào Room trong một transaction, đánh dấu "dirty", rồi xin đồng bộ ở nền.
 *    Không chờ mạng → giao diện phản hồi tức thì, dùng được cả khi offline.
 *
 * Không hàm nào ở đây gọi API. Việc gửi/nhận server là của SyncEngine.
 */
class TaskRepository(
    private val db: AppDatabase,
    private val effects: LocalChangeEffects,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault
) {
    private val taskDao = db.taskDao()
    private val subtaskDao = db.subtaskDao()

    // ── Đọc ──────────────────────────────────────────────────────────────────

    fun observeTasks(category: String?, query: String?): Flow<List<Task>> =
        taskDao.observeTasks(category, query?.trim()?.takeIf { it.isNotEmpty() })
            .map { rows -> rows.map { it.toDomain() } }

    fun observeTask(id: String): Flow<Task?> = taskDao.observeById(id).map { it?.toDomain() }

    fun observeSubtasks(taskId: String): Flow<List<Subtask>> =
        subtaskDao.observeForTask(taskId).map { rows -> rows.map { it.toDomain() } }

    /** Task có hạn chót — cho màn Lịch. */
    fun observeScheduled(): Flow<List<Task>> =
        taskDao.observeScheduled().map { rows -> rows.map { it.toDomain() } }

    /** Việc đã hoàn thành, mới nhất trước — cho màn Lịch sử. */
    fun observeCompletedHistory(limit: Int = HISTORY_LIMIT): Flow<List<Task>> =
        taskDao.observeCompleted(limit).map { rows -> rows.map { it.toDomain() } }

    /** Việc hoàn thành từ [sinceMillis] — cho Tổng kết tuần. */
    fun observeCompletedSince(sinceMillis: Long): Flow<List<Task>> =
        taskDao.observeCompletedSince(sinceMillis).map { rows -> rows.map { it.toDomain() } }

    /** Việc trong Thùng rác (đã xóa trong [TRASH_RETENTION_MS] gần nhất), mới xóa trước. */
    fun observeTrash(): Flow<List<Task>> =
        taskDao.observeTrash(clock() - TRASH_RETENTION_MS).map { rows -> rows.map { it.toDomain() } }

    /** Số task có thay đổi chưa gửi lên server. */
    fun observePendingSyncCount(): Flow<Int> = taskDao.observeDirtyCount().distinctUntilChanged()

    suspend fun pendingSyncCount(): Int = taskDao.dirtyCount()

    suspend fun getTask(id: String): Task? = taskDao.getById(id)?.takeUnless { it.isDeleted }?.toDomain()

    // ── Ghi ──────────────────────────────────────────────────────────────────

    /** Tạo task (id sinh ngay trên máy — server nhận nguyên id này khi đồng bộ). */
    suspend fun create(draft: TaskDraft, subtasks: List<Subtask> = emptyList(), myDay: String? = null): Task {
        val now = clock()
        val entity = TaskEntity(
            id = UUID.randomUUID().toString(),
            title = draft.title.trim(),
            description = draft.description,
            priority = draft.priority,
            dueAt = draft.dueAt,
            status = TaskStatus.TODO,
            category = draft.category,
            recurrence = draft.recurrence,
            recurrenceDays = draft.recurrenceDays,
            reminderOffsetMinutes = draft.reminderOffsetMinutes,
            completedAt = null,
            sortOrder = SortOrder.forNewTask(now),
            spawnedFrom = null,
            createdAt = now,
            updatedAt = now,
            dueAllDay = draft.dueAllDay && draft.dueAt != null,
            myDay = myDay,
            estimatedMinutes = draft.estimatedMinutes,
            recurrenceInterval = RecurrenceRules.normalizeInterval(draft.recurrenceInterval),
            recurrenceMode = draft.recurrenceMode,
            recurrenceUntil = draft.recurrenceUntil,
            isDirty = true,
            localVersion = 1
        )
        db.withTransaction {
            taskDao.upsert(entity)
            subtaskDao.upsertAll(subtasks.mapIndexed { i, s ->
                SubtaskEntity(id = s.id, taskId = entity.id, title = s.title.trim(), isDone = s.isDone, position = i)
            })
        }
        effects.afterLocalWrite(listOf(entity), emptyList())
        return entity.toDomain()
    }

    /**
     * Tạo sẵn [count] task mẫu trực tiếp vào Room (isDirty = true) mà KHÔNG tự kích hoạt sync ngay,
     * phục vụ đo thực nghiệm A/B Testing (Baseline vs Proposed) theo lô.
     */
    suspend fun seedBenchmarkTasks(count: Int = 50): Int {
        if (count <= 0) return 0
        val now = clock()
        val priorities = listOf("HIGH", "MEDIUM", "LOW")
        val categories = listOf("WORK", "PERSONAL", "OTHER")
        val templates = listOf(
            "Hoàn thiện báo cáo tuần",
            "Ôn tập thuật toán lập lịch",
            "Kiểm thử API đồng bộ offline",
            "Dọn dẹp ghi chú học tập",
            "Chuẩn bị slide thuyết trình",
            "Đọc tài liệu Jetpack Compose",
            "Tối ưu truy vấn Room Database",
            "Lên kế hoạch công việc ngày mai",
            "Kiểm tra log server Go",
            "Tổng hợp số liệu thực nghiệm"
        )
        val entities = List(count) { idx ->
            val num = idx + 1
            val createdAt = now + idx
            TaskEntity(
                id = UUID.randomUUID().toString(),
                title = "[Bench #%02d] %s".format(num, templates[idx % templates.size]),
                description = "Task mẫu #$num tạo sẵn để đo hiệu năng đồng bộ & đa luồng.",
                priority = priorities[idx % priorities.size],
                dueAt = null,
                status = TaskStatus.TODO,
                category = categories[idx % categories.size],
                recurrence = Recurrence.NONE,
                recurrenceDays = "",
                reminderOffsetMinutes = 0,
                completedAt = null,
                sortOrder = SortOrder.forNewTask(createdAt),
                spawnedFrom = null,
                createdAt = createdAt,
                updatedAt = createdAt,
                dueAllDay = false,
                myDay = null,
                estimatedMinutes = ((idx % 4) + 1) * 15,
                recurrenceInterval = 1,
                recurrenceMode = RecurrenceMode.SCHEDULE,
                recurrenceUntil = null,
                isDirty = true,
                localVersion = 1
            )
        }
        db.withTransaction {
            taskDao.upsertAll(entities)
        }
        return entities.size
    }

    /** Sửa nội dung task. Trả false nếu task không còn (đã bị xóa ở nơi khác). */
    suspend fun update(id: String, draft: TaskDraft): Boolean = mutate(id) { current ->
        listOf(
            current.copy(
                title = draft.title.trim(),
                description = draft.description,
                priority = draft.priority,
                dueAt = draft.dueAt,
                category = draft.category,
                recurrence = draft.recurrence,
                recurrenceDays = draft.recurrenceDays,
                reminderOffsetMinutes = draft.reminderOffsetMinutes,
                dueAllDay = draft.dueAllDay && draft.dueAt != null,
                estimatedMinutes = draft.estimatedMinutes,
                recurrenceInterval = RecurrenceRules.normalizeInterval(draft.recurrenceInterval),
                recurrenceMode = draft.recurrenceMode,
                recurrenceUntil = draft.recurrenceUntil
            )
        )
    }

    suspend fun setPriority(id: String, priority: String): Boolean = setPriority(listOf(id), priority)

    suspend fun setPriority(ids: List<String>, priority: String): Boolean = mutateAll(ids) { current ->
        if (current.priority == priority) null else current.copy(priority = priority)
    }

    /**
     * Hoàn thành / mở lại. Với việc lặp, hoàn thành sẽ tạo NGAY lần kế tiếp (id tất định, giống server) để
     * người dùng thấy nó cả khi offline; mở lại thì thu hồi lần kế tiếp nếu nó chưa được làm.
     */
    suspend fun setCompleted(id: String, completed: Boolean): Boolean = mutate(id) { current ->
        when {
            completed && current.status != TaskStatus.COMPLETED -> {
                val now = clock()
                val done = current.copy(status = TaskStatus.COMPLETED, completedAt = now)
                listOfNotNull(done, spawnNextOccurrence(done, now))
            }
            !completed && current.status == TaskStatus.COMPLETED ->
                listOfNotNull(
                    current.copy(status = TaskStatus.TODO, completedAt = null),
                    retractNextOccurrence(current)
                )
            else -> emptyList()
        }
    }

    /**
     * Đưa việc vào / bỏ khỏi "Ngày của tôi". [day] = "yyyy-MM-dd" (hôm nay), null = bỏ ra.
     * Việc đã xong vẫn đổi được (người dùng có thể bỏ nó khỏi danh sách hôm nay).
     */
    suspend fun setMyDay(ids: List<String>, day: String?): Boolean = mutateAll(ids) { current ->
        if (current.myDay == day) null else current.copy(myDay = day)
    }

    /**
     * Dời hạn nhiều việc cùng lúc (nút "Dời tất cả" ở nhóm Quá hạn, hành động của AI Coach).
     * [allDay] = hạn chỉ có ngày — caller truyền [dueAt] ở 23:59 giờ địa phương.
     */
    suspend fun reschedule(ids: List<String>, dueAt: Long?, allDay: Boolean): Boolean = mutateAll(ids) { current ->
        if (current.status == TaskStatus.COMPLETED) null
        else current.copy(dueAt = dueAt, dueAllDay = allDay && dueAt != null)
    }

    /**
     * "Bỏ qua lần này": việc lặp nhảy sang lần kế tiếp theo lịch mà KHÔNG tính là đã hoàn thành
     * (không vào thống kê, không làm đứt/tăng chuỗi).
     */
    suspend fun skipOccurrence(id: String): SkipResult {
        var result = SkipResult.NOT_FOUND
        mutate(id) { current ->
            val due = current.dueAt
            if (due == null || !RecurrenceRules.isRecurring(current.recurrence) || current.status == TaskStatus.COMPLETED) {
                result = SkipResult.NOT_RECURRING
                return@mutate emptyList()
            }
            val next = RecurrenceRules.skipDue(due, current.spec(), clock(), zone())
            if (next == null) {
                result = SkipResult.SERIES_ENDED
                emptyList()
            } else {
                result = SkipResult.SKIPPED
                listOf(current.copy(dueAt = next))
            }
        }
        return result
    }

    /** Xóa (giữ "bia mộ" để đồng bộ việc xóa, Hoàn tác, và hiện trong Thùng rác [TRASH_RETENTION_MS]). */
    suspend fun delete(id: String): Boolean = mutate(id) { listOf(it.copy(isDeleted = true)) }

    /** Hoàn tác xóa / khôi phục từ Thùng rác. */
    suspend fun restore(id: String): Boolean = mutate(id, includeDeleted = true) { current ->
        if (current.isDeleted) listOf(current.copy(isDeleted = false)) else emptyList()
    }

    /**
     * Xóa hẳn khỏi Thùng rác. Chỉ xóa được bia mộ ĐÃ đồng bộ việc xóa lên server — nếu xóa luôn bản chưa gửi,
     * server vẫn giữ task và lần tải toàn bộ sau sẽ làm nó "sống lại". Trả số mục chưa xóa được (đang chờ gửi).
     */
    suspend fun purgeFromTrash(ids: List<String>): Int {
        if (ids.isEmpty()) return 0
        return db.withTransaction {
            ids.chunked(SQL_BATCH).forEach { taskDao.purgeSyncedTombstones(it) }
            ids.chunked(SQL_BATCH).sumOf { chunk -> taskDao.getByIds(chunk).count { it.isDeleted } }
        }
    }

    /**
     * Lưu thứ tự sau khi kéo-thả. [orderedIds] là thứ tự đang hiển thị (đã có vị trí mới của [movedId]).
     * Chỉ task được kéo đổi sortOrder (giá trị nằm giữa hai hàng xóm), trừ khi hết độ chính xác mới đánh số lại.
     */
    suspend fun move(orderedIds: List<String>, movedId: String) {
        val index = orderedIds.indexOf(movedId)
        if (index < 0) return
        val written = db.withTransaction {
            val moved = taskDao.getById(movedId) ?: return@withTransaction emptyList()
            val before = orderedIds.getOrNull(index - 1)?.let { taskDao.getById(it)?.sortOrder }
            val after = orderedIds.getOrNull(index + 1)?.let { taskDao.getById(it)?.sortOrder }
            val value = SortOrder.between(before, after)
            val changed = if (value != null) {
                listOf(moved.copy(sortOrder = value))
            } else {
                val orders = SortOrder.rebalanced(orderedIds.size)
                taskDao.getByIds(orderedIds).map { it.copy(sortOrder = orders[orderedIds.indexOf(it.id)]) }
            }
            changed.map { touch(it) }.also { taskDao.upsertAll(it) }
        }
        if (written.isNotEmpty()) effects.afterLocalWrite(written, emptyList())
    }

    // ── Bước con (nằm trong task: sửa bước con = sửa task, cùng được đồng bộ) ──

    suspend fun addSubtask(taskId: String, title: String): Boolean = addSubtasks(taskId, listOf(title))

    /** Thêm nhiều bước con một lần (vd AI Coach đề xuất chia nhỏ việc). Bỏ qua dòng trống. */
    suspend fun addSubtasks(taskId: String, titles: List<String>): Boolean {
        val clean = titles.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return false
        return mutate(taskId) { current ->
            var position = subtaskDao.getForTask(taskId).size
            subtaskDao.upsertAll(clean.map {
                SubtaskEntity(UUID.randomUUID().toString(), taskId, it, isDone = false, position = position++)
            })
            listOf(current)
        }
    }

    suspend fun toggleSubtask(taskId: String, subtaskId: String): Boolean = mutate(taskId) { current ->
        val item = subtaskDao.getForTask(taskId).firstOrNull { it.id == subtaskId } ?: return@mutate emptyList()
        subtaskDao.upsert(item.copy(isDone = !item.isDone))
        listOf(current)
    }

    suspend fun deleteSubtask(taskId: String, subtaskId: String): Boolean = mutate(taskId) { current ->
        val remaining = subtaskDao.getForTask(taskId).filter { it.id != subtaskId }
        subtaskDao.replaceForTask(taskId, remaining.mapIndexed { i, s -> s.copy(position = i) })
        listOf(current)
    }

    // ── Nội bộ ───────────────────────────────────────────────────────────────

    /**
     * Khung chung cho mọi thao tác sửa: đọc task, để [block] trả về các task cần ghi (có thể kèm task khác,
     * vd lần lặp kế tiếp), đánh dấu dirty + tăng version, ghi tất cả trong MỘT transaction rồi chạy side effect.
     */
    private suspend fun mutate(
        id: String,
        includeDeleted: Boolean = false,
        block: suspend (TaskEntity) -> List<TaskEntity>
    ): Boolean {
        val written = db.withTransaction {
            val current = taskDao.getById(id)
                ?.takeIf { includeDeleted || !it.isDeleted }
                ?: return@withTransaction null
            block(current).map { touch(it) }.also { taskDao.upsertAll(it) }
        } ?: return false
        afterWrite(written)
        return true
    }

    /**
     * Như [mutate] nhưng cho nhiều task trong MỘT transaction (thao tác hàng loạt). [block] trả null = không đổi.
     * Trả false nếu không task nào còn tồn tại.
     */
    private suspend fun mutateAll(ids: List<String>, block: (TaskEntity) -> TaskEntity?): Boolean {
        if (ids.isEmpty()) return false
        var found = false
        val written = db.withTransaction {
            ids.distinct().chunked(SQL_BATCH).flatMap { chunk ->
                taskDao.getByIds(chunk).filter { !it.isDeleted }.mapNotNull { current ->
                    found = true
                    block(current)?.let { touch(it) }
                }
            }.also { if (it.isNotEmpty()) taskDao.upsertAll(it) }
        }
        afterWrite(written)
        return found
    }

    private fun afterWrite(written: List<TaskEntity>) {
        if (written.isNotEmpty()) {
            effects.afterLocalWrite(written, written.filter { it.isDeleted }.map { it.id })
        }
    }

    private fun touch(entity: TaskEntity) = entity.copy(
        isDirty = true,
        localVersion = entity.localVersion + 1,
        updatedAt = clock()
    )

    private fun TaskEntity.spec() =
        RecurrenceRules.Spec(recurrence, recurrenceDays, recurrenceInterval, recurrenceMode, recurrenceUntil)

    /** Tạo lần lặp kế tiếp (gọi bên trong transaction của [setCompleted]). [parent] đã mang completedAt. */
    private suspend fun spawnNextOccurrence(parent: TaskEntity, now: Long): TaskEntity? {
        val due = parent.dueAt ?: return null
        if (!RecurrenceRules.isRecurring(parent.recurrence)) return null

        val childId = RecurrenceRules.nextOccurrenceId(parent.id)
        val existing = taskDao.getById(childId)
        if (existing != null && !existing.isDeleted) return null // đã có (vd đồng bộ về từ server)

        val nextDue = RecurrenceRules.nextDueForCompletion(due, parent.spec(), parent.completedAt ?: now, now, zone())
            ?: return null // đã qua ngày kết thúc lặp

        val child = TaskEntity(
            id = childId,
            title = parent.title,
            description = parent.description,
            priority = parent.priority,
            dueAt = nextDue,
            status = TaskStatus.TODO,
            category = parent.category,
            recurrence = parent.recurrence,
            recurrenceDays = parent.recurrenceDays,
            reminderOffsetMinutes = parent.reminderOffsetMinutes,
            completedAt = null,
            sortOrder = parent.sortOrder,
            spawnedFrom = parent.id,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            dueAllDay = parent.dueAllDay,
            myDay = null, // lần lặp mới không tự vào "Ngày của tôi"
            estimatedMinutes = parent.estimatedMinutes,
            recurrenceInterval = parent.recurrenceInterval,
            recurrenceMode = parent.recurrenceMode.ifBlank { RecurrenceMode.SCHEDULE },
            recurrenceUntil = parent.recurrenceUntil,
            localVersion = existing?.localVersion ?: 0
        )
        taskDao.upsert(child) // phải có task trước khi thêm bước con (khóa ngoại)
        subtaskDao.replaceForTask(childId, subtaskDao.getForTask(parent.id).map {
            it.copy(id = RecurrenceRules.nextOccurrenceId(it.id), taskId = childId, isDone = false)
        })
        return child
    }

    /** Mở lại việc đã xong → bỏ lần lặp đã sinh nếu nó vẫn chưa được làm. */
    private suspend fun retractNextOccurrence(parent: TaskEntity): TaskEntity? {
        val child = taskDao.getById(RecurrenceRules.nextOccurrenceId(parent.id)) ?: return null
        if (child.isDeleted || child.status != TaskStatus.TODO) return null
        return child.copy(isDeleted = true)
    }

    companion object {
        /** Việc đã xóa nằm trong Thùng rác bao lâu (khớp thời gian SyncEngine giữ bia mộ). */
        const val TRASH_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
        private const val HISTORY_LIMIT = 500
        private const val SQL_BATCH = 500
    }
}
