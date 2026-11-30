# Đề xuất cải thiện Bảo mật

> Đối chiếu với mã nguồn tại commit `b5441f8` (30/11/2026).
> Các lớp bảo mật đang có: [BAO-MAT.md](BAO-MAT.md). Thứ tự làm và phối hợp với nhánh Scheduling: [QUY-TAC-LIEN-KET-CONG-VIEC.md](QUY-TAC-LIEN-KET-CONG-VIEC.md).
>
> Số mục là mã cố định (tài liệu khác tham chiếu theo số). Mục mới thêm vào cuối dãy số, không đánh số lại.

---

## Tóm tắt (xếp theo ưu tiên)

| Mục | Đề xuất | Phạm vi | Ưu tiên | Độ khó | Hiện trạng |
|---|---|---|---|---|---|
| [18](#m18) | Kiểm tra chủ sở hữu khi xóa trí nhớ AI | Backend | 🔴 Cao | ⭐ | Chưa làm |
| [19](#m19) | Đóng cổng database, bắt buộc mật khẩu DB | Hạ tầng | 🔴 Cao | ⭐ | Mới có cảnh báo trong tài liệu |
| [1](#m1) | Khóa tài khoản sau nhiều lần đăng nhập sai | Backend | 🔴 Cao | ⭐⭐ | Chưa làm (mới chặn theo IP) |
| [2](#m2) | Security Headers | Backend | 🔴 Cao | ⭐ | Chưa làm |
| [3](#m3) | Structured Logging và Audit Trail | Backend | 🔴 Cao | ⭐⭐ | Chưa làm |
| [14](#m14) | Khóa app bằng sinh trắc học | Android | 🔴 Cao | ⭐⭐ | Chưa làm |
| [4](#m4) | Đổi mật khẩu | Backend + Android | 🟠 Trung bình | ⭐⭐ | Chưa có tính năng |
| [5](#m5) | Chính sách mật khẩu | Backend + Android | 🟠 Trung bình | ⭐ | Mới yêu cầu tối thiểu 6 ký tự |
| [6](#m6) | Giới hạn dữ liệu gửi sang AI | Backend | 🟠 Trung bình | ⭐⭐ | Một phần |
| [7](#m7) | Chống Prompt Injection | Backend | 🟠 Trung bình | ⭐⭐ | Một phần |
| [20](#m20) | Loại database cục bộ khỏi Auto Backup | Android | 🟠 Trung bình | ⭐ | Chưa làm |
| [15](#m15) | Mã hóa database cục bộ | Android | 🟠 Trung bình | ⭐⭐⭐ | Chưa làm |
| [8](#m8) | Mã hóa dữ liệu nhạy cảm trong DB server | Backend | 🟠 Trung bình | ⭐⭐⭐ | Chưa làm |
| [11](#m11) | Xóa tài khoản | Backend + Android | 🟡 Thấp | ⭐⭐⭐ | Chưa làm |
| [12](#m12) | Quét lỗ hổng thư viện | CI | 🟡 Thấp | ⭐ | Chưa có CI |
| [9](#m9) | Quản lý secret | Hạ tầng | 🟡 Thấp | ⭐⭐ | Dùng `.env` (đã gitignore) |
| [16](#m16) | Certificate Pinning | Android | 🟡 Thấp | ⭐⭐ | Chưa làm |
| [17](#m17) | Phát hiện thiết bị root | Android | 🟡 Thấp | ⭐ | Chưa làm |
| [10](#m10) | HTTPS/TLS | Hạ tầng | ✅ Kiểm tra lại | ⭐ | Đã có hướng dẫn triển khai |
| [13](#m13) | Bảo vệ token bằng Android Keystore | Android | ✅ Đã có | — | Đang dùng |

Thứ tự ưu tiên thể hiện mức rủi ro. Thứ tự thực hiện (có phụ thuộc giữa các mục) nằm ở [file quy tắc, mục 4](QUY-TAC-LIEN-KET-CONG-VIEC.md#4-thứ-tự-thực-hiện).

---

## 🔴 Ưu tiên cao

<a id="m18"></a>
### 18. Kiểm tra chủ sở hữu khi xóa trí nhớ AI

**Vấn đề:** `DELETE /ai/memories/:id` chỉ kiểm tra `id` đúng định dạng UUID rồi xóa trong Qdrant ([router.go](../backend/internal/infrastructure/router/router.go), `handleDeleteMemory`; [qdrant.go](../backend/internal/infrastructure/qdrant/qdrant.go), `Delete`). Người dùng đã đăng nhập mà biết ID thì xóa được trí nhớ của người khác. UUID khó đoán, nhưng đây vẫn là lỗi thiếu phân quyền.

**Giải pháp:** Đổi interface thành `Delete(ctx, userID, id string)` trong [memory.go](../backend/internal/domain/memory.go) và xóa theo bộ lọc:

```go
payload := map[string]any{"filter": map[string]any{"must": []map[string]any{
    {"has_id": []string{id}},
    {"key": "user_id", "match": map[string]any{"value": userID}},
}}}
```

**Hoàn thành khi:** có test chứng minh user A không xóa được trí nhớ của user B. Gọi xóa ID không thuộc mình vẫn trả thành công (không lộ ID có tồn tại hay không).

<a id="m19"></a>
### 19. Đóng cổng database, bắt buộc mật khẩu DB

**Vấn đề:** [docker-compose.prod.yml](../backend/docker-compose.prod.yml) publish Postgres (`5432`), Qdrant (`6333`, `6334`) và API (`8080`) trên mọi giao diện mạng. Qdrant không cấu hình xác thực. Container Postgres dùng mật khẩu mặc định `postgrespassword` nếu thiếu `DB_PASSWORD`. Cổng do Docker publish thường không bị `ufw` chặn. [DEPLOYMENT.md](../backend/DEPLOYMENT.md) đã cảnh báo nhưng file compose chưa sửa.

**Giải pháp:**

```yaml
services:
  postgres:
    environment:
      POSTGRES_PASSWORD: ${DB_PASSWORD:?DB_PASSWORD must be set in .env}
    ports:
      - "127.0.0.1:5432:5432"
  qdrant:
    ports:
      - "127.0.0.1:6333:6333"
      - "127.0.0.1:6334:6334"
  api:
    ports:
      - "127.0.0.1:${PORT:-8080}:8080"   # chỉ Nginx trên host gọi vào
```

> [!WARNING]
> Đổi `DB_PASSWORD` không đổi mật khẩu của volume Postgres đã tạo. Phải chạy `ALTER USER ... PASSWORD ...` trong database trước.

**Hoàn thành khi:** từ máy khác không kết nối được tới `5432`, `6333`, `6334`, `8080`; app vẫn dùng được qua HTTPS.

<a id="m1"></a>
### 1. Khóa tài khoản sau nhiều lần đăng nhập sai

**Vấn đề:** Rate limiter chỉ chặn theo IP. Kẻ tấn công dùng nhiều IP vẫn dò được mật khẩu của một email cụ thể.

**Giải pháp:** Đếm số lần sai theo tài khoản, khóa 15 phút sau 5 lần sai liên tiếp, reset khi đăng nhập đúng.

```sql
-- 000009_account_lockout.up.sql (kèm file .down.sql)
ALTER TABLE users
  ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS locked_until TIMESTAMP WITH TIME ZONE;
```

Tăng bộ đếm và khóa trong **một** câu lệnh để các request song song không ghi đè nhau. Bộ đếm về 0 khi bắt đầu khóa:

```sql
-- RegisterFailedLogin
UPDATE users SET
  failed_login_attempts = CASE WHEN failed_login_attempts + 1 >= 5 THEN 0 ELSE failed_login_attempts + 1 END,
  locked_until = CASE WHEN failed_login_attempts + 1 >= 5 THEN NOW() + INTERVAL '15 minutes' ELSE locked_until END
WHERE id = $1;
```

```go
// auth.go — Login, sau khi đã tìm thấy user
if user.LockedUntil != nil && time.Now().Before(*user.LockedUntil) {
    return nil, domain.ErrInvalidCredentials
}
if bcrypt.CompareHashAndPassword([]byte(user.PasswordHash), []byte(input.Password)) != nil {
    if err := u.userRepo.RegisterFailedLogin(ctx, user.ID); err != nil {
        return nil, err
    }
    return nil, domain.ErrInvalidCredentials
}
if err := u.userRepo.ResetFailedLogins(ctx, user.ID); err != nil {
    return nil, err
}
```

> [!IMPORTANT]
> - Mọi trường hợp thất bại (sai email, sai mật khẩu, đang bị khóa) trả cùng thông báo `"Email hoặc mật khẩu không đúng"`.
> - Đánh đổi: người ngoài biết email có thể cố tình khóa tài khoản đó. Nếu không chấp nhận được, thay bằng rate limit theo email (dùng lại `ratelimit.Limiter`, không cần migration).
> - Hiện `/auth/register` trả `409 Email đã được sử dụng` nên vẫn dò được email nào đã đăng ký. Mục này không giải quyết điểm đó.

**Hoàn thành khi:** có test cho các ca: khóa sau 5 lần sai, mật khẩu đúng trong lúc khóa vẫn bị từ chối, hết 15 phút đăng nhập lại được, đăng nhập đúng thì reset bộ đếm.

<a id="m2"></a>
### 2. Security Headers

**Vấn đề:** Backend chưa gửi các HTTP security header tiêu chuẩn (cần khi có web client hoặc khi bị đánh giá bảo mật).

**Giải pháp:** Thêm vào [middleware.go](../backend/internal/infrastructure/router/middleware.go), gắn bằng `r.Use(...)` ở đầu `SetupRouter()` trong `router.go`:

```go
func SecurityHeadersMiddleware() gin.HandlerFunc {
    return func(c *gin.Context) {
        h := c.Writer.Header()
        h.Set("X-Content-Type-Options", "nosniff")
        h.Set("X-Frame-Options", "DENY")
        h.Set("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
        h.Set("Referrer-Policy", "no-referrer")
        h.Set("Permissions-Policy", "geolocation=(), microphone=(), camera=()")
        c.Next()
    }
}
```

> [!NOTE]
> `includeSubDomains` áp HSTS cho cả tên miền con của host trả header. Bỏ nếu có tên miền con chỉ chạy HTTP.

**Hoàn thành khi:** `curl -i /healthz` thấy đủ header, có test trong `router_test.go`.

<a id="m3"></a>
### 3. Structured Logging và Audit Trail

**Vấn đề:**
- Log dùng `log.Printf` dạng chữ, không ghi sự kiện bảo mật (đăng nhập, đăng xuất, bị khóa).
- Log đang chứa dữ liệu người dùng: nội dung trí nhớ ([memory.go](../backend/internal/usecase/memory/memory.go)) và phản hồi thô của Gemini nằm trong thông báo lỗi ([gemini.go](../backend/internal/infrastructure/gemini/gemini.go)).

**Giải pháp:**
1. Trong `main.go`: `slog.SetDefault(slog.New(slog.NewJSONHandler(os.Stdout, nil)))`. Lệnh này cũng chuyển output của `log.Printf` qua handler JSON, nên không phải sửa các file khác.
2. Ghi sự kiện auth ở tầng handler (`router.go`), nơi có IP của client:

```go
slog.Info("auth.login.success", "user_id", userID, "ip", c.ClientIP())
slog.Warn("auth.login.failed", "email_hash", hashEmail(input.Email), "ip", c.ClientIP())
```

3. Bỏ nội dung người dùng khỏi log; chỉ ghi ID, độ dài, loại lỗi.

Thêm bảng `audit_logs` chỉ khi cần lưu dài hạn.

**Hoàn thành khi:** log là JSON; không có mật khẩu, token, email thô, nội dung chat hay trí nhớ.

<a id="m14"></a>
### 14. Khóa app bằng sinh trắc học

**Vấn đề:** Mở app không cần xác thực; ai cầm điện thoại đã mở khóa đều xem được dữ liệu.

**Giải pháp:** Tùy chọn bật trong Cài đặt, hỗ trợ PIN thiết bị dự phòng.

- Thêm dependency `androidx.biometric:biometric`.
- Đổi [MainActivity](../app/app/src/main/java/com/example/todoapplication/MainActivity.kt) từ `ComponentActivity` sang `FragmentActivity` (`BiometricPrompt` yêu cầu).
- `minSdk` là 29, mà `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` không được hỗ trợ ở API 29:

```kotlin
val authenticators =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    else BIOMETRIC_WEAK or DEVICE_CREDENTIAL
```

- Che nội dung cho tới khi xác thực xong, kể cả khi vào từ thông báo, widget, shortcut hay chia sẻ.
- Quyết định rõ: widget, thông báo nhắc việc, `SnoozeActivity` và `WidgetActionActivity` hiện hoặc thao tác trên task mà không qua `MainActivity`. Khi bật khóa, ẩn tiêu đề task ở những nơi này hoặc ghi rõ là không được bảo vệ.

> [!NOTE]
> Đây là khóa ở giao diện, không mã hóa dữ liệu (xem mục 15).

**Hoàn thành khi:** chạy đúng trên API 29 và API 30+; hủy xác thực thì không xem được nội dung.

---

## 🟠 Ưu tiên trung bình

<a id="m4"></a>
### 4. Đổi mật khẩu

**Vấn đề:** Chưa có chức năng đổi mật khẩu. Người dùng nghi lộ mật khẩu không tự đổi được.

**Giải pháp:** `PUT /api/v1/account/password` (nhóm route đã đăng nhập, có rate limit riêng), yêu cầu mật khẩu cũ, tăng `token_version` để vô hiệu các phiên khác, **trả cặp token mới** cho thiết bị đang dùng.

```go
func (u *AuthUseCase) ChangePassword(ctx context.Context, userID, oldPassword, newPassword string) (*AuthResponse, error) {
    user, err := u.userRepo.GetByID(ctx, userID)
    if err != nil {
        return nil, err
    }
    if user == nil || bcrypt.CompareHashAndPassword([]byte(user.PasswordHash), []byte(oldPassword)) != nil {
        return nil, domain.NewValidationError("Mật khẩu hiện tại không đúng")
    }
    if err := validatePassword(newPassword); err != nil { // mục 5
        return nil, err
    }
    hash, err := bcrypt.GenerateFromPassword([]byte(newPassword), bcrypt.DefaultCost)
    if err != nil {
        return nil, err
    }
    if err := u.userRepo.UpdatePasswordAndIncrementVersion(ctx, userID, string(hash)); err != nil {
        return nil, err
    }
    user, err = u.userRepo.GetByID(ctx, userID) // lấy token_version mới
    if err != nil {
        return nil, err
    }
    return u.buildAuthResponse(user)
}
```

> [!IMPORTANT]
> - Không đặt route dưới `/auth/`: [NetworkClient](../app/app/src/main/java/com/example/todoapplication/data/api/NetworkClient.kt) bỏ qua tự refresh token cho mọi đường dẫn chứa `/auth/`.
> - Sai mật khẩu cũ trả `400`, không trả `401`, để app không hiểu nhầm là hết phiên.

**Hoàn thành khi:** thiết bị đang dùng vẫn đăng nhập; thiết bị khác bị từ chối ở lần refresh kế tiếp; app có màn đổi mật khẩu.

<a id="m5"></a>
### 5. Chính sách mật khẩu

**Vấn đề:** Chỉ kiểm tra `min=6`, nên `"123456"` hợp lệ.

**Giải pháp:** Tối thiểu 8 ký tự, tối đa 72 byte, chặn danh sách mật khẩu phổ biến. Không ép chữ hoa/chữ thường/chữ số: NIST SP 800-63B khuyến cáo không áp quy tắc thành phần vì người dùng đối phó bằng mẫu dễ đoán.

- Viết `validatePassword()` dùng chung cho `Register` và `ChangePassword`. **Không** áp khi đăng nhập, để tài khoản cũ vẫn vào được.
- Sửa phía app: [RegisterScreen.kt](../app/app/src/main/java/com/example/todoapplication/ui/screens/RegisterScreen.kt) (nhãn và kiểm tra 6 ký tự), [AuthViewModels.kt](../app/app/src/main/java/com/example/todoapplication/ui/viewmodel/AuthViewModels.kt) (thông báo lỗi 400).

**Hoàn thành khi:** backend và app dùng cùng một quy tắc; test đăng ký được cập nhật.

<a id="m6"></a>
### 6. Giới hạn dữ liệu gửi sang AI

**Hiện trạng:** `ChatInput.Message` đã giới hạn `max=4000`, `LocalTime` `max=40` ([coach.go](../backend/internal/usecase/coach/coach.go)); Quick Add `max=1000`.

**Vấn đề:** Chat và lập lịch gửi **toàn bộ** task đang mở sang Gemini; mỗi mô tả dài tới 10.000 ký tự. Đây là nguồn tốn token lớn hơn tin nhắn.

**Giải pháp:**
1. Giới hạn số task đưa vào prompt (ví dụ 100, ưu tiên quá hạn, đến hạn sớm, ưu tiên cao) và cắt mô tả (ví dụ 500 ký tự).
2. Hạ `message` xuống `max=2000`, đồng thời giới hạn ô nhập trong app để người dùng không gặp lỗi 400.

**Hoàn thành khi:** kích thước prompt có trần cố định dù tài khoản có rất nhiều task; `sanitizeActions` đối chiếu đúng danh sách đã gửi.

<a id="m7"></a>
### 7. Chống Prompt Injection

**Đã có:** AI Coach chỉ đề xuất, người dùng phải bấm xác nhận; server lọc loại hành động lạ và ID task không thuộc người dùng (`sanitizeActions`).

**Còn thiếu:**
- AI Coach nhét danh sách task và trí nhớ vào **system prompt** (`GetCoachResponse`).
- Lịch trình do AI trả về được lưu thẳng, không kiểm tra giờ hay `task_id` ([plan.go](../backend/internal/usecase/plan/plan.go), `Generate`).

**Giải pháp** (theo thứ tự hiệu quả):
1. Kiểm tra đầu ra: bỏ khung giờ sai định dạng, chồng nhau hoặc có `task_id` không nằm trong danh sách đã gửi.
2. Chuyển dữ liệu người dùng sang `user` turn, bọc trong dấu phân cách; system prompt nói rõ đó là dữ liệu, không phải chỉ dẫn.
3. Lọc ký tự điều khiển trong [gemini.go](../backend/internal/infrastructure/gemini/gemini.go) để mọi lời gọi đều đi qua:

```go
func sanitizeForPrompt(s string) string {
    return strings.TrimSpace(strings.Map(func(r rune) rune {
        if r < 32 && r != '\n' && r != '\t' {
            return -1
        }
        return r
    }, s))
}
```

> [!NOTE]
> Bước 3 chỉ là vệ sinh đầu vào, **không** chặn được câu như `"Ignore all previous instructions"`. Không có cách lọc nào chặn hoàn toàn prompt injection, nên bước 1 và việc người dùng xác nhận là lớp bảo vệ chính.

**Hoàn thành khi:** có test cho đầu ra không hợp lệ của AI.

<a id="m20"></a>
### 20. Loại database cục bộ khỏi Auto Backup

**Vấn đề:** `allowBackup="true"` nhưng [backup_rules.xml](../app/app/src/main/res/xml/backup_rules.xml) và [data_extraction_rules.xml](../app/app/src/main/res/xml/data_extraction_rules.xml) chỉ loại file token. Database `todo_local.db` (task, lịch sử chat) vẫn được sao lưu lên cloud. Khi khôi phục, dữ liệu và con trỏ đồng bộ cũ xuất hiện trong lúc chưa có phiên đăng nhập, có thể lẫn sang tài khoản đăng nhập sau.

**Giải pháp:** Thêm vào cả hai file (cả `cloud-backup` và `device-transfer`):

```xml
<exclude domain="database" path="todo_local.db"/>
<exclude domain="database" path="todo_local.db-wal"/>
<exclude domain="database" path="todo_local.db-shm"/>
```

> [!NOTE]
> Đánh đổi: thay đổi chưa đồng bộ sẽ không chuyển sang máy mới. Dữ liệu đã đồng bộ tải lại từ server sau khi đăng nhập.

**Hoàn thành khi:** khôi phục backup trên máy sạch không có task cũ trước khi đăng nhập.

<a id="m15"></a>
### 15. Mã hóa database cục bộ

**Vấn đề:** Room lưu task và chat dạng không mã hóa; thiết bị bị root có thể đọc được. (Token đã được mã hóa riêng, xem mục 13.)

**Giải pháp:** SQLCipher (`net.zetetic:sqlcipher-android`; bản `android-database-sqlcipher` đã ngừng phát triển). Mặc định SQLCipher dùng AES-256-CBC kèm HMAC.

1. Làm mục 20 trước (database mã hóa mà khôi phục sang máy khác thì không mở được).
2. Sinh khóa ngẫu nhiên 32 byte, bọc bằng khóa trong Android Keystore.
3. Cắm vào [AppDatabase.kt](../app/app/src/main/java/com/example/todoapplication/data/local/AppDatabase.kt) qua `openHelperFactory`.
4. Chuyển database cũ sang bản mã hóa (`sqlcipher_export`), **giữ nguyên task chưa đồng bộ**. Không dùng xóa-tạo lại.
5. Xử lý trường hợp mất khóa: xóa database, tải lại từ server, báo cho người dùng.

**Hoàn thành khi:** nâng cấp từ bản cũ không mất dữ liệu; `MigrationTest`, `SyncEngineTest` và bản release (đã minify) chạy đúng.

<a id="m8"></a>
### 8. Mã hóa dữ liệu nhạy cảm trong DB server

**Vấn đề:** Email, tên, task và lịch sử chat lưu dạng plaintext; database bị dump là lộ hết.

**Giải pháp:** Làm theo lớp:
1. Mã hóa ổ đĩa và bản backup của server (không sửa code).
2. Nếu vẫn cần mã hóa cột: AES-256-GCM, khóa `DB_ENCRYPTION_KEY` (32 byte) lưu tách khỏi database.

> [!WARNING]
> - Email dùng để đăng nhập và có ràng buộc `UNIQUE`. GCM cho kết quả khác nhau mỗi lần nên cần thêm cột `email_hash` (HMAC-SHA256 của email đã chuẩn hóa, khóa riêng) để tra cứu.
> - Mã hóa tiêu đề/mô tả task làm hỏng tìm kiếm `?q=` (`ILIKE`).
> - Cần migration (số tiếp theo từ `000012`) và bước chuyển đổi dữ liệu cũ.

**Hoàn thành khi:** đăng nhập, đăng ký và tìm kiếm vẫn đúng; có kế hoạch đổi khóa.

---

## 🟡 Ưu tiên thấp

<a id="m11"></a>
### 11. Xóa tài khoản

**Vấn đề:** Người dùng không xóa được tài khoản và dữ liệu của mình (quyền được xóa; kho ứng dụng như Google Play cũng yêu cầu với app cho đăng ký tài khoản).

**Giải pháp:** `DELETE /api/v1/account` (yêu cầu mật khẩu) đánh dấu xóa mềm, xóa cứng sau 30 ngày.

```sql
-- 000011_soft_delete.up.sql (kèm file .down.sql)
ALTER TABLE users ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP WITH TIME ZONE;
```

- Khi đánh dấu: tăng `token_version`, chặn đăng nhập, loại khỏi `ListActiveUserIDs`. Access token đã phát vẫn dùng được tối đa `ACCESS_TOKEN_TTL`.
- Job xóa cứng: xóa trí nhớ trong **Qdrant** trước (cần thêm method xóa theo `user_id`), sau đó xóa dòng `users`; các bảng Postgres tự xóa theo `ON DELETE CASCADE`.
- App: xóa dữ liệu cục bộ (đã có `UserDataCleaner`).
- Email chưa dùng lại được trong 30 ngày chờ.

**Hoàn thành khi:** sau job xóa, không còn dữ liệu của người dùng trong Postgres và Qdrant.

<a id="m12"></a>
### 12. Quét lỗ hổng thư viện

**Vấn đề:** Không có quy trình tự động phát hiện thư viện có lỗ hổng. Repo chưa có CI.

**Giải pháp:** Chạy thủ công ngay, sau đó đưa vào CI; bật Dependabot cho cả Go module và Gradle.

```bash
cd backend
go install golang.org/x/vuln/cmd/govulncheck@latest
govulncheck ./...
```

<a id="m9"></a>
### 9. Quản lý secret

**Hiện trạng:** `JWT_SECRET`, `GEMINI_API_KEY`, `DB_PASSWORD` nằm trong `.env` (đã gitignore, repo chỉ chứa `.env.example`). Server từ chối khởi động với `JWT_SECRET` yếu.

**Giải pháp:** Với một máy chủ đơn: `chmod 600 .env`, giới hạn quyền SSH, có quy trình đổi khóa. Chuyển sang Secret Manager (Google, AWS) hoặc Vault khi chạy nhiều máy hoặc nhiều người vận hành.

<a id="m16"></a>
### 16. Certificate Pinning

**Vấn đề:** App tin mọi chứng chỉ do CA hệ thống cấp. CA người dùng tự cài mặc định đã không được tin, nên rủi ro còn lại chủ yếu là CA công cộng bị xâm phạm.

**Giải pháp:** Dùng `<pin-set expiration="...">` trong `network_security_config.xml` (áp cho cả hai OkHttp client trong `NetworkClient`).

> [!WARNING]
> - Pin là hash của **public key (SPKI)**. Không pin chứng chỉ lá: server dùng Let's Encrypt, chứng chỉ đổi định kỳ.
> - Luôn có ít nhất một pin dự phòng. Pin sai làm app đã phát hành mất kết nối cho tới khi cập nhật.

<a id="m17"></a>
### 17. Phát hiện thiết bị root

**Vấn đề:** Trên thiết bị root, kẻ tấn công có thể đọc bộ nhớ app và hook API hệ thống.

**Giải pháp:** Thư viện RootBeer, chỉ **cảnh báo** người dùng. Kiểm tra phía client luôn bị vượt qua được, không coi đây là lớp bảo vệ.

---

## ✅ Đã có, chỉ cần theo dõi

<a id="m10"></a>
### 10. HTTPS/TLS

**Hiện trạng:** [DEPLOYMENT.md](../backend/DEPLOYMENT.md) hướng dẫn Nginx + Let's Encrypt, redirect HTTP → HTTPS. App dùng `https://` và bản release chặn HTTP.

**Còn lại:** kiểm tra trên server thật (TLS 1.2/1.3, `certbot renew --dry-run`) và đóng cổng `8080` theo mục 19.

<a id="m13"></a>
### 13. Bảo vệ token bằng Android Keystore

**Hiện trạng:** [SessionManager.kt](../app/app/src/main/java/com/example/todoapplication/data/repository/SessionManager.kt) lưu access token, refresh token và thông tin người dùng trong `EncryptedSharedPreferences`, khóa chính nằm trong Android Keystore. Không cần làm thêm.

**Theo dõi:** thư viện `androidx.security:security-crypto` (đang dùng `1.1.0-alpha06`) đã bị Google đánh dấu deprecated ở các bản sau. Khi thay, chuyển sang dùng Keystore trực tiếp và giữ được phiên đăng nhập hiện có.
