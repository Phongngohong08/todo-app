# Quy tắc Liên kết & Tránh Xung đột: Bảo mật ↔ Scheduling/Luồng

> **⚠️ AI phải đọc file này TRƯỚC khi thực hiện bất kỳ thay đổi nào liên quan đến bảo mật hoặc scheduling/luồng.**

---

## 1. Tổng quan hai nhánh công việc song song

| Nhánh | Tài liệu tham chiếu | Phạm vi chính |
|---|---|---|
| 🔐 **Bảo mật** | `DE-XUAT-BAO-MAT.md` | Backend auth, DB encryption, Android Keystore, Biometric |
| ⚙️ **Scheduling/Luồng** | `SCHEDULING-VA-LUONG.md` | Scheduler backend, WorkManager Android, SyncEngine |

---

## 2. Bản đồ xung đột tiềm năng

### 2.1 Database Schema — Bảng `users`

> [!CAUTION]
> Đây là điểm xung đột **nguy hiểm nhất**. Cả hai nhánh đều yêu cầu thêm cột vào bảng `users`.

| Nhánh | Cột cần thêm | File migration |
|---|---|---|
| 🔐 Bảo mật (mục 1) | `failed_login_attempts INT`, `locked_until TIMESTAMP WITH TIME ZONE` | `000009_account_lockout.up.sql` |
| 🔐 Bảo mật (mục 11) | `deleted_at TIMESTAMP WITH TIME ZONE` | `000011_soft_delete.up.sql` |
| ⚙️ Scheduling (mục C) | `timezone VARCHAR(64)` | `000010_user_timezone.up.sql` |

**Quy tắc bắt buộc:**
- Mỗi migration phải có số thứ tự riêng, **không được dùng chung file**.
- Thứ tự đề xuất: `000009` (lockout) → `000010` (timezone) → `000011` (soft delete).
- Trước khi tạo migration mới, kiểm tra file migration mới nhất hiện có để lấy số đúng.

---

### 2.2 Backend — File `scheduler.go`

> [!WARNING]
> Nhánh Scheduling sửa trực tiếp `scheduler.go` (đề xuất A, B, C, H). Nhánh Bảo mật **gián tiếp** ảnh hưởng qua Structured Logging (mục 3).

**Quy tắc:**
- **Nhánh Scheduling** thực hiện A và B trước (refactor fan-out + concurrent guard) — đây là thay đổi cấu trúc lớn.
- **Nhánh Bảo mật** chỉ được thêm `slog` log vào `scheduler.go` **sau khi** A và B hoàn thành, để tránh merge conflict.
- Nếu cần làm đồng thời, Bảo mật tạo một file `scheduler_logging.go` riêng hoặc dùng helper `auditLogger`.

---

### 2.3 Backend — File `auth.go` / `auth_usecase.go`

> [!WARNING]
> Nhánh Bảo mật thay đổi nặng vào logic auth (mục 1, 3, 4, 5). Nhánh Scheduling **không** chạm vào auth — nhưng cần chú ý nếu `userRepo` được refactor.

**Quy tắc:**
- Mọi thay đổi `userRepo` interface (thêm method như `IncrementFailedAttempts`, `LockUntil`, `UpdatePasswordAndIncrementVersion`) đều thuộc **nhánh Bảo mật** quản lý.
- Nhánh Scheduling chỉ dùng `userRepo.ListActiveUserIDs()` — không được tự thêm method vào interface này; nếu cần method mới, phải phối hợp với nhánh Bảo mật.

---

### 2.4 Backend — File `middleware.go`

| Nhánh | Thay đổi |
|---|---|
| 🔐 Bảo mật (mục 2) | Thêm `SecurityHeadersMiddleware()` |
| ⚙️ Scheduling | Không có thay đổi trực tiếp |

**Quy tắc:** Không có xung đột. Bảo mật toàn quyền sở hữu `middleware.go`.

---

### 2.5 Android — `TaskEffects.kt`

> [!NOTE]
> Nhánh Scheduling sửa `TaskEffects.afterLocalWrite` (đề xuất D — filter reminder). Nhánh Bảo mật Android **không** chạm trực tiếp `TaskEffects.kt`, nhưng mã hóa DB (mục 15) ảnh hưởng đến `TaskEntity`.

**Quy tắc:**
- Nhánh Scheduling hoàn thành D (filter reminder trong `applyReminders`) trước.
- Nếu Bảo mật cần sửa `TaskEntity` (thêm trường mã hóa), phải thông báo để Scheduling kiểm tra lại filter logic.

---

### 2.6 Android — Room Database / `TaskDao`

> [!CAUTION]
> Mã hóa DB cục bộ (Bảo mật mục 15, dùng SQLCipher) thay đổi cách Room Database được khởi tạo. Điều này ảnh hưởng đến toàn bộ `SyncEngine`, `SyncWorker`, `ReminderWorker`.

**Quy tắc:**
- **Bảo mật** thực hiện SQLCipher migration **sau cùng** trong nhóm Android, sau khi Scheduling hoàn thành D, E, F.
- Nếu buộc phải làm song song, Scheduling phải test lại `SyncEngine` và `SyncWorker` sau khi Bảo mật tích hợp SQLCipher.
- Dùng `MasterKey` + `EncryptedSharedPreferences` cho token trước (ít rủi ro) trước khi đổi toàn bộ Room sang SQLCipher.

---

### 2.7 Android — `TodoApplication.kt`

| Nhánh | Thay đổi |
|---|---|
| ⚙️ Scheduling (mục F) | Thêm `DigestScheduler.scheduleAll(this)` trong `onCreate()` |
| 🔐 Bảo mật (mục 14) | Thêm `BiometricPrompt` trigger khi khởi động app |

> [!WARNING]
> Cả hai đều sửa `TodoApplication.kt` hoặc Activity khởi động. Phải phối hợp để tránh merge conflict.

**Quy tắc:**
- Thứ tự thực hiện trong `onCreate()`: (1) init dependency → (2) `DigestScheduler.scheduleAll()` → (3) trigger Biometric check.
- Biometric check nên đặt ở Activity chính (`MainActivity`) thay vì `Application.onCreate()` để tách biệt hoàn toàn.

---

### 2.8 Backend — Gemini API / AI prompt

| Nhánh | Thay đổi |
|---|---|
| 🔐 Bảo mật (mục 6) | Giới hạn `max=2000` cho `ChatInput.Message` |
| 🔐 Bảo mật (mục 7) | Thêm `sanitizeForPrompt()` trước khi gọi Gemini |
| ⚙️ Scheduling (mục A) | Fan-out gọi Gemini song song (memory extraction, daily planning) |

> [!IMPORTANT]
> Khi Scheduling tăng concurrency gọi Gemini (đề xuất A), các biện pháp bảo mật prompt (mục 6, 7) phải đã được áp dụng trước hoặc cùng lúc — để mỗi goroutine đều dùng prompt đã được sanitize và giới hạn độ dài.

**Quy tắc:**
- Bảo mật hoàn thành mục 6 và 7 (prompt limit + sanitize) **trước** khi Scheduling refactor fan-out (đề xuất A).
- Nếu làm song song, Scheduling phải gọi `sanitizeForPrompt()` trong hàm worker goroutine của mình.

---

### 2.9 Backend — Structured Logging (`slog`) vs. Log hiện tại

| Nhánh | Thay đổi |
|---|---|
| 🔐 Bảo mật (mục 3) | Thay `log.Printf` → `slog` trong auth events |
| ⚙️ Scheduling (mục A, B) | Giữ `log.Printf` trong scheduler goroutines |

**Quy tắc:**
- Bảo mật chỉ sửa log trong các file auth (`auth.go`, `auth_usecase.go`).
- Scheduling tạm giữ `log.Printf` trong `scheduler.go` — sau khi Bảo mật hoàn thiện `slog` wrapper, Scheduling có thể migrate theo.
- Không mixed `slog` và `log.Printf` trong cùng một function.

---

### 2.10 Android — `SyncWorker.kt` và xử lý lỗi HTTP

| Nhánh | Thay đổi |
|---|---|
| ⚙️ Scheduling (mục E, I) | Phân biệt lỗi mạng/server, xử lý 429 Retry-After, tăng backoff |
| 🔐 Bảo mật | Không chạm trực tiếp `SyncWorker`, nhưng SQLCipher ảnh hưởng init |

**Quy tắc:**
- `SyncWorker.kt` thuộc quyền sở hữu của nhánh Scheduling.
- Nhánh Bảo mật chỉ được thay đổi `SyncWorker` khi cần báo về SQLCipher init — và phải thông báo trước.

---

### 2.11 Android — `SyncScheduler.kt` (Constraint mới)

| Nhánh | Thay đổi |
|---|---|
| ⚙️ Scheduling (mục J) | Thêm `requiresBatteryNotLow(true)` vào `Constraints.Builder` |
| 🔐 Bảo mật | Không có thay đổi |

**Quy tắc:** Không có xung đột. Scheduling toàn quyền sở hữu `SyncScheduler.kt`.

> [!IMPORTANT]
> **Không được** thêm `NetworkType.UNMETERED` (Wi-Fi only) vào constraint — app Todo phải sync được trên 4G. Chỉ được phép `requiresBatteryNotLow`.

---

## 3. Thứ tự thực hiện an toàn

### Giai đoạn 1 — Nền tảng (Không xung đột)
```
🔐 Security Headers middleware (mục 2)      ← Làm ngay, file riêng
🔐 AI Prompt limit max=2000 (mục 6)         ← Làm ngay, 1 dòng
🔐 Sanitize prompt injection (mục 7)        ← Làm ngay, helper function
🔐 Android Keystore (mục 13)               ← Độc lập hoàn toàn
⚙️ Battery constraint SyncScheduler (mục J) ← Làm ngay, 1 dòng, không xung đột
```

### Giai đoạn 2 — Backend Scheduling (Sau khi prompt đã an toàn)
```
⚙️ Fan-out worker pool (mục A)             ← Sau khi mục 6 & 7 xong
⚙️ Concurrent guard scheduler (mục B)      ← Cùng lúc với A
⚙️ 429 Retry-After Android (mục I)         ← Độc lập, làm cùng A & B
```

### Giai đoạn 3 — Auth & DB Schema (Phối hợp cẩn thận)
```
🔐 Account Lockout — migration 000009 (mục 1)
⚙️ Per-user Timezone — migration 000010 (mục C)
🔐 Soft Delete — migration 000011 (mục 11)
🔐 Structured Logging slog (mục 3)          ← Sau khi scheduler refactor xong
```

### Giai đoạn 4 — Android Worker & UI
```
⚙️ Reminder filter O(N) (mục D)
⚙️ SyncWorker backoff + phân biệt lỗi (mục E)
⚙️ DigestWorker fallback (mục F)
⚙️ Dispatchers review (mục K)
🔐 Biometric auth (mục 14) — đặt ở MainActivity
```

### Giai đoạn 5 — Nặng & Dài hạn (Làm sau cùng)
```
🔐 SQLCipher Room DB encryption (mục 15)    ← Sau D, E, F
🔐 Certificate Pinning (mục 16)
🔐 At-rest Encryption DB backend (mục 8)
⚙️ Batch push API (mục G)                  ← Cần thiết kế API mới
⚙️ PUSH checkpoint (mục L)
⚙️ Work Analytics (mục M)
```

---

## 4. Quy tắc chung bắt buộc cho AI

> [!IMPORTANT]
> Đọc và tuân thủ toàn bộ các quy tắc dưới đây trước mỗi thay đổi.

1. **Kiểm tra file trước khi sửa:** Trước khi sửa bất kỳ file nào (`scheduler.go`, `auth.go`, `middleware.go`, `TodoApplication.kt`, `TaskEffects.kt`, `SyncWorker.kt`, `SyncScheduler.kt`), đọc nội dung hiện tại để tránh ghi đè thay đổi của nhánh kia.

2. **Migration số thứ tự:** Luôn `ls` hoặc `dir` thư mục `backend/migrations/` để xác định số migration tiếp theo trước khi tạo file mới.

3. **Interface `userRepo`:** Mọi thay đổi vào interface `UserRepository` phải được review ở cả hai nhánh vì Scheduling dùng `ListActiveUserIDs` và Bảo mật thêm nhiều method mới.

4. **Gemini rate limit:** Khi Scheduling tăng concurrency, luôn giữ `maxConcurrent ≤ 10` để không vi phạm rate limit Gemini (60 req/phút). Bảo mật đảm bảo mỗi call đã qua `sanitizeForPrompt()`.

5. **Test sau mỗi giai đoạn:** Sau mỗi giai đoạn, chạy:
   - Backend: `go build ./...` và `go test ./...`
   - Android: Build và chạy unit test Room/WorkManager

6. **Không xóa log cũ đột ngột:** Khi Bảo mật migrate sang `slog`, không xóa toàn bộ `log.Printf` trong `scheduler.go` — để Scheduling tự migrate log của mình sau.

7. **SQLCipher là thay đổi breaking:** Khi tích hợp SQLCipher (mục 15), toàn bộ Room Database cần được re-initialize. Báo cho nhánh Scheduling để kiểm tra `SyncWorker` và `ReminderWorker`.

8. **Biometric không block startup:** Biometric prompt (mục 14) phải không chặn `Application.onCreate()` — đặt tại `MainActivity.onResume()` hoặc `onStart()`.

9. **Không dùng Wi-Fi only constraint:** Tuyệt đối không thêm `NetworkType.UNMETERED` vào `SyncScheduler` — chỉ được dùng `requiresBatteryNotLow`. App Todo phải hoạt động trên mọi kết nối mạng.

10. **429 Retry-After là ưu tiên cao:** Xử lý 429 phải hoàn thành trước khi Scheduling tăng concurrency Gemini (mục A) — để không flood request khi bị rate limit.

---

## 5. File sở hữu rõ ràng

| File / Thư mục | Nhánh sở hữu | Nhánh kia cần xin phép |
|---|---|---|
| `backend/internal/middleware/middleware.go` | 🔐 Bảo mật | ⚙️ Scheduling phải báo trước |
| `backend/internal/usecase/auth*.go` | 🔐 Bảo mật | ⚙️ Scheduling chỉ đọc |
| `backend/internal/infrastructure/worker/scheduler.go` | ⚙️ Scheduling | 🔐 Bảo mật chỉ thêm log sau |
| `backend/migrations/` | Chung — đánh số tuần tự | Cả hai cần phối hợp |
| `android/data/sync/SyncEngine.kt` | ⚙️ Scheduling | 🔐 Báo khi đổi TaskEntity |
| `android/data/sync/SyncWorker.kt` | ⚙️ Scheduling | 🔐 Báo khi đổi DB init |
| `android/data/sync/SyncScheduler.kt` | ⚙️ Scheduling | 🔐 Không chạm |
| `android/data/notifications/DigestWorker.kt` | ⚙️ Scheduling | — |
| `android/data/notifications/ReminderWorker.kt` | ⚙️ Scheduling | 🔐 Báo khi đổi DB init |
| `android/data/repository/TaskEffects.kt` | ⚙️ Scheduling | 🔐 Báo khi đổi TaskEntity |
| `android/security/` (mới) | 🔐 Bảo mật | — |
| `android/MainActivity.kt` | 🔐 Bảo mật (Biometric) | ⚙️ Scheduling dùng Application |
| `android/TodoApplication.kt` | Chung | Cả hai cần phối hợp |

---

## 6. Checklist trước khi commit

### Nhánh Bảo mật kiểm tra:
- [ ] Migration lockout đã có số thứ tự đúng (không trùng timezone migration)?
- [ ] `slog` chỉ được thêm vào file auth, không sửa `scheduler.go`?
- [ ] `sanitizeForPrompt()` đã được apply trước khi Scheduling fan-out Gemini?
- [ ] SQLCipher migration đã thông báo cho Scheduling?
- [ ] Biometric prompt đặt ở Activity, không phải `Application.onCreate()`?

### Nhánh Scheduling kiểm tra:
- [ ] `maxConcurrent` trong fan-out đã tham chiếu Gemini rate limit (≤ 10)?
- [ ] Mục I (429 Retry-After) đã hoàn thành trước khi tăng concurrency Gemini?
- [ ] Migration timezone đã có số thứ tự đúng (không trùng lockout migration)?
- [ ] `ListActiveUserIDs` không bị conflict với method mới của Bảo mật trong `userRepo`?
- [ ] `DigestScheduler.scheduleAll()` trong Application không conflict với Biometric?
- [ ] Sau khi Bảo mật làm SQLCipher, đã test lại SyncWorker và ReminderWorker?
- [ ] `SyncScheduler` chỉ dùng `requiresBatteryNotLow`, không dùng `UNMETERED`?
