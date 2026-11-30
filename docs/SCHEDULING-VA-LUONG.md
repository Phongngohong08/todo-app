# Phân tích và Đề xuất tối ưu Scheduling, Luồng

> Đối chiếu với mã nguồn tại commit `b5441f8` (30/11/2026).
> Thứ tự làm và phối hợp với nhánh Bảo mật: [QUY-TAC-LIEN-KET-CONG-VIEC.md](QUY-TAC-LIEN-KET-CONG-VIEC.md).
>
> Chữ cái là mã cố định (tài liệu khác tham chiếu theo chữ). Mục đã đóng vẫn giữ lại để không đề xuất lại.

---

## Kiến trúc hiện tại

```
Backend (Go)
└── Scheduler (một goroutine, tick mỗi giờ, job chạy đồng bộ)
    ├── 01:00 → RunMemoryExtraction      (tuần tự từng user → Gemini)
    ├── 03:00 → PurgeExpiredRevocations
    └── 04:00 → RunDailyPlanning         (tuần tự từng user → Gemini)

Android
├── SyncScheduler → SyncWorker → SyncEngine (Mutex; push task dirty → pull theo con trỏ)
│     ├── một lần: unique work, REPLACE, trễ 1 giây, backoff lũy thừa gốc 10 giây
│     └── định kỳ: 30 phút, KEEP
├── ReminderWorker  (mỗi task một unique work, đọc lại Room trước khi báo)
├── DigestWorker    (chuỗi OneTimeWork tự hẹn lần kế tiếp)
└── TaskEffects     (sau mỗi lần ghi: nhắc việc, widget, xin đồng bộ)
```

---

## Tóm tắt (xếp theo ưu tiên)

| Mục | Vị trí | Đề xuất | Ưu tiên | Độ khó | Hiện trạng |
|---|---|---|---|---|---|
| [F](#mF) | Android Digest | Mở app không được hủy lượt digest đang đến hạn | 🔴 Cao | ⭐ | **Nghi vấn lỗi**, cần tái hiện |
| [B](#mB) | Backend Scheduler | Job không chặn ticker, không chạy trùng | 🔴 Cao | ⭐⭐ | Chưa làm |
| [A](#mA) | Backend Scheduler | Chạy song song có giới hạn tốc độ | 🟡 Trung bình | ⭐⭐ | Chưa làm |
| [I](#mI) | Android Sync | Nhận diện riêng lỗi 429 | 🟡 Trung bình | ⭐ | Đã retry, chưa phân biệt |
| [E](#mE) | Android Sync | Phân loại lỗi để không retry vô ích | 🟡 Trung bình | ⭐ | Một phần |
| [C](#mC) | Backend + Android | Lập lịch theo timezone từng user | 🟡 Trung bình | ⭐⭐⭐ | Chưa làm |
| [J](#mJ) | Android Sync | Không đồng bộ định kỳ khi pin yếu | 🟢 Thấp | ⭐ | Chưa làm |
| [H](#mH) | Backend Scheduler | Retry job dọn token | 🟢 Thấp | ⭐ | Chưa làm |
| [G](#mG) | Android + Backend | Đẩy task theo lô | 🟢 Thấp | ⭐⭐⭐ | Chưa làm |
| [M](#mM) | Android WorkManager | Ghi chẩn đoán | 🟢 Thấp | ⭐ | Chưa làm |
| [D](#mD) | Android TaskEffects | Lọc trước khi đặt nhắc việc | ✅ Đóng | — | Đã lọc trong `ReminderScheduler` |
| [K](#mK) | Android Coroutines | Rà soát Dispatchers | ✅ Đóng | — | Phần chính đã đúng |
| [L](#mL) | Android SyncEngine | Checkpoint khi push | ✅ Đóng | — | Đã có qua cờ dirty |

---

## 🔴 Ưu tiên cao

<a id="mF"></a>
### F. Mở app không được hủy lượt digest đang đến hạn

**Hiện trạng:** [TodoApplication.kt](../app/app/src/main/java/com/example/todoapplication/TodoApplication.kt) đã gọi `DigestScheduler.scheduleAll()` trong `onCreate()`, nên chuỗi bị đứt sẽ được nối lại khi mở app.

**Vấn đề (suy ra từ code, chưa tái hiện):** `scheduleAll()` dùng `ExistingWorkPolicy.REPLACE` ([DigestWorker.kt](../app/app/src/main/java/com/example/todoapplication/data/notifications/DigestWorker.kt)). `onCreate()` cũng chạy khi hệ thống dựng tiến trình **để chạy chính DigestWorker**. Lúc đó đã qua giờ hẹn, nên `REPLACE` có thể hủy lượt đang chờ chạy và hẹn sang ngày (hoặc tuần) sau. Hệ quả: app đã bị tắt thì có thể không nhận được thông báo.

**Tái hiện trước khi sửa:**
1. Tạo một việc đến hạn hôm nay (ngày trống thì digest không báo).
2. Đặt giờ tóm tắt sau hiện tại vài phút.
3. Đưa app về nền, chạy `adb shell am kill com.example.todoapplication`.
4. Chờ qua giờ hẹn, xem có thông báo không và xem Logcat/Background Task Inspector.

**Giải pháp:** Khi khởi động app chỉ tạo lịch nếu chưa có (`KEEP`); chỉ `REPLACE` khi người dùng đổi cài đặt.

```kotlin
// DigestScheduler — thay tham số fromWorker bằng policy
fun scheduleAll(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
    scheduleDaily(context, policy)
    scheduleWeekly(context, policy)
}

// TodoApplication.onCreate()
DigestScheduler.scheduleAll(this, ExistingWorkPolicy.KEEP)

// DigestWorker tự hẹn lần kế tiếp
DigestScheduler.scheduleDaily(ctx, ExistingWorkPolicy.APPEND_OR_REPLACE)
```

- `KEEP` vẫn tạo work mới nếu work cũ đã kết thúc, nên chức năng nối lại chuỗi vẫn còn.
- Với `KEEP`, đổi timezone của máy chỉ có tác dụng từ lượt kế tiếp.
- Bọc phần hiển thị thông báo trong `try/finally` để lỗi hiển thị không làm mất bước hẹn lần sau.
- Giữ `OneTimeWork`; `PeriodicWork` không bảo đảm đúng giờ cố định.

**Hoàn thành khi:** kịch bản tái hiện nhận được đúng một thông báo; đổi giờ trong Cài đặt có hiệu lực ngay.

<a id="mB"></a>
### B. Job không chặn ticker, không chạy trùng

**Vấn đề:** `runDueJobs` chạy job đồng bộ trong vòng lặp của ticker ([scheduler.go](../backend/internal/infrastructure/worker/scheduler.go)). Job chỉ được kích hoạt khi tick rơi đúng giờ (`local.Hour() == 1`, `3`, `4`). Nếu job 01:00 kéo dài, các tick bị bỏ lỡ và job 03:00 hoặc 04:00 **không chạy trong ngày đó**. Gọi Gemini cũng không có timeout riêng, nên một lời gọi treo làm treo cả scheduler.

**Giải pháp:** Chạy mỗi job trong goroutine riêng, chặn chạy trùng, chờ job khi tắt.

```go
type Scheduler struct {
    // ... các trường hiện có
    running map[string]bool // khởi tạo trong NewScheduler: make(map[string]bool)
    wg      sync.WaitGroup
}

func (s *Scheduler) launch(ctx context.Context, job string, f func(context.Context)) {
    s.mu.Lock()
    defer s.mu.Unlock()
    if s.running[job] {
        return
    }
    s.running[job] = true
    s.wg.Add(1)
    go func() {
        defer s.wg.Done()
        defer func() {
            s.mu.Lock()
            delete(s.running, job)
            s.mu.Unlock()
        }()
        f(ctx)
    }()
}

// runDueJobs
if local.Hour() == 1 && s.markRun("memory", local) {
    s.launch(ctx, "memory", s.RunMemoryExtraction)
}

// Start, khi ctx bị hủy
case <-ctx.Done():
    s.wg.Wait()
    return
```

`main.go` hiện không chờ scheduler dừng trước khi đóng DB. Thêm:

```go
schedulerDone := make(chan struct{})
go func() { defer close(schedulerDone); scheduler.Start(ctx) }()
// ... sau srv.Shutdown:
select {
case <-schedulerDone:
case <-shutdownCtx.Done():
}
```

> [!NOTE]
> Sau thay đổi này job trích trí nhớ và lập lịch có thể chạy chồng giờ nhau. Khi đó lịch có thể dùng trí nhớ của hôm trước; chấp nhận được. Hai job dùng chung rate limiter của mục A.

**Hoàn thành khi:** có test cho `launch` (không chạy trùng, `Start` chờ job xong khi hủy); `TestMarkRun_OncePerLocalDay` vẫn đạt.

---

## 🟡 Ưu tiên trung bình

<a id="mA"></a>
### A. Chạy song song có giới hạn tốc độ

**Vấn đề:** Hai job xử lý lần lượt từng user. Thời gian chạy ≈ số user × thời gian một user (chưa đo). Chỉ đáng kể khi có nhiều user hoạt động.

**Giải pháp:** Dùng chung một hàm có giới hạn worker, giới hạn tốc độ, timeout từng user và dừng khi hết hạn mức AI. Làm sau mục B.

```go
const (
    maxConcurrent    = 5
    aiUsersPerMinute = 5 // chỉnh theo hạn mức thật của API key
    perUserTimeout   = 2 * time.Minute
)

// NewScheduler: aiLimiter: rate.NewLimiter(rate.Every(time.Minute/aiUsersPerMinute), 1)

func (s *Scheduler) forEachUser(ctx context.Context, job string, userIDs []string, fn func(context.Context, string) error) {
    dispatchCtx, stopDispatch := context.WithCancel(ctx)
    defer stopDispatch()

    sem := make(chan struct{}, maxConcurrent)
    var wg sync.WaitGroup
    defer wg.Wait()

    for _, userID := range userIDs {
        if err := s.aiLimiter.Wait(dispatchCtx); err != nil {
            return
        }
        select {
        case sem <- struct{}{}:
        case <-dispatchCtx.Done():
            return
        }
        if dispatchCtx.Err() != nil {
            return
        }
        wg.Add(1)
        go func(userID string) {
            defer wg.Done()
            defer func() { <-sem }()
            userCtx, cancel := context.WithTimeout(ctx, perUserTimeout)
            defer cancel()
            err := fn(userCtx, userID)
            switch {
            case errors.Is(err, domain.ErrAIRateLimited):
                log.Printf("%s: AI hết hạn mức, dừng đợt chạy", job)
                stopDispatch() // không nhận thêm user; việc đang chạy được làm nốt
            case err != nil:
                log.Printf("%s: user %s: %v", job, userID, err)
            }
        }(userID)
    }
}
```

> [!WARNING]
> - `golang.org/x/time/rate` đã có trong `go.mod`.
> - Giới hạn trên đếm **user**, không đếm request. Trích trí nhớ tốn 1 lời gọi LLM và nhiều lời gọi embedding cho mỗi user. Nếu embedding chạm hạn mức, đặt limiter trong client Gemini.
> - `CreateEmbedding` chưa gắn `ErrAIRateLimited`, và `ExtractAndStoreMemories` bỏ qua lỗi embedding. Muốn dừng đợt chạy trong trường hợp này phải sửa cả hai.
> - `.env.example` ghi free tier chỉ 20 lượt/ngày mỗi model. Với hạn mức đó, chạy song song không giúp gì.
> - Bị dừng giữa chừng thì các user còn lại mất lượt trích trí nhớ của ngày đó (cửa sổ 24 giờ). Ghi log số user bị bỏ.

**Hoàn thành khi:** có test với `fn` giả: không vượt `maxConcurrent`, dừng nhận việc khi gặp `ErrAIRateLimited`, thoát khi ctx bị hủy.

<a id="mI"></a>
### I. Nhận diện riêng lỗi 429

**Hiện trạng:** Server trả `429` được xếp vào `ServerError`, nên `SyncWorker` retry với backoff lũy thừa (10 giây, 20 giây, ...). Giới hạn API chung hồi 5 request/giây, nên thời gian chờ này đã đủ; không xảy ra retry dồn dập. Task đã gửi thành công không bị gửi lại.

**Vấn đề:** Không phân biệt được "bị giới hạn tốc độ" với "máy chủ lỗi": thông báo cho người dùng chưa đúng, và đẩy hơn 60 task một lúc tiêu dần số lần retry.

**Giải pháp:**

```kotlin
// SyncResult
data class RateLimited(val retryAfterSeconds: Long?) : SyncResult
val isRetryable: Boolean get() = this is NetworkError || this is ServerError || this is RateLimited

// SyncEngine.failure()
429 -> SyncResult.RateLimited(resp.headers()["Retry-After"]?.toLongOrNull())
```

- Cập nhật mọi `when` trên `SyncResult`, gồm [TaskListViewModel.kt](../app/app/src/main/java/com/example/todoapplication/ui/viewmodel/TaskListViewModel.kt) (thiếu nhánh sẽ không biên dịch).
- `Result.retry()` không nhận thời gian chờ tùy ý. Chỉ khi server bắt đầu trả `Retry-After` dài mới cần xếp work riêng với `initialDelay`; lưu ý `requestSync()` dùng `REPLACE` cùng tên sẽ ghi đè.

**Hoàn thành khi:** `SyncEngineTest` có ca server trả 429; thay đổi chưa gửi vẫn còn và được gửi ở lần sau.

<a id="mE"></a>
### E. Phân loại lỗi để không retry vô ích

**Hiện trạng:** Backoff đã là lũy thừa, gốc 10 giây, tối đa 8 lần retry (tổng khoảng 42 phút). Đồng bộ định kỳ 30 phút vẫn chạy sau khi chuỗi retry thất bại. Lỗi dữ liệu `400/409/413/422` đã được loại bỏ trong `SyncEngine`.

**Vấn đề:** Mọi mã còn lại đều retry, kể cả mã retry không giúp được (ví dụ `403`).

**Giải pháp** (làm cùng mục I):

```kotlin
override suspend fun doWork(): Result = when (val result = ServiceLocator.syncEngine.sync()) {
    SyncResult.Success, SyncResult.NotLoggedIn -> Result.success()
    SyncResult.AuthError -> Result.failure()
    SyncResult.NetworkError -> retryOrFail()
    is SyncResult.RateLimited -> retryOrFail()
    is SyncResult.ServerError -> if (isTransient(result.code)) retryOrFail() else Result.failure()
}

private fun retryOrFail() = if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()

// -1: lỗi ngoài HTTP (JSON hỏng...). 404: server cũ chưa hỗ trợ PUT tạo mới.
private fun isTransient(code: Int) = code == -1 || code == 404 || code == 408 || code >= 500
```

> [!NOTE]
> - `Result.failure()` không làm mất dữ liệu: task vẫn dirty và được gửi ở lần đồng bộ sau.
> - Tăng gốc backoff lên 30 giây là tùy chọn (tổng khoảng 2 giờ 8 phút). `requestSync()` dùng `REPLACE` nên mỗi lần người dùng sửa task, bộ đếm retry bắt đầu lại.
> - WorkManager không có tùy chọn jitter.

**Hoàn thành khi:** có unit test cho bảng phân loại mã lỗi.

<a id="mC"></a>
### C. Lập lịch theo timezone từng user

**Vấn đề:** Job 04:00 chạy theo `APP_TIMEZONE` cho mọi user. Việc lặp còn lệch theo cách khác: server tính lần kế tiếp theo `APP_TIMEZONE` ([task.go](../backend/internal/usecase/task/task.go)), app tính theo timezone của máy ([TaskRepository.kt](../app/app/src/main/java/com/example/todoapplication/data/repository/TaskRepository.kt)). Với user ở múi giờ khác, hai bên có thể cho ra hạn khác nhau.

**Giải pháp:**

```sql
-- 000010_user_timezone.up.sql (kèm file .down.sql); rỗng = dùng APP_TIMEZONE
ALTER TABLE users ADD COLUMN IF NOT EXISTS timezone VARCHAR(64) NOT NULL DEFAULT '';
```

1. App gửi timezone IANA của máy khi đăng nhập và khi nó thay đổi (app đã gửi `tz` ở các API lịch trình, nhưng server chưa lưu). Server kiểm tra bằng `time.LoadLocation`.
2. Thêm method trả về `id` và `timezone` của user hoạt động (interface `UserRepository`, phối hợp theo R3).
3. Chạy kiểm tra lập lịch ở **mọi tick**, không còn điều kiện giờ server:

```go
for _, user := range users {
    loc := s.loc
    if user.Timezone != "" {
        if l, err := time.LoadLocation(user.Timezone); err == nil {
            loc = l
        }
    }
    local := now.In(loc)
    if local.Hour() != 4 {
        continue
    }
    today := time.Date(local.Year(), local.Month(), local.Day(), 0, 0, 0, 0, loc)
    // GetPlan(today) đã có thì bỏ qua; chưa có thì Generate
}
```

`markRun("planning", ...)` theo ngày server không dùng được nữa; `GetPlan` đảm nhiệm việc chống tạo trùng.

4. Dùng cùng timezone khi tính việc lặp trong `TaskUseCase`.

**Hoàn thành khi:** có test với hai user ở hai múi giờ; hạn của lần lặp kế tiếp trùng nhau giữa app và server.

---

## 🟢 Ưu tiên thấp

<a id="mJ"></a>
### J. Không đồng bộ định kỳ khi pin yếu

**Giải pháp:** Chỉ áp cho đồng bộ định kỳ, để thay đổi người dùng vừa tạo vẫn được gửi (quy tắc R8).

```kotlin
// SyncScheduler.kt
private val periodicConstraint = Constraints.Builder()
    .setRequiredNetworkType(NetworkType.CONNECTED)
    .setRequiresBatteryNotLow(true)
    .build()

// schedulePeriodic(): dùng periodicConstraint và đổi KEEP thành UPDATE
workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
```

> [!IMPORTANT]
> Nếu giữ `KEEP`, máy đã cài app vẫn chạy lịch cũ với constraint cũ.

**Hoàn thành khi:** Background Task Inspector hiển thị constraint mới trên bản nâng cấp.

<a id="mH"></a>
### H. Retry job dọn token

**Vấn đề:** Lỗi DB thoáng qua thì job bị bỏ tới hôm sau. Tác động nhỏ: dòng thu hồi đã hết hạn chỉ nằm lại thêm một ngày.

**Giải pháp** (làm sau mục B, để thời gian chờ không chặn ticker):

```go
func withRetry(ctx context.Context, attempts int, delay time.Duration, fn func() error) error {
    var err error
    for i := 0; i < attempts; i++ {
        if err = fn(); err == nil {
            return nil
        }
        if i == attempts-1 {
            break
        }
        select {
        case <-ctx.Done():
            return ctx.Err()
        case <-time.After(delay):
        }
    }
    return fmt.Errorf("failed after %d attempts: %w", attempts, err)
}
```

<a id="mG"></a>
### G. Đẩy task theo lô

**Vấn đề:** Mỗi task dirty là một request nối tiếp. Đẩy hơn 60 task liên tiếp có thể chạm giới hạn API (xem mục I).

**Giải pháp:** Thêm `PUT /tasks/batch`. Cần thiết kế trước: kết quả riêng cho từng task (để giữ cờ dirty đúng), giữ tính idempotent, giới hạn kích thước lô (body tối đa 1 MB), và app vẫn chạy được với server cũ. Chỉ làm khi số liệu cho thấy người dùng thường có nhiều task dirty.

<a id="mM"></a>
### M. Ghi chẩn đoán WorkManager

**Vấn đề:** Không biết vì sao worker bị dừng hoặc hoãn.

**Giải pháp:** Ghi `runAttemptCount` và kết quả trong mỗi worker; đọc `WorkInfo.stopReason` (có từ WorkManager 2.9, dự án dùng 2.10; mã lý do chi tiết cần Android 12 trở lên). Dùng Background Task Inspector khi phát triển. Không ghi tiêu đề task vào log.

---

## ✅ Đã đóng

<a id="mD"></a>
### D. Lọc trước khi đặt nhắc việc

`ReminderScheduler.schedule()` đã tự hủy nhắc việc khi task xong hoặc không có hạn, còn `TaskEffects` hủy khi task bị xóa. Lọc thêm ở `TaskEffects` không giảm số lời gọi WorkManager, vì task không đủ điều kiện vẫn phải được hủy nhắc cũ (kể cả khi vừa bị **xóa hạn chót**).

Chỉ mở lại nếu đo được độ trễ thật khi đồng bộ lần đầu với rất nhiều task.

<a id="mK"></a>
### K. Rà soát Dispatchers

Room và Retrofit tự chạy ngoài luồng chính. Phần nhóm, sắp xếp của `TodayViewModel`, `TaskListViewModel`, `CalendarViewModel`, `StatsViewModel` đã dùng `flowOn(Dispatchers.Default)`. `ReviewViewModels` chưa dùng; chỉ sửa nếu đo thấy giật.

<a id="mL"></a>
### L. Checkpoint khi push

Mỗi task gửi thành công được bỏ cờ `isDirty` ngay. Nếu tiến trình bị dừng giữa chừng, lần sau chỉ gửi các task còn dirty (cùng lắm gửi lại request đang bay, an toàn nhờ idempotent). Không cần thêm cột checkpoint.

---

## Thứ tự thực hiện

| Bước | Mục | Ghi chú |
|---|---|---|
| 1 | F | Tái hiện trước, sửa sau |
| 2 | B → A | B trước vì A dựa trên đó |
| 3 | I + E | Làm cùng nhau (cùng file) |
| 4 | C | Cần migration; phối hợp nhánh Bảo mật |
| 5 | J, H | Nhỏ, độc lập (H sau B) |
| Khi cần | G, M | Chờ số liệu |

Thứ tự chung với nhánh Bảo mật: [file quy tắc, mục 4](QUY-TAC-LIEN-KET-CONG-VIEC.md#4-thứ-tự-thực-hiện).
