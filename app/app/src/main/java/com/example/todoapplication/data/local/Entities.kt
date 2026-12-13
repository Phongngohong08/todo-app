package com.example.todoapplication.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * [TẦNG DATA · ROOM] Các bảng cục bộ. Room là NGUỒN DỮ LIỆU DUY NHẤT cho giao diện (single source of truth):
 * UI chỉ đọc Room qua Flow; mọi thao tác ghi vào Room trước (tức thì, chạy được khi offline), rồi
 * SyncEngine đẩy thay đổi lên server ở nền.
 */

@Entity(
    tableName = "tasks",
    indices = [
        Index(value = ["isDeleted", "sortOrder"]),
        Index(value = ["dueAt"]),
        Index(value = ["completedAt"])
    ]
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val priority: String,
    val dueAt: Long?,
    val status: String,
    val category: String,
    val recurrence: String,
    val recurrenceDays: String,
    val reminderOffsetMinutes: Int,
    val completedAt: Long?,
    val sortOrder: Double,
    val spawnedFrom: String?,
    val createdAt: Long,
    val updatedAt: Long,
    // ── Thêm ở v6 (khớp cột migration 000008 của backend) ──
    /** Hạn chỉ có ngày: dueAt lưu ở 23:59 giờ địa phương, hiển thị không kèm giờ. */
    @ColumnInfo(defaultValue = "0") val dueAllDay: Boolean = false,
    /** "Ngày của tôi": ngày (yyyy-MM-dd, giờ địa phương) người dùng chọn làm việc này. */
    val myDay: String? = null,
    @ColumnInfo(defaultValue = "0") val estimatedMinutes: Int = 0,
    @ColumnInfo(defaultValue = "1") val recurrenceInterval: Int = 1,
    @ColumnInfo(defaultValue = "SCHEDULE") val recurrenceMode: String = "SCHEDULE",
    /** Không sinh lần lặp có hạn sau mốc này (epoch millis). */
    val recurrenceUntil: Long? = null,
    // ── Siêu dữ liệu đồng bộ (chỉ có trên máy) ──
    /** Có thay đổi chưa gửi lên server. */
    val isDirty: Boolean = false,
    /** Đã xóa trên máy. Giữ lại như "bia mộ" để đồng bộ việc xóa và cho phép Hoàn tác. */
    val isDeleted: Boolean = false,
    /** Tăng mỗi lần sửa trên máy; chỉ xóa cờ dirty nếu version không đổi trong lúc đang gửi. */
    val localVersion: Int = 0
)

/** Bước con thuộc một task — xóa task thì bước con tự xóa theo (ON DELETE CASCADE). */
@Entity(
    tableName = "subtasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["taskId"])]
)
data class SubtaskEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val title: String,
    val isDone: Boolean,
    val position: Int
)

/** Danh mục do người dùng tự tạo (danh mục mặc định không lưu). */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val position: Int
)

/** Bộ nhớ đệm lịch sử chat với AI Coach — server giữ bản gốc. */
@Entity(tableName = "chat_messages", indices = [Index(value = ["createdAt"])])
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val role: String,           // "user" | "assistant"
    val content: String,
    val createdAt: Long,
    val isPending: Boolean = false
)

/** Trạng thái đồng bộ (một dòng duy nhất, id = 0). */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = 0,
    /** server_time của lần kéo trước; null = chưa từng đồng bộ → tải toàn bộ. */
    val tasksCursor: String? = null,
    val lastSyncedAt: Long? = null,
    val categoriesDirty: Boolean = false,
    val categoriesVersion: Int = 0
)

/**
 * Checkpoint bền vững cho quá trình đồng bộ (một dòng duy nhất, id = 0).
 * Lưu tiến độ theo lô (chunk) để tự phục hồi khi WorkManager bị Android OS ngắt ngang (`isStopped` / `onStopped`),
 * đồng thời giữ trạng thái Adaptive Exponential Backoff + Jitter và mốc cooldown HTTP 429.
 */
@Entity(tableName = "sync_checkpoint")
data class SyncCheckpointEntity(
    @PrimaryKey val id: Int = 0,
    val phase: String = PHASE_IDLE,
    val lastProcessedTaskId: String? = null,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val consecutiveFailures: Int = 0,
    val cooldownUntil: Long = 0L,
    val lastStopReason: Int? = null,
    val resyncRequested: Boolean = false,
    val updatedAt: Long = 0L
) {
    companion object {
        const val PHASE_IDLE = "IDLE"
        const val PHASE_PUSH = "PUSH"
        const val PHASE_PULL = "PULL"
    }
}

/** Kết quả truy vấn: task kèm tiến độ checklist (đếm bằng subquery ngay trong SQL). */
data class TaskWithProgress(
    @Embedded val task: TaskEntity,
    val subtaskDone: Int,
    val subtaskTotal: Int
)

data class StatusCounts(val completed: Int, val pending: Int)

data class CategoryCount(val category: String, val count: Int)
