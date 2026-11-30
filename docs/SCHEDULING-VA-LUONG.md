# Phân tích & Đề xuất tối ưu Scheduling và Luồng

> Phân tích dựa trên mã nguồn thực tế của dự án: Go backend (`internal/infrastructure/worker/`, `usecase/`), Android app (`data/sync/`, `data/notifications/`, `data/repository/`).

---

## Tổng quan kiến trúc hiện tại

```
Backend (Go)
├── Scheduler (goroutine duy nhất, tick 1 lần/giờ)
│   ├── 01:00 → RunMemoryExtraction  (tuần tự từng user → Gemini API)
│   ├── 03:00 → PurgeExpiredRevocations
│   └── 04:00 → RunDailyPlanning    (tuần tự từng user → Gemini API)

Android App
├── SyncWorker (WorkManager, có mạng)
│   └── SyncEngine (Mutex → Push dirty tasks → Pull changes)
├── ReminderWorker (WorkManager, per-task, check Room DB)
├── DigestWorker   (WorkManager, chuỗi OneTimeWork tự hẹn tiếp)
└── TaskEffects    (afterLocalWrite → enqueue N reminder jobs)
```

---

## Nhóm 1 — 🔴 Ưu tiên cao (Làm ngay)

### A. Backend — Scheduler tuần tự → Fan-out Worker Pool

**Vấn đề:** Mỗi user xử lý tuần tự, 100 user × ~5s/call Gemini = 8–16 phút/đêm. Nếu job vẫn chạy khi job tiếp theo bắt đầu (01:00 → 04:00 cách nhau 3 tiếng) sẽ bị overlap.

**Giải pháp:** Thay vòng `for` tuần tự bằng worker pool có semaphore giới hạn:

```go
func (s *Scheduler) RunMemoryExtraction(ctx context.Context) {
    userIDs, err := s.userRepo.ListActiveUserIDs(ctx, time.Now().Add(-lookback))
    if err != nil { ... }

    const maxConcurrent = 5 // điều chỉnh theo rate limit Gemini (60 req/phút)
    sem := make(chan struct{}, maxConcurrent)
    var wg sync.WaitGroup

    for _, uid := range userIDs {
        if ctx.Err() != nil { break }
        uid := uid
        sem <- struct{}{}
        wg.Add(1)
        go func() {
            defer func() { <-sem; wg.Done() }()
            res, err := s.memoryUC.ExtractAndStoreMemories(ctx, uid, lookback)
            if err != nil {
                log.Printf("Error extracting memories for user %s: %v", uid, err)
            } else {
                log.Printf("Memory extraction for user %s: analyzed %d, saved %d", uid, res.Analyzed, res.Saved)
            }
        }()
    }
    wg.Wait()
}
```

> **Lợi ích:** 5 user song song → tăng tốc ~5×. 100 user: 40–100 giây thay vì 200–500 giây.
> **⚠️ Giữ `maxConcurrent ≤ 10`** để không vi phạm rate limit Gemini 60 req/phút.

---

### B. Backend — Job block ticker, thiếu concurrent guard

**Vấn đề:** Job chạy đồng bộ — ticker bị block suốt thời gian job. Nếu chuyển sang `go` mà không có guard thì có thể chạy 2 lần song song.

**Giải pháp:** Chạy job trong goroutine tách biệt, bảo vệ bằng flag:

```go
type Scheduler struct {
    mu      sync.Mutex
    lastRun map[string]string
    running map[string]bool // chống chạy 2 lần cùng lúc
}

func (s *Scheduler) launchIfNotRunning(jobName string, f func()) bool {
    s.mu.Lock()
    defer s.mu.Unlock()
    if s.running[jobName] { return false }
    s.running[jobName] = true
    go func() {
        defer func() {
            s.mu.Lock()
            s.running[jobName] = false
            s.mu.Unlock()
        }()
        f()
    }()
    return true
}

// Dùng trong runDueJobs:
// if local.Hour() == 1 && s.markRun("memory", local) {
//     s.launchIfNotRunning("memory", func() { s.RunMemoryExtraction(ctx) })
// }
```

---

### I. Android — Xử lý 429 Retry-After

**Vấn đề:** `SyncWorker` hiện gom mọi lỗi vào `result.isRetryable` và retry ngay bằng backoff cứng. Khi server trả `429 Rate Limit`, app vẫn retry dồn dập → flood request → bị block API → app không sync được.

**Giải pháp:** Tách xử lý 429, đọc header `Retry-After` để hoãn đúng thời gian:

```kotlin
// SyncEngine.kt — phân biệt 429
is SyncResult.ServerError -> {
    if (result.code == 429) {
        // Trích xuất Retry-After header, trả về delay hint
        val retryAfter = result.retryAfterSeconds ?: 60L
        return SyncResult.RateLimited(retryAfter)
    }
    if (result.code in 500..599 && runAttemptCount < MAX_ATTEMPTS) Result.retry()
    else Result.failure()
}
```

> **⚠️ Ảnh hưởng cao:** Không xử lý 429 → flood request → cạn quota API → toàn bộ sync bị gián đoạn.

---

## Nhóm 2 — 🟡 Nên làm (Sprint tiếp theo)

### C. Backend — Scheduler không hỗ trợ per-user timezone

**Vấn đề:** Mọi user nhận kế hoạch theo giờ 04:00 của timezone server, không phải của người dùng.

**Giải pháp:** Lưu `timezone` vào bảng `users`, check theo giờ địa phương từng user:

```go
// Trong RunDailyPlanning:
for _, user := range users {
    userLoc, _ := time.LoadLocation(user.Timezone)
    userNow := time.Now().In(userLoc)
    if userNow.Hour() != 4 { continue } // chỉ generate đúng 04:00 giờ local
    // ...
}
```

> **Ghi chú:** Scheduler tick 1 lần/giờ — đủ để check per-user timezone.

---

### D. Android — TaskEffects.afterLocalWrite chạy reminder O(N) lần

**Vấn đề:** Thao tác hàng loạt (vd `mutateAll`) → gọi `enqueueUniqueWork` N lần liên tiếp dù nhiều task không cần nhắc.

**Giải pháp:** Filter trước khi gọi WorkManager:

```kotlin
private fun applyReminders(changed: List<TaskEntity>, removedIds: Collection<String>) {
    val toSchedule = changed.filter { !it.isDeleted && !it.isCompleted && it.dueAt != null }
    val toCancel = changed.filter { it.isDeleted || it.isCompleted }.map { it.id } + removedIds

    toSchedule.forEach { task -> ReminderScheduler.schedule(context, task.toDomain()) }
    toCancel.forEach { id -> ReminderScheduler.cancel(context, id) }
}
```

---

### E. Android — SyncWorker backoff quá ngắn, không phân biệt loại lỗi

**Vấn đề:** Base backoff 10s quá ngắn khi server down lâu. `isRetryable` gộp `NetworkError` và `ServerError` chung một luồng.

**Giải pháp:** Tăng base backoff + phân biệt lỗi + thêm Jitter:

```kotlin
// SyncScheduler.kt
.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
// Tổng thời gian retry: 30, 60, 120, 240, 480, 960, 1920 giây ≈ ~65 phút

// SyncWorker.kt
override suspend fun doWork(): Result = when (val result = ServiceLocator.syncEngine.sync()) {
    SyncResult.Success, SyncResult.NotLoggedIn -> Result.success()
    SyncResult.AuthError -> Result.failure()
    SyncResult.NetworkError -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    is SyncResult.ServerError -> {
        // 5xx retry; 4xx không retry
        if (result.code in 500..599 && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }
    else -> Result.failure()
}
```

---

### F. Android — DigestWorker tự hẹn lịch, chuỗi dễ đứt

**Vấn đề:** Nếu `DigestWorker` crash trước khi enqueue lần tiếp, chuỗi digest bị đứt vĩnh viễn.

**Giải pháp:** Thêm fallback re-enqueue khi khởi động app:

```kotlin
// TodoApplication.kt
override fun onCreate() {
    super.onCreate()
    // Fallback: re-enqueue nếu chuỗi DigestWorker bị đứt
    DigestScheduler.scheduleAll(this)
}
```

> **⚠️ Lưu ý:** `PeriodicWork` chạy tại thời điểm tương đối, không phải đúng giờ cố định. Nếu cần đúng "7:30 sáng mỗi ngày", giữ cách hiện tại + thêm fallback `scheduleAll()`.

---

### J. Android — Thêm constraint pin thấp cho SyncWorker

**Vấn đề:** `SyncScheduler` hiện chỉ kiểm tra `NetworkType.CONNECTED`, không tránh sync khi pin gần cạn.

**Giải pháp:** Thêm `requiresBatteryNotLow(true)`:

```kotlin
// SyncScheduler.kt
private val networkConstraint = Constraints.Builder()
    .setRequiredNetworkType(NetworkType.CONNECTED)
    .setRequiresBatteryNotLow(true) // thêm mới
    .build()
```



---

### K. Android — Review Dispatchers.IO / Default

**Vấn đề:** Một số logic tính toán (lọc, sort, merge) trong coroutine có thể đang chạy trên dispatcher không tối ưu.

**Giải pháp:** Đảm bảo đúng dispatcher theo loại tác vụ:

```kotlin
// I/O (Room, Retrofit) — đã được thư viện xử lý tự động
// Tính toán thuần (lọc danh sách phức tạp, nén dữ liệu):
val result = withContext(Dispatchers.Default) {
    tasks.filter { ... }.sortedBy { ... }
}
```

---

## Nhóm 3 — 🟢 Dài hạn / Có thể để sau

### G. Android + Backend — Batch push endpoint

**Vấn đề:** Push tuần tự mỗi task 1 request → 20 task dirty = 20 HTTP calls nối tiếp.

**Giải pháp:** Nếu backend có thể nhận `PUT /tasks/batch`, push nhiều task trong 1 request:

```kotlin
private suspend fun pushTasksBatch(dirty: List<TaskEntity>): Boolean {
    val resp = api.saveTasks(dirty.map { it.toInputDto(subtaskDao.getForTask(it.id)) })
    // xử lý kết quả từng task...
}
```

> **Ghi chú:** Đây là cải tiến **backend + app** phối hợp. Chỉ nên làm nếu dirty tasks thường xuyên > 10. Với người dùng thông thường, push tuần tự đủ dùng.

---

### H. Backend — `PurgeExpiredRevocations` không có retry

**Vấn đề:** Nếu DB lỗi thoáng qua, job bị bỏ qua hoàn toàn và chỉ chạy lại vào hôm sau.

**Giải pháp:** Thêm retry nhỏ cho maintenance job:

```go
func withRetry(ctx context.Context, attempts int, delay time.Duration, fn func() error) error {
    for i := 0; i < attempts; i++ {
        if err := fn(); err == nil { return nil }
        select {
        case <-ctx.Done(): return ctx.Err()
        case <-time.After(delay):
        }
    }
    return fmt.Errorf("failed after %d attempts", attempts)
}

// Trong runDueJobs:
if err := withRetry(ctx, 3, 5*time.Minute,
    func() error { return s.userRepo.PurgeExpiredRevocations(ctx, now) }); err != nil {
    log.Printf("PurgeExpiredRevocations failed permanently: %v", err)
}
```

---

### L. Android — Durable Execution (PUSH Checkpoint)

**Vấn đề:** PULL đã có checkpoint (`tasksCursor`). Nếu đang push 20 tasks mà bị OS kill giữa chừng, lần sau sẽ push lại từ đầu (an toàn nhờ idempotent PUT, nhưng tốn request thừa).

**Giải pháp:** Ghi checkpoint push-progress vào `sync_state` (thêm cột `lastPushedTaskIndex`). Chỉ nên làm khi số task dirty thường xuyên > 20.

---

### M. Android — Work Analytics & Diagnostics

**Vấn đề:** Không có dữ liệu để biết WorkManager worker bị hoãn vì lý do gì.

**Giải pháp:** Dùng `getPendingJobReasonStats()` và listener WorkManager để thống kê lý do hoãn, đo tỷ lệ worker bị hủy. Tích hợp với logging/monitoring.

---

## Bảng tóm tắt ưu tiên

| # | Vị trí | Vấn đề | Mức độ | Độ khó | Nguồn |
|---|--------|---------|--------|--------|-------|
| A | Backend Scheduler | Job AI tuần tự → chậm khi nhiều user | 🔴 Cao | Thấp | Gốc |
| B | Backend Scheduler | Job block ticker, thiếu concurrent guard | 🔴 Cao | Thấp | Gốc |
| I | Android SyncWorker | Chưa xử lý 429 Retry-After | 🔴 Cao | Trung | Mới |
| C | Backend Scheduler | Timezone cố định cho tất cả user | 🟡 Trung | Trung | Gốc |
| D | Android TaskEffects | Reminder update O(N) không filter | 🟡 Trung | Thấp | Gốc |
| E | Android SyncWorker | Backoff ngắn, không phân biệt loại lỗi | 🟡 Trung | Thấp | Gốc |
| F | Android DigestWorker | Chuỗi OneTimeWork dễ đứt, thiếu fallback | 🟡 Trung | Thấp | Gốc |
| J | Android SyncScheduler | Chưa có constraint pin thấp | 🟡 Trung | Thấp | Mới |
| K | Android Coroutines | Dispatchers chưa tối ưu ở một số chỗ | 🟡 Trung | Thấp | Mới |
| G | Android + Backend | Push tuần tự từng task (cần API mới) | 🟢 Thấp | Cao | Gốc |
| H | Backend Scheduler | Maintenance job thiếu retry | 🟢 Thấp | Thấp | Gốc |
| L | Android SyncEngine | PUSH checkpoint khi bị OS kill | 🟢 Thấp | Trung | Mới |
| M | Android WorkManager | Thiếu diagnostics / analytics | 🟢 Thấp | Trung | Mới |

---

## Thứ tự khuyến nghị thực hiện

```
Nhóm 1 — Làm ngay
  A → B (backend song song)   I (android, độc lập)

Nhóm 2 — Sprint tiếp theo
  E → D → F → J → K (android)   C (backend, cần migration)

Nhóm 3 — Dài hạn
  H → G → L → M
```

| Nhóm | Việc cần làm | Thời gian ước tính |
|------|-------------|-------------------|
| **Ưu tiên cao** | A + B: Fan-out worker pool + concurrent guard | ~2–3 giờ |
| **Ưu tiên cao** | I: Xử lý 429 Retry-After | ~1–2 giờ |
| **Nên làm** | E + D + F: Backoff, reminder filter, digest fallback | ~3–4 giờ |
| **Nên làm** | J + K: Battery constraint, Dispatchers review | ~1 giờ |
| **Có thể để sau** | C + H: Per-user timezone, maintenance retry | ~4–6 giờ |
| **Dài hạn** | G: Batch push (cần thiết kế API mới) | ~1–2 ngày |
| **Dài hạn** | L + M: PUSH checkpoint, Work analytics | ~3–4 giờ |
