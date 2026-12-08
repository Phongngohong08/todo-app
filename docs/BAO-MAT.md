# Cơ chế Bảo mật (Security Overview)

> Tài liệu mô tả các lớp bảo mật đang được áp dụng trong **TaskFlow AI** (chủ yếu là backend).

---

## 1. Xác thực & Phân quyền (Authentication)

### JWT — Access Token + Refresh Token

Hệ thống sử dụng cặp token theo chuẩn JWT (HS256):

| Thuộc tính | Access Token | Refresh Token |
|---|---|---|
| Mục đích | Xác thực mỗi request API | Lấy access token mới khi hết hạn |
| TTL mặc định | `15 phút` | `720 giờ (30 ngày)` |
| Claim đặc trưng | `sub` (userID), `typ=access`, `exp` | `sub`, `typ=refresh`, `exp`, `ver`, `jti` |
| Có thể thu hồi | Không (hết hạn tự nhiên) | Có (xem bên dưới) |

**Tại sao Access Token ngắn?** Nếu access token bị lộ, kẻ tấn công chỉ dùng được tối đa 15 phút.

### Mật khẩu

- Hash bằng **bcrypt** (`DefaultCost`)
- Chính sách khi đăng ký và đổi mật khẩu: tối thiểu **8 ký tự**, tối đa **72 byte** (giới hạn kỹ thuật của bcrypt — chặn sớm thành lỗi 400 thay vì âm thầm cắt bớt), không lặp một ký tự và không nằm trong danh sách mật khẩu phổ biến. Không ép chữ hoa/số (NIST SP 800-63B). Không áp khi đăng nhập, để tài khoản cũ vẫn vào được.
- **Khóa tài khoản:** sai 5 lần liên tiếp thì từ chối đăng nhập 15 phút, kể cả khi nhập đúng. Sai email, sai mật khẩu và đang bị khóa trả cùng một thông báo `401`. Đánh đổi: người biết email có thể cố tình khóa tài khoản đó.
- **Xóa tài khoản:** `DELETE /api/v1/account` cần mật khẩu; chặn đăng nhập ngay, xóa hẳn dữ liệu (Postgres và Qdrant) sau 30 ngày.
- **Đổi mật khẩu:** `PUT /api/v1/account/password` cần mật khẩu hiện tại, vô hiệu mọi phiên khác (tăng `token_version`) và trả cặp token mới cho thiết bị đang dùng. Sai mật khẩu hiện tại cũng được đếm vào bộ đếm khóa.

### Thu hồi Token (Token Revocation)

| Trường hợp | Cơ chế |
|---|---|
| Đăng xuất thiết bị hiện tại | Thu hồi theo `jti` (UUID ngẫu nhiên gắn vào mỗi refresh token) |
| Đăng xuất tất cả thiết bị | Tăng `token_version` trong DB → toàn bộ refresh token cũ của user đều vô hiệu |

> [!NOTE]
> Access token đang còn hạn vẫn dùng được đến khi hết `ACCESS_TOKEN_TTL`. Đây là đánh đổi có chủ ý giữa bảo mật và hiệu năng (tránh tra cứu DB ở mỗi request).

**File liên quan:** [`internal/usecase/auth/auth.go`](../backend/internal/usecase/auth/auth.go), [`password.go`](../backend/internal/usecase/auth/password.go)

---

## 2. Rate Limiting (Giới hạn tần suất)

Sử dụng thuật toán **Token Bucket** (in-memory, per-process).

### Các ngưỡng hiện tại

| Route | Burst | Tốc độ trung bình | Khóa đếm |
|---|---|---|---|
| `POST /auth/register` | 3 lần | 1 lần/phút | Per **IP** |
| `POST /auth/login` | 5 lần | 5 lần/phút | Per **IP** |
| `POST /auth/refresh` | 10 lần | 30 lần/phút | Per **IP** |
| `POST /auth/logout` | 10 lần | 30 lần/phút | Per **IP** |
| `PUT /account/password`, `DELETE /account` (đếm chung) | 5 lần | 1 lần/phút | Per **UserID** |
| Mọi API đã đăng nhập | 60 request | 5 request/giây | Per **UserID** |
| `POST /ai/chat`, `POST /ai/parse-task` | Theo `AI_RATE_PER_MINUTE` | mặc định 6 lần/phút | Per **UserID** |
| `POST /ai/memories/trigger-extraction` | 2 lần | 1 lần/20 phút | Per **UserID** |

Khi vượt ngưỡng, server trả `HTTP 429 Too Many Requests` kèm header `Retry-After` (giây).

> [!TIP]
> Khóa đếm cho route công khai dùng **IP**, cho route đã đăng nhập dùng **UserID** — để người dùng hợp lệ sau NAT không ảnh hưởng lẫn nhau.

> [!WARNING]
> Rate limiter lưu **in-memory** và reset khi khởi động lại. Nếu scale lên nhiều instance, cần chuyển sang Redis để đếm dùng chung.

**File liên quan:** [`internal/infrastructure/ratelimit/ratelimit.go`](../backend/internal/infrastructure/ratelimit/ratelimit.go), [`internal/infrastructure/router/middleware.go`](../backend/internal/infrastructure/router/middleware.go)

---

## 3. AI Daily Quota (Hạn mức AI theo ngày)

Mỗi user được giới hạn tổng lượt gọi AI trong ngày (reset lúc **0h** theo `APP_TIMEZONE`):

| Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|
| `AI_RATE_PER_MINUTE` | `6` | Tốc độ tối đa (lượt/phút) |
| `AI_DAILY_LIMIT_PER_USER` | `30` | Tổng lượt tối đa trong ngày (`0` = không giới hạn) |

Hạn mức này áp dụng cho: AI Chat, Quick Add (parse-task), Generate Daily Plan, Trigger Memory Extraction.

---

## 4. Input Validation & Body Limit

### Body Size Limit

Mọi request bị giới hạn tối đa **1 MB** — ngăn tấn công gửi body khổng lồ làm cạn bộ nhớ server.

### Validation trên Input

| Nguồn | Ví dụ kiểm tra |
|---|---|
| Struct binding (gin) | `required`, `email`, `max=255`, `max=4096` (refresh token), `max=128` (mật khẩu khi đổi) |
| Query param | Độ dài `q` ≤ 200 ký tự, `category` ≤ 50 ký tự; `status` chỉ nhận `TODO`/`COMPLETED` |
| Body thủ công | Giờ `HH:mm` hợp lệ; weekday codes (`MON`–`SUN`); UUID hợp lệ cho memory ID |
| Mật khẩu | `validatePassword`: độ dài, chặn mật khẩu phổ biến; chặn sớm nếu > 72 byte trước khi đưa vào bcrypt |

---

## 5. CORS & Trusted Proxies

### CORS

- Chỉ bật khi `CORS_ALLOWED_ORIGINS` được cấu hình (mặc định rỗng — Android app không cần CORS)
- Chỉ cho phép header `Authorization, Content-Type` và các method `GET, POST, PUT, DELETE, OPTIONS`
- **Không** bật `Allow-Credentials` (xác thực dùng Bearer token, không phải cookie)

### Trusted Proxies

```
TRUSTED_PROXIES=127.0.0.1,::1,172.16.0.0/12
```

Gin chỉ đọc IP thật từ `X-Forwarded-For` nếu request đến từ proxy trong danh sách trên — ngăn client tự đặt header giả mạo IP để vượt rate limit.

---

## 6. Config Validation khi khởi động

Server **từ chối khởi động** nếu phát hiện cấu hình không an toàn:

| Điều kiện | Lỗi trả về |
|---|---|
| `JWT_SECRET` rỗng | `JWT_SECRET chưa được đặt` |
| `JWT_SECRET` là giá trị mẫu công khai | `JWT_SECRET đang dùng giá trị mẫu công khai` |
| `JWT_SECRET` < 32 ký tự | `JWT_SECRET phải dài tối thiểu 32 ký tự` |
| `ACCESS_TOKEN_TTL >= REFRESH_TOKEN_TTL` | lỗi cấu hình TTL |

> [!IMPORTANT]
> Luôn tạo `JWT_SECRET` mới cho môi trường production:
> ```bash
> openssl rand -hex 32
> ```

**File liên quan:** [`internal/infrastructure/config/config.go`](../backend/internal/infrastructure/config/config.go)

---

## 7. Phân quyền dữ liệu và mạng

- Task, lịch trình, danh mục và trí nhớ AI được truy cập theo `userID` lấy từ access token. Xóa trí nhớ AI lọc theo cả `id` **và** `user_id`; xóa ID không thuộc mình vẫn trả thành công nhưng không xóa gì.
- `docker-compose.prod.yml` chỉ mở cổng Postgres, Qdrant và API trên `127.0.0.1` (API đổi được bằng `API_BIND`), và từ chối chạy nếu thiếu `DB_PASSWORD`.

---

## 8. HTTP Security Headers

Mọi phản hồi có `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Strict-Transport-Security: max-age=31536000; includeSubDomains`, `Referrer-Policy: no-referrer`, `Permissions-Policy: geolocation=(), microphone=(), camera=()`.

---

## 9. Dữ liệu gửi sang AI

| Biện pháp | Chi tiết |
|---|---|
| Giới hạn khối lượng | Tối đa 100 task, 50 trí nhớ, 200 log; cắt độ dài từng trường; tin nhắn chat ≤ 2.000 ký tự |
| Tối thiểu hóa | Chỉ gửi trường mô hình cần, không gửi `user_id` |
| Tách dữ liệu và chỉ dẫn | Dữ liệu người dùng nằm trong khối JSON `<user_data>` ở lượt `user` |
| Kiểm tra đầu ra | Lịch trình và hành động đề xuất được lọc theo danh sách task đã gửi |
| Người dùng quyết định | Hành động AI Coach chỉ áp dụng khi bấm xác nhận |

Các biện pháp này giảm rủi ro prompt injection, không loại bỏ hoàn toàn.

**File liên quan:** [`gemini/prompt.go`](../backend/internal/infrastructure/gemini/prompt.go), [`usecase/aicontext`](../backend/internal/usecase/aicontext/tasks.go)

### Mã hóa lịch sử chat

Chỉ **bản lưu trên điện thoại** được mã hóa. Bản gốc trên server **không** mã hóa.

| Nơi dữ liệu nằm | Bảo vệ |
|---|---|
| Điện thoại | SQLCipher 4.10.0 mã hóa cả file database (không riêng bảng chat), thuật toán mặc định của SQLCipher 4: AES-256-CBC kèm HMAC-SHA512 trên từng trang. Xóa khi đăng xuất |
| Khóa trên điện thoại | 32 byte ngẫu nhiên, sinh riêng mỗi máy, bọc bằng khóa AES-256-GCM trong Android Keystore. Chép file sang máy khác thì không mở được |
| Đường truyền | HTTPS (TLS) từ app đến server và từ server đến Gemini |
| PostgreSQL trên server | Nội dung chat ở dạng đọc được. Mã hóa ổ đĩa chỉ bảo vệ khi ổ đĩa hoặc snapshot bị lấy đi |

**Giới hạn:**

- Không phải mã hóa đầu cuối: server và Google đọc được chat, vì AI cần nội dung để trả lời.
- Khóa Keystore không đòi vân tay mỗi lần dùng. Khóa ứng dụng chỉ chặn ở giao diện; mã chạy được bên trong app (thiết bị root) vẫn giải mã được database.
- Chưa mã hóa cột trên server là quyết định có chủ ý, xem [DE-XUAT-BAO-MAT.md](DE-XUAT-BAO-MAT.md), mục 8.

**File liên quan:** [`DatabaseKeyStore.kt`](../app/app/src/main/java/com/example/todoapplication/data/local/DatabaseKeyStore.kt), [`DatabaseEncryption.kt`](../app/app/src/main/java/com/example/todoapplication/data/local/DatabaseEncryption.kt)

---

## 10. Log và dấu vết sự kiện

- Log là JSON, mỗi sự kiện một dòng (`slog`). `log.Printf` còn lại cũng đi qua handler này.
- Log request chỉ ghi method, mẫu đường dẫn (`/api/v1/tasks/:id`), mã trạng thái, thời gian, IP và `user_id`. Không ghi query string, body hay header.
- Sự kiện bảo mật: `auth.login.success`, `auth.login.failed` (kèm `email_hash`), `auth.account.locked`, `auth.register.success`, `auth.refresh.failed`, `auth.logout`, `auth.password.changed`, `auth.password.change_rejected`.
- Không ghi mật khẩu, token, email thô, nội dung chat hay trí nhớ, phản hồi thô của Gemini.

**File liên quan:** [`router/logging.go`](../backend/internal/infrastructure/router/logging.go), [`cmd/api/main.go`](../backend/cmd/api/main.go)

---

## 11. Thư viện

`govulncheck` chạy trong CI khi `backend/` đổi và mỗi tuần một lần ([workflow](../.github/workflows/govulncheck.yml)); Dependabot theo dõi Go, Gradle và GitHub Actions ([cấu hình](../.github/dependabot.yml)). Chạy tay: `cd backend && govulncheck ./...`.

---

## 12. Dữ liệu trên thiết bị (Android)

- Token lưu trong `EncryptedSharedPreferences` (khóa trong Android Keystore).
- File token và database cục bộ bị loại khỏi Auto Backup và chuyển máy.
- Database cục bộ mã hóa bằng SQLCipher; khóa 256 bit bọc bằng Android Keystore.
- Khóa ứng dụng (tùy chọn): vân tay/khuôn mặt/mã máy khi mở và sau 30 giây ở nền; chặn chụp màn hình; thông báo và widget ẩn tên việc.
- Thiết bị có dấu hiệu root: cảnh báo một lần, không chặn.
- Ghim chứng chỉ: đã chuẩn bị trong `network_security_config.xml`, **chưa bật**.

---

## 13. Sơ đồ các lớp bảo mật

```mermaid
flowchart TD
    Client([Android App / Browser])
    Client --> TProxy["Trusted Proxy check\n(X-Forwarded-For)"]
    TProxy --> CORS["CORS Middleware\n(nếu có origin)"]
    CORS --> BodyLimit["Body Limit\n≤ 1 MB"]
    BodyLimit --> AuthRoute{Route công khai?}

    AuthRoute -- "Có\n/auth/*" --> RLAuth["Rate Limit by IP\nlogin/register/refresh"]
    AuthRoute -- "Không\n/api/v1/*" --> AuthMW["Auth Middleware\nVerify JWT access token"]

    RLAuth --> Handler1["Handler\n(Register / Login / Refresh)"]
    Handler1 --> Bcrypt["bcrypt hash/verify\nMật khẩu"]
    Handler1 --> JWTIssue["Phát JWT\nAccess + Refresh token"]

    AuthMW -- "Token hợp lệ" --> RLUser["Rate Limit by UserID\n5 req/giây, 60 burst"]
    AuthMW -- "Token không hợp lệ" --> Err401["HTTP 401"]

    RLUser --> IsAI{AI endpoint?}
    IsAI -- "Có" --> AIGuard["AI Guard\nRate/phút + Quota/ngày"]
    IsAI -- "Không" --> Handler2["Business Handler"]
    AIGuard -- "Còn quota" --> Handler2
    AIGuard -- "Hết quota" --> Err429["HTTP 429 + Retry-After"]
    Handler2 --> DB[(PostgreSQL)]
```

---

## Tóm tắt nhanh

| Lớp bảo mật | Trạng thái |
|---|---|
| JWT HS256 (access + refresh) | ✅ Có |
| Refresh token revocation (per-device & all-devices) | ✅ Có |
| bcrypt password hashing | ✅ Có |
| Chính sách mật khẩu (8 ký tự, chặn mật khẩu phổ biến) | ✅ Có |
| Khóa tài khoản sau 5 lần đăng nhập sai | ✅ Có |
| Đổi mật khẩu, vô hiệu các phiên khác | ✅ Có |
| Log JSON, không chứa dữ liệu nhạy cảm | ✅ Có |
| Quét lỗ hổng thư viện Go (govulncheck, Dependabot) | ✅ Có |
| Rate limiting (IP & UserID) | ✅ Có |
| AI daily quota per user | ✅ Có |
| Body size limit (1 MB) | ✅ Có |
| Input validation (binding + thủ công) | ✅ Có |
| CORS whitelist | ✅ Có |
| Trusted proxy control | ✅ Có |
| Kiểm tra chủ sở hữu khi xóa trí nhớ AI | ✅ Có |
| Cổng database chỉ mở nội bộ, bắt buộc mật khẩu DB | ✅ Có (cấu hình production) |
| Config validation at startup | ✅ Có |
| HTTP Security Headers | ✅ Có |
| Giới hạn và tách dữ liệu gửi sang AI | ✅ Có |
| Database Android loại khỏi sao lưu | ✅ Có |
| Database Android mã hóa (SQLCipher) | ✅ Có |
| Mã hóa lịch sử chat trong database server | ❌ Chưa có (quyết định có chủ ý) |
| Khóa ứng dụng bằng sinh trắc học | ✅ Có (tùy chọn) |
| Xóa tài khoản và dữ liệu | ✅ Có |
| Cảnh báo thiết bị root | ✅ Có (chỉ cảnh báo) |
| Certificate pinning | ⚠️ Chuẩn bị, chưa bật |
| Rate limiter distributed (Redis) | ⚠️ Chưa có (cần nếu scale nhiều instance) |
| HTTPS / TLS termination | ⚠️ Do reverse proxy (Nginx) đảm nhiệm |
