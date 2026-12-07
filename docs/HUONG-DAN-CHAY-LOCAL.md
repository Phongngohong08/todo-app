# Hướng dẫn Cài đặt & Chạy Ứng dụng Cục bộ (Local Development Guide)

Tài liệu này cung cấp hướng dẫn chi tiết từng bước để thiết lập môi trường, khởi chạy và kiểm thử toàn bộ hệ sinh thái **TaskFlow AI** (bao gồm Backend Go và Ứng dụng Android) ngay trên máy tính cục bộ.

---

## 📑 Mục lục
1. [Yêu cầu hệ thống & Công cụ cần thiết](#1-yêu-cầu-hệ-thống--công-cụ-cần-thiết)
2. [Cấu trúc dự án](#2-cấu-trúc-dự-án)
3. [Khởi chạy Backend (Go + PostgreSQL + Qdrant)](#3-khởi-chạy-backend-go--postgresql--qdrant)
   - [3.1 Cấu hình biến môi trường (.env)](#31-cấu-hình-biến-môi-trường-env)
   - [3.2 Cách 1: Khởi chạy toàn bộ bằng Docker Compose (Khuyên dùng)](#32-cách-1-khởi-chạy-toàn-bộ-bằng-docker-compose-khuyên-dùng)
   - [3.3 Cách 2: Khởi chạy Native Go trực tiếp](#33-cách-2-khởi-chạy-native-go-trực-tiếp)
   - [3.4 Kiểm tra trạng thái máy chủ Backend](#34-kiểm-tra-trạng-thái-máy-chủ-backend)
4. [Khởi chạy Ứng dụng Android (Kotlin + Jetpack Compose)](#4-khởi-chạy-ứng-dụng-android-kotlin--jetpack-compose)
   - [4.1 Cấu hình Android SDK (local.properties)](#41-cấu-hình-android-sdk-localproperties)
   - [4.2 Cấu hình địa chỉ IP kết nối Backend (NetworkClient.kt)](#42-cấu-hình-địa-chỉ-ip-kết-nối-backend-networkclientkt)
   - [4.3 Khởi chạy bằng Android Studio](#43-khởi-chạy-bằng-android-studio)
   - [4.4 Build và cài đặt APK qua dòng lệnh (CLI)](#44-build-và-cài-đặt-apk-qua-dòng-lệnh-cli)
5. [Chạy Kiểm thử tự động (Automated Unit Tests)](#5-chạy-kiểm-thử-tự-động-automated-unit-tests)
   - [5.1 Test Backend (Go)](#51-test-backend-go)
   - [5.2 Test Android (Kotlin)](#52-test-android-kotlin)
6. [Kịch bản Kiểm thử Tính năng (Manual QA Checklist)](#6-kịch-bản-kiểm-thử-tính-năng-manual-qa-checklist)
7. [Xử lý sự cố thường gặp (Troubleshooting)](#7-xử-lý-sự-cố-thường-gặp-troubleshooting)

---

## 1. Yêu cầu hệ thống & Công cụ cần thiết

Để chạy đầy đủ cả Backend và App Android, máy tính của bạn cần có:

* **Docker & Docker Compose**: Để chạy PostgreSQL 15, Qdrant Vector DB và API Server container hóa.
* **Android Studio**: Bản Iguana / Koala / Ladybug trở lên.
* **Java Development Kit (JDK)**: JDK 17 hoặc JDK 21 (Android Studio đi kèm sẵn `jbr` phiên bản 21).
* **Android SDK**: `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`.
* **Git**: Để quản lý phiên bản mã nguồn.
* *(Tùy chọn)* **Go 1.24+**: Nếu bạn muốn chạy native mã Go mà không dùng Docker.
* *(Tùy chọn)* **Google Gemini API Key**: Để sử dụng đầy đủ các tính năng AI (Lập lịch thông minh, AI Coach, phân tích thói quen).

---

## 2. Cấu trúc dự án

Dự án bao gồm hai phần chính:

```
todo-app/
├── backend/          # Mã nguồn Backend viết bằng Golang (Clean Architecture / DDD)
│   ├── cmd/api/      # Entrypoint RESTful API server & background scheduler
│   ├── internal/     # Core nghiệp vụ: domain, usecase, infrastructure
│   ├── migrations/   # File SQL Migration cho PostgreSQL (tự áp khi khởi động)
│   ├── docker-compose.prod.yml  # File compose chạy full stack: Postgres, Qdrant, API
│   ├── docker-compose.yml       # File compose chạy chỉ DB (dành cho dev native Go)
│   └── .env          # Biến môi trường Backend
├── app/              # Mã nguồn Ứng dụng Android (Offline-first, MVVM)
│   ├── app/src/      # Source code Kotlin Compose, Room DB, WorkManager sync
│   ├── gradle/       # Gradle wrapper & version catalog (libs.versions.toml)
│   └── local.properties # Đường dẫn Android SDK trên máy
└── docs/             # Tài liệu dự án
    ├── HUONG-DAN-SU-DUNG.md     # Tài liệu tính năng cho người dùng cuối
    └── HUONG-DAN-CHAY-LOCAL.md   # Tài liệu hướng dẫn chạy local này
```

---

## 3. Khởi chạy Backend (Go + PostgreSQL + Qdrant)

### 3.1 Cấu hình biến môi trường (.env)

Tạo file `.env` tại thư mục [backend/.env](file:///d:/Documents/Lap_trinh/todo-app/backend/.env) dựa trên file mẫu [.env.example](file:///d:/Documents/Lap_trinh/todo-app/backend/.env.example). 

Các biến quan trọng nhất cần lưu ý:
```ini
# Cổng API
PORT=8080

# Mở cổng API cho thiết bị khác trong mạng (điện thoại thật, Genymotion) khi chạy bằng
# docker-compose.prod.yml. Chỉ dùng máy ảo Android Studio (AVD) thì để trống.
API_BIND=

# BẮT BUỘC: Chuỗi bí mật >= 32 ký tự dùng để ký JWT.
# Nếu để trống hoặc quá ngắn, API sẽ từ chối khởi động.
JWT_SECRET=dbd0f20b223ad384244bf842fe65380526a12a21bd42caef72b98c836ba98853

# Thời hạn token
ACCESS_TOKEN_TTL=15m
REFRESH_TOKEN_TTL=720h

# Múi giờ người dùng (giờ chạy job phân tích ngầm 01:00/04:00 AM)
APP_TIMEZONE=Asia/Ho_Chi_Minh

# Tự động chạy migration khi khởi động
AUTO_MIGRATE=true

# Thông tin cơ sở dữ liệu
# Lưu ý: Khi chạy full stack Docker Compose, DB_HOST=postgres và QDRANT_HOST=qdrant
# Khi chạy go run trực tiếp trên máy, sửa thành localhost
DB_HOST=postgres
DB_PORT=5432
DB_USER=postgres
DB_PASSWORD=postgrespassword
DB_NAME=todo_db

# Qdrant Vector DB
QDRANT_HOST=qdrant
QDRANT_PORT=6333

# Gemini API Key (Bắt buộc nếu muốn dùng AI Coach, Daily Planning)
GEMINI_API_KEY=
GEMINI_MODEL=gemini-2.5-flash
```

> [!TIP]
> Bạn có thể tạo `JWT_SECRET` ngẫu nhiên an toàn bằng lệnh PowerShell:
> ```powershell
> -join ((1..32) | ForEach-Object { "{0:x2}" -f (Get-Random -Max 256) })
> ```

---

### 3.2 Cách 1: Khởi chạy toàn bộ bằng Docker Compose (Khuyên dùng)

Đây là cách đơn giản và đồng nhất nhất, tự động dựng cả **PostgreSQL 15**, **Qdrant Vector DB** và **API Server**:

1. Mở terminal và chuyển vào thư mục backend:
   ```powershell
   cd d:\Documents\Lap_trinh\todo-app\backend
   ```
2. Khởi chạy toàn bộ cụm dịch vụ:
   ```powershell
   docker compose -f docker-compose.prod.yml up -d --build
   ```
3. Xem trạng thái các container:
   ```powershell
   docker compose -f docker-compose.prod.yml ps
   ```
   Bạn sẽ thấy 3 container (cổng database chỉ truy cập được từ chính máy này; cổng API theo `API_BIND`):
   * `prod-postgres`: Đang lắng nghe ở port `5432` *(Healthy)*.
   * `prod-qdrant`: Đang lắng nghe ở port `6333` và `6334`.
   * `prod-api`: Đang lắng nghe ở port `8080` *(Healthy)*.

4. Xem logs của API:
   ```powershell
   docker compose -f docker-compose.prod.yml logs -f api
   ```
   > Hệ thống tự động áp dụng toàn bộ database migrations từ `migrations/*.up.sql` vào cơ sở dữ liệu ngay khi khởi động.

5. Dừng các dịch vụ khi không dùng:
   ```powershell
   docker compose -f docker-compose.prod.yml down
   ```

---

### 3.3 Cách 2: Khởi chạy Native Go trực tiếp

Nếu bạn muốn debug trực tiếp mã nguồn Go trong IDE (như VS Code hoặc Goland):

1. Chỉ chạy **Postgres** và **Qdrant** qua file `docker-compose.yml`:
   ```powershell
   cd d:\Documents\Lap_trinh\todo-app\backend
   docker compose up -d
   ```
2. Trong tệp `.env`, đổi `DB_HOST` và `QDRANT_HOST` về `localhost`:
   ```ini
   DB_HOST=localhost
   QDRANT_HOST=localhost
   ```
3. Tải dependencies và chạy API:
   ```powershell
   go mod download
   go run ./cmd/api
   ```

---

### 3.4 Kiểm tra trạng thái máy chủ Backend

Kiểm tra endpoint kiểm tra sức khỏe của API:
```powershell
curl http://localhost:8080/healthz
```
Kết quả trả về HTTP `200 OK`:
```json
{"status":"ok"}
```

Thử nghiệm đăng ký tài khoản mẫu:
```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/auth/register" -Method Post -ContentType "application/json" -Body '{"name":"Tester","email":"tester@example.com","password":"Tester-2026-Xk9"}'
```

Mật khẩu tối thiểu 8 ký tự và không được nằm trong danh sách mật khẩu phổ biến (ví dụ `password123` bị từ chối).

Thử nghiệm đăng nhập:
```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/auth/login" -Method Post -ContentType "application/json" -Body '{"email":"tester@example.com","password":"Tester-2026-Xk9"}'
```

---

### 3.5 Nạp dữ liệu mẫu (chỉ máy phát triển)

Script [backend/seed/dev_seed.sql](../backend/seed/dev_seed.sql) tạo ba tài khoản thử kèm công việc, lịch sử, chat và lịch trình hôm nay. Mật khẩu do bạn đặt khi chạy (8–72 ký tự).

```powershell
cd d:\Documents\Lap_trinh\todo-app\backend
docker cp seed/dev_seed.sql prod-postgres:/tmp/dev_seed.sql
docker exec prod-postgres psql -U postgres -d todo_db -v confirm_dev_seed=yes -v "seed_password=<mật khẩu>" -f /tmp/dev_seed.sql
```

| Tài khoản | Dùng để thử |
|---|---|
| `an@example.test` | Các tính năng thường ngày: quá hạn, hôm nay, việc lặp, bước con, thống kê |
| `binh@example.test` | Phân quyền: không thấy dữ liệu của tài khoản khác |
| `nhieu-viec@example.test` | 150 việc đang mở |

Chạy lại sẽ xóa và tạo mới ba tài khoản này; tài khoản khác giữ nguyên. **Không chạy trên server thật.**

---

## 4. Khởi chạy Ứng dụng Android (Kotlin + Jetpack Compose)

### 4.1 Cấu hình Android SDK (local.properties)

Tạo tệp [app/local.properties](file:///d:/Documents/Lap_trinh/todo-app/app/local.properties) (nếu chưa có) và trỏ tới thư mục chứa Android SDK trên máy tính:

```properties
sdk.dir=D\:\\Android\\Sdk
```
*(Thay thế bằng đường dẫn SDK thực tế trên máy tính của bạn, lưu ý sử dụng dấu gạch chéo ngược `\\` để escape ký tự `:` trên Windows).*

---

### 4.2 Cấu hình địa chỉ IP kết nối Backend (NetworkClient.kt)

Mở tệp [app/app/src/main/java/com/example/todoapplication/data/api/NetworkClient.kt](file:///d:/Documents/Lap_trinh/todo-app/app/app/src/main/java/com/example/todoapplication/data/api/NetworkClient.kt#L20) và cấu hình lại `BASE_URL`:

> [!IMPORTANT]
> Tuyệt đối **không** dùng `http://localhost:8080` trên thiết bị Android, vì `localhost` trên Android sẽ trỏ về chính máy ảo/điện thoại chứ không phải máy tính chạy backend.

* **Khi chạy trên Máy ảo Android Studio (AVD):**
  ```kotlin
  private const val BASE_URL = "http://10.0.2.2:8080/api/v1/"
  ```
  *(Địa chỉ `10.0.2.2` là alias đặc biệt của trình giả lập Android trỏ về card mạng loopback của máy tính host).*

* **Khi chạy trên Máy ảo Genymotion:**
  ```kotlin
  private const val BASE_URL = "http://10.0.3.2:8080/api/v1/"
  ```

* **Khi chạy trên Điện thoại Android thật (cùng mạng Wi-Fi):**
  1. Mở PowerShell trên máy tính, gõ `ipconfig` để lấy địa chỉ IPv4 của Wi-Fi (ví dụ: `10.0.6.4` hoặc `192.168.1.15`).
  2. Cấu hình:
     ```kotlin
     private const val BASE_URL = "http://10.0.6.4:8080/api/v1/"
     ```
  3. Đặt `API_BIND=0.0.0.0` trong `backend/.env` rồi chạy lại `docker compose -f docker-compose.prod.yml up -d` (mặc định API chỉ nghe ở `127.0.0.1`).
  4. Kiểm tra tệp [app/app/src/debug/res/xml/network_security_config.xml](file:///d:/Documents/Lap_trinh/todo-app/app/app/src/debug/res/xml/network_security_config.xml), đảm bảo IP máy tính của bạn đã được cho phép truy cập HTTP không mã hóa (Cleartext Traffic).

---

### 4.3 Khởi chạy bằng Android Studio

1. Mở **Android Studio**.
2. Chọn **Open** và duyệt tới thư mục: `d:\Documents\Lap_trinh\todo-app\app`.
3. Chờ Android Studio đồng bộ xong Gradle (Sync Project with Gradle Files).
4. Khởi động một thiết bị ảo trong **Device Manager** (hoặc cắm điện thoại thật đã bật *USB Debugging*).
5. Nhấn nút **Run 'app'** (phím tắt `Shift + F10`).

---

### 4.4 Build và cài đặt APK qua dòng lệnh (CLI)

Nếu bạn không muốn mở Android Studio:

1. Thiết lập biến môi trường trỏ đến JDK và Android SDK:
   ```powershell
   $env:JAVA_HOME = "D:\androi\jbr"
   $env:ANDROID_HOME = "D:\Android\Sdk"
   cd d:\Documents\Lap_trinh\todo-app\app
   ```
2. Build bản Debug APK:
   ```powershell
   .\gradlew.bat assembleDebug
   ```
   File APK thành phẩm sẽ nằm tại:
   `app/build/outputs/apk/debug/app-debug.apk`

3. Cài đặt trực tiếp lên máy ảo hoặc điện thoại đang kết nối qua ADB:
   ```powershell
   & "D:\Android\Sdk\platform-tools\adb.exe" install -r app/build/outputs/apk/debug/app-debug.apk
   ```

---

## 5. Chạy Kiểm thử tự động (Automated Unit Tests)

Dự án được xây dựng với hệ thống Unit Test chặt chẽ nhằm đảm bảo logic nghiệp vụ giữa Client và Server đồng nhất tuyệt đối (đặc biệt là thuật toán tính task lặp và UUIDv3).

### 5.1 Test Backend (Go)

Chạy toàn bộ bài test Backend bằng Docker:
```powershell
docker run --rm -v "${PWD}/backend:/app" -w /app golang:1.26-alpine go test ./...
```
Hoặc nếu chạy native:
```powershell
cd backend
go test -v ./...
```
Bộ test bao gồm:
* `internal/usecase/task`: Kiểm tra việc tính hạn kế tiếp của việc lặp lại (theo giờ VN/UTC, bỏ qua hạn quá khứ, kẹp cuối tháng).
* `internal/usecase/auth`: Kiểm tra mã hóa mật khẩu bcrypt, sinh & thu hồi refresh token.
* `internal/infrastructure/ratelimit`: Kiểm tra giới hạn tần suất gọi API.
* `internal/infrastructure/router`: Kiểm tra các router endpoint và JWT middleware.

---

### 5.2 Test Android (Kotlin)

Chạy 89 bài unit test của ứng dụng Android bằng Gradle:
```powershell
$env:JAVA_HOME = "D:\androi\jbr"
$env:ANDROID_HOME = "D:\Android\Sdk"
cd d:\Documents\Lap_trinh\todo-app\app
.\gradlew.bat testDebugUnitTest
```
Hoặc trong Android Studio: Chuột phải vào thư mục `app/src/test` -> Chọn **Run 'Tests in 'test''**.

Báo cáo chi tiết dạng HTML sẽ được sinh ra tại:
[app/app/build/reports/tests/testDebugUnitTest/index.html](file:///d:/Documents/Lap_trinh/todo-app/app/app/build/reports/tests/testDebugUnitTest/index.html)

Bộ test bao gồm:
* `QuickAddParserTest`: Kiểm thử khả năng tách tự động ngày, giờ, mức ưu tiên `!cao`, `#tag` danh mục từ tiếng Việt tự nhiên.
* `RecurrenceRulesTest`: Kiểm tra quy tắc sinh task lặp khớp với vector kiểm thử của Backend Go.
* `TaskListLogicTest` & `PlanLogicTest`: Kiểm tra logic nhóm việc, gợi ý việc cần làm và phân chia khung giờ.
* `TaskListViewModelTest`: Kiểm tra luồng dữ liệu một chiều (UDF) và StateFlow.

---

## 6. Kịch bản Kiểm thử Tính năng (Manual QA Checklist)

Khi khởi chạy ứng dụng lần đầu, bạn hãy kiểm tra các luồng nghiệp vụ chính sau:

| STT | Luồng kiểm thử | Thao tác thực hiện | Kết quả mong đợi |
| :---: | :--- | :--- | :--- |
| 1 | **Đăng ký tài khoản** | Nhấn "Đăng ký ngay", điền Họ tên, Email, Mật khẩu -> Đăng ký | Chuyển thẳng vào màn hình chính (tab Hôm nay), tạo user thành công trên server |
| 2 | **Tạo việc bằng ngôn ngữ tự nhiên (Quick Add)** | Nhấn nút `+`, gõ: `Nộp báo cáo mai 3h chiều !cao #Công việc` | Tự động điền: Hạn chót là 15:00 ngày mai, ưu tiên Cao, danh mục Công việc |
| 3 | **Cơ chế Offline-First** | Bật chế độ máy bay (Airplane Mode) trên điện thoại -> Thêm mới / Đánh dấu hoàn thành một việc | Thao tác phản hồi ngay lập tức (lưu vào Room DB), task được đánh dấu cờ `dirty` |
| 4 | **Đồng bộ tự động (Sync)** | Tắt chế độ máy bay -> Kéo vuốt để làm mới (Pull-to-refresh) | WorkManager kích hoạt `SyncWorker`, đẩy thay đổi lên server thành công |
| 5 | **Việc lặp lại (Recurring)** | Tạo việc lặp "Hằng ngày", bấm tích hoàn thành | Việc hiện tại chuyển sang đã xong, ngay lập tức xuất hiện việc mới với hạn chót là ngày mai |
| 6 | **Hẹn giờ tập trung (Pomodoro)** | Nhấn vào một công việc -> bấm Bắt đầu tập trung | Bộ đếm Pomodoro đếm ngược, lưu lại số phút tập trung vào thống kê |
| 7 | **Thùng rác & Hoàn tác** | Xóa một công việc -> Vào tab Tôi -> Thùng rác -> Bấm Khôi phục | Việc được phục hồi đầy đủ trạng thái ban đầu |
| 8 | **AI Coach & Daily Plan** *(Cần Gemini Key)* | Nhấn nút AI ở góc trên tab Hôm nay -> Chat với trợ lý | AI phản hồi lời khuyên và đưa ra các nút hành động (dời hạn, chia bước con...) |

---

## 7. Xử lý sự cố thường gặp (Troubleshooting)

### Lỗi 1: Android App báo "Không thể kết nối máy chủ" hoặc timeout
* **Nguyên nhân:** Dùng sai địa chỉ `BASE_URL` trong [NetworkClient.kt](file:///d:/Documents/Lap_trinh/todo-app/app/app/src/main/java/com/example/todoapplication/data/api/NetworkClient.kt).
* **Khắc phục:** 
  * Nếu dùng máy ảo Android Studio, hãy chắc chắn `BASE_URL = "http://10.0.2.2:8080/api/v1/"`.
  * Nếu dùng điện thoại thật, kiểm tra xem máy tính và điện thoại có chung mạng Wi-Fi không, đã đặt `API_BIND=0.0.0.0` (khi chạy Docker) và đã mở firewall cho cổng `8080` chưa.

### Lỗi 2: Backend từ chối khởi động báo lỗi JWT_SECRET
* **Nguyên nhân:** Biến `JWT_SECRET` trong file `.env` bị trống, là giá trị mẫu hoặc ngắn hơn 32 ký tự.
* **Khắc phục:** Mở file `backend/.env` và điền một chuỗi hex ngẫu nhiên đủ 32 byte (ví dụ: `dbd0f20b223ad384244bf842fe65380526a12a21bd42caef72b98c836ba98853`).

### Lỗi 3: Lỗi build Android "Android SDK location not found"
* **Nguyên nhân:** Thiếu file `local.properties`.
* **Khắc phục:** Tạo file [app/local.properties](file:///d:/Documents/Lap_trinh/todo-app/app/local.properties) và thêm dòng:
  ```properties
  sdk.dir=D\:\\Android\\Sdk
  ```

### Lỗi 4: Xung đột cổng 5432 hoặc 8080 khi chạy Docker
* **Nguyên nhân:** Máy tính của bạn đã có một dịch vụ PostgreSQL hoặc web server khác đang chạy chiếm cổng.
* **Khắc phục:** 
  * Kiểm tra các service đang chạy: `netstat -ano | findstr :8080` hoặc `:5432`.
  * Thông báo trên Windows thường là `ports are not available ... forbidden by its access permissions`.
  * Cổng `5432` bị chiếm (thường do PostgreSQL cài sẵn trên Windows): thêm `DB_HOST_PORT=5433` vào `backend/.env` rồi chạy lại. API không bị ảnh hưởng; công cụ xem database trên máy nối tới cổng `5433`.
  * Cổng `8080` bị chiếm: thêm `PORT=8081` vào `backend/.env` và cập nhật `BASE_URL` phía Android.
