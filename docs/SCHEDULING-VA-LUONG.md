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

## 1. 🔴 Backend — Scheduler tuần tự (vấn đề lớn nhất)

### Vấn đề

```go
// scheduler.go — RunMemoryExtraction & RunDailyPlanning hiện tại
for _, userID := range userIDs {
    if ctx.Err() != nil { return }
    res, err := s.memoryUC.ExtractAndStoreMemories(ctx, userID, lookback)
    // ...tiếp theo user mới...
}
```

Mỗi user được xử lý **tuần tự**. Với N user và mỗi lần gọi Gemini mất ~2–5 giây:
- 100 user → 200–500 giây (~3–8 phút) chỉ cho memory extraction
- 100 user → 200–500 giây (~3–8 phút) cho daily planning
- Hai job chạy trong cùng 1 goroutine → tổng **6–16 phút** mỗi đêm

**Rủi ro thực tế:** Nếu số user tăng lên hoặc Gemini chậm, các job có thể vẫn còn chạy khi job tiếp theo bắt đầu (01:00 → 04:00 chỉ cách nhau 3 tiếng).

### Đề xuất A — Fan-out với worker pool giới hạn

```go
// Thay vòng for tuần tự bằng worker pool
func (s *Scheduler) RunMemoryExtraction(ctx context.Context) {
    userIDs, err := s.userRepo.ListActiveUserIDs(ctx, time.Now().Add(-lookback))
    if err != nil { ... }

    const maxConcurrent = 5 // điều chỉnh theo rate limit Gemini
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

**Lợi ích:** 5 user song song → tốc độ xử lý tăng ~5×. Với 100 user: 40–100 giây thay vì 200–500 giây.

> **⚠️ Lưu ý:** `maxConcurrent` phải nhỏ hơn hoặc bằng rate limit của Gemini API (mặc định 60 req/phút → tối đa 5–10 goroutine song song để không bị 429).

---

## 2. 🔴 Backend — Job block ticker, thiếu concurrent guard

### Vấn đề

```go
func (s *Scheduler) runDueJobs(ctx context.Context, now time.Time) {
    if local.Hour() == 1 && s.markRun("memory", local) {
        log.Println("Triggering nightly memory extraction job...")
        s.RunMemoryExtraction(ctx) // ← chạy đồng bộ, block ticker suốt thời gian job
    }
}
```

Hiện tại job chạy đồng bộ — ticker bị block trong toàn bộ thời gian job. Nếu chuyển sang `go s.RunMemoryExtraction(ctx)` mà không có guard thì có thể chạy 2 lần song song nếu logic `markRun` không đủ.

### Đề xuất B — Chạy job trong goroutine tách biệt, bảo vệ bằng flag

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

## 3. 🟡 Backend — Scheduler không hỗ trợ per-user timezone

### Vấn đề

```go
// scheduler.go
func NewScheduler(..., loc *time.Location) *Scheduler { ... }

// Job chạy theo 1 timezone duy nhất (của server/config)
if local.Hour() == 4 && s.markRun("planning", local) { ... }
```

Mọi user đều nhận kế hoạch ngày theo giờ 04:00 của **timezone server**, không phải của người dùng. Người dùng ở múi giờ khác sẽ nhận kế hoạch vào lúc sai.

### Đề xuất C — Per-user timezone cho daily planning

Lưu `timezone` vào bảng `users`, khi tạo plan check theo giờ địa phương của từng user:

```go
// Trong RunDailyPlanning:
for _, user := range users {
    userLoc, _ := time.LoadLocation(user.Timezone) // lấy timezone của user
    userNow := time.Now().In(userLoc)
    // Chỉ generate plan khi giờ địa phương của user là 04:00–05:00
    if userNow.Hour() != 4 { continue }
    // ...
}
```

> **Ghi chú:** Scheduler hiện tick 1 lần/giờ — điều này đủ để check per-user timezone vì chỉ cần biết `hour == 4`.

---

## 4. 🟡 Android — TaskEffects.afterLocalWrite chạy reminder O(N) lần

### Vấn đề

```kotlin
// TaskEffects.kt
override fun afterLocalWrite(changed: List<TaskEntity>, removedIds: List<String>) {
    applyReminders(changed, removedIds)   // ← N lần WorkManager.enqueueUniqueWork
    TasksWidgetProvider.refresh(context)
    syncScheduler.requestSync()
}

private fun applyReminders(changed: List<TaskEntity>, removedIds: Collection<String>) {
    changed.forEach { task ->
        ReminderScheduler.schedule(context, task.toDomain()) // 1 WorkManager call per task
    }
    removedIds.forEach { ReminderScheduler.cancel(context, it) }
}
```

Thao tác hàng loạt (vd `mutateAll` cho "Dời tất cả quá hạn") → gọi `enqueueUniqueWork` N lần liên tiếp. Hàm `schedule()` đã có logic tự cancel nếu task không cần nhắc, nhưng vẫn tốn N lần IPC với `WorkManagerTaskExecutor`.

### Đề xuất D — Filter trước khi gọi WorkManager

```kotlin
// TaskEffects.kt — lọc trước, chỉ gọi WorkManager cho task thực sự cần nhắc
private fun applyReminders(changed: List<TaskEntity>, removedIds: Collection<String>) {
    val toSchedule = changed.filter { !it.isDeleted && !it.isCompleted && it.dueAt != null }
    val toCancel = changed.filter { it.isDeleted || it.isCompleted }.map { it.id } + removedIds

    toSchedule.forEach { task -> ReminderScheduler.schedule(context, task.toDomain()) }
    toCancel.forEach { id -> ReminderScheduler.cancel(context, id) }
}
```

> **💡 Tip:** Hiện tại đã gọi `ReminderScheduler.schedule` cho cả task `isDeleted` — logic trong `schedule()` sẽ tự cancel nhưng vẫn tốn thêm 1 lần call `WorkManager.cancelUniqueWork`. Lọc trước ở `applyReminders` giúp giảm bớt.

---

## 5. 🟡 Android — SyncWorker backoff quá ngắn, không phân biệt loại lỗi

### Vấn đề

```kotlin
// SyncScheduler.kt
.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
// MAX_ATTEMPTS = 8 → tổng thời gian retry: 10, 20, 40, 80, 160, 320, 640 giây ≈ ~21 phút
```

```kotlin
// SyncWorker.kt — hiện tại không phân biệt lỗi mạng và lỗi server
else -> if (result.isRetryable && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
```

Với `EXPONENTIAL` base 10 giây, nếu server down lâu, WorkManager sẽ tạo nhiều lần thử lại ngắn hạn. Ngoài ra `isRetryable` gộp `NetworkError` và `ServerError` chung một luồng xử lý.

### Đề xuất E — Tăng base backoff + phân biệt loại lỗi

```kotlin
// SyncScheduler.kt
.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
// Tổng thời gian retry: 30, 60, 120, 240, 480, 960, 1920 giây ≈ ~65 phút
```

```kotlin
// SyncWorker.kt — phân biệt lỗi mạng và server error
override suspend fun doWork(): Result = when (val result = ServiceLocator.syncEngine.sync()) {
    SyncResult.Success, SyncResult.NotLoggedIn -> Result.success()
    SyncResult.AuthError -> Result.failure()
    SyncResult.NetworkError -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    is SyncResult.ServerError -> {
        // Lỗi server (5xx) retry; lỗi client (4xx) không retry
        if (result.code in 500..599 && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }
    else -> Result.failure()
}
```

---

## 6. 🟡 Android — DigestWorker tự hẹn lịch, chuỗi dễ đứt

### Vấn đề

```kotlin
// DigestWorker.kt — mỗi lần chạy tự enqueue lần tiếp
override suspend fun doWork(): Result {
    if (kind == KIND_WEEKLY) {
        if (loggedIn) showWeeklyReview(ctx)
        DigestScheduler.scheduleWeekly(ctx, fromWorker = true)
    } else {
        if (loggedIn) showDailyDigest(ctx)
        DigestScheduler.scheduleDaily(ctx, fromWorker = true)
    }
    return Result.success()
}
```

Nếu `DigestWorker` bị lỗi trước khi enqueue lần tiếp (OOM, crash...), **chuỗi digest bị đứt vĩnh viễn**. WorkManager không tự retry vì `Result.success()`.

### Đề xuất F — Thêm fallback re-enqueue khi khởi động app

Giữ cơ chế OneTimeWork hiện tại (chính xác hơn về giờ), nhưng thêm guard trong `Application.onCreate()`:

```kotlin
// TodoApplication.kt
class TodoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // ...
        // Fallback: re-enqueue nếu chuỗi DigestWorker bị đứt
        DigestScheduler.scheduleAll(this)
    }
}
```

Hoặc chuyển sang `PeriodicWork` nếu không yêu cầu giờ cố định:

```kotlin
// DigestScheduler.kt — phương án thay thế
fun scheduleDaily(context: Context) {
    val prefs = ServiceLocator.localPrefs
    if (!prefs.digestEnabled.value) return cancel(context, DAILY)

    // PeriodicWork với flex window 30 phút
    val request = PeriodicWorkRequestBuilder<DigestWorker>(24, TimeUnit.HOURS, 30, TimeUnit.MINUTES)
        .setInputData(workDataOf(DigestWorker.KEY_KIND to DigestWorker.KIND_DAILY))
        .addTag(TAG)
        .build()
    WorkManager.getInstance(context.applicationContext)
        .enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
}
```

> **⚠️ Lưu ý:** `PeriodicWork` chạy tại thời điểm tương đối so với lúc enqueue, không phải đúng giờ cố định. Nếu cần đúng "7:30 sáng mỗi ngày", giữ cách hiện tại + thêm fallback `scheduleAll()` trong `Application.onCreate()`.

---

## 7. 🟢 Android — SyncEngine Push tuần tự từng task

### Vấn đề

```kotlin
// SyncEngine.kt
private suspend fun pushTasks(): Boolean {
    repeat(MAX_PUSH_ROUNDS) {
        val dirty = taskDao.getDirty()
        if (dirty.isEmpty()) return rejected
        dirty.forEach { task -> if (!pushTask(task)) rejected = true } // ← tuần tự
    }
    return rejected
}
```

Nếu có 20 task dirty, push tuần tự mỗi task 1 request → 20 HTTP calls nối tiếp nhau.

### Đề xuất G — Batch push endpoint (cần thêm API)

Nếu backend có thể nhận `PUT /tasks/batch`, push nhiều task trong 1 request:

```kotlin
// SyncEngine.kt — tùy chọn khi backend hỗ trợ
private suspend fun pushTasksBatch(dirty: List<TaskEntity>): Boolean {
    val resp = api.saveTasks(dirty.map { it.toInputDto(subtaskDao.getForTask(it.id)) })
    // xử lý kết quả từng task...
}
```

> **Ghi chú:** Đây là cải tiến **backend + app** phối hợp. Chỉ nên làm nếu số lượng dirty tasks thường xuyên > 10. Với người dùng thông thường (vài task/ngày), push tuần tự hoàn toàn đủ dùng.

---

## 8. 🟢 Backend — `PurgeExpiredRevocations` không có retry

### Vấn đề

```go
if err := s.userRepo.PurgeExpiredRevocations(ctx, now); err != nil {
    log.Printf("Error purging expired token revocations: %v", err)
}
// Job tiếp tục, không retry, không alert
```

Nếu DB lỗi thoáng qua, job bị bỏ qua hoàn toàn và chỉ chạy lại vào hôm sau.

### Đề xuất H — Retry nhỏ cho maintenance job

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

## Bảng tóm tắt ưu tiên

| # | Vị trí | Vấn đề | Mức độ | Độ khó |
|---|--------|---------|--------|--------|
| A | Backend Scheduler | Job AI tuần tự → chậm khi nhiều user | 🔴 Cao | Thấp |
| B | Backend Scheduler | Job block ticker, thiếu concurrent guard | 🔴 Cao | Thấp |
| C | Backend Scheduler | Timezone cố định cho tất cả user | 🟡 Trung | Trung |
| D | Android TaskEffects | Reminder update O(N) không filter | 🟡 Trung | Thấp |
| E | Android SyncWorker | Backoff ngắn, không phân biệt loại lỗi | 🟡 Trung | Thấp |
| F | Android DigestWorker | Chuỗi OneTimeWork dễ đứt, thiếu fallback | 🟡 Trung | Thấp |
| G | Android + Backend | Push tuần tự từng task (cần API mới) | 🟢 Thấp | Cao |
| H | Backend Scheduler | Maintenance job thiếu retry | 🟢 Thấp | Thấp |

---

## Thứ tự khuyến nghị thực hiện

```
A → B → E → D → F → C → H → G
↑           ↑
Làm ngay    Nhanh, không cần thay đổi API
```

| Nhóm | Việc cần làm | Thời gian ước tính |
|------|-------------|-------------------|
| **Ưu tiên cao** | A + B: Fan-out worker pool + concurrent guard | ~2–3 giờ |
| **Nên làm** | E + D + F: Backoff, reminder filter, digest fallback | ~3–4 giờ |
| **Có thể để sau** | C + H: Per-user timezone, maintenance retry | ~4–6 giờ |
| **Dài hạn** | G: Batch push (cần thiết kế API mới) | ~1–2 ngày |
