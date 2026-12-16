# Tổng hợp phần Bảo mật của TaskFlow AI

Tài liệu để **nắm lại những gì đã làm** trên nhánh `feature/bao-mat`: mỗi phần bảo vệ cái gì, hoạt động ra sao, luồng chạy từng bước, nằm ở file nào, và còn thiếu gì.

Cập nhật theo trạng thái ngày 13/12/2026. Ba tài liệu chính thức trong repo (đều đang được git theo dõi) là: [BAO-MAT.md](BAO-MAT.md) (các lớp đang có), [DE-XUAT-BAO-MAT.md](DE-XUAT-BAO-MAT.md) (từng mục, đánh số cố định), [QUY-TAC-LIEN-KET-CONG-VIEC.md](QUY-TAC-LIEN-KET-CONG-VIEC.md) (phối hợp với nhánh Scheduling). Tài liệu này là bản đọc để hiểu; khi hai bên lệch nhau thì tin vào code và ba tài liệu kia.

**Số `[mục N]`** trong tài liệu này là số mục trong DE-XUAT-BAO-MAT.md.

### Bối cảnh: chạy local

Tài liệu này viết cho cách dùng **chạy trên máy tính của bạn**: Docker chạy PostgreSQL, Qdrant và API (`docker-compose.prod.yml`), app chạy trên máy ảo hoặc điện thoại nối vào qua HTTP trong mạng nội bộ (xem [HUONG-DAN-CHAY-LOCAL.md](HUONG-DAN-CHAY-LOCAL.md)). Hệ quả với phần bảo mật:

| Phần | Khi chạy local |
|---|---|
| Mã trong app và API (đăng nhập, token, khóa tài khoản, xóa tài khoản, khóa ứng dụng, mã hóa database...) | **Hoạt động y như khi deploy**, kiểm thử được đầy đủ |
| Nginx, HTTPS, Let's Encrypt, EC2, ghim chứng chỉ | **Không dùng**. Giữ lại làm hướng dẫn cho lúc deploy thật (ghi ở các mục "Để dành khi deploy") |
| Đường truyền | **HTTP không mã hóa** (chỉ bản debug được phép, chỉ tới địa chỉ nội bộ). Xem mục 1 |
| Ai truy cập được | Chỉ máy bạn, trừ khi bạn mở `API_BIND=0.0.0.0` cho điện thoại cùng Wi-Fi |

---

## Mục lục

1. [Bức tranh tổng thể](#1-bức-tranh-tổng-thể)
2. [Backend](#2-backend)
3. [Android](#3-android)
4. [Dữ liệu nằm ở đâu và được bảo vệ thế nào](#4-dữ-liệu-nằm-ở-đâu-và-được-bảo-vệ-thế-nào)
5. [Việc chưa làm, giới hạn và quyết định](#5-việc-chưa-làm-giới-hạn-và-quyết-định)
6. [Kiểm thử](#6-kiểm-thử)
7. [Bản đồ file](#7-bản-đồ-file)
8. [Thuật ngữ](#8-thuật-ngữ)

---

## 1. Bức tranh tổng thể

### Các thành phần

**Khi chạy local (cách bạn đang dùng):**

```
 Máy ảo / điện thoại                  Máy tính của bạn (Docker)                      Bên ngoài
┌────────────────────────┐          ┌────────────────────────────────────┐
│ App TaskFlow (debug)   │   HTTP   │ prod-api (Gin) :8080               │  HTTPS   ┌────────────┐
│  • Room + SQLCipher    │ ───────> │      │                             │ ───────> │ Gemini API │
│  • Token (Keystore)    │ 10.0.2.2 │      ├──> prod-postgres :5432      │          │ (Google)   │
│  • Khóa ứng dụng       │ hoặc IP  │      └──> prod-qdrant   :6333      │          └────────────┘
└────────────────────────┘   LAN    └────────────────────────────────────┘
```

- Ba container chỉ nghe ở `127.0.0.1` của máy tính, nên chỉ máy bạn truy cập được. Máy ảo Android thấy máy tính qua địa chỉ đặc biệt `10.0.2.2`.
- Điện thoại thật phải gọi qua IP trong mạng Wi-Fi, nên cần đặt `API_BIND=0.0.0.0`. Khi đó **API (không phải database) mở cho cả mạng Wi-Fi đó**.
- Chỉ đoạn từ máy tính ra Gemini là HTTPS.

**Khi deploy thật (để dành):** thêm Nginx làm cửa duy nhất ra Internet (cổng 80/443) với HTTPS; API, PostgreSQL và Qdrant vẫn chỉ nghe ở `127.0.0.1`. Hướng dẫn ở [DEPLOYMENT.md](../backend/DEPLOYMENT.md).

### Mô hình đe dọa: ai làm gì, lớp nào chặn

| Tình huống | Lớp chặn | Mục |
|---|---|---|
| Kẻ dò mật khẩu hàng loạt | Rate limit theo IP, khóa tài khoản sau 5 lần sai, chặn mật khẩu yếu | 1, 5 |
| Token bị lộ hoặc thiết bị bị mất | Access token sống 15 phút; thu hồi refresh token; đổi mật khẩu đẩy mọi thiết bị khác ra | 4 |
| Người dùng này đọc dữ liệu người dùng khác | Mọi truy vấn lọc theo `userID` lấy từ token; sửa lỗi xóa trí nhớ không kiểm tra chủ sở hữu | 18 |
| Lộ cổng database ra Internet | Mọi cổng chỉ nghe ở `127.0.0.1`; bắt buộc đặt `DB_PASSWORD` | 19 |
| Nghe lén trên đường truyền | Khi deploy: HTTPS, bản release chặn HTTP. **Khi chạy local: không có**, xem ghi chú bên dưới bảng | 10 |
| Mất điện thoại, ai đó chép file database | SQLCipher mã hóa database; khóa nằm trong Keystore | 15 |
| Người cầm máy đang mở khóa màn hình xem app | Khóa ứng dụng bằng vân tay/khuôn mặt/mã máy; chặn chụp màn hình | 14 |
| Dữ liệu bị đưa vào bản sao lưu đám mây | Loại database, khóa và token khỏi Auto Backup | 20 |
| Nội dung độc hại ép AI làm sai chỉ dẫn | Tách dữ liệu khỏi chỉ dẫn, lọc đầu ra, người dùng xác nhận hành động | 7 |
| Thư viện có lỗ hổng đã biết | govulncheck, Dependabot, đã nâng thư viện Go | 12 |
| Muốn xóa hết dấu vết của mình | Xóa tài khoản, xóa hẳn sau 30 ngày | 11 |
| Điều tra sự cố | Log JSON có sự kiện bảo mật, không ghi nội dung riêng tư | 3 |

**Ghi chú về đường truyền khi chạy local:**
- Bản **debug** được phép gọi HTTP, nhưng chỉ tới các địa chỉ liệt kê trong [network_security_config.xml](../app/app/src/debug/res/xml/network_security_config.xml) (bản debug): `10.0.2.2`, `10.0.3.2`, `localhost`, `127.0.0.1` và một IP LAN cố định `192.168.0.102`. Điện thoại thật dùng IP LAN khác thì phải thêm IP đó vào file này.
- **Máy ảo → máy tính** (`10.0.2.2`) nằm gọn trong máy bạn nên rủi ro thấp.
- **Điện thoại thật → máy tính qua Wi-Fi** gửi mật khẩu và token ở dạng thường: người cùng mạng Wi-Fi có thể đọc được. Chỉ dùng mạng nhà tin cậy, và đừng đăng nhập bằng mật khẩu thật.
- Bản **release** cấm HTTP nên **không gọi được backend local** (nó chỉ làm việc với backend có HTTPS). Muốn thử đăng nhập và đồng bộ ở local thì dùng bản debug.

---

## 2. Backend

### 2.1 Đăng nhập, token và thu hồi (nền tảng)

**Hai loại token (JWT, ký HS256 bằng `JWT_SECRET`):**

| | Access token | Refresh token |
|---|---|---|
| Dùng để | Gắn vào mỗi request API | Xin cặp token mới khi access hết hạn |
| Sống | 15 phút (`ACCESS_TOKEN_TTL`) | 30 ngày (`REFRESH_TOKEN_TTL`) |
| Claim | `sub` (userID), `typ=access`, `exp` | `sub`, `typ=refresh`, `exp`, `ver`, `jti` |
| Thu hồi được | Không (chờ hết hạn) | Có |

`ver` là `token_version` của user lúc phát. `jti` là mã ngẫu nhiên riêng của từng refresh token.

**Luồng đăng nhập** ([auth.go](../backend/internal/usecase/auth/auth.go), hàm `Login`):

```
App ── POST /auth/login {email, password} ──> Router
  1. Giới hạn theo IP: tối đa 5 lần/phút
  2. Tìm user theo email
       không có, hoặc đã đánh dấu xóa ──> 401 "Email hoặc mật khẩu không đúng"
  3. Đang bị khóa (locked_until chưa tới)
       ──> 401 cùng thông báo (kể cả khi mật khẩu đúng)
  4. bcrypt so mật khẩu
       sai  ──> đếm một lần sai (2.3) ──> 401 cùng thông báo
       đúng ──> xóa bộ đếm sai/khóa, phát cặp token, trả về app
```

Cả ba trường hợp thất bại trả **cùng một thông báo** để kẻ tấn công không biết email có tồn tại hay đang bị khóa.

**Luồng mỗi request đã đăng nhập:**

```
App ── Authorization: Bearer <access> ──> AuthMiddleware
  • kiểm chữ ký, hạn dùng, typ == access
  • lấy userID từ claim `sub`, đưa vào context
  • giới hạn theo userID: 60 request dồn, rồi 5 request/giây
  • handler chỉ truy vấn dữ liệu của userID đó
```

**Luồng làm mới token** (`Refresh`, hàm `userFromRefreshToken`): server chấp nhận refresh token khi **tất cả** đều đúng:

1. chữ ký và hạn hợp lệ, `typ == refresh`;
2. user tồn tại và chưa bị đánh dấu xóa;
3. `ver` bằng `token_version` hiện tại của user;
4. `jti` chưa nằm trong danh sách đã thu hồi.

Thành công thì phát cặp token mới (hạn trượt thêm 30 ngày).

**Hai kiểu thu hồi:**

| Hành động | Cách làm | Hiệu lực |
|---|---|---|
| Đăng xuất thiết bị này | Ghi `jti` vào danh sách thu hồi | Chỉ refresh token này chết |
| Đăng xuất mọi thiết bị, đổi mật khẩu, xóa tài khoản | Tăng `token_version` | Mọi refresh token cũ chết (vì `ver` không còn khớp) |

**Giới hạn cần nhớ** (cố ý):
- Access token **không tra database** nên đang còn hạn là còn dùng được, kể cả sau khi đăng xuất, đổi mật khẩu hay xóa tài khoản. Tối đa 15 phút.
- Refresh **không xoay vòng**: dùng refresh token để xin cặp mới thì token cũ vẫn còn hiệu lực tới khi hết hạn hoặc bị thu hồi. Chưa có cơ chế phát hiện token bị dùng lại.

---

### 2.2 Mật khẩu và chính sách mật khẩu [mục 5]

- **Lưu bằng bcrypt** (`DefaultCost`): băm một chiều, có muối; database lộ cũng không đọc ngược ra mật khẩu.
- **Chính sách** ([password.go](../backend/internal/usecase/auth/password.go), `validatePassword`), áp khi **đăng ký** và **đổi mật khẩu**:
  - tối thiểu 8 ký tự;
  - tối đa 72 byte (bcrypt chỉ dùng 72 byte đầu; chặn sớm để không âm thầm cắt bớt);
  - không phải một ký tự lặp lại (`aaaaaaaa`);
  - không nằm trong danh sách 94 mật khẩu phổ biến (không phân biệt hoa/thường, có vài mật khẩu tiếng Việt).
- **Không ép** chữ hoa, chữ thường, chữ số, vì người dùng đối phó bằng mẫu dễ đoán (khuyến nghị NIST SP 800-63B).
- **Không áp khi đăng nhập**, để tài khoản cũ có mật khẩu yếu vẫn vào được.
- Phía app kiểm độ dài ngay trên máy ([PasswordPolicy.kt](../app/app/src/main/java/com/example/todoapplication/domain/PasswordPolicy.kt)); lỗi khác hiện thông báo server trả về.

---

### 2.3 Khóa tài khoản sau nhiều lần đăng nhập sai [mục 1]

**Quy tắc:** sai 5 lần liên tiếp thì từ chối đăng nhập **15 phút**. Đăng nhập đúng thì bộ đếm về 0.

**Điểm kỹ thuật quan trọng:** tăng bộ đếm và quyết định khóa nằm trong **một câu lệnh SQL** (`RegisterFailedLogin` trong [user_repository.go](../backend/internal/infrastructure/db/user_repository.go)):

```sql
UPDATE users SET
  failed_login_attempts = CASE WHEN failed_login_attempts + 1 >= 5 THEN 0 ELSE failed_login_attempts + 1 END,
  locked_until          = CASE WHEN failed_login_attempts + 1 >= 5 THEN NOW() + 15 phút ELSE locked_until END
WHERE id = $1
RETURNING failed_login_attempts = 0     -- true nghĩa là vừa bị khóa
```

Vì chỉ một câu lệnh nên nhiều request sai gửi song song **không ghi đè nhau** và không né được ngưỡng.

**Dữ liệu:** hai cột `failed_login_attempts`, `locked_until` (migration `000012_account_lockout`). Khi khóa, log ghi sự kiện `auth.account.locked`.

**Tự thử ở local:** gửi 5 lần đăng nhập sai cho một tài khoản mẫu, **chờ khoảng 12 giây** (bộ giới hạn theo IP, nếu không bạn nhận `429` thay vì kết quả cần xem), rồi đăng nhập bằng mật khẩu đúng: vẫn bị `401` vì đang khóa 15 phút. Muốn mở khóa ngay để thử tiếp:
```bash
docker exec prod-postgres psql -U postgres -d todo_db -c "UPDATE users SET failed_login_attempts = 0, locked_until = NULL WHERE email = 'an@example.test'"
```

**Đánh đổi (đã quyết định tạm giữ để phục vụ kiểm thử):** ai biết email của bạn đều có thể cố tình làm tài khoản bạn bị khóa, và lặp lại ngay khi hết khóa. Giới hạn theo IP (5 lần/phút) chỉ làm chậm. Phương án thay thế: giới hạn tần suất theo email, không cần migration. Cần xem lại trước khi mở cho người dùng thật.

---

### 2.4 Đổi mật khẩu [mục 4]

`PUT /api/v1/account/password`, body `current_password` và `new_password`.

```
1. Giới hạn theo userID: 5 lần dồn rồi 1 lần/phút (dùng chung với xóa tài khoản)
2. Xác nhận mật khẩu hiện tại (confirmPassword)
     sai ──> 400 (không phải 401, để app không tưởng là hết phiên)
             và được ĐẾM vào bộ đếm khóa chung với đăng nhập
3. Kiểm mật khẩu mới theo chính sách, và phải khác mật khẩu hiện tại
4. Ghi hash mới, tăng token_version, xóa bộ đếm khóa
5. Trả cặp token mới cho thiết bị đang dùng; app lưu ngay
     các thiết bị khác bị từ chối ở lần refresh kế tiếp
```

Việc đếm lần sai vào bộ đếm khóa là có chủ ý: kẻ đánh cắp được access token cũng không thể thử mật khẩu vô hạn qua endpoint này.

---

### 2.5 Xóa tài khoản [mục 11]

`DELETE /api/v1/account`, body `password`. Xóa theo **hai giai đoạn** để có thời gian hối hận và để dọn đủ ở cả hai kho dữ liệu.

```
        DELETE /account (đúng mật khẩu)
Hoạt động ───────────────────────────────> Chờ xóa (deleted_at = now)
(deleted_at NULL)                              │ • không đăng nhập, không refresh được
                                               │ • tăng token_version: mọi phiên khác chết
                                               │ • email chưa dùng lại được
                                               │ • job AI ngầm bỏ qua
                                               │
                                               │ sau 30 ngày, job chạy khi khởi động và mỗi 6 giờ
                                               ▼
                                          Đã xóa hẳn
                                          1) xóa mọi trí nhớ trong Qdrant
                                          2) xóa dòng users, các bảng khác tự xóa theo (CASCADE)
```

- **Thứ tự bước 1 rồi 2 là bắt buộc**: nếu xóa Postgres trước mà Qdrant lỗi thì không còn cách biết trí nhớ mồ côi thuộc ai. Qdrant lỗi thì tài khoản được **giữ lại** để thử lại lần sau; tài khoản khác vẫn được xử lý ([purge.go](../backend/internal/usecase/account/purge.go)).
- Job nằm ở [account_purge.go](../backend/internal/infrastructure/worker/account_purge.go), cố ý tách khỏi `scheduler.go` vì không phụ thuộc giờ trong ngày và thuộc phần việc của người khác.
- Sai mật khẩu cũng được đếm vào bộ đếm khóa, như đổi mật khẩu.
- Phản hồi có `purge_after` (thời điểm sẽ xóa hẳn).
- **Phía app:** Cài đặt → Tài khoản → **Xóa tài khoản**, nhập mật khẩu; thành công thì dừng đồng bộ và đăng xuất (xóa dữ liệu trên máy).
- **Khôi phục** trong 30 ngày: chưa có chức năng; chạy `UPDATE users SET deleted_at = NULL WHERE email = '...'` trong database.
- **Khi chạy local:** job xóa hẳn chỉ chạy lúc **API đang chạy** (ngay khi khởi động rồi mỗi 6 giờ). Tắt Docker thì hạn 30 ngày vẫn trôi qua, nhưng việc xóa hẳn chờ tới lần bật kế tiếp. Muốn thử nhanh: sau khi xóa một tài khoản mẫu trong app, lùi `deleted_at` rồi khởi động lại API:
  ```bash
  docker exec prod-postgres psql -U postgres -d todo_db -c "UPDATE users SET deleted_at = now() - interval '31 days' WHERE email = 'an@example.test'"
  docker compose -f docker-compose.prod.yml restart api
  docker compose -f docker-compose.prod.yml logs api | grep account.purge   # phải thấy account.purge.done
  ```

---

### 2.6 Giới hạn tần suất và hạn mức AI [BAO-MAT.md, phần 2 và 3]

Dùng thuật toán **token bucket** (xô chứa lượt: mỗi lần gọi lấy một lượt, xô tự đầy dần). Lưu trong bộ nhớ, mất khi khởi động lại; nếu chạy nhiều bản API thì cần chuyển sang Redis.

| Route | Cho phép | Tính theo |
|---|---|---|
| `/auth/register` | 3 lần dồn, 1 lần/phút | IP |
| `/auth/login` | 5 lần dồn, 5 lần/phút | IP |
| `/auth/refresh`, `/auth/logout` | 10 lần dồn, 30 lần/phút | IP |
| `PUT /account/password`, `DELETE /account` | 5 lần dồn, 1 lần/phút | userID |
| Mọi API đã đăng nhập | 60 dồn, 5/giây | userID |
| `/ai/chat`, `/ai/parse-task` | `AI_RATE_PER_MINUTE` (6/phút) | userID |
| `/ai/memories/trigger-extraction` | 2 lần dồn, 1 lần/20 phút | userID |

Route công khai tính theo **IP**, route đã đăng nhập tính theo **userID**, để nhiều người sau cùng một mạng không ảnh hưởng nhau.

> **Khi chạy local:** không có Nginx đứng trước, và request đi qua cổng Docker nên API thường thấy mọi máy ảo/điện thoại có **cùng một địa chỉ IP** (gateway của Docker). Vì vậy giới hạn theo IP như đăng nhập 5 lần/phút bị **dùng chung cho mọi thiết bị** của bạn. Đang thử nhiều tài khoản liên tục mà gặp `429` thì đó là lý do; chờ vài giây rồi thử lại.

**Hạn mức AI theo ngày** (`AI_DAILY_LIMIT_PER_USER`, mặc định 30, reset 0h theo `APP_TIMEZONE`): áp cho chat, quick add, lập lịch, phân tích trí nhớ. Vượt thì trả `429` kèm `Retry-After`.

**IP thật của khách:** Gin chỉ tin header `X-Forwarded-For` khi request đến từ proxy nằm trong `TRUSTED_PROXIES` (mặc định `127.0.0.1`, `::1`, `172.16.0.0/12`). Nhờ vậy khách không tự đặt header giả IP để né giới hạn.

---

### 2.7 Header bảo mật, giới hạn body, CORS [mục 2, BAO-MAT.md phần 4, 5, 8]

- **Security headers** ([middleware.go](../backend/internal/infrastructure/router/middleware.go)): `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Strict-Transport-Security` (1 năm), `Referrer-Policy: no-referrer`, `Permissions-Policy` chặn định vị, micro, camera. Middleware này đăng ký **đầu tiên** nên cả phản hồi 401, 404 và CORS preflight cũng có header.
- **Giới hạn body 1 MB** cho mọi request, chống gửi body khổng lồ làm cạn bộ nhớ.
- **Kiểm tra đầu vào:** định dạng email, độ dài các trường, độ dài `q` (200), `status` chỉ nhận `TODO`/`COMPLETED`, UUID hợp lệ, giờ `HH:mm`.
- **CORS:** chỉ bật khi đặt `CORS_ALLOWED_ORIGINS` (mặc định rỗng vì app Android không cần); không bật `Allow-Credentials` vì dùng Bearer token chứ không phải cookie.

---

### 2.8 Log và dấu vết sự kiện [mục 3]

- Log là **JSON**, mỗi sự kiện một dòng (`slog`), chuẩn bị cho việc lọc và tìm kiếm.
- **Log request** ghi: method, mẫu đường dẫn (`/api/v1/tasks/:id`, không phải đường dẫn thật), mã trạng thái, thời gian xử lý, IP, `user_id`. **Không** ghi query string (có thể chứa từ khóa tìm kiếm), body hay header. `/healthz` không ghi.
- **Sự kiện bảo mật:** `auth.login.success`, `auth.login.failed`, `auth.account.locked`, `auth.register.success`, `auth.refresh.failed`, `auth.logout`, `auth.password.changed`, `auth.password.change_rejected`, `auth.account.delete_requested`, `auth.account.delete_rejected`, `account.purge.done`, `account.purge.failed`.
- Đăng nhập sai ghi `email_hash` (SHA-256 rút gọn) thay vì email, để thấy nhiều lần thử vào cùng một tài khoản mà không lưu email thô. Không phải ẩn danh tuyệt đối.
- **Không bao giờ ghi:** mật khẩu, token, email thô, nội dung chat, nội dung trí nhớ, phản hồi thô của Gemini.
- Test: [account_test.go](../backend/internal/infrastructure/router/account_test.go) kiểm log là JSON và không chứa email, mật khẩu, token hay từ khóa tìm kiếm.
- Còn lại: log có IP và `user_id` là dữ liệu cá nhân, cần đặt thời hạn lưu và xoay vòng log trên server.

---

### 2.9 Dữ liệu gửi sang AI và chống prompt injection [mục 6, 7]

**Prompt injection** là nội dung do người dùng (hoặc chép từ nơi khác vào tiêu đề việc, ghi chú) chứa câu lệnh nhằm điều khiển AI, ví dụ "bỏ qua mọi chỉ dẫn trước đó". Không chặn tuyệt đối được, nên dùng nhiều lớp giảm thiểu.

**Luồng một lượt chat** ([coach.go](../backend/internal/usecase/coach/coach.go)):

```
App ── POST /ai/chat {message ≤ 2000 ký tự, local_time} ──> API
  1. Giới hạn: 6 lượt/phút và 30 lượt/ngày theo userID
  2. Lấy 10 tin gần nhất, rồi lưu tin mới của người dùng vào PostgreSQL
  3. Lấy việc đang mở của CHÍNH user, chọn tối đa 100 việc quan trọng nhất
  4. Tạo embedding của câu hỏi, tìm 3 trí nhớ giống nhất của user trong Qdrant
  5. Dựng prompt (bên dưới) và gọi Gemini qua HTTPS
  6. Lọc hành động AI đề xuất (sanitizeActions)
  7. Lưu câu trả lời, trả về app
  8. App hiện đề xuất; chỉ áp dụng khi người dùng BẤM XÁC NHẬN
```

**Các lớp bảo vệ ở bước 5 và 6** ([prompt.go](../backend/internal/infrastructure/gemini/prompt.go)):

| Lớp | Cách làm |
|---|---|
| Giới hạn lượng | Tối đa 100 việc, 50 trí nhớ, 200 log; mô tả 500 ký tự, tin nhắn 2.000 ký tự, 10 bước con |
| Tối thiểu hóa | Chỉ gửi trường mô hình cần; không gửi `user_id` |
| Làm sạch | Bỏ ký tự điều khiển ở mọi lời gọi Gemini |
| Tách dữ liệu khỏi chỉ dẫn | Dữ liệu người dùng nằm trong khối JSON giữa `<user_data>…</user_data>` ở lượt `user`, **không** nằm trong system instruction; system instruction nói rõ khối đó chỉ là thông tin, không làm theo. Khi đóng gói JSON, Go thay `<` và `>` bằng mã thoát `<` và `>` (đây là **thoát ký tự**, không phải mã hóa bảo mật) nên nội dung không giả được thẻ đóng. Riêng AI Coach: ngữ cảnh (việc, trí nhớ, giờ) nằm trong khối này, còn tin nhắn mới và lịch sử chat là các lượt riêng, chỉ được làm sạch và cắt độ dài |
| Kiểm đầu ra | `sanitizeActions` chỉ giữ hành động thuộc loại hợp lệ, trỏ tới việc **nằm trong danh sách đã gửi** (AI có thể bịa id), tối đa số hành động cho phép. Lịch trình AI trả về chỉ giữ khung đúng giờ, không chồng nhau, tối đa 48 khung; không khung nào hợp lệ thì trả 503 và không lưu |
| Con người quyết định | AI Coach chỉ **đề xuất**, người dùng bấm xác nhận mới áp dụng |

**Việc chạy nền lúc 01:00** (`scheduler.go`): với người dùng hoạt động trong 24 giờ qua, đọc log hoạt động và tối đa 30 tin chat gần nhất, nhờ AI rút ra các quan sát, tạo embedding, bỏ qua quan sát trùng (độ giống ≥ 0,90) rồi lưu vào Qdrant làm trí nhớ dài hạn. Người dùng xem và xóa được từng mục. Khi chạy local, việc này chỉ chạy nếu API đang chạy trong khung giờ 01:00 (theo `APP_TIMEZONE`); máy tắt hay Docker tắt giờ đó thì bỏ qua. Nút **Phân tích** trong app chạy việc này thủ công.

**Còn lại:** chưa thử với Gemini thật; nội dung bị chèn vẫn có thể thành trí nhớ dài hạn; kết quả Quick Add (`priority`, `category`) server chưa kiểm.

**Quyền riêng tư với Google:** nếu khóa Gemini đang dùng **gói miễn phí**, theo điều khoản của Google (bản hiệu lực 23/03/2026) nội dung gửi lên có thể được dùng để cải thiện sản phẩm và người của Google có thể đọc; gói trả phí thì không dùng để cải thiện sản phẩm. Đây là rủi ro lớn nhất của dữ liệu chat, xem mục 5.

---

### 2.10 Phân quyền dữ liệu và lỗi đã vá [mục 18]

Quy tắc chung: **userID luôn lấy từ access token đã xác thực, không bao giờ từ dữ liệu client gửi lên**. Việc, danh mục, lịch trình, chat và trí nhớ đều truy vấn kèm `user_id`.

**Lỗi đã vá:** `DELETE /ai/memories/:id` trước đây xóa theo `id` mà không kiểm tra chủ sở hữu, nên ai biết id trí nhớ của người khác đều xóa được. Nay Qdrant xóa theo bộ lọc `has_id` **và** `user_id` ([qdrant.go](../backend/internal/infrastructure/qdrant/qdrant.go)). Xóa id không thuộc mình vẫn trả thành công nhưng không xóa gì (không lộ id đó có tồn tại hay không). Test dùng Qdrant giả lập; nên thử một lần trên Qdrant thật (chạy local là có sẵn): xóa một trí nhớ trong app rồi xem nó biến mất.

Tương tự, `DeleteAllByUser` của Qdrant **từ chối chạy khi userID rỗng** để một lỗi lập trình không thể xóa sạch mọi người.

---

### 2.11 Hạ tầng [mục 19, 10, 9, 8]

#### Áp dụng khi chạy local

**Cổng mạng** ([docker-compose.prod.yml](../backend/docker-compose.prod.yml)): PostgreSQL, Qdrant và API đều chỉ gắn vào `127.0.0.1`, tức chỉ máy bạn truy cập được. Qdrant không có xác thực nên không bao giờ nên mở ra ngoài. `DB_PASSWORD` bắt buộc đặt, thiếu thì Compose từ chối chạy.

- Chỉ khi cần cho **điện thoại thật** mới đặt `API_BIND=0.0.0.0` trong `backend/.env`. Việc này mở **API** cho mọi máy trong cùng mạng Wi-Fi (database vẫn đóng). Dùng xong nên trả lại để trống rồi chạy `docker compose -f docker-compose.prod.yml up -d`, và chỉ làm trên mạng nhà tin cậy.
- File [docker-compose.yml](../backend/docker-compose.yml) (chỉ dựng database cho cách chạy `go run`) **mở cổng 5432 và 6333 trên mọi giao diện mạng, với mật khẩu cố định `postgrespassword`**. Chỉ dùng trên mạng tin cậy, và không chạy song song với file prod.

**Kiểm tra cấu hình khi khởi động** ([config.go](../backend/internal/infrastructure/config/config.go)): API **từ chối chạy** nếu `JWT_SECRET` rỗng, là một trong ba giá trị mẫu cứng trong code, ngắn hơn 32 ký tự, hoặc `ACCESS_TOKEN_TTL >= REFRESH_TOKEN_TTL`.

**Bí mật trong `backend/.env`** (file này đã nằm trong `.gitignore`, không được commit): `JWT_SECRET`, `DB_PASSWORD`, `GEMINI_API_KEY`. Đừng gửi file hay chụp màn hình nó. `GEMINI_API_KEY` là khóa có giá trị thật nhất: lộ thì người khác dùng hết hạn mức của bạn.

> **Cần xử lý:** `JWT_SECRET` đang dùng trong `backend/.env` của bạn **trùng với chuỗi mẫu in trong [HUONG-DAN-CHAY-LOCAL.md](HUONG-DAN-CHAY-LOCAL.md)** (hai chỗ), và file đó đang nằm công khai trên GitHub. Kiểm tra khi khởi động không bắt được vì chuỗi này không nằm trong ba giá trị mẫu của code. Hậu quả: ai đọc repo và truy cập được API của bạn (qua `API_BIND=0.0.0.0`) đều tự ký được token đăng nhập hợp lệ. Cách xử lý: đặt `JWT_SECRET` mới (`openssl rand -hex 32`) trong `.env`, chạy `docker compose -f docker-compose.prod.yml up -d api` (mọi phiên đăng nhập hiện có sẽ hết hiệu lực, đăng nhập lại là được), và thay chuỗi trong tài liệu bằng chỗ giữ chỗ như `<chuỗi-ngẫu-nhiên-64-ký-tự>`. Tuyệt đối không dùng chuỗi này ở nơi khác.

**Đổi khóa khi nghi lộ:**

| Khóa | Cách đổi | Ảnh hưởng |
|---|---|---|
| `JWT_SECRET` | Sửa `.env`, `up -d api` | Mọi người phải đăng nhập lại |
| `GEMINI_API_KEY` | Tạo khóa mới, sửa `.env`, `up -d api`, rồi thu hồi khóa cũ | Không gián đoạn đáng kể |
| `DB_PASSWORD` | Đổi trong database trước (`docker exec -it prod-postgres psql -U postgres -c '\password postgres'`), rồi sửa `.env` và `up -d` | API gián đoạn ngắn |

**Dữ liệu nằm ở đâu trên máy bạn:** trong volume Docker (`postgres_prod_data`, `qdrant_prod_data`), tức một file đĩa ảo của Docker Desktop trên ổ máy tính. Không ai mã hóa nó giùm: người cầm được ổ đĩa (hoặc đăng nhập được vào Windows của bạn) đọc được chat và việc ở dạng thường. Việc bảo vệ ở đây là **mã hóa ổ đĩa của chính máy tính** (BitLocker nếu máy hỗ trợ), mật khẩu đăng nhập Windows, và khóa màn hình.

**Sao lưu:** `docker exec prod-postgres pg_dump -U postgres todo_db | gpg --symmetric --cipher-algo AES256 -o todo_db_$(date +%F).sql.gpg` (gpg hỏi mật khẩu sao lưu). Lệnh này chỉ sao lưu PostgreSQL, trí nhớ nằm ở Qdrant. Nếu chỉ là dữ liệu thử thì không cần.

**Dữ liệu mẫu:** [backend/seed/dev_seed.sql](../backend/seed/dev_seed.sql) chỉ dành cho máy phát triển; mật khẩu tài khoản mẫu do bạn nhập lúc chạy, không ghi vào repo.

#### Để dành khi deploy thật

Hướng dẫn ở [DEPLOYMENT.md](../backend/DEPLOYMENT.md) (chưa ai làm trên server thật):
- **HTTPS:** Nginx + Let's Encrypt, tự chuyển HTTP sang HTTPS, tự gia hạn chứng chỉ; app dùng `https://` và bản release chặn HTTP.
- `chmod 600 .env`, SSH bằng khóa, tắt đăng nhập bằng mật khẩu.
- Sao lưu mã hóa định kỳ và mã hóa ổ đĩa/snapshot ở nhà cung cấp (trên EC2: bật Encrypted cho EBS).

**Migration:** `000011_soft_delete` (cột `deleted_at`), `000012_account_lockout`; tự áp khi API khởi động. Số `000009`, `000010` để dành cho nhánh `feature/phase-1-3` nên test kiểm tính liên tục có danh sách "số dành sẵn". Nếu database local của bạn từng chạy `000009` bản khóa tài khoản cũ thì xóa dòng số 9 trong `schema_migrations` (máy bạn đã xử lý).

**Thư viện** [mục 12]: đã nâng thư viện Go (từ 10 lỗ hổng ảnh hưởng tới mã còn 0 theo `govulncheck`); thêm [govulncheck.yml](../.github/workflows/govulncheck.yml) và [dependabot.yml](../.github/dependabot.yml). Workflow chạy khi `backend/` đổi và mỗi tuần; chưa chạy trên GitHub vì cần một pull request hoặc nhánh vào `main` để kích hoạt lần đầu. Thư viện Android chưa được quét.

---

## 3. Android

### 3.1 Lưu token [mục 13]

[SessionManager.kt](../app/app/src/main/java/com/example/todoapplication/data/repository/SessionManager.kt) lưu access token, refresh token và thông tin người dùng trong `EncryptedSharedPreferences`: khóa chính (AES-256-GCM) nằm trong Android Keystore, tên khóa mã hóa bằng AES-256-SIV, giá trị bằng AES-256-GCM. Nếu file mã hóa hỏng (ví dụ mất khóa Keystore sau khi khôi phục sang máy khác) thì xóa và tạo lại, hệ quả là đăng nhập lại, an toàn hơn để app sập lặp.

Thư viện `security-crypto` đang dùng bản `1.1.0-alpha06` đã bị Google đánh dấu lỗi thời ở các bản sau; sau này nên chuyển sang dùng Keystore trực tiếp.

### 3.2 Tự làm mới token ([NetworkClient.kt](../app/app/src/main/java/com/example/todoapplication/data/api/NetworkClient.kt))

```
Request ──> gắn "Authorization: Bearer <access>"
   nhận 401 (access hết hạn) và không phải endpoint /auth/
     │
     ▼
   khóa đồng bộ (nhiều request cùng 401 chỉ refresh MỘT lần)
     │  luồng khác đã refresh xong ──> dùng token mới, phát lại request
     │  không có refresh token ──> đăng xuất cục bộ + báo "buộc đăng nhập lại"
     ▼
   gọi /auth/refresh bằng client "trần" (không gắn authenticator, tránh đệ quy)
     thành công           ──> lưu cặp token mới, phát lại request
     lỗi mạng (IOException) ──> GIỮ phiên, bỏ qua request này
     4xx (token bị từ chối)  ──> đăng xuất cục bộ + buộc đăng nhập lại
     5xx                     ──> GIỮ phiên, thử lại lần sau
```

Log HTTP (có body chứa mật khẩu, header chứa token) chỉ bật ở bản **debug**; header `Authorization` luôn bị che.

### 3.3 Mã hóa database cục bộ [mục 15]

Room dùng **SQLCipher 4.10.0**: mã hóa **cả file database** (việc, danh mục, chat…), mặc định của SQLCipher 4 là AES-256-CBC kèm HMAC-SHA512 trên từng trang (phát hiện file bị sửa).

**Khóa:** 32 byte ngẫu nhiên sinh riêng mỗi máy ([DatabaseKeyStore.kt](../app/app/src/main/java/com/example/todoapplication/data/local/DatabaseKeyStore.kt)), **bọc** bằng khóa AES-256-GCM nằm trong Android Keystore rồi lưu trong prefs `todo_db_key`. Khóa Keystore không rời khỏi máy, nên chép file database hay file khóa sang máy khác đều vô dụng. Khóa đưa cho SQLCipher dạng "raw key" `x'…hex…'` nên không phải chạy PBKDF2 (đỡ vài trăm mili giây mỗi lần mở).

**Ba tình huống lúc mở database lần đầu** ([DatabaseEncryption.kt](../app/app/src/main/java/com/example/todoapplication/data/local/DatabaseEncryption.kt)):

```
Mở database lần đầu trong phiên chạy (chạy ở luồng nền, không phải luồng giao diện)
 │
 ├─ chưa có file database ──> có khóa chưa? chưa thì tạo ──> mở bình thường
 │
 ├─ file là SQLite thường (bản app cũ, chưa mã hóa)
 │     1. dồn file -wal vào file chính (wal_checkpoint)
 │     2. sqlcipher_export sang file mới ".encrypting" đã mã hóa
 │     3. kiểm file mới MỞ ĐƯỢC bằng khóa
 │     4. xóa -wal/-shm cũ rồi đổi tên file mới thay file cũ (bước cuối cùng)
 │     ⇒ bị ngắt giữa chừng ở bước nào thì lần sau làm lại; dữ liệu và thay đổi
 │       chưa đồng bộ được giữ nguyên
 │
 └─ file đã mã hóa nhưng khóa mất/không giải mã được
       xóa database, tạo khóa mới, đặt cờ báo; app tải lại dữ liệu từ server
       và báo người dùng một lần (Toast). Lỗi khác (đĩa đầy...) được ném ra,
       KHÔNG kết luận nhầm là mất khóa rồi xóa dữ liệu
```

**Vì sao "hoãn" (LazyOpenHelper):** Room tạo open helper ngay lúc dựng, thường trên luồng giao diện, nên việc nạp thư viện native, đọc Keystore và chuyển đổi được dời tới lần mở database đầu tiên (luồng nền). Lỗi trước đó: làm trên luồng chính 128 đến 545 ms gây báo cáo "No response to onStartJob" của `SyncWorker`.

### 3.4 Loại dữ liệu khỏi sao lưu [mục 20]

[backup_rules.xml](../app/app/src/main/res/xml/backup_rules.xml) và [data_extraction_rules.xml](../app/app/src/main/res/xml/data_extraction_rules.xml) loại `todo_local.db` (cùng `-wal`, `-shm`), file khóa `todo_db_key.xml` và file token, cho cả sao lưu đám mây lẫn chuyển máy. Có test kiểm các quy tắc này ([BackupRulesTest.kt](../app/app/src/test/java/com/example/todoapplication/data/local/BackupRulesTest.kt)).

Đánh đổi: thay đổi chưa đồng bộ không chuyển sang máy mới. Bản sao lưu tạo trước đây vẫn còn trên đám mây tới khi bị ghi đè.

### 3.5 Khóa ứng dụng [mục 14]

Công tắc **Khóa ứng dụng** trong Cài đặt → Tài khoản. Cơ chế nằm ở [AppLock.kt](../app/app/src/main/java/com/example/todoapplication/ui/screens/AppLock.kt) và `MainActivity`.

**Khi nào khóa** (`AppLock.onStart`):

```
Activity hiện lên (ON_START)
 ├─ khóa ứng dụng đang TẮT           ──> mở
 ├─ lần đầu trong phiên tiến trình    ──> KHÓA
 ├─ đã ở nền quá 30 giây              ──> KHÓA
 └─ quay lại trong 30 giây            ──> giữ nguyên trạng thái
```

- Thời gian đo bằng `SystemClock.elapsedRealtime()` (đồng hồ tính từ lúc khởi động máy), nên **chỉnh giờ hệ thống không qua mặt được**.
- Trạng thái khóa chỉ nằm trong bộ nhớ: tiến trình bị hệ điều hành dọn thì lần mở sau khóa lại.

**Khi đang khóa:**
- `MainActivity` chỉ dựng `LockScreen`, **không dựng nội dung app**. Nhờ vậy không có hộp thoại hay bottom sheet nào (vốn là cửa sổ riêng) nổi lên trên màn khóa.
- `LockScreen` tự mở hộp xác thực của hệ thống một lần; hủy thì chờ bấm **Mở khóa**, không hỏi lặp.
- Xác thực dùng `BiometricPrompt` với vân tay/khuôn mặt hoặc mã khóa màn hình (Android 11 trở lên: `BIOMETRIC_STRONG | DEVICE_CREDENTIAL`; Android 10: `BIOMETRIC_WEAK | DEVICE_CREDENTIAL` vì tổ hợp trên không hỗ trợ ở API 29).
- Máy không còn mã khóa màn hình: màn khóa **tự mở**, không nhốt người dùng ở ngoài.
- Nút **Đăng xuất** làm lối thoát; đăng xuất xóa dữ liệu trên máy nên không làm lộ gì.
- Liên kết từ thông báo, shortcut, chia sẻ từ app khác chờ tới khi mở khóa. Chữ đang soạn dở vẫn còn sau khi mở khóa (nội dung được giữ bằng `SaveableStateProvider`).

**Bật/tắt:** cả hai đều đòi xác thực. Muốn bật thì máy phải có mã khóa màn hình. Công tắc là cài đặt của thiết bị, **giữ nguyên khi đăng xuất**.

**Chặn chụp màn hình và ảnh thu nhỏ trong Recents:** `FLAG_SECURE` được bật khi công tắc bật.

**Ngoài app** (nơi việc có thể lộ khi chưa mở khóa):

| Nơi | Khi khóa đang bật |
|---|---|
| Thông báo nhắc việc, hết phiên tập trung | Không hiện tên việc ("Mở TaskFlow để xem"), không có nút Hoàn thành; vẫn có Hoãn. Bấm vào thì phải xác thực trước khi tới việc |
| Widget màn hình chính | Không liệt kê việc; bấm mở app |

**Giới hạn:** đây là khóa ở giao diện. Dữ liệu trên đĩa do SQLCipher (3.3) bảo vệ. Thông báo tóm tắt buổi sáng vẫn hiện **số lượng** việc. Phần này có sửa trong thư mục `data/notifications/` thuộc nhóm Scheduling (cần báo khi merge).

### 3.6 Cảnh báo thiết bị đã root [mục 17]

Dùng thư viện RootBeer 0.1.1, chạy ở luồng nền; nếu phát hiện và người dùng chưa bấm "Đã hiểu" thì hiện hộp thoại một lần. **Chỉ cảnh báo, không chặn**: kiểm tra phía client luôn vượt qua được, nên đây không phải lớp bảo vệ. Có thể báo nhầm trên một số máy tùy biến.

### 3.7 Ghim chứng chỉ [mục 16] — chuẩn bị, **đang TẮT**

Cấu hình `pin-set` (khóa công khai của ISRG Root X1, X2, Root YR, Root YE; hết hạn 01/12/2027) nằm sẵn dạng **chú thích** trong [network_security_config.xml](../app/app/src/main/res/xml/network_security_config.xml). Ghim theo khóa công khai (SPKI), không ghim chứng chỉ lá vì Let's Encrypt đổi chứng chỉ định kỳ.

**Chưa bật** vì chưa xác minh được chuỗi chứng chỉ của server thật (lúc kiểm tra server không kết nối được). Pin sai thì app đã phát hành mất kết nối cho tới khi cập nhật. Điều kiện bật: `bash app/tools/kiem-tra-pin.sh` báo ĐẠT, rồi thử bản release có bật.

**Khi chạy local, ghim chứng chỉ không liên quan:** bản debug nói chuyện HTTP với backend local, không có chứng chỉ nào để ghim. Phần này chỉ có nghĩa khi bạn deploy lên tên miền thật có HTTPS; cứ để tắt.

Cấu hình mạng hiện tại:
- Bản **release**: **chỉ cho HTTPS** (`cleartextTrafficPermitted="false"`), nên không nói chuyện được với backend local bằng HTTP.
- Bản **debug** (file riêng ở `src/debug`, đè lên file chính khi build debug): cho phép HTTP tới `10.0.2.2` (máy ảo Android Studio), `10.0.3.2` (Genymotion), `localhost`, `127.0.0.1` và `192.168.0.102` (IP LAN đang ghi cứng). Điện thoại thật dùng IP khác thì phải thêm IP đó vào danh sách này, cùng với `BASE_URL` trong `NetworkClient.kt`.

### 3.8 Đăng xuất và xóa tài khoản trên máy

[UserDataCleaner.kt](../app/app/src/main/java/com/example/todoapplication/data/repository/UserDataCleaner.kt) chạy khi đăng xuất hoặc bị buộc đăng xuất: hủy việc nền (đồng bộ, nhắc việc), xóa thông báo, dừng phiên tập trung, xóa cài đặt gắn tài khoản, chờ lần đồng bộ đang chạy xong rồi `clearAllTables()` (việc, danh mục, **chat**), cập nhật widget. Dữ liệu nằm trên server nên đăng nhập lại tải về đủ.

### 3.9 Khóa ứng dụng hay mã hóa database, cái nào bảo vệ cái gì

| Tình huống | Khóa ứng dụng | Mã hóa database |
|---|---|---|
| Người khác cầm máy đã mở khóa màn hình, mở app | **Chặn** | Không liên quan |
| Chép file database ra khỏi máy | Không liên quan | **Chặn** |
| Ứng dụng khác trên máy root đọc dữ liệu | Không chặn | Không chặn nếu chúng can thiệp được vào tiến trình app |
| Chụp màn hình, xem ảnh thu nhỏ Recents | **Chặn** | Không liên quan |

---

## 4. Dữ liệu nằm ở đâu và được bảo vệ thế nào

| Nơi | Dữ liệu | Bảo vệ |
|---|---|---|
| Điện thoại: database Room | Việc, danh mục, **lịch sử chat** | SQLCipher (AES-256), khóa bọc bằng Keystore, xóa khi đăng xuất, loại khỏi sao lưu |
| Điện thoại: prefs mã hóa | Access/refresh token, thông tin người dùng | EncryptedSharedPreferences (Keystore) |
| Đường truyền: app ↔ API | Mọi request | **Local: HTTP, không mã hóa** (máy ảo tới máy tính thì nằm trong máy; điện thoại thật qua Wi-Fi thì người cùng mạng đọc được). Deploy thật: HTTPS |
| Máy tính: PostgreSQL (container) | Email, tên, hash mật khẩu, việc, **chat** | Chỉ nghe `127.0.0.1`, cần mật khẩu DB. **Nội dung không mã hóa trong database**; mật khẩu thì là hash bcrypt. Nằm trong volume Docker trên ổ đĩa máy bạn |
| Máy tính: Qdrant (container) | Trí nhớ AI (rút từ chat và log) và vector | Chỉ nghe `127.0.0.1`, không có xác thực; nội dung đọc được |
| Máy tính: `backend/.env` | `JWT_SECRET`, `DB_PASSWORD`, `GEMINI_API_KEY` | Nằm ngoài git (`.gitignore`); không mã hóa; bảo vệ bằng quyền truy cập máy |
| Google Gemini | Phần dữ liệu trong từng lời gọi AI | HTTPS từ máy bạn; lượng dữ liệu được giới hạn; phụ thuộc gói miễn phí hay trả phí (xem 2.9) |
| Log của API | Sự kiện, IP, `user_id` | Không ghi nội dung riêng tư; xem bằng `docker compose logs api` |
| Bản sao lưu | Dump PostgreSQL | Chỉ khi bạn tự làm; `gpg` AES-256 theo hướng dẫn ở 2.11 |

**Về chat riêng:** chỉ bản trên điện thoại được mã hóa. Bản gốc nằm dạng đọc được trong PostgreSQL của container trên máy tính bạn; muốn che nó thì dựa vào mã hóa ổ đĩa của chính máy tính (BitLocker) và quyền truy cập Windows. Đây **không phải mã hóa đầu cuối** vì server và Google phải đọc được chat để AI trả lời. Việc mã hóa cột trên server đã được cân nhắc và **quyết định không làm** (mục 8, lớp 2): phải viết lại tìm kiếm `?q=`, chuyển đổi dữ liệu, mất khóa là mất dữ liệu, mà vẫn không chống được kẻ chiếm server đang chạy hay Google.

---

## 5. Việc chưa làm, giới hạn và quyết định

### Việc nên làm khi chạy local

| Việc | Mục |
|---|---|
| **Đổi `JWT_SECRET`** trong `backend/.env` (đang trùng chuỗi mẫu công khai trong tài liệu) và thay chuỗi trong [HUONG-DAN-CHAY-LOCAL.md](HUONG-DAN-CHAY-LOCAL.md) bằng chỗ giữ chỗ | 9 |
| Giữ `API_BIND` để trống; chỉ mở `0.0.0.0` khi cần điện thoại thật, trên mạng nhà tin cậy | 19 |
| Kiểm tra `docker compose -f docker-compose.prod.yml ps` thấy cổng ở dạng `127.0.0.1:...`; không chạy `docker-compose.yml` (dev) cùng lúc | 19 |
| Bật mã hóa ổ đĩa của máy tính (BitLocker nếu máy hỗ trợ), vì dữ liệu chat/việc nằm dạng thường trong volume Docker | 8 (lớp 1) |
| Xóa thử một trí nhớ trong app rồi xem nó biến mất (Qdrant thật có sẵn ở local) | 18 |
| Quyết định lúc nào dùng gói Gemini trả phí, nếu chat có thông tin riêng tư thật | 6, 7 |

### Để dành khi deploy thật

| Việc | Mục |
|---|---|
| Deploy backend mới (migration `000011`, `000012` tự áp). Server từng chạy `000009` bản cũ phải xóa dòng số 9 trong `schema_migrations` | 1, 11 |
| Nginx + HTTPS; bản release chỉ chạy với HTTPS | 10 |
| Bật mã hóa ổ đĩa EBS và snapshot; sao lưu mã hóa | 8 (lớp 1) |
| `chmod 600 .env`, SSH bằng khóa, quy trình đổi khóa | 9 |
| Kiểm tra từ máy khác: cổng 5432, 6333, 6334, 8080 không kết nối được | 19 |
| Ghim chứng chỉ sau khi `app/tools/kiem-tra-pin.sh` báo đạt | 16 |
| Phát hành bản app mới (cần ký bản release); đường gửi yêu cầu xóa tài khoản ngoài app nếu lên Google Play | 4, 5, 11, 14, 15, 17, 20 |

### Rủi ro và hạn chế đã biết

| Vấn đề | Chi tiết |
|---|---|
| **JWT_SECRET trùng chuỗi mẫu công khai** | Chuỗi in trong tài liệu chạy local trên GitHub đang là khóa ký của `backend/.env` trên máy bạn. Chỉ nguy hiểm khi API truy cập được từ nơi khác, nhưng nên đổi ngay (xem 2.11) |
| HTTP không mã hóa ở local | Điện thoại thật qua Wi-Fi gửi mật khẩu và token dạng thường; chỉ dùng mạng nhà tin cậy |
| `docker-compose.yml` (dev) mở cổng database | 5432 và 6333 trên mọi giao diện, mật khẩu mẫu cố định; không dùng ngoài mạng tin cậy |
| Dữ liệu trong volume Docker không mã hóa | Dựa vào mã hóa ổ đĩa và mật khẩu Windows của máy bạn |
| **Gemini gói miễn phí** | Nội dung chat có thể được Google dùng để cải thiện sản phẩm và con người có thể đọc, **kể cả khi bạn chạy local** (dữ liệu vẫn gửi từ máy bạn sang Google). Cách xử lý không cần sửa code: bật thanh toán cho project Google. Nếu chỉ thử bằng dữ liệu mẫu thì không đáng lo |
| Không có thông báo cho người dùng | App không nói rằng chat được gửi sang Google |
| Không xóa được lịch sử chat | Chỉ xóa được khi xóa cả tài khoản |
| Chat giữ vô thời hạn | Không có thời hạn lưu |
| Phân tích trí nhớ tự chạy | Không có công tắc tắt; trí nhớ đã xóa có thể được rút ra lại từ chat vì chat vẫn còn |
| Khóa tài khoản dùng để quấy rối | Người biết email có thể làm tài khoản bị khóa liên tục; tạm giữ để kiểm thử |
| Dò email qua đăng ký | `/auth/register` trả 409 "Email đã được sử dụng" |
| Access token sống tới 15 phút | Sau đăng xuất, đổi mật khẩu, xóa tài khoản |
| Refresh không xoay vòng | Không phát hiện token bị dùng lại |
| Chưa có khôi phục tài khoản trong 30 ngày | Khôi phục bằng SQL |
| Google Play | Chỉ liên quan khi phát hành: yêu cầu thêm đường gửi yêu cầu xóa ngoài app (trang web); chưa có |
| Root detection | Vượt qua được; chỉ là cảnh báo |
| Ghim chứng chỉ chưa bật | Không liên quan khi chạy local; chỉ cần khi deploy lên tên miền thật |
| Thư viện Android chưa quét lỗ hổng | Dependabot cho Gradle sẽ báo |
| Danh sách mật khẩu phổ biến nhỏ (94) | Chỉ chặn các mật khẩu quá hiển nhiên |
| Treo nền `SyncWorker` (ANR) | Vẫn xảy ra một lần trên máy ảo rất chậm (khởi động nguội 21,7 giây) sau khi đã đưa việc chuẩn bị database ra luồng nền; nên kiểm trên máy thật |
| Đánh dấu cho nhánh Scheduling | Nhắc việc của việc đã đồng bộ không được hẹn lại sau khi buộc dừng app. Không thuộc bảo mật |

### Các quyết định đã chốt

| Quyết định | Lý do |
|---|---|
| Không mã hóa cột trên server (mục 8 lớp 2), chỉ mã hóa ổ đĩa và sao lưu | Đánh đổi lớn, không chống được kẻ chiếm server đang chạy |
| Giữ cơ chế khóa tài khoản như hiện tại, xem lại trước khi có người dùng thật | Phục vụ kiểm thử |
| Khóa ứng dụng làm trực tiếp trên nhánh bảo mật | Bản của nhánh `feature/phase-1-3` thiếu nhiều điểm; cùng đường dẫn và khóa cài đặt nên khi merge ghép được |
| Ghim chứng chỉ để tắt | Pin sai sẽ làm app mất kết nối |
| Không đánh số lại mục | Tài liệu khác tham chiếu theo số |

### Khi merge với `feature/phase-1-3`

Xem [QUY-TAC-LIEN-KET-CONG-VIEC.md](QUY-TAC-LIEN-KET-CONG-VIEC.md), mục 6. Điểm chính: trùng số migration `000009` (đã đổi bên bảo mật sang `000012`); cả hai nhánh sửa `MainActivity`, `AppLock.kt` (cùng đường dẫn), `SettingsScreen` và `LocalPrefs`; nhánh kia chuyển chuỗi sang tài nguyên và dùng DataStore.

---

## 6. Kiểm thử

**Kết quả gần nhất (07/12/2026):**

| Phạm vi | Kết quả |
|---|---|
| Backend (`go build`, `go vet`, `go test`) | 110 test đạt |
| Android unit test | 122 đạt |
| Android trên máy ảo (instrumented) | 19/19 đạt |
| `govulncheck` | 0 lỗ hổng ảnh hưởng tới mã |
| Xóa tài khoản trên PostgreSQL và Qdrant thật | Đạt |
| Bản release (đã thu nhỏ mã) cài đè bản debug đang đăng nhập và bật khóa | 9/9 đạt: hỏi xác thực khi mở, hủy thì ở màn khóa, Back ở màn khóa thì thoát app, mở lại vẫn khóa, mở khóa đọc được database mã hóa, chặn chụp màn hình, tắt khóa được, mở thẳng khi đã tắt. Bản release không gọi được backend HTTP local nên bài này chỉ đọc dữ liệu có sẵn trong database cục bộ |

**Kiểm bằng tay trên máy ảo (API 37, mã PIN):** bật/tắt khóa cần xác thực, không khóa lại khi quay lại dưới 30 giây, khóa lại khi quá 30 giây, mở nguội, chia sẻ từ app khác lúc đang khóa, giữ nội dung đang soạn, đăng xuất từ màn khóa, thông báo nhắc việc ẩn tên và cần xác thực khi bấm; nâng cấp từ bản chưa mã hóa lúc đang offline (việc chưa đồng bộ vẫn được giữ và sau đó đồng bộ); Maestro cho đổi mật khẩu, xóa tài khoản, đổi tài khoản.

**Chưa kiểm:** vân tay/khuôn mặt thật; Android 10 (API 29); widget trên màn hình chính; thiết bị root thật; ghim chứng chỉ ở trạng thái bật; sao lưu rồi khôi phục trên thiết bị thật; Gemini thật với nội dung tấn công; xóa một trí nhớ riêng lẻ (không phải xóa cả tài khoản) trên Qdrant thật.

**Tự kiểm từng phần ở local** (Docker đang chạy, API ở `http://localhost:8080`, đã nạp dữ liệu mẫu theo [HUONG-DAN-CHAY-LOCAL.md](HUONG-DAN-CHAY-LOCAL.md) mục 3.5):

| Muốn xem | Cách thử | Kết quả đúng |
|---|---|---|
| Header bảo mật | `curl -i http://localhost:8080/healthz` | Có `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`... (HSTS có nhưng chỉ có tác dụng qua HTTPS) |
| Cổng chỉ nghe nội bộ | `docker compose -f docker-compose.prod.yml ps` | Cổng hiện dạng `127.0.0.1:...` |
| Phải đăng nhập | `curl -i http://localhost:8080/api/v1/tasks` | `401` |
| Khóa tài khoản | 5 lần đăng nhập sai, chờ 12 giây, đăng nhập đúng (xem 2.3) | Vẫn `401` |
| Chính sách mật khẩu | Đăng ký với mật khẩu `password123` | Bị từ chối "quá dễ đoán" |
| Phân quyền dữ liệu | Đăng nhập `binh@example.test`, xem danh sách việc | Không thấy việc của `an@example.test` |
| Xóa tài khoản | Xóa trong app, rồi làm theo mẹo ở 2.5 | `account.purge.done` trong log |
| Database trên máy ảo đã mã hóa | `adb exec-out run-as com.example.todoapplication head -c 16 databases/todo_local.db` (chỉ bản debug) | Không bắt đầu bằng chữ `SQLite format 3` |
| Khóa ứng dụng | Cài đặt → Tài khoản → bật Khóa ứng dụng (máy ảo cần đã đặt PIN), ra màn hình chính 30+ giây rồi quay lại | Hiện màn "Ứng dụng đang khóa" |

**Chạy lại bộ test tự động:**

```bash
# Backend (cần Docker)
cd backend
MSYS_NO_PATHCONV=1 docker run --rm -v "$(pwd -W):/app:ro" -w /app golang:1.26-alpine \
  sh -c 'go build ./... && go vet ./... && go test ./...'

# Android: unit test; instrumented cần máy ảo đang chạy
cd app
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
```

Bộ kiểm thử Maestro nằm ở `app/.maestro/` (không đưa lên git).

---

## 7. Bản đồ file

### Backend

| Việc | File |
|---|---|
| Đăng nhập, token, khóa tài khoản, đổi mật khẩu, xóa tài khoản | [usecase/auth/auth.go](../backend/internal/usecase/auth/auth.go) |
| Chính sách mật khẩu | [usecase/auth/password.go](../backend/internal/usecase/auth/password.go) |
| Câu lệnh SQL khóa tài khoản, đánh dấu xóa, xóa hẳn | [db/user_repository.go](../backend/internal/infrastructure/db/user_repository.go) |
| Route, handler xóa/đổi mật khẩu | [router/router.go](../backend/internal/infrastructure/router/router.go) |
| Xác thực, header, body, CORS, giới hạn tần suất, hạn mức AI | [router/middleware.go](../backend/internal/infrastructure/router/middleware.go) |
| Log yêu cầu | [router/logging.go](../backend/internal/infrastructure/router/logging.go) |
| Token bucket | [ratelimit/ratelimit.go](../backend/internal/infrastructure/ratelimit/ratelimit.go) |
| Xóa hẳn tài khoản | [usecase/account/purge.go](../backend/internal/usecase/account/purge.go), [worker/account_purge.go](../backend/internal/infrastructure/worker/account_purge.go) |
| Xóa trí nhớ theo chủ sở hữu | [qdrant/qdrant.go](../backend/internal/infrastructure/qdrant/qdrant.go) |
| Dựng prompt, chống injection | [gemini/prompt.go](../backend/internal/infrastructure/gemini/prompt.go), [gemini/gemini.go](../backend/internal/infrastructure/gemini/gemini.go) |
| Chọn dữ liệu gửi AI | [usecase/aicontext/tasks.go](../backend/internal/usecase/aicontext/tasks.go) |
| Luồng chat | [usecase/coach/coach.go](../backend/internal/usecase/coach/coach.go) |
| Kiểm cấu hình khi chạy | [config/config.go](../backend/internal/infrastructure/config/config.go) |
| Cổng và mật khẩu DB | [docker-compose.prod.yml](../backend/docker-compose.prod.yml) |
| Migration | `backend/migrations/000011_soft_delete.*`, `000012_account_lockout.*` |
| Triển khai và vận hành | [DEPLOYMENT.md](../backend/DEPLOYMENT.md) |

### Android (`app/app/src/main/java/com/example/todoapplication/`)

| Việc | File |
|---|---|
| Lưu token | `data/repository/SessionManager.kt` |
| Gắn token, tự refresh | `data/api/NetworkClient.kt` |
| Khóa database, mã hóa, nâng cấp | `data/local/DatabaseKeyStore.kt`, `data/local/DatabaseEncryption.kt`, `data/local/AppDatabase.kt` |
| Khóa ứng dụng | `ui/screens/AppLock.kt`, `MainActivity.kt`, `data/repository/LocalPrefs.kt` |
| Ẩn việc ngoài app | `data/notifications/ReminderWorker.kt`, `data/notifications/FocusSession.kt`, `widget/*` |
| Cài đặt (khóa, đổi mật khẩu, xóa tài khoản) | `ui/screens/SettingsScreen.kt`, `ui/viewmodel/SettingsViewModel.kt` |
| Cảnh báo root | `security/RootWarning.kt` |
| Dọn dữ liệu khi đăng xuất | `data/repository/UserDataCleaner.kt` |
| Chính sách mật khẩu và giới hạn ô chat | `domain/PasswordPolicy.kt`, `domain/ChatInputLimit.kt` |
| Sao lưu, mạng | `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`, `res/xml/network_security_config.xml` |
| Kiểm tra chuỗi chứng chỉ | `app/tools/kiem-tra-pin.sh` |

---

## 8. Thuật ngữ

| Từ | Nghĩa ngắn |
|---|---|
| **JWT** | Chuỗi đã ký chứa thông tin đăng nhập; server kiểm chữ ký là tin, không cần tra database |
| **HS256** | Cách ký JWT bằng một khóa bí mật chung (`JWT_SECRET`) |
| **bcrypt** | Băm mật khẩu một chiều, chậm có chủ ý và có muối, để dò mật khẩu rất tốn thời gian |
| **Token bucket** | Thuật toán giới hạn tần suất: mỗi lần gọi lấy một lượt từ xô, xô đầy dần theo thời gian |
| **TLS / HTTPS** | Mã hóa đường truyền giữa app và server |
| **Android Keystore** | Kho khóa của hệ điều hành; khóa trong đó không đọc ra được, chỉ nhờ hệ điều hành dùng giúp |
| **AES-GCM** | Thuật toán mã hóa có kèm kiểm tra toàn vẹn (sửa dữ liệu mã hóa là bị phát hiện) |
| **SQLCipher** | Bản SQLite mã hóa toàn bộ file database |
| **WAL** | Chế độ ghi nhật ký của SQLite (file `-wal`, `-shm`) |
| **FLAG_SECURE** | Cờ cửa sổ Android: cấm chụp màn hình và che ảnh thu nhỏ |
| **BiometricPrompt** | Hộp xác thực vân tay/khuôn mặt/mã máy do hệ điều hành cung cấp |
| **Prompt injection** | Nội dung chứa câu lệnh nhằm điều khiển AI làm sai chỉ dẫn gốc |
| **Embedding / vector** | Dãy số biểu diễn ý nghĩa của câu, dùng để tìm trí nhớ giống nhau |
| **CASCADE** | Xóa dòng cha thì các dòng con trong bảng khác tự xóa theo |
| **Certificate pinning** | App chỉ tin chứng chỉ có khóa công khai nằm trong danh sách định sẵn |
| **govulncheck** | Công cụ của Go tìm lỗ hổng đã biết trong thư viện mà code thực sự gọi tới |
