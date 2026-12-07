# Quy tắc Phối hợp: Bảo mật ↔ Scheduling/Luồng

> **⚠️ AI phải đọc file này TRƯỚC khi thay đổi bất kỳ thứ gì liên quan đến bảo mật hoặc scheduling/luồng.**
>
> Đối chiếu với mã nguồn tại commit `b5441f8` (30/11/2026). Nếu code đã khác tài liệu, tin code và cập nhật lại tài liệu.

| Nhánh | Tài liệu | Mã mục | Phạm vi |
|---|---|---|---|
| 🔐 Bảo mật | [DE-XUAT-BAO-MAT.md](DE-XUAT-BAO-MAT.md) | Số (1–20) | Auth, phân quyền, AI prompt, hạ tầng, Android Keystore/Biometric/DB |
| ⚙️ Scheduling | [SCHEDULING-VA-LUONG.md](SCHEDULING-VA-LUONG.md) | Chữ (A–M) | Scheduler backend, WorkManager, SyncEngine |

---

## 1. Quy tắc bắt buộc

### Chung

- **R1. Đọc trước khi sửa.** Đọc nội dung hiện tại của file để không ghi đè thay đổi của nhánh kia.
- **R2. Migration.**
  - Liệt kê `backend/migrations/` trước khi tạo file mới. Mới nhất hiện nay: `000012`.
  - Đã dùng: `000009_personal_organizer` (`feature/phase-1-3`, chưa merge), `000011_soft_delete` (mục 11), `000012_account_lockout` (mục 1). Giữ chỗ: `000010_user_timezone` (C). Việc khác lấy từ `000013`.
  - Số được phép vắng tạm thời khai trong `reservedVersions` ([migrate_test.go](../backend/internal/infrastructure/db/migrate_test.go)); merge nhánh nào thì bỏ số đó.
  - Mỗi thay đổi một cặp `.up.sql`/`.down.sql`. Không dùng chung file, không sửa file đã phát hành. Trùng số thì API không khởi động.
  - API áp mọi version còn thiếu, nên `000011` merge trước `000010` vẫn chạy, miễn là các file không phụ thuộc nhau.
- **R3. `UserRepository` thuộc nhánh Bảo mật.** Scheduling chỉ dùng `ListActiveUserIDs`; cần method mới (ví dụ cho C) thì phối hợp trước. Đổi interface phải cập nhật mock trong `usecase/auth/auth_test.go` và `infrastructure/router/router_test.go`.
- **R4. Test sau mỗi giai đoạn** (mục 5).

### Backend

- **R5. Logging.** Bảo mật cấu hình `slog.SetDefault` trong `main.go`; `log.Printf` hiện có tự đi qua handler mới, **không cần sửa `scheduler.go`**. Scheduling tự chuyển log của mình khi muốn. Không trộn `slog` và `log.Printf` trong cùng một hàm. Không log email thô, token, nội dung chat hay trí nhớ.
- **R6. Gọi Gemini song song (A).**
  - Tối đa 5 worker (trần 10).
  - Giới hạn worker **không** giới hạn số request mỗi phút: mỗi user tốn 1 lời gọi LLM và nhiều lời gọi embedding. Thêm rate limiter chung cho lời gọi Gemini.
  - Kiểm tra hạn mức thật của API key trước khi chọn con số. `.env.example` ghi free tier chỉ 20 lượt/ngày mỗi model.
  - Gặp `domain.ErrAIRateLimited` thì lùi lại hoặc dừng đợt chạy, không gọi tiếp dồn dập.
  - Job nền không đi qua hạn mức AI theo user của router.
- **R7. Xử lý prompt đặt trong `gemini.go`.** `sanitizeForPrompt()` và giới hạn ngữ cảnh (mục 6, 7) nằm ở tầng này hoặc tầng usecase dùng chung, để request HTTP và job nền đều được áp dụng. Nhờ vậy mục 6, 7 và A không phải chờ nhau.

### Android

- **R8. Constraint đồng bộ.** Không thêm `NetworkType.UNMETERED`: app phải đồng bộ được trên mạng di động. J chỉ thêm `requiresBatteryNotLow`, và chỉ cho đồng bộ định kỳ, để thay đổi người dùng vừa tạo vẫn được gửi khi pin yếu.
- **R9. Biometric (mục 14) đặt ở `MainActivity`,** không đặt ở `Application.onCreate()`. Kích hoạt từ `onStart()` kèm cờ trạng thái khóa; gọi trong `onResume()` dễ làm hộp thoại hiện lại liên tục.
- **R10. SQLCipher (mục 15) là thay đổi phá vỡ,** làm sau E và mục 20. Sau khi tích hợp, kiểm tra mọi nơi mở database: `SyncWorker`, `ReminderWorker`, `DigestWorker`, `NotificationActionReceiver`, widget.
- **R11. `TaskEntity`.** Bảo mật đổi `TaskEntity` thì báo Scheduling để kiểm tra lại `ReminderScheduler`, `TaskEffects` và `SyncEngine`.

---

## 2. Quyền sở hữu file

Nhánh không sở hữu phải báo trước khi sửa. Tiền tố **`APP/`** = `app/app/src/main/java/com/example/todoapplication/`.

| File / thư mục | Sở hữu | Ghi chú cho nhánh còn lại |
|---|---|---|
| `backend/internal/infrastructure/router/middleware.go` | 🔐 | — |
| `backend/internal/infrastructure/router/router.go` | 🔐 | Mục 2, 3, 4, 11, 18 |
| `backend/internal/usecase/auth/` | 🔐 | ⚙️ chỉ đọc |
| `backend/internal/domain/user.go`, `infrastructure/db/user_repository.go` | 🔐 | Xem R3 |
| `backend/internal/domain/memory.go`, `infrastructure/qdrant/` | 🔐 | Mục 11, 18 |
| `backend/internal/infrastructure/gemini/` | 🔐 | ⚙️ báo trước nếu thêm rate limiter (R6) |
| `backend/internal/usecase/aicontext/` | 🔐 | Job nền đi qua `planUC.Generate` nên đã được áp dụng |
| `backend/internal/infrastructure/worker/scheduler.go` | ⚙️ | 🔐 chỉ thêm job xóa tài khoản (mục 11) **sau khi** A, B xong |
| `backend/cmd/api/main.go` | Chung | Mục 3 và B cùng sửa |
| `backend/migrations/` | Chung | Xem R2 |
| `backend/docker-compose.prod.yml` | 🔐 | Mục 19 |
| `APP/data/sync/` (`SyncEngine`, `SyncWorker`, `SyncScheduler`) | ⚙️ | 🔐 báo khi đổi `TaskEntity` hoặc cách khởi tạo database |
| `APP/data/notifications/` | ⚙️ | 🔐 báo khi đổi cách khởi tạo database hoặc ẩn nội dung thông báo (mục 14). **Đã sửa:** `ReminderWorker`, `FocusSession` ẩn tên việc khi khóa bật |
| `APP/data/repository/TaskEffects.kt` | ⚙️ | Xem R11 |
| `APP/data/local/` | 🔐 | Mục 15; xem R10, R11 |
| `APP/data/api/NetworkClient.kt` | Chung | I (429) và mục 4, 16 |
| `APP/security/` (tạo mới) | 🔐 | — |
| `APP/MainActivity.kt` | 🔐 | Xem R9 |
| `APP/TodoApplication.kt` | ⚙️ | Mục F |
| `app/app/src/main/res/xml/` | 🔐 | Mục 16, 20 |

---

## 3. Điểm giao nhau

| Điểm giao | Mục liên quan | Cách xử lý |
|---|---|---|
| Bảng `users` | 1, 11, C | R2, R3 |
| `scheduler.go` | A, B, C, H, 11 | Làm B rồi A trước (đổi cấu trúc lớn), rồi mới thêm job xóa tài khoản |
| Lời gọi Gemini | 6, 7, A | R6, R7 |
| Logging | 3, A, B | R5 |
| `SyncWorker` / `SyncEngine` | E, I, 15 | Làm E và I cùng một lượt; 15 làm sau |
| Database Room | 15, 20, E | R10, R11 |
| Khởi động app | 14, F | R9. F sửa `TodoApplication`, mục 14 sửa `MainActivity`: không trùng file |

---

## 4. Thứ tự thực hiện

Xong một giai đoạn và test đạt mới sang giai đoạn sau. Các việc trong cùng giai đoạn làm song song được, trừ khi cột điều kiện ghi khác.

| Giai đoạn | Mục | Nội dung | Điều kiện |
|---|---|---|---|
| **0. Vá ngay** | 🔐 18 | Phân quyền xóa trí nhớ | ✅ Xong code, chờ deploy |
| | 🔐 19 | Đóng cổng database | ✅ Xong code; đổi mật khẩu DB trên server trước khi deploy |
| **1. Nền tảng** | 🔐 2 | Security Headers | ✅ Xong code |
| | 🔐 6, 7 | Giới hạn và kiểm tra dữ liệu AI | ✅ Xong code |
| | 🔐 20 | Loại database khỏi backup | ✅ Xong code |
| | ⚙️ J | Constraint pin yếu | Theo R8 |
| **2. Scheduling** | ⚙️ F | Digest không bị hủy khi mở app | Tái hiện trước khi sửa |
| | ⚙️ B → A | Chống chạy trùng, rồi worker pool | A theo R6 |
| | ⚙️ I, E | Xử lý 429, backoff và phân loại lỗi | Làm cùng nhau (cùng file) |
| **3. Auth và schema** | 🔐 1 | Khóa tài khoản (`000012`) | ✅ Xong code |
| | ⚙️ C | Timezone theo user (`000010`) | Sau A, B; theo R3 |
| | 🔐 3 | Structured logging | ✅ Xong code (R5) |
| | 🔐 5 → 4 | Chính sách mật khẩu, đổi mật khẩu | ✅ Xong code |
| | 🔐 11 | Xóa tài khoản (`000011`) | ✅ Xong code (job ở file riêng, không sửa `scheduler.go`) |
| | 🔐 12 | Quét lỗ hổng thư viện | ✅ Xong code |
| **4. Android** | 🔐 14 | Biometric | ✅ Xong code (R9) |
| **5. Nặng, dài hạn** | 🔐 15 | SQLCipher | ✅ Xong code (không chờ E; kiểm tra lại khi làm E) |
| | 🔐 8, 9, 16, 17 | Mã hóa DB server, secret, pinning, root | 17 ✅; 8, 9 chờ làm trên server; 16 chưa bật |
| | ⚙️ H, G, M | Retry job, batch push, chẩn đoán | G cần thiết kế API mới |

Không cần làm: ⚙️ **D, K, L** (đã đóng, lý do ghi trong tài liệu Scheduling), 🔐 **13** (token đã mã hóa bằng khóa Keystore). 🔐 **10** chỉ cần kiểm tra trên server.

---

## 5. Checklist trước khi commit

**Lệnh kiểm tra:**

```bash
# Backend (trong backend/)
go build ./... && go test ./...

# Android (trong app/)
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest   # cần emulator: bắt buộc khi đổi Room hoặc SyncEngine
```

**Cả hai nhánh:**
- [ ] Build và test đạt; nếu bỏ qua test nào thì nói rõ.
- [ ] Sửa file không thuộc nhánh mình thì đã báo (mục 2).
- [ ] Migration đúng số, đủ `.up`/`.down` (R2).
- [ ] Cập nhật cột "Hiện trạng" trong hai tài liệu đề xuất và `README`/`BAO-MAT.md` nếu hành vi thay đổi.

**🔐 Bảo mật:**
- [ ] Không có dữ liệu nhạy cảm trong log (R5).
- [ ] Xử lý prompt áp dụng cho cả job nền (R7).
- [ ] Đổi `UserRepository` thì đã cập nhật mock (R3).
- [ ] SQLCipher: đã báo Scheduling và kiểm tra các nơi mở database (R10).

**⚙️ Scheduling:**
- [ ] Số worker ≤ 10, có rate limiter và xử lý hết hạn mức (R6).
- [ ] Không có `UNMETERED` trong constraint (R8).

---

## 6. Lưu ý khi merge `feature/phase-1-3`

Nhánh này rẽ từ `main` và chưa vào `main`. Khi merge với nhánh bảo mật:
- Xung đột văn bản (thử merge ngày 07/12/2026, trước các thay đổi của mục 11, 15, 17): `NetworkCallExt.kt`, `Repositories.kt`, `RegisterScreen.kt`, `SettingsScreen.kt`, `AuthViewModels.kt`, `SettingsViewModel.kt`, `gemini.go`.
- Nhánh đó dùng string resource (Việt/Anh); chữ mới của nhánh bảo mật còn viết cứng tiếng Việt.
- `MainActivity` và `ui/screens/AppLock.kt` có ở cả hai: **giữ bản của nhánh bảo mật** (không dựng nội dung khi khóa, `FLAG_SECURE`, ẩn nội dung ngoài app), và giữ bản sửa crash màn khởi động (`try/catch` quanh `splash.iconView`). Cài đặt lưu cùng khóa `app_lock`, nhưng bên đó dùng DataStore: kiểm tra phần chuyển dữ liệu.
- Widget/tile/Glance mới bên đó phải gọi `AppLock.hidesContent()` trước khi hiện tên việc.
- Database Room bên đó có bảng mới: phải đi qua `AppDatabase.open()` để được mã hóa; chạy lại `DatabaseEncryptionTest` và `MigrationTest`.
- Bảng mới ở server đều `ON DELETE CASCADE` theo `users` nên xóa tài khoản vẫn sạch; bỏ `9` khỏi `reservedVersions`.

