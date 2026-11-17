# Đề xuất cải thiện Bảo mật

> Phân tích dựa trên mã nguồn hiện tại. Mỗi mục gồm **vấn đề**, **giải pháp** và **độ ưu tiên**.

---

## Tóm tắt

| # | Đề xuất | Phạm vi | Ưu tiên | Độ khó |
|---|---|---|---|---|
| 1 | Khóa tài khoản sau nhiều lần đăng nhập sai | Backend | 🔴 Cao | ⭐⭐ |
| 2 | Security Headers (HTTP) | Backend | 🔴 Cao | ⭐ |
| 3 | Structured Logging & Audit Trail | Backend | 🔴 Cao | ⭐⭐ |
| 4 | Đổi mật khẩu với xác minh mật khẩu cũ | Backend | 🟠 Trung bình | ⭐⭐ |
| 5 | Xác thực độ mạnh mật khẩu | Backend | 🟠 Trung bình | ⭐ |
| 6 | Giới hạn độ dài AI prompt | Backend | 🟠 Trung bình | ⭐ |
| 7 | Prompt Injection Guard | Backend | 🟠 Trung bình | ⭐⭐ |
| 8 | Mã hóa dữ liệu nhạy cảm trong DB | Backend | 🟠 Trung bình | ⭐⭐⭐ |
| 9 | Secret Manager thay cho file `.env` | Backend | 🟠 Trung bình | ⭐⭐ |
| 10 | HTTPS / TLS | Backend | 🟡 Thấp | ⭐⭐ |
| 11 | Soft Delete tài khoản | Backend | 🟡 Thấp | ⭐⭐ |
| 12 | Dependency Vulnerability Scanning | Backend | 🟡 Thấp | ⭐ |
| 13 | Android Keystore | Android | 🔴 Cao | ⭐⭐ |
| 14 | Xác thực sinh trắc học (Biometric) | Android | 🔴 Cao | ⭐⭐ |
| 15 | Mã hóa database cục bộ (AES-256-GCM) | Android | 🟠 Trung bình | ⭐⭐ |
| 16 | Certificate Pinning | Android | 🟠 Trung bình | ⭐⭐ |
| 17 | Root / Jailbreak Detection | Android | 🟡 Thấp | ⭐ |

---

## Backend

### 1. 🔴 Khóa tài khoản sau nhiều lần đăng nhập sai

**Vấn đề:** Rate limiter hiện chặn theo IP — kẻ tấn công dùng botnet (nhiều IP) vẫn brute-force được một email cụ thể mà không bị chặn.

**Giải pháp:** Thêm đếm thất bại theo email vào bảng `users`, khóa 15 phút sau 5 lần sai liên tiếp, reset khi đăng nhập thành công.

```sql
-- Migration 000009
ALTER TABLE users
  ADD COLUMN failed_login_attempts INT NOT NULL DEFAULT 0,
  ADD COLUMN locked_until TIMESTAMP WITH TIME ZONE;
```

```go
// auth.go — sau khi bcrypt thất bại:
u.userRepo.IncrementFailedAttempts(ctx, user.ID)
if user.FailedAttempts+1 >= 5 {
    u.userRepo.LockUntil(ctx, user.ID, time.Now().Add(15*time.Minute))
    return nil, domain.ErrAccountLocked
}
```

> [!IMPORTANT]
> Luôn trả thông báo chung `"Email hoặc mật khẩu không đúng"` cho cả hai trường hợp — không để lộ tài khoản có tồn tại hay không.

---

### 2. 🔴 Security Headers (HTTP)

**Vấn đề:** Backend chưa gửi các HTTP security header tiêu chuẩn, cần thiết khi có web client hoặc bị kiểm tra bảo mật.

**Giải pháp:** Thêm middleware vào `middleware.go`:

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

> [!TIP]
> Chỉ ~10 dòng code, không phụ thuộc gì mới — nên làm ngay.

---

### 3. 🔴 Structured Logging & Audit Trail

**Vấn đề:** Log hiện dùng `log.Printf` thuần, chỉ ghi lỗi API. Không có log sự kiện bảo mật theo format máy đọc được.

**Giải pháp:** Dùng `log/slog` (Go 1.21+) ghi JSON cho các sự kiện quan trọng:

```go
slog.Info("auth.login.success", "user_id", userID, "ip", clientIP)
slog.Warn("auth.login.failed",  "email", input.Email, "ip", clientIP)
slog.Warn("auth.login.locked",  "email", input.Email, "locked_until", lockedUntil)
```

Tùy chọn thêm bảng `audit_logs` trong DB khi cần lưu trữ dài hạn hoặc compliance.

---

### 4. 🟠 Đổi mật khẩu với xác minh mật khẩu cũ

**Vấn đề:** Chưa có endpoint `PUT /auth/password`. Kẻ chiếm phiên có thể đổi mật khẩu mà không cần biết mật khẩu cũ.

**Giải pháp:** Thêm endpoint yêu cầu mật khẩu cũ, sau khi đổi tăng `token_version` để vô hiệu toàn bộ phiên cũ:

```go
func (u *AuthUseCase) ChangePassword(ctx context.Context, userID string, old, new string) error {
    user, _ := u.userRepo.GetByID(ctx, userID)
    if err := bcrypt.CompareHashAndPassword([]byte(user.PasswordHash), []byte(old)); err != nil {
        return domain.ErrInvalidCredentials
    }
    newHash, _ := bcrypt.GenerateFromPassword([]byte(new), bcrypt.DefaultCost)
    return u.userRepo.UpdatePasswordAndIncrementVersion(ctx, userID, string(newHash))
}
```

---

### 5. 🟠 Xác thực độ mạnh mật khẩu

**Vấn đề:** Validation hiện chỉ kiểm tra `min=6` — mật khẩu `"123456"` hoàn toàn hợp lệ.

**Giải pháp:** Thêm kiểm tra ít nhất 1 chữ hoa, 1 chữ thường, 1 chữ số trong `Register()` và `ChangePassword()`:

```go
func validatePasswordStrength(password string) error {
    var hasUpper, hasLower, hasDigit bool
    for _, r := range password {
        switch {
        case unicode.IsUpper(r): hasUpper = true
        case unicode.IsLower(r): hasLower = true
        case unicode.IsDigit(r): hasDigit = true
        }
    }
    if !hasUpper || !hasLower || !hasDigit {
        return domain.NewValidationError("Mật khẩu phải có ít nhất 1 chữ hoa, 1 chữ thường và 1 chữ số")
    }
    return nil
}
```

---

### 6. 🟠 Giới hạn độ dài AI prompt

**Vấn đề:** Trường `message` trong AI Chat không có `max=` — người dùng có thể gửi tin nhắn vô hạn, tăng chi phí token Gemini.

**Giải pháp:**

```go
type ChatInput struct {
    Message   string `json:"message"    binding:"required,max=2000"`
    LocalTime string `json:"local_time" binding:"omitempty,max=35"`
}
```

---

### 7. 🟠 Prompt Injection Guard

**Vấn đề:** Nội dung người dùng đưa thẳng vào prompt Gemini, kẻ tấn công có thể gửi lệnh điều khiển AI (`"Ignore all previous instructions..."`).

**Giải pháp:** Sanitize ký tự điều khiển trước khi nhét vào prompt, và luôn tách dữ liệu user sang `user` turn (không phải system prompt):

```go
func sanitizeForPrompt(s string) string {
    return strings.TrimSpace(strings.Map(func(r rune) rune {
        if r < 32 && r != '\n' && r != '\t' { return -1 }
        return r
    }, s))
}
```

> [!NOTE]
> Lớp bảo vệ quan trọng nhất đã có: AI chỉ được đề xuất, người dùng phải bấm xác nhận ✅.

---

### 8. 🟠 Mã hóa dữ liệu nhạy cảm trong DB (At-rest Encryption)

**Vấn đề:** Email và tên người dùng lưu dạng plaintext — nếu DB bị dump, toàn bộ thông tin cá nhân bị lộ.

**Giải pháp:** Mã hóa cột nhạy cảm bằng AES-256-GCM trước khi INSERT, giải mã khi SELECT. Khóa mã hóa lưu tách biệt qua Secret Manager:

```go
func encrypt(plaintext, key []byte) ([]byte, error) { /* AES-256-GCM */ }
func decrypt(ciphertext, key []byte) ([]byte, error) { /* AES-256-GCM */ }
```

Biến môi trường mới: `DB_ENCRYPTION_KEY` (32 byte).

---

### 9. 🟠 Secret Manager thay cho file `.env`

**Vấn đề:** `JWT_SECRET`, `GEMINI_API_KEY` lưu trong `.env` — dễ bị lộ qua git hoặc truy cập file hệ thống.

**Giải pháp:** Thay bằng dịch vụ quản lý secret chuyên dụng:
- **Google Secret Manager** — nếu deploy trên GCP
- **HashiCorp Vault** — tự host
- **AWS Secrets Manager** — nếu deploy trên AWS

---

### 10. 🟡 HTTPS / TLS

**Vấn đề:** Backend expose HTTP thuần, kết nối chưa được mã hóa nếu chưa có reverse proxy.

**Giải pháp:** Cấu hình Nginx + Let's Encrypt (Certbot), redirect toàn bộ HTTP → HTTPS, dùng TLS 1.2/1.3.

---

### 11. 🟡 Soft Delete tài khoản

**Vấn đề:** Chưa có cơ chế xóa tài khoản — không đáp ứng quyền "right to erasure" và dữ liệu cũ tích tụ trong DB.

**Giải pháp:** Thêm cột `deleted_at`, xóa cứng sau 30 ngày bằng background job:

```sql
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;
```

---

### 12. 🟡 Dependency Vulnerability Scanning

**Vấn đề:** Không có quy trình tự động phát hiện thư viện Go có lỗ hổng bảo mật.

**Giải pháp:** Tích hợp `govulncheck` vào CI/CD pipeline:

```bash
go install golang.org/x/vuln/cmd/govulncheck@latest
govulncheck ./...
```

---

## Android

### 13. 🔴 Android Keystore — Bảo vệ khóa mật mã

**Vấn đề:** Token và khóa mã hóa lưu trong bộ nhớ thường có thể bị trích xuất khi thiết bị bị root hoặc app bị decompile.

**Giải pháp:** Lưu trong Android Keystore (TEE/Secure Enclave) — không thể xuất khóa ra ngoài:

```kotlin
val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
keyGenerator.init(
    KeyGenParameterSpec.Builder("todo_key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .build()
)
```

---

### 14. 🔴 Xác thực sinh trắc học (Biometric Authentication)

**Vấn đề:** App chưa yêu cầu xác thực danh tính khi mở — ai cầm điện thoại cũng truy cập được.

**Giải pháp:** Yêu cầu vân tay/khuôn mặt khi mở app hoặc trước thao tác nhạy cảm, hỗ trợ PIN thiết bị dự phòng:

```kotlin
val promptInfo = BiometricPrompt.PromptInfo.Builder()
    .setTitle("Xác thực để mở TaskFlow")
    .setAllowedAuthenticators(
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL
    ).build()
biometricPrompt.authenticate(promptInfo)
```

---

### 15. 🟠 Mã hóa database cục bộ (AES-256-GCM)

**Vấn đề:** Dữ liệu task lưu offline trong Room Database không được mã hóa — thiết bị mất hoặc bị root có thể đọc được.

**Giải pháp:** Dùng **SQLCipher for Android** (mã hóa toàn bộ DB) hoặc **EncryptedSharedPreferences** (Jetpack Security) cho token:

```kotlin
val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
val encryptedPrefs = EncryptedSharedPreferences.create(
    context, "secure_prefs", masterKey,
    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
)
```

---

### 16. 🟠 Certificate Pinning

**Vấn đề:** App tin tưởng mọi chứng chỉ TLS hợp lệ — kẻ tấn công dùng corporate proxy hoặc fake CA vẫn MITM được.

**Giải pháp:** Ghim SHA-256 của chứng chỉ server vào app qua OkHttp:

```kotlin
val certificatePinner = CertificatePinner.Builder()
    .add("api.yourdomain.com", "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
    .build()
val client = OkHttpClient.Builder().certificatePinner(certificatePinner).build()
```

> [!WARNING]
> Phải cập nhật pin mỗi khi gia hạn chứng chỉ TLS, nếu không app mất kết nối.

---

### 17. 🟡 Root / Jailbreak Detection

**Vấn đề:** Môi trường root có thể bypass Keystore, đọc bộ nhớ app và hook API hệ thống.

**Giải pháp:** Dùng thư viện **RootBeer**, khi phát hiện root thì cảnh báo hoặc tắt tính năng nhạy cảm:

```kotlin
if (RootBeer(context).isRooted) {
    // Hiển thị cảnh báo hoặc tắt tính năng nhạy cảm
}
```

---

## Lộ trình đề xuất

```mermaid
flowchart LR
    P1["🔴 Tuần 1\nSecurity Headers\nAI prompt limit\nAndroid Keystore\nBiometric Auth"]
    P2["🔴 Tuần 2\nAccount Lockout\nStructured Logging"]
    P3["🟠 Tuần 3-4\nĐổi mật khẩu\nPassword strength\nMã hóa DB local\nCertificate Pinning"]
    P4["🟠 Tháng 2\nAt-rest Encryption\nSecret Manager\nPrompt Injection Guard"]
    P5["🟡 Dài hạn\nHTTPS/TLS\nRoot Detection\nSoft Delete\nDep. Scanning"]

    P1 --> P2 --> P3 --> P4 --> P5
```

> [!CAUTION]
> Bắt đầu với các mục **độ khó thấp + tác động cao** (mục 2, 6, 13, 14) trước để có kết quả nhanh. Không cần và không nên triển khai tất cả cùng lúc.
