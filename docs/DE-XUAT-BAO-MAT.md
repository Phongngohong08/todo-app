# Đề xuất cải thiện Bảo mật

> Đối chiếu với mã nguồn tại commit `b5441f8` (30/11/2026). Các mục đánh dấu ✅ Đã làm / Đã vá được thực hiện sau commit đó.
> Các lớp bảo mật đang có: [BAO-MAT.md](BAO-MAT.md). Thứ tự làm và phối hợp với nhánh Scheduling: [QUY-TAC-LIEN-KET-CONG-VIEC.md](QUY-TAC-LIEN-KET-CONG-VIEC.md).
>
> Số mục là mã cố định (tài liệu khác tham chiếu theo số). Mục mới thêm vào cuối dãy số, không đánh số lại.

---

## Tóm tắt (xếp theo ưu tiên)

| Mục | Đề xuất | Phạm vi | Ưu tiên | Độ khó | Hiện trạng |
|---|---|---|---|---|---|
| [8](#m8) | Mã hóa dữ liệu nhạy cảm trong DB server | Backend | 🟠 Trung bình | ⭐⭐⭐ | Lớp 1: có quy trình, **cần làm trên server**; lớp 2: chưa làm |
| [9](#m9) | Quản lý secret | Hạ tầng | 🟡 Thấp | ⭐⭐ | Có quy trình, **cần làm trên server** |
| [16](#m16) | Certificate Pinning | Android | 🟡 Thấp | ⭐⭐ | Đã chuẩn bị, **chưa bật** (chưa xác minh được server) |
| [1](#m1) | Khóa tài khoản sau nhiều lần đăng nhập sai | Backend | ✅ Đã làm | ⭐⭐ | Xong code, **cần deploy** (migration `000012` tự áp khi API khởi động) |
| [3](#m3) | Structured Logging và Audit Trail | Backend | ✅ Đã làm | ⭐⭐ | Xong code, **cần deploy** |
| [4](#m4) | Đổi mật khẩu | Backend + Android | ✅ Đã làm | ⭐⭐ | Xong code, **cần deploy và phát hành app** |
| [5](#m5) | Chính sách mật khẩu | Backend + Android | ✅ Đã làm | ⭐ | Xong code, **cần deploy và phát hành app** |
| [12](#m12) | Quét lỗ hổng thư viện | CI | ✅ Đã làm | ⭐ | Đã vá thư viện Go; workflow chạy khi nhánh vào `main` |
| [11](#m11) | Xóa tài khoản | Backend + Android | ✅ Đã làm | ⭐⭐⭐ | Xong code, **cần deploy và phát hành app** |
| [14](#m14) | Khóa app bằng sinh trắc học | Android | ✅ Đã làm | ⭐⭐ | Xong code, **cần phát hành app** |
| [15](#m15) | Mã hóa database cục bộ | Android | ✅ Đã làm | ⭐⭐⭐ | Xong code, **cần phát hành app** |
| [17](#m17) | Phát hiện thiết bị root | Android | ✅ Đã làm | ⭐ | Xong code, **cần phát hành app** |
| [2](#m2) | Security Headers | Backend | ✅ Đã làm | ⭐ | Xong code, **cần deploy** |
| [6](#m6) | Giới hạn dữ liệu gửi sang AI | Backend + Android | ✅ Đã làm | ⭐⭐ | Xong code, **cần deploy và phát hành app** |
| [7](#m7) | Chống Prompt Injection | Backend | ✅ Đã làm | ⭐⭐ | Xong code, **cần deploy** |
| [20](#m20) | Loại database cục bộ khỏi Auto Backup | Android | ✅ Đã làm | ⭐ | Xong code, **cần phát hành app** |
| [18](#m18) | Kiểm tra chủ sở hữu khi xóa trí nhớ AI | Backend | ✅ Đã vá | ⭐ | Đã sửa code, **cần deploy** |
| [19](#m19) | Đóng cổng database, bắt buộc mật khẩu DB | Hạ tầng | ✅ Đã vá | ⭐ | Đã sửa compose, **cần deploy** |
| [10](#m10) | HTTPS/TLS | Hạ tầng | ✅ Kiểm tra lại | ⭐ | Đã có hướng dẫn triển khai |
| [13](#m13) | Bảo vệ token bằng Android Keystore | Android | ✅ Đã có | — | Đang dùng |

Thứ tự ưu tiên thể hiện mức rủi ro. Thứ tự thực hiện (có phụ thuộc giữa các mục) nằm ở [file quy tắc, mục 4](QUY-TAC-LIEN-KET-CONG-VIEC.md#4-thứ-tự-thực-hiện).

---

## 🔴 Ưu tiên cao

Các mục ưu tiên cao đã làm xong (xem phần cuối).


---

## 🟠 Ưu tiên trung bình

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

**Hiện trạng:** lớp 1 có quy trình ở [DEPLOYMENT.md](../backend/DEPLOYMENT.md), mục 10 (sao lưu mã hóa, mã hóa ổ đĩa), cần thực hiện trên server. **Quyết định (07/12/2026):** không làm lớp 2, chỉ làm lớp 1. Lớp 2 đánh đổi lớn (phải viết lại tìm kiếm `?q=`, chuyển đổi dữ liệu cũ, mất khóa là mất dữ liệu) mà không chống được kẻ chiếm server và không che trí nhớ AI trong Qdrant. Xem lại nếu có yêu cầu bắt buộc.

---

## 🟡 Ưu tiên thấp

<a id="m9"></a>
### 9. Quản lý secret

**Hiện trạng:** `JWT_SECRET`, `GEMINI_API_KEY`, `DB_PASSWORD` nằm trong `.env` (đã gitignore, repo chỉ chứa `.env.example`). Server từ chối khởi động với `JWT_SECRET` yếu.

**Giải pháp:** Với một máy chủ đơn: `chmod 600 .env`, giới hạn quyền SSH, có quy trình đổi khóa. Chuyển sang Secret Manager (Google, AWS) hoặc Vault khi chạy nhiều máy hoặc nhiều người vận hành.

**Đã làm:** quy trình phân quyền file `.env` và đổi từng khóa ở [DEPLOYMENT.md](../backend/DEPLOYMENT.md), mục 10. Cần thực hiện trên server.

<a id="m16"></a>
### 16. Certificate Pinning

**Vấn đề:** App tin mọi chứng chỉ do CA hệ thống cấp. CA người dùng tự cài mặc định đã không được tin, nên rủi ro còn lại chủ yếu là CA công cộng bị xâm phạm.

**Giải pháp:** Dùng `<pin-set expiration="...">` trong `network_security_config.xml` (áp cho cả hai OkHttp client trong `NetworkClient`).

> [!WARNING]
> - Pin là hash của **public key (SPKI)**. Không pin chứng chỉ lá: server dùng Let's Encrypt, chứng chỉ đổi định kỳ.
> - Luôn có ít nhất một pin dự phòng. Pin sai làm app đã phát hành mất kết nối cho tới khi cập nhật.

**Hiện trạng (07/12/2026): đã chuẩn bị, CHƯA BẬT** vì server production không kết nối được nên không xác minh được chuỗi chứng chỉ.
- Khối `pin-set` nằm sẵn (ở dạng chú thích) trong [network_security_config.xml](../app/app/src/main/res/xml/network_security_config.xml): ISRG Root X1, X2, Root YR, Root YE; `expiration` 01/12/2027. Let's Encrypt đã chuyển sang chuỗi qua Root YR/YE, nên chỉ ghim X1/X2 là chưa đủ.
- Trước khi bật: `bash app/tools/kiem-tra-pin.sh` phải báo ĐẠT. Bật xong, chạy thử bản release trên thiết bị (chưa ai chạy thử cấu hình này ở trạng thái bật).


---

## ✅ Đã vá hoặc đã có

<a id="m2"></a>
### 2. Security Headers

**Đã làm:** `SecurityHeadersMiddleware` trong [middleware.go](../backend/internal/infrastructure/router/middleware.go), đăng ký đầu tiên trong `SetupRouter()` nên cả phản hồi 401, 404 và CORS preflight đều có header. Test: [security_headers_test.go](../backend/internal/infrastructure/router/security_headers_test.go).

**Còn lại:** sau khi deploy, `curl -i https://<tên miền>/healthz` để xác nhận Nginx giữ nguyên header. `includeSubDomains` áp HSTS cho cả tên miền con; bỏ nếu có tên miền con chỉ chạy HTTP.

<a id="m6"></a>
### 6. Giới hạn dữ liệu gửi sang AI

**Đã làm:**
- Chat và lập lịch gửi tối đa 100 task, ưu tiên quá hạn / đến hạn trong 7 ngày, rồi ưu tiên cao ([aicontext](../backend/internal/usecase/aicontext/tasks.go)). `sanitizeActions` đối chiếu đúng danh sách đã gửi.
- [prompt.go](../backend/internal/infrastructure/gemini/prompt.go) cắt độ dài: mô tả 500 ký tự, 10 bước con (100 ký tự mỗi bước), 50 trí nhớ, 200 log mới nhất, tin nhắn lịch sử 2.000 ký tự. Không gửi `user_id`.
- `message` tối đa 2.000 ký tự; ô nhập trong app giới hạn tương ứng ([ChatInputLimit.kt](../app/app/src/main/java/com/example/todoapplication/domain/ChatInputLimit.kt)).

**Lưu ý:** bản app cũ chưa giới hạn ô nhập, gửi quá 2.000 ký tự sẽ nhận lỗi 400. Tài khoản có hơn 100 việc đang mở thì AI không thấy phần còn lại.

<a id="m7"></a>
### 7. Chống Prompt Injection

**Đã làm:**
- Dữ liệu người dùng đóng gói JSON giữa `<user_data>` trong lượt `user`; system instruction ghi rõ đó không phải chỉ dẫn. Áp cho cả bốn lời gọi sinh nội dung (quick add, lập lịch, chat, trích trí nhớ), gồm cả job nền.
- Lọc ký tự điều khiển ở mọi lời gọi Gemini.
- Lịch trình AI trả về chỉ giữ khung đúng giờ, không chồng nhau, `task_id` thuộc danh sách đã gửi (khung không có `task_id` bị bỏ), tối đa 48 khung. Không khung nào hợp lệ thì trả 503 và không lưu.
- Vẫn giữ: AI Coach chỉ đề xuất, người dùng bấm xác nhận.

**Còn lại:**
- Không cách nào chặn hoàn toàn prompt injection, và chưa thử với mô hình Gemini thật.
- Kết quả Quick Add (`priority`, `category`) chưa được server kiểm tra; người dùng xem lại trước khi lưu.
- Nội dung bị chèn vẫn có thể thành trí nhớ dài hạn; người dùng xem và xóa được.

<a id="m20"></a>
### 20. Loại database cục bộ khỏi Auto Backup

**Đã làm:** loại `todo_local.db` (cùng `-wal`, `-shm`) trong [backup_rules.xml](../app/app/src/main/res/xml/backup_rules.xml) và [data_extraction_rules.xml](../app/app/src/main/res/xml/data_extraction_rules.xml) (cả `cloud-backup` và `device-transfer`). Test: [BackupRulesTest.kt](../app/app/src/test/java/com/example/todoapplication/data/local/BackupRulesTest.kt).

**Đánh đổi:** thay đổi chưa đồng bộ không chuyển sang máy mới. Bản sao lưu đã tạo trước đây vẫn còn trên cloud cho tới khi bị ghi đè.

**Còn lại:** kiểm chứng sao lưu rồi khôi phục trên thiết bị thật: chưa đăng nhập thì không có task cũ.

<a id="m1"></a>
### 1. Khóa tài khoản sau nhiều lần đăng nhập sai

**Đã làm:** migration `000012_account_lockout` (đổi từ `000009` vì `feature/phase-1-3` đã dùng số đó) thêm `failed_login_attempts` và `locked_until`. Sai 5 lần liên tiếp thì khóa 15 phút; đăng nhập đúng thì xóa bộ đếm. Tăng bộ đếm và khóa nằm trong **một** câu lệnh SQL (`RegisterFailedLogin` trong [user_repository.go](../backend/internal/infrastructure/db/user_repository.go)) nên các request song song không ghi đè nhau. Sai email, sai mật khẩu và đang bị khóa cùng trả `"Email hoặc mật khẩu không đúng"`; mật khẩu đúng trong lúc khóa vẫn bị từ chối. Khi tài khoản vừa bị khóa, log ghi `auth.account.locked`. Test: [lockout_test.go](../backend/internal/usecase/auth/lockout_test.go).

**Đánh đổi:** người ngoài biết email có thể cố tình khóa tài khoản đó, và lặp lại ngay khi hết khóa để giữ khóa liên tục (giới hạn theo IP chỉ làm chậm: 5 lần/phút mỗi IP). Người dùng thật cũng không được báo là đang bị khóa. Nếu không chấp nhận, thay bằng rate limit theo email (dùng lại `ratelimit.Limiter`, không cần migration). **Quyết định (07/12/2026):** tạm giữ cơ chế khóa để phục vụ kiểm thử; xem lại trước khi mở cho người dùng thật.

**Còn lại:** `/auth/register` trả `409 Email đã được sử dụng` nên vẫn dò được email nào đã đăng ký.

<a id="m3"></a>
### 3. Structured Logging và Audit Trail

**Đã làm:**
- `slog.SetDefault` với handler JSON trong [main.go](../backend/cmd/api/main.go); `log.Printf` còn lại cũng đi qua handler này.
- Log request và phục hồi panic thay cho bộ mặc định của gin ([logging.go](../backend/internal/infrastructure/router/logging.go)): ghi method, mẫu đường dẫn (`/api/v1/tasks/:id`), mã trạng thái, thời gian, IP, `user_id`. Không ghi query string (có thể chứa từ khóa tìm kiếm), body hay header. `/healthz` không ghi.
- Sự kiện bảo mật: `auth.login.success`, `auth.login.failed` (kèm `email_hash`), `auth.account.locked`, `auth.register.success`, `auth.refresh.failed`, `auth.logout`, `auth.password.changed`, `auth.password.change_rejected`.
- Bỏ nội dung người dùng khỏi log: nội dung trí nhớ ([memory.go](../backend/internal/usecase/memory/memory.go)) và phản hồi thô của Gemini trong thông báo lỗi ([gemini.go](../backend/internal/infrastructure/gemini/gemini.go)); chỉ ghi ID và độ dài.

Test: [account_test.go](../backend/internal/infrastructure/router/account_test.go) kiểm log là JSON và không chứa email, mật khẩu, token hay từ khóa tìm kiếm.

**Còn lại:**
- `email_hash` là SHA-256 rút gọn của email để đối chiếu các lần thử vào cùng một tài khoản, không phải cách ẩn danh hoàn toàn.
- Log có IP và `user_id` (dữ liệu cá nhân): đặt thời hạn lưu và xoay vòng log trên server. Chưa có bảng `audit_logs`; chỉ thêm khi cần lưu dài hạn.

<a id="m5"></a>
### 5. Chính sách mật khẩu

**Đã làm:** `validatePassword` ([password.go](../backend/internal/usecase/auth/password.go)) dùng chung cho đăng ký và đổi mật khẩu: tối thiểu 8 ký tự, tối đa 72 byte, chặn mật khẩu chỉ lặp một ký tự và 94 mật khẩu phổ biến (không phân biệt hoa/thường, gồm vài mật khẩu tiếng Việt). Không ép chữ hoa, chữ thường hay chữ số (NIST SP 800-63B). **Không** áp khi đăng nhập nên tài khoản cũ vẫn vào được. Phía app: [PasswordPolicy.kt](../app/app/src/main/java/com/example/todoapplication/domain/PasswordPolicy.kt) kiểm độ dài ngay trên máy, các lỗi còn lại hiện thông báo server trả về.

**Còn lại:** danh sách nhỏ, chỉ chặn các mật khẩu quá hiển nhiên. Muốn chặt hơn thì dùng danh sách lớn hoặc dịch vụ kiểm tra mật khẩu bị lộ (k-anonymity).

<a id="m4"></a>
### 4. Đổi mật khẩu

**Đã làm:** `PUT /api/v1/account/password` (nhóm route đã đăng nhập, giới hạn 5 lần dồn rồi 1 lần/phút mỗi người dùng), body `current_password`, `new_password`. Đổi xong tăng `token_version` nên các thiết bị khác bị từ chối ở lần refresh kế tiếp; thiết bị đang dùng nhận cặp token mới trong phản hồi và app lưu lại ngay. Sai mật khẩu hiện tại trả `400` (không phải `401`, để app không hiểu nhầm là hết phiên). Mật khẩu mới phải khác mật khẩu hiện tại. Lần nhập sai mật khẩu hiện tại được đếm chung với đăng nhập (mục 1), nên kẻ giữ access token bị đánh cắp không thử mật khẩu vô hạn. App: nút **Đổi mật khẩu** trong Cài đặt → Tài khoản. Test: [password_test.go](../backend/internal/usecase/auth/password_test.go), [account_test.go](../backend/internal/infrastructure/router/account_test.go), [SettingsViewModelTest.kt](../app/app/src/test/java/com/example/todoapplication/ui/viewmodel/SettingsViewModelTest.kt).

**Lưu ý:** access token của các thiết bị khác vẫn dùng được tới khi hết hạn (tối đa `ACCESS_TOKEN_TTL`, mặc định 15 phút).

<a id="m12"></a>
### 12. Quét lỗ hổng thư viện

**Đã làm:** chạy `govulncheck ./...` ngày 03/12/2026: 10 lỗ hổng ảnh hưởng tới mã, thuộc bốn thư viện gián tiếp (`golang.org/x/net`, `google.golang.org/grpc`, `golang.org/x/text`, `github.com/quic-go/quic-go`). Đã nâng các thư viện này (kéo theo `golang.org/x/crypto`, `opentelemetry` và vài thư viện khác); quét lại: 0 lỗ hổng, 104 test backend đạt. Thêm [dependabot.yml](../.github/dependabot.yml) (Go, Gradle, GitHub Actions) và workflow [govulncheck.yml](../.github/workflows/govulncheck.yml) chạy khi `backend/` đổi và mỗi tuần một lần.

**Còn lại:**
- Chưa quét thư viện Android; Dependabot cho Gradle sẽ báo.
- Workflow chưa chạy trên GitHub: nó chạy lần đầu khi có pull request hoặc khi nhánh vào `main`.
- Thư viện đã nâng khá nhiều bậc (`grpc` 1.66 → 1.83); cần thử các tính năng gọi Gemini trên môi trường thật trước khi deploy.

<a id="m11"></a>
### 11. Xóa tài khoản

**Đã làm:**
- `DELETE /api/v1/account` (body `password`, dùng chung giới hạn tần suất với đổi mật khẩu) đánh dấu `deleted_at` (migration `000011_soft_delete`) và tăng `token_version`. Sai mật khẩu trả `400` và được đếm vào bộ đếm khóa.
- Tài khoản đang chờ xóa không đăng nhập hay refresh được; email chưa dùng lại được; job AI ngầm bỏ qua.
- Job xóa hẳn ([account_purge.go](../backend/internal/infrastructure/worker/account_purge.go), chạy khi khởi động và mỗi 6 giờ) xử lý tài khoản quá 30 ngày: xóa trí nhớ Qdrant **trước**, rồi xóa dòng `users` (các bảng khác cascade). Qdrant lỗi thì giữ tài khoản để lần sau thử lại. Đặt ở file riêng, không sửa `scheduler.go`.
- App: Cài đặt → Tài khoản → **Xóa tài khoản**, bắt nhập mật khẩu; thành công thì xóa dữ liệu trên máy.

**Còn lại:**
- Access token đã phát vẫn dùng được tối đa `ACCESS_TOKEN_TTL` (15 phút).
- Chưa có chức năng khôi phục trong 30 ngày; người vận hành khôi phục bằng `UPDATE users SET deleted_at = NULL WHERE email = '...'`.
- Google Play còn yêu cầu một đường gửi yêu cầu xóa ngoài app (trang web); chưa có.
- Bản sao lưu database còn dữ liệu của tài khoản đã xóa cho tới khi bản sao đó bị hủy.

<a id="m14"></a>
### 14. Khóa app bằng sinh trắc học

**Đã làm:** công tắc **Khóa ứng dụng** trong Cài đặt → Tài khoản ([AppLock.kt](../app/app/src/main/java/com/example/todoapplication/ui/screens/AppLock.kt)).
- Xác thực bằng vân tay, khuôn mặt hoặc mã khóa màn hình khi mở app, và khi quay lại sau hơn 30 giây ở nền. Bật hay tắt đều phải xác thực.
- Đang khóa thì không dựng nội dung app, nên không có hộp thoại nào nổi lên trên; đường dẫn từ thông báo, shortcut, chia sẻ chờ tới khi mở khóa. Chữ đang sửa dở vẫn còn sau khi mở khóa.
- Chặn chụp màn hình và ảnh thu nhỏ trong Recents (`FLAG_SECURE`).
- Ngoài app: thông báo nhắc việc và hết phiên tập trung không hiện tên việc, không có nút hoàn thành; widget không liệt kê việc.
- Màn khóa có nút **Đăng xuất** làm lối thoát; máy bị gỡ mã khóa thì app tự mở.

Dựa trên bản của `feature/phase-1-3` (cùng đường dẫn và khóa cài đặt), thêm các điểm bản đó còn thiếu.

Test: [AppLockTest.kt](../app/app/src/test/java/com/example/todoapplication/ui/screens/AppLockTest.kt). Đã chạy trên máy ảo API 37 bằng mã PIN (07/12/2026): bật/tắt, khóa lại sau 30 giây, mở nguội, chia sẻ lúc đang khóa, giữ nội dung đang sửa, đăng xuất từ màn khóa, thông báo nhắc việc. Bản release cũng đã thử: hỏi xác thực khi mở, hủy thì ở màn khóa, mở khóa đọc được database mã hóa, tắt được khóa.

**Còn lại:**
- Chưa thử với vân tay/khuôn mặt thật (máy ảo chỉ đặt PIN), và chưa thử trên Android 10 (API 29), nơi dùng `BIOMETRIC_WEAK`.
- Chưa thử widget trên màn hình chính.
- Thông báo tóm tắt buổi sáng vẫn hiện **số lượng** việc.
- Đây là khóa ở giao diện; dữ liệu trên đĩa do mục 15 bảo vệ.

<a id="m15"></a>
### 15. Mã hóa database cục bộ

**Đã làm:** SQLCipher (`net.zetetic:sqlcipher-android` 4.10.0).
- Khóa 32 byte ngẫu nhiên, bọc bằng khóa AES-GCM trong Android Keystore ([DatabaseKeyStore.kt](../app/app/src/main/java/com/example/todoapplication/data/local/DatabaseKeyStore.kt)); file khóa bị loại khỏi sao lưu.
- Database của bản cũ được chuyển sang bản mã hóa bằng `sqlcipher_export`, giữ nguyên dữ liệu kể cả thay đổi chưa đồng bộ; bản gốc chỉ bị thay sau khi bản mới mở được ([DatabaseEncryption.kt](../app/app/src/main/java/com/example/todoapplication/data/local/DatabaseEncryption.kt)).
- Mất khóa: tạo database mới, tải lại từ server, báo cho người dùng một lần.

Test: [DatabaseEncryptionTest.kt](../app/app/src/androidTest/java/com/example/todoapplication/data/local/DatabaseEncryptionTest.kt) cùng `MigrationTest`, `SyncEngineTest` (19 test trên máy ảo, 07/12/2026); đã thử nâng cấp từ bản cũ lúc offline (không mất việc chưa đồng bộ) và chạy bản release đã minify.

**Còn lại:** mã hóa chống việc đọc file database, không chống được kẻ chiếm quyền ngay trong tiến trình app (thiết bị root có hook). Việc chuyển đổi chạy một lần ở lần mở đầu sau khi nâng cấp, chưa đo với database lớn. Chưa thử trên Android 10 (API 29). APK lớn thêm do thư viện native.

<a id="m17"></a>
### 17. Phát hiện thiết bị root

**Đã làm:** RootBeer 0.1.1, chỉ cảnh báo một lần, không chặn ([RootWarning.kt](../app/app/src/main/java/com/example/todoapplication/security/RootWarning.kt)).

**Còn lại:** kiểm tra phía client vượt qua được, không coi là lớp bảo vệ. Trên máy ảo không root không hiện cảnh báo; chiều "máy đã root" mới có unit test cho logic, chưa thử trên thiết bị root thật. Một số máy tùy biến có thể bị báo nhầm.

<a id="m18"></a>
### 18. Kiểm tra chủ sở hữu khi xóa trí nhớ AI

**Lỗi đã vá:** `DELETE /ai/memories/:id` trước đây xóa theo `id` mà không kiểm tra chủ sở hữu.

**Cách vá:** `MemoryRepository.Delete(ctx, userID, id)` ([memory.go](../backend/internal/domain/memory.go)); [qdrant.go](../backend/internal/infrastructure/qdrant/qdrant.go) xóa theo bộ lọc `has_id` và `user_id`. Xóa ID không thuộc mình vẫn trả thành công. Test: [memory_delete_test.go](../backend/internal/infrastructure/router/memory_delete_test.go).

**Còn lại:** test dùng Qdrant giả lập, chưa chạy trên Qdrant thật. Trước hoặc ngay sau khi deploy, xóa thử một trí nhớ trong app và xác nhận nó biến mất.

<a id="m19"></a>
### 19. Đóng cổng database, bắt buộc mật khẩu DB

**Lỗi đã vá:** [docker-compose.prod.yml](../backend/docker-compose.prod.yml) trước đây mở các cổng database và API trên mọi giao diện mạng, và dùng mật khẩu mặc định nếu thiếu `DB_PASSWORD`.

**Cách vá:** mọi cổng chỉ mở trên `127.0.0.1` (API đổi được bằng `API_BIND`); thiếu `DB_PASSWORD` thì Compose từ chối chạy.

**Còn lại trên server:**
1. Đổi mật khẩu trong database nếu đang dùng giá trị mặc định (xem [DEPLOYMENT.md](../backend/DEPLOYMENT.md), mục 3). Compose chỉ kiểm tra biến có giá trị, không kiểm tra độ mạnh.
2. Deploy, rồi từ máy khác xác nhận không kết nối được tới `5432`, `6333`, `6334`, `8080`.

<a id="m10"></a>
### 10. HTTPS/TLS

**Hiện trạng:** [DEPLOYMENT.md](../backend/DEPLOYMENT.md) hướng dẫn Nginx + Let's Encrypt, redirect HTTP → HTTPS. App dùng `https://` và bản release chặn HTTP.

**Còn lại:** kiểm tra trên server thật (TLS 1.2/1.3, `certbot renew --dry-run`) và deploy cấu hình cổng ở mục 19.

<a id="m13"></a>
### 13. Bảo vệ token bằng Android Keystore

**Hiện trạng:** [SessionManager.kt](../app/app/src/main/java/com/example/todoapplication/data/repository/SessionManager.kt) lưu access token, refresh token và thông tin người dùng trong `EncryptedSharedPreferences`, khóa chính nằm trong Android Keystore. Không cần làm thêm.

**Theo dõi:** thư viện `androidx.security:security-crypto` (đang dùng `1.1.0-alpha06`) đã bị Google đánh dấu deprecated ở các bản sau. Khi thay, chuyển sang dùng Keystore trực tiếp và giữ được phiên đăng nhập hiện có.
