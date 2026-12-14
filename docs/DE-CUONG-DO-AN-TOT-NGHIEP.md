| BAN CƠ YẾU CHÍNH PHỦ<br>**HỌC VIỆN KỸ THUẬT MẬT MÃ**<br>¯¯¯¯¯¯¯¯¯¯¯¯¯¯¯¯ |
| :---: |
| **ĐỀ CƯƠNG ĐỒ ÁN TỐT NGHIỆP**<br>**XÂY DỰNG HỆ THỐNG QUẢN LÝ CÔNG VIỆC THÔNG MINH HỖ TRỢ TRÍ TUỆ NHÂN TẠO VÀ ĐỒNG BỘ OFFLINE-FIRST (TASKFLOW AI)** |
| Ngành: Công nghệ thông tin<br>Mã số: 748.02.01<br><br>Sinh viên thực hiện:<br>Họ và tên: *[Họ và tên sinh viên]*<br>Mã sinh viên: *[Mã sinh viên]*<br><br>Người hướng dẫn:<br>*[Học hàm/Học vị. Họ và tên giảng viên]*<br>Khoa Công nghệ thông tin – Học viện Kỹ thuật Mật mã |
| Hà Nội - 2026 |

---

## I. MỞ ĐẦU

### 1. Tính cấp thiết của đề tài

Trong bối cảnh học tập, nghiên cứu và làm việc hiện đại với cường độ cao, khối lượng công việc và lịch trình cá nhân ngày càng đa dạng và phức tạp. Việc ghi nhớ thủ công hoặc sử dụng các công cụ ghi chú truyền thống dễ dẫn đến tình trạng quá tải thông tin, bỏ sót hạn chót, phân bổ thời gian kém hiệu quả và thiếu nhất quán trong việc duy trì thói quen làm việc.

Các ứng dụng quản lý công việc (To-Do List) phổ biến hiện nay thường bộc lộ hai nhóm hạn chế lớn. Thứ nhất, nhiều hệ thống phụ thuộc hoàn toàn vào kết nối mạng theo mô hình *online-only*, khiến thao tác người dùng bị chậm trễ hoặc gián đoạn khi mất kết nối, đồng thời dễ phát sinh xung đột hoặc mất dữ liệu khi đồng bộ giữa nhiều thiết bị. Thứ hai, các ứng dụng truyền thống chủ yếu đóng vai trò lưu trữ danh sách tĩnh, thiếu khả năng phân tích ngữ cảnh, chưa cá nhân hóa lịch trình theo nhịp sinh hoạt và chưa tận dụng dữ liệu hành vi để hỗ trợ người dùng khắc phục thói quen trì hoãn.

Sự phát triển mạnh mẽ của các mô hình ngôn ngữ lớn (LLM), cơ sở dữ liệu vector (Vector Database) theo kiến trúc RAG (*Retrieval-Augmented Generation*), kết hợp cùng kiến trúc ứng dụng di động **Offline-first** và dịch vụ backend hiệu năng cao mở ra hướng giải quyết toàn diện cho bài toán này. Đề tài **“Xây dựng hệ thống quản lý công việc thông minh hỗ trợ trí tuệ nhân tạo và đồng bộ Offline-first (TaskFlow AI)”** được thực hiện nhằm xây dựng một hệ thống hoàn chỉnh từ ứng dụng di động Android đến máy chủ backend, giúp người dùng quản lý công việc mượt mà ngay cả khi ngoại tuyến, lập kế hoạch tự động theo thói quen cá nhân và nhận tư vấn trực tiếp từ trợ lý AI Coach có bộ nhớ dài hạn.

### 2. Mục tiêu nghiên cứu của đề tài

Xây dựng hoàn chỉnh hệ thống quản lý công việc thông minh **TaskFlow AI** gồm hai thành phần chính phối hợp chặt chẽ:
- **Phía máy chủ (Backend API)**: Xây dựng bằng ngôn ngữ **Go (Golang)** theo mô hình **Clean Architecture** và hướng tiếp cận **Domain-Driven Design (DDD)**, kết hợp **PostgreSQL** (lưu trữ dữ liệu quan hệ), **Qdrant** (cơ sở dữ liệu vector lưu trữ trí nhớ dài hạn) và **Google Gemini API** để cung cấp RESTful API bảo mật, đồng bộ đa thiết bị và các tính năng AI.
- **Phía ứng dụng di động (Android Client)**: Xây dựng bằng **Kotlin** và **Jetpack Compose** theo kiến trúc **MVVM + Offline-first**, lấy **Room (SQLite)** làm nguồn dữ liệu duy nhất (*Single Source of Truth*) kết hợp **WorkManager** để đồng bộ hai chiều đáng tin cậy và thực hiện nhắc nhở cục bộ.
- **Các mục tiêu nghiệp vụ cốt lõi**:
  - Quản lý toàn diện vòng đời công việc (tạo, sửa, xóa mềm/thùng rác 30 ngày, bước con *subtasks*, danh mục tự do, sắp xếp kéo-thả, lặp lại nâng cao).
  - Nhập liệu nhanh bằng ngôn ngữ tự nhiên tiếng Việt trực tiếp trên thiết bị (offline) và qua AI.
  - Tự động lập lịch trình trong ngày (Daily AI Planning), theo dõi mục tiêu/chuỗi ngày, thống kê năng suất và tích hợp trợ lý AI Coach có bộ nhớ dài hạn (RAG) kèm các hành động đề xuất có kiểm duyệt.
  - Đảm bảo an toàn thông tin, xác thực đa thiết bị (JWT Access/Refresh Token, thu hồi token) và tối ưu hiệu năng đồng bộ đa luồng.

### 3. Đối tượng và phạm vi nghiên cứu

- **Đối tượng nghiên cứu**:
  - **Phần mềm ứng dụng di động (Android)**: Ứng dụng **TaskFlow AI** (`minSdk = 29`, `targetSdk = 36`) viết bằng Kotlin, sử dụng Jetpack Compose, Room, WorkManager, Retrofit/OkHttp, Coroutines/Flow.
  - **Phần mềm máy chủ (Backend & Hạ tầng)**: Dịch vụ RESTful API viết bằng Go (framework Gin), cơ sở dữ liệu PostgreSQL 15, cơ sở dữ liệu vector Qdrant v1.9.0, Google Gemini API (`gemini-2.5-flash` và `gemini-embedding-001`) và đóng gói triển khai bằng Docker.
- **Phạm vi nghiên cứu**:
  - Nghiên cứu và áp dụng kiến trúc **MVVM + Offline-first** cùng luồng dữ liệu một chiều (**UDF**) trên Android; xây dựng cơ chế đồng bộ hai chiều idempotent (push theo lô, pull theo con trỏ `server_time`, xử lý tombstone xóa mềm và sinh ID lặp tất định `UUIDv3`).
  - Nghiên cứu tối ưu lập lịch đa luồng cho tác vụ nền trên Android (*Request Coalescing*, *Micro-batching*, *Room Checkpointing*, *Adaptive Exponential Backoff + Equal Jitter* và `limitedParallelism`).
  - Nghiên cứu kiến trúc **Clean Architecture** trên Go, thiết kế REST API, lập lịch tác vụ nền định kỳ bằng goroutine (01:00 trích xuất trí nhớ, 03:00 dọn token thu hồi hết hạn, 04:00 tạo lịch trình ngày).
  - Nghiên cứu kỹ thuật **RAG** với Google Gemini API và Qdrant (tạo embedding 768 chiều, khử trùng lặp ngữ nghĩa bằng độ tương đồng Cosine $\ge 0.90$, gợi ý hành động có cấu trúc JSON).
  - Nghiên cứu các cơ chế bảo mật hệ thống: JWT (Access/Refresh Token), thu hồi token theo `jti` và `token_version`, băm mật khẩu bcrypt, giới hạn tần suất (Token Bucket Rate Limiting & AI Daily Quota), lưu trữ token mã hóa qua `EncryptedSharedPreferences`.

### 4. Các nhiệm vụ chính cần thực hiện

Nội dung nghiên cứu và triển khai tập trung vào các nhiệm vụ chính sau:
1. Tìm hiểu và thiết kế kiến trúc hệ thống **Clean Architecture + DDD** cho Backend Go; thiết kế lược đồ cơ sở dữ liệu PostgreSQL (kèm các bản migration nhúng) và collection vector trên Qdrant.
2. Nghiên cứu tích hợp **Google Gemini API** và **Qdrant** để hiện thực hóa các tính năng: bóc tách công việc từ ngôn ngữ tự nhiên (*AI Quick Add*), lập lịch trình ngày (*Daily AI Planning*), trò chuyện tư vấn theo mô hình RAG (*AI Coach*) và tự động trích xuất thói quen người dùng (*Long-Term Memory Extraction*).
3. Nghiên cứu và xây dựng ứng dụng Android bằng **Kotlin + Jetpack Compose** theo kiến trúc **MVVM + Offline-first** với **Room**, **Retrofit/OkHttp**, **WorkManager** và **ServiceLocator**; xây dựng bộ phân tích câu tiếng Việt offline (`QuickAddParser`), bộ đếm Pomodoro, Widget màn hình chính và hệ thống thông báo tương tác.
4. Nghiên cứu và hiện thực hóa giao thức đồng bộ hai chiều, xử lý xung đột, cơ chế bảo mật xác thực đa thiết bị và tối ưu hóa lập lịch đồng bộ đa luồng.
5. Xây dựng bộ kiểm thử tự động (Unit Test ở cả Go và Kotlin; Instrumented Test với `MigrationTest` và `SyncEngineTest`) và đóng gói triển khai backend bằng Docker Compose.

### 5. Kết quả dự kiến

- **Về mặt lý thuyết**:
  - Nắm vững nguyên lý thiết kế và triển khai kiến trúc phần mềm **Offline-first**, **MVVM + UDF** trên Android và **Clean Architecture + DDD** trên Golang.
  - Hiểu sâu cơ chế hoạt động của mô hình **RAG** kết hợp LLM (Google Gemini) và cơ sở dữ liệu vector (Qdrant) trong bài toán cá nhân hóa trợ lý ảo.
  - Nắm vững các kỹ thuật bảo mật API (JWT, token revocation, rate limiting, mã hóa lưu trữ phía client) và tối ưu bất đồng bộ/đa luồng (Coroutines/Flow, WorkManager, Go goroutine).
- **Về mặt thực nghiệm (Sản phẩm hệ thống)**:
  - **Quản lý công việc toàn diện**: Thêm/sửa/xóa mềm (Thùng rác 30 ngày), bước con (*subtasks*), danh mục mặc định và tự tạo, tìm kiếm *debounce*, bộ lọc thông minh, sắp xếp kéo-thả (*fractional indexing*), gợi ý "Nên làm trước" kèm lý do.
  - **Tạo nhanh & Lặp lại nâng cao**: Nhận diện ngôn ngữ tự nhiên tiếng Việt offline (`QuickAddParser`) và AI; lặp theo chu kỳ `Mỗi N`, theo thứ trong tuần, theo lịch cố định hoặc ngày hoàn thành với ID lặp tất định `UUIDv3` khớp giữa client và server.
  - **Quản lý ngày & AI thông minh**: Tính năng *"Ngày của tôi"*, AI tự động xếp khung giờ theo thời lượng ước tính và nhịp sinh hoạt, cho phép chỉnh sửa thủ công; Chatbot **AI Coach** sử dụng trí nhớ dài hạn từ Qdrant và đề xuất tối đa 3 hành động trực tiếp trên giao diện.
  - **Theo dõi năng suất & Tiện ích Android**: Đồng hồ tập trung Pomodoro (25'/5'), Mục tiêu ngày & chuỗi ngày (*streak*) hỗ trợ ngày nghỉ, Thống kê biểu đồ 7 ngày & bản đồ nhiệt cả năm, Tổng kết tuần, Nhắc nhở tương tác (*Hoàn thành / Hoãn*), Tóm tắt buổi sáng, App Widget, Shortcuts và Share Target.
  - **Đồng bộ & Bảo mật**: Hoạt động mượt mà khi mất mạng, tự đồng bộ nền khi có kết nối trở lại, hỗ trợ chế độ đối chiếu hiệu năng đồng bộ (*Baseline* vs *Proposed*), bảo vệ tài khoản bằng JWT Access/Refresh Token, đăng xuất một thiết bị hoặc mọi thiết bị.

---

## II. DỰ KIẾN CÁC CHƯƠNG MỤC THỰC HIỆN

- **MỤC LỤC**
- **LỜI CẢM ƠN**
- **LỜI NÓI ĐẦU**
- **DANH MỤC KÝ HIỆU VÀ CHỮ VIẾT TẮT**
- **DANH MỤC HÌNH VẼ**
- **DANH MỤC BẢNG BIỂU**

# CHƯƠNG 1. TỔNG QUAN ĐỀ TÀI

## 1.1. Khảo sát bài toán quản lý công việc cá nhân và các hệ thống hiện có

### 1.1.1. Đặt vấn đề và bối cảnh thực tế

Trong môi trường học tập đại học và làm việc chuyên nghiệp hiện nay, mỗi cá nhân thường phải xử lý đồng thời nhiều luồng công việc thuộc các nhóm khác nhau như học tập, nghiên cứu, công việc chuyên môn và sinh hoạt cá nhân. Khối lượng đầu việc lớn cùng với áp lực về thời hạn hoàn thành (deadline), lịch trình thay đổi liên tục và sự phân tán chú ý từ môi trường số khiến việc quản lý thời gian thủ công trở nên kém hiệu quả.

Để giải quyết bài toán tổ chức công việc cá nhân, nhiều ứng dụng quản lý tác vụ (To-Do List / Task Manager) đã được phát triển trên nền tảng di động và web. Tuy nhiên, khi đi sâu vào nhu cầu sử dụng thực tế của người dùng Việt Nam, các giải pháp hiện hành vẫn tồn tại một số khoảng trống đáng kể:

1. **Sự phụ thuộc vào kết nối mạng và bài toán đồng bộ tin cậy**: Nhiều ứng dụng theo mô hình *online-only* yêu cầu kết nối Internet cho mọi thao tác tạo, sửa, sắp xếp hoặc xem thống kê. Khi người dùng di chuyển ở nơi sóng yếu hoặc mất mạng, ứng dụng trở nên chậm chạp hoặc không thể sử dụng. Ngược lại, một số ứng dụng có hỗ trợ bộ nhớ đệm cục bộ nhưng chưa xử lý triệt để các tình huống biên khi đồng bộ đa thiết bị, ví dụ: sửa đổi liên tiếp trong lúc request đang gửi, sinh trùng bản ghi lặp lại khi thao tác ngoại tuyến, hoặc mất khả năng khôi phục sau khi xóa nhầm.
2. **Thiếu bộ phân tích ngôn ngữ tự nhiên tiếng Việt hoạt động ngoại tuyến**: Việc nhập liệu qua nhiều trường biểu mẫu (tiêu đề, ngày, giờ, độ ưu tiên, danh mục, chu kỳ lặp) gây mất thời gian trong các tình huống cần ghi nhanh. Một số ứng dụng quốc tế chỉ hỗ trợ tốt cú pháp tiếng Anh hoặc phụ thuộc hoàn toàn vào máy chủ AI từ xa để phân tích câu tự nhiên.
3. **Thiếu khả năng cá nhân hóa và ghi nhớ thói quen dài hạn**: Phần lớn ứng dụng quản lý công việc truyền thống chỉ đóng vai trò như một kho lưu trữ danh sách thụ động. Ngay cả khi tích hợp AI tạo sinh (Generative AI), nhiều hệ thống chỉ xử lý từng phiên hỏi–đáp rời rạc theo ngữ cảnh ngắn hạn mà chưa khai thác lịch sử hành vi (việc hay trì hoãn, khung giờ làm việc hiệu quả, sở thích cá nhân) để lập lịch trình phù hợp hoặc đưa ra tư vấn sát thực tế.
4. **Tính an toàn khi AI tương tác với dữ liệu người dùng**: Khi cho phép trợ lý AI đề xuất thay đổi lịch trình hoặc tạo/sửa công việc, nếu thiếu cơ chế kiểm duyệt phía máy chủ và xác nhận tường minh từ người dùng, hệ thống dễ gặp rủi ro mô hình ngôn ngữ sinh sai định danh (*hallucination*) hoặc tự ý ghi đè dữ liệu quan trọng.

### 1.1.2. Khảo sát một số hệ thống quản lý công việc phổ biến

Để có cơ sở thiết kế hệ thống **TaskFlow AI**, đề tài tiến hành khảo sát một số ứng dụng quản lý công việc phổ biến trên thị trường hiện nay gồm **Google Tasks**, **Microsoft To Do**, **Todoist** và **TickTick** trên các phương diện về khả năng vận hành ngoại tuyến, nhập liệu ngôn ngữ tự nhiên, hỗ trợ trí tuệ nhân tạo, tính năng lặp lại – tập trung và thống kê năng suất.

Đối với **Google Tasks**, ứng dụng có ưu điểm gọn nhẹ, tích hợp chặt chẽ trong hệ sinh thái Google Workspace, hỗ trợ lưu đệm cơ bản và lặp tác vụ đơn giản. Tuy nhiên, Google Tasks chưa hỗ trợ phân tích ngôn ngữ tự nhiên tiếng Việt, không tích hợp đồng hồ tập trung Pomodoro, thiếu biểu đồ thống kê năng suất và chưa có trợ lý AI lập lịch hay tư vấn theo thói quen người dùng.

**Microsoft To Do** cải thiện đáng kể trải nghiệm lập kế hoạch hằng ngày thông qua tính năng *My Day* kết hợp chế độ ngoại tuyến và đồng bộ đa nền tảng. Dù vậy, ứng dụng này vẫn dừng lại ở việc gợi ý danh sách thủ công cho ngày hiện tại, chưa có khả năng tự động phân bổ khung giờ theo nhịp sinh hoạt và thời lượng ước tính của từng việc, chưa hỗ trợ bóc tách câu tiếng Việt tự nhiên và không có trợ lý AI hay bộ đếm Pomodoro tích hợp.

Trong khi đó, **Todoist** và **TickTick** là hai đại diện mạnh về quản lý tác vụ nâng cao. Todoist nổi bật ở khả năng đồng bộ đa nền tảng, cơ chế lặp lại linh hoạt và nhập liệu ngôn ngữ tự nhiên (chủ yếu tối ưu cho tiếng Anh), cùng tính năng AI Assistant và thống kê Karma ở gói trả phí; tuy nhiên ứng dụng không tích hợp sẵn đồng hồ Pomodoro gốc và chưa có cơ chế trợ lý AI lưu trữ bộ nhớ dài hạn theo kiến trúc RAG. Tương tự, TickTick cung cấp đồng bộ đám mây, lặp lại nâng cao và tích hợp Pomodoro, nhưng khả năng hiểu ngôn ngữ tự nhiên tiếng Việt còn hạn chế, các báo cáo thống kê sâu yêu cầu trả phí và chưa sở hữu cơ chế tự động lập lịch theo nhịp sinh hoạt kết hợp trí nhớ dài hạn từ lịch sử hành vi.

Tổng hợp từ quá trình khảo sát cho thấy các hệ thống hiện có thường tách rời giữa năng lực vận hành ngoại tuyến tin cậy và khả năng cá nhân hóa bằng trí tuệ nhân tạo dài hạn, đồng thời chưa tối ưu cho thói quen sử dụng ngôn ngữ tiếng Việt. Từ thực tiễn đó, hệ thống **TaskFlow AI** được định hướng xây dựng theo kiến trúc **Offline-first** hoàn chỉnh (với Room làm nguồn dữ liệu duy nhất, đồng bộ WorkManager *idempotent* và tối ưu đa luồng), tích hợp bộ phân tích ngôn ngữ tự nhiên tiếng Việt chạy cục bộ khi ngoại tuyến kết hợp AI Quick Add qua Gemini, hỗ trợ lặp lại nâng cao (mỗi *N* chu kỳ, theo lịch cố định hoặc ngày hoàn thành với ID tất định `UUIDv3`), tích hợp Pomodoro 25'/5', thống kê biểu đồ/bản đồ nhiệt ngay trên máy, đồng thời ứng dụng mô hình **RAG** với **Qdrant Vector DB** để cá nhân hóa lịch trình ngày và cung cấp trợ lý **AI Coach** có bộ nhớ dài hạn cùng cơ chế đề xuất hành động có xác nhận.

---

## 1.2. Cơ sở lý thuyết về kiến trúc Offline-first và đồng bộ dữ liệu hai chiều

### 1.2.1. Nguyên lý kiến trúc Offline-first và Single Source of Truth

**Offline-first** là mô hình thiết kế phần mềm di động trong đó cơ sở dữ liệu cục bộ trên thiết bị đóng vai trò trung tâm xử lý mọi thao tác đọc và ghi của người dùng, thay vì gọi trực tiếp API mạng mỗi khi giao diện yêu cầu dữ liệu. Kiến trúc này dựa trên hai nguyên tắc cốt lõi:

- **Nguồn dữ liệu duy nhất (*Single Source of Truth – SSOT*)**: Tầng giao diện (UI) chỉ quan sát dữ liệu phản ứng (*Reactive Streams* thông qua `Flow` / `StateFlow`) từ cơ sở dữ liệu cục bộ (SQLite/Room). Mọi thao tác của người dùng (tạo mới, chỉnh sửa, hoàn thành, xóa, sắp xếp) đều được ghi trực tiếp vào cơ sở dữ liệu cục bộ trong các giao dịch (*transaction*) nguyên tử, giúp giao diện phản hồi tức thì ngay cả khi thiết bị mất hoàn toàn kết nối mạng.
- **Tách biệt luồng tương tác và luồng đồng bộ**: Các thay đổi trên máy được đánh dấu trạng thái chờ đồng bộ (*dirty flag*) và bàn giao cho bộ điều phối chạy nền (*Background Sync Engine*) thực hiện trao đổi dữ liệu với máy chủ một cách bất đồng bộ khi điều kiện mạng cho phép.

Kết hợp với mô hình **Unidirectional Data Flow (UDF)** trong Jetpack Compose và MVVM, dữ liệu chỉ di chuyển theo một chiều khép kín: người dùng kích hoạt hành động $\rightarrow$ ViewModel gọi Repository ghi xuống Room $\rightarrow$ Room phát sự kiện thay đổi qua `Flow` $\rightarrow$ ViewModel biến đổi trạng thái (trên `Dispatchers.Default`) thành `UiState` $\rightarrow$ Composable tự động vẽ lại giao diện. Nhờ đó, trạng thái hiển thị trên màn hình chính, màn hình chi tiết, lịch và cả App Widget luôn đồng nhất.

### 1.2.2. Giao thức đồng bộ hai chiều, tính bất biến (Idempotency) và xử lý xung đột

Bài toán cốt lõi của đồng bộ hai chiều (*Two-way Synchronization*) giữa nhiều thiết bị qua mạng không ổn định là đảm bảo **không mất dữ liệu**, **không nhân bản bản ghi** và **nhất quán cuối cùng** (*Eventual Consistency*). Hệ thống áp dụng các kỹ thuật lý thuyết sau:

1. **Tính bất biến (*Idempotency*) trong giai đoạn Push**: Việc sinh mã định danh (`UUID`) được thực hiện ngay tại thiết bị khách khi tạo công việc ở chế độ offline. Thay vì dùng `POST` tạo mới dễ sinh bản sao khi phải gửi lại do rớt mạng giữa chừng, quá trình đẩy dữ liệu sử dụng thao tác `PUT /tasks/{id}` mang tính idempotent (ghi toàn bộ trạng thái hiện tại, tự tạo mới nếu `id` chưa tồn tại trên máy chủ). Tương tự, thao tác xóa mềm `DELETE /tasks/{id}` có thể lặp lại nhiều lần mà vẫn trả về kết quả thành công.
2. **Theo dõi phiên bản cục bộ (*Local Version*) để tránh mất cập nhật khi đang gửi**: Khi người dùng chỉnh sửa một công việc trong lúc tác vụ đồng bộ đang gửi phiên bản cũ lên máy chủ (*in-flight request*), hệ thống tăng bộ đếm `localVersion` của bản ghi đó. Sau khi nhận phản hồi thành công từ máy chủ, tầng đồng bộ chỉ xóa cờ `isDirty` nếu `localVersion` trong DB cục bộ vẫn khớp với phiên bản đã gửi; ngược lại, bản ghi tiếp tục giữ cờ `isDirty` để đẩy lại ở chu kỳ tiếp theo.
3. **Xóa mềm bằng bia mộ (*Tombstone*)**: Khi một công việc bị xóa trên thiết bị hoặc từ thiết bị khác, bản ghi không bị xóa vật lý ngay lập tức mà được đánh dấu trạng thái bia mộ (`isDeleted = true` ở Room, `deleted_at` ở PostgreSQL) và lưu giữ trong thời hạn 30 ngày (*Thùng rác*). Điều này giúp thiết bị khác nhận biết được bản ghi đã bị xóa trong các lần đồng bộ tiếp theo, đồng thời cho phép người dùng thực hiện thao tác *Hoàn tác* hoặc *Khôi phục* bất kỳ lúc nào trong 30 ngày trước khi tiến trình dọn dẹp xóa vĩnh viễn.
4. **Đồng bộ gia tăng theo con trỏ thời gian (*Incremental Pull & Sync Overlap*)**: Máy khách lưu giữ mốc `tasksCursor` (`server_time` trả về từ lần đồng bộ trước) để chỉ tải các bản ghi thay đổi và danh sách `deleted_ids` kể từ mốc thời gian đó (`GET /tasks/sync?since=...`). Phía máy chủ lùi mốc `since` một khoảng chồng lấn an toàn (`syncOverlap = 30s`) nhằm tránh bỏ sót các giao dịch cơ sở dữ liệu bắt đầu trước thời điểm truy vấn nhưng chỉ thực sự `commit` sau đó. Do client áp dụng phép `upsert` theo `id`, các bản ghi nhận trùng trong cửa sổ 30 giây không gây sai lệch dữ liệu.
5. **Sinh định danh tất định (`UUIDv3`) cho tác vụ lặp lại**: Khi người dùng hoàn thành một công việc lặp lại lúc ngoại tuyến, ứng dụng tự động sinh công việc cho chu kỳ kế tiếp ngay trên máy. Để tránh tình trạng cả client và server (hoặc hai thiết bị) cùng sinh ra hai bản ghi khác UUID cho cùng một lần lặp, thuật toán sinh ID sử dụng hàm băm tất định **UUIDv3** dựa trên một không gian tên (*namespace*) cố định và UUID của công việc cha (`UUIDv3(namespace, parentTaskId)`). Thuật toán này được cài đặt đồng nhất giữa Kotlin (Android) và Golang (Backend).

### 1.2.3. Lập lịch đa luồng và tối ưu tác vụ nền trên thiết bị di động

Trên hệ điều hành Android hiện đại (Android 10–16), hệ thống quản lý chặt chẽ tài nguyên pin và tiến trình nền thông qua **Doze Mode**, **App Standby** và cơ chế thu hồi Worker của **WorkManager**. Nếu thiết kế đồng bộ nền theo cách truyền thống (hủy và tạo mới worker liên tục mỗi lần người dùng thao tác, đẩy tuần tự từng bản ghi, thử lại cố định không có jitter), hệ thống sẽ gặp các vấn đề: nhiễu lịch và reset backoff do dùng `ExistingWorkPolicy.REPLACE` khi worker đang chạy hoặc đang chờ backoff; tắc nghẽn độ trễ khi đẩy tuần tự 1–1 hoặc ngược lại gây tranh chấp CPU với `MainThread`/`RenderThread` và chạm ngưỡng HTTP `429 Too Many Requests` nếu mở quá nhiều coroutine không giới hạn; cũng như hiệu ứng *Thundering Herd* khi nhiều thiết bị đồng loạt thử lại cùng thời điểm sau sự cố mạng.

Để giải quyết, bài toán tối ưu lập lịch đa luồng trong hệ thống áp dụng tổ hợp các kỹ thuật: **Request Coalescing** (gom yêu cầu bằng `KEEP` và cờ `resyncRequested` khi worker đang chạy), **Dynamic Micro-batching** với mức độ song song giới hạn (*bounded concurrency* qua `Semaphore` và `limitedParallelism`), **Persistent Checkpointing** (lưu tiến độ theo lô vào bảng `sync_checkpoint` của Room để phục hồi khi bị OS ngắt ngang) và **Adaptive Exponential Backoff + Equal Jitter** kết hợp xử lý header `Retry-After` cho mã lỗi HTTP `429`.

---

## 1.3. Tìm hiểu về mô hình ngôn ngữ lớn (LLM), Vector Embedding và kiến trúc RAG

### 1.3.1. Khái niệm và nguyên lý hoạt động

**Mô hình ngôn ngữ lớn (Large Language Model – LLM)** là mô hình học sâu dựa trên kiến trúc Transformer, được huấn luyện trên tập dữ liệu văn bản quy mô lớn để hiểu ngữ cảnh, suy luận và sinh ngôn ngữ tự nhiên. Trong các hệ thống phần mềm ứng dụng, LLM không chỉ phục vụ hội thoại tự do mà còn đóng vai trò bộ phân tích ngữ nghĩa và lập kế hoạch thông qua kỹ thuật **Structured Output** (ép đầu ra tuân theo lược đồ JSON xác định trước bằng tham số `ResponseMIMEType = "application/json"` và kiểm soát tính ngẫu nhiên qua chỉ số `Temperature`).

Tuy nhiên, LLM thuần túy có hai hạn chế lớn khi triển khai làm trợ lý cá nhân: không tự lưu giữ trí nhớ dài hạn về từng người dùng giữa các phiên độc lập do giới hạn cửa sổ ngữ cảnh, và có nguy cơ ảo giác (*hallucination*) khi sinh dữ liệu hoặc định danh công việc không tồn tại. Để khắc phục, kiến trúc **Retrieval-Augmented Generation (RAG)** được áp dụng theo ba giai đoạn:

- **Biểu diễn ngữ nghĩa (*Vector Embedding*)**: Chuyển đổi văn bản (câu hỏi người dùng hoặc mô tả thói quen) thành một vector số thực nhiều chiều trong không gian ngữ nghĩa, sao cho các câu có ý nghĩa tương đồng sẽ nằm gần nhau về mặt hình học.
- **Truy xuất (*Retrieval*)**: Khi người dùng đặt câu hỏi, câu hỏi được chuyển thành vector truy vấn và tìm kiếm Top-$k$ đoạn trí nhớ liên quan nhất trong cơ sở dữ liệu vector dựa trên độ đo **Cosine Similarity**:

$$\text{cosine\_similarity}(\mathbf{A}, \mathbf{B}) = \frac{\mathbf{A} \cdot \mathbf{B}}{\|\mathbf{A}\| \, \|\mathbf{B}\|} = \frac{\sum_{i=1}^{n} A_i B_i}{\sqrt{\sum_{i=1}^{n} A_i^2} \sqrt{\sum_{i=1}^{n} B_i^2}}$$

- **Bổ sung và Sinh phản hồi (*Augmentation & Generation*)**: Các trí nhớ dài hạn truy xuất được, kết hợp cùng danh sách công việc đang mở hiện tại và lịch sử hội thoại gần nhất, được đưa vào phần chỉ dẫn hệ thống (*System Instruction*) để LLM sinh câu trả lời cá nhân hóa và sát với dữ liệu thực tế của người dùng.

### 1.3.2. Google Gemini API và cơ sở dữ liệu vector Qdrant

Trong hệ thống **TaskFlow AI**, thành phần trí tuệ nhân tạo được xây dựng trên sự kết hợp chặt chẽ giữa **Google Gemini API** (thông qua SDK chính thức `google.golang.org/genai`) và cơ sở dữ liệu vector **Qdrant** (`v1.9.0`).

Đối với tác vụ sinh ngôn ngữ và suy luận cấu trúc JSON, hệ thống sử dụng mô hình mặc định `gemini-2.5-flash` (cho phép thay đổi linh hoạt qua biến môi trường `GEMINI_MODEL`). Với các tác vụ đòi hỏi tính ổn định và tuân thủ chặt chẽ định dạng như bóc tách công việc từ câu tự nhiên (*AI Quick Add* trả về `title`, `description`, `priority`, `due_date`, `category`), lập lịch trình ngày (*Daily Planning* xếp khung giờ không chồng lấn và tránh thời điểm quá khứ) và trích xuất thói quen từ nhật ký hoạt động (*Memory Extraction*), mô hình được cấu hình mức `Temperature = 0.2` kết hợp `ResponseMIMEType = "application/json"`. Riêng với tác vụ hội thoại tư vấn của trợ lý **AI Coach**, hệ thống thiết lập `Temperature = 0.7` để câu trả lời tự nhiên, linh hoạt hơn nhưng vẫn ép cấu trúc JSON gồm nội dung tư vấn (`reply`) và tối đa 3 hành động đề xuất (`actions`).

Đối với tác vụ vector hóa ngữ nghĩa và lưu trữ bộ nhớ dài hạn, hệ thống sử dụng mô hình `gemini-embedding-001` với tham số `OutputDimensionality = 768` để chuyển đổi câu truy vấn và các nhận xét thói quen thành vector 768 chiều. Các vector này được lưu trong **Qdrant v1.9.0** tại collection `user_memories_gemini` cấu hình kích thước `size = 768` và độ đo khoảng cách `distance = Cosine`. Mỗi điểm dữ liệu (point) lưu trữ đồng thời vector 768 chiều và phần `payload` chứa siêu dữ liệu (`user_id`, `memory_type`, `content`, `source`, `created_at`), cho phép lọc cô lập hoàn toàn theo từng `user_id` khi tìm kiếm Top-3 trí nhớ liên quan nhất cho AI Coach hoặc khi người dùng xóa trí nhớ.

Điểm nổi bật trong kiến trúc tích hợp AI của hệ thống là **cơ chế vòng lặp học thói quen tự động và kiểm duyệt hành động**. Định kỳ vào `01:00` sáng hằng ngày (hoặc khi người dùng kích hoạt thủ công), tiến trình nền của backend đọc nhật ký tạo/hoàn thành công việc (`task_logs`) và lịch sử trò chuyện (`chat_messages`), dùng Gemini rút ra các nhận xét ngắn gọn về thói quen, chuyển đổi thành vector 768 chiều, kiểm tra mức độ tương đồng lớn nhất trên Qdrant qua `MaxSimilarity` và loại bỏ nếu độ tương đồng Cosine $\ge 0.90$ để chống trùng lặp ngữ nghĩa. Khi **AI Coach** đề xuất hành động thay đổi dữ liệu (dời hạn `RESCHEDULE`, chia bước con `ADD_SUBTASKS`, tạo việc `CREATE_TASK`, đổi ưu tiên `SET_PRIORITY`, đưa vào Ngày của tôi `ADD_TO_MY_DAY`), backend thực hiện bước kiểm duyệt `sanitizeActions` để loại bỏ mọi `task_id` không thuộc danh sách công việc đang mở của chính người dùng, chuẩn hóa giá trị hợp lệ trước khi trả về ứng dụng Android chờ người dùng bấm xác nhận **"Áp dụng"**.

---

## 1.4. Các công nghệ và công cụ sử dụng trong hệ thống

### 1.4.1. Công nghệ phía ứng dụng Android

Ứng dụng di động **TaskFlow AI** (package `com.example.todoapplication`, hỗ trợ từ Android 10 với `minSdk = 29` đến `targetSdk = 36`, `compileSdk = 36`, biên dịch mục tiêu Java 11) được phát triển bằng ngôn ngữ **Kotlin `2.2.10`** trên nền tảng **Android Gradle Plugin (AGP) `9.2.1`** và **KSP `2.2.10-2.0.2`** (cấu hình `android.disallowKotlinSourceSets=false` trong `gradle.properties` để KSP sinh mã nguồn cho Room tương thích với cơ chế built-in Kotlin của AGP 9).

Về tầng giao diện và kiến trúc trình bày, ứng dụng sử dụng hoàn toàn **Jetpack Compose** (BOM `2026.02.01`) kết hợp hệ thống thiết kế **Material 3** và **Material Icons Extended** để xây dựng giao diện khai báo (*declarative UI*), hỗ trợ giao diện Sáng/Tối động, vẽ biểu đồ cột năng suất tuần và bản đồ nhiệt cả năm bằng **Compose Canvas**, sắp xếp kéo-thả mượt mà theo kỹ thuật *fractional indexing* thông qua thư viện `sh.calvin.reorderable:2.4.3`, cùng màn hình khởi động dùng **SplashScreen API** (`core-splashscreen:1.0.1`) với hiệu ứng `AnimatedVectorDrawable`. Điều hướng toàn ứng dụng được quản lý tập trung theo kiến trúc **Single-Activity** bằng **Navigation Compose `2.8.5`** kết hợp **Lifecycle/ViewModel Compose `2.10.0`** và `SavedStateHandle` theo mô hình **MVVM + UDF**. Việc tiêm phụ thuộc được hiện thực hóa qua mẫu **ServiceLocator** (Manual DI với khởi tạo lười `by lazy`) nhằm thay thế Hilt do Hilt Gradle plugin (`<= 2.57.1`) chưa tương thích với AGP 9.

Về xử lý bất đồng bộ, lưu trữ cục bộ, mạng và tác vụ nền, ứng dụng khai thác **Kotlin Coroutines & Flow** (các toán tử `combine`, `debounce`, `flatMapLatest`, `stateIn`, `callbackFlow`) cùng `Mutex` để đảm bảo luồng dữ liệu phản ứng an toàn từ cơ sở dữ liệu tới giao diện. Tầng lưu trữ cục bộ sử dụng **Room `2.7.1`** (schema version `7` gồm 6 bảng: `tasks`, `subtasks`, `categories`, `chat_messages`, `sync_state`, `sync_checkpoint`) đóng vai trò nguồn dữ liệu duy nhất, kèm các kịch bản di trú bảo toàn dữ liệu (`MIGRATION_4_5`, `MIGRATION_5_6`); thông tin phiên đăng nhập (Access Token và Refresh Token) được mã hóa bảo mật bằng **EncryptedSharedPreferences** (`androidx.security:security-crypto:1.1.0-alpha06`) dựa trên Android Keystore. Giao tiếp mạng sử dụng **Retrofit `2.9.0`** và **OkHttp `4.12.0`** (với Gson Converter, Logging Interceptor chỉ bật ở bản debug và che header `Authorization`, cùng OkHttp `Authenticator` tự động làm mới JWT token an toàn đa luồng qua `synchronized`). Các tác vụ đồng bộ nền, nhắc nhở cục bộ (`ReminderWorker`) và tóm tắt định kỳ (`DigestWorker`) được vận hành bởi **WorkManager `2.10.0`**. Bên cạnh đó, chất lượng mã nguồn được kiểm chứng qua **JUnit `4.13.2`**, **Mockito-Kotlin `5.4.0`**, **kotlinx-coroutines-test `1.9.0`**, **room-testing `2.7.1`** (`MigrationTestHelper`) và **Espresso `3.7.0`** cho các bộ unit test và instrumented test (`MigrationTest`, `SyncEngineTest` với `FakeServer`).

### 1.4.2. Công nghệ phía Backend

Dịch vụ máy chủ (`todo-backend`) được xây dựng bằng ngôn ngữ **Go (Golang) `1.26.3`** theo kiến trúc **Clean Architecture** kết hợp **Domain-Driven Design (DDD)**, phân tách rành mạch giữa tầng thực thể/giao diện lưu trữ (`domain`), tầng nghiệp vụ ca sử dụng (`usecase`) và tầng hạ tầng (`infrastructure`). Tầng giao tiếp HTTP sử dụng **Gin Web Framework `v1.12.0`** với các middleware kiểm soát kích thước gói tin tối đa 1 MB, cấu hình CORS theo whitelist và xác thực địa chỉ proxy tin cậy (`TrustedProxies`).

Hệ thống lưu trữ phía máy chủ kết hợp hai loại cơ sở dữ liệu chuyên biệt. Dữ liệu có cấu trúc (tài khoản người dùng, thiết lập cá nhân, công việc kèm `subtasks` dạng `JSONB` và cờ xóa mềm, danh mục tự tạo, lịch sử hội thoại AI, kế hoạch hằng ngày, nhật ký hoạt động và bảng thu hồi token `revoked_refresh_tokens`) được lưu trong **PostgreSQL `15-alpine`** thông qua driver `github.com/lib/pq v1.12.3`, với 8 phiên bản SQL migration (`000001` đến `000008`) được nhúng trực tiếp vào tệp thực thi qua `embed.FS` để tự động cập nhật khi khởi động. Song song với đó, dữ liệu bộ nhớ ngữ nghĩa dài hạn được lưu trữ trong **Qdrant `v1.9.0`** kết hợp gọi **Google Gemini API** thông qua SDK `google.golang.org/genai v1.58.0`.

Về mặt an toàn thông tin và vận hành hệ thống, backend sử dụng thư viện `golang-jwt/v5 v5.3.1` để ký và xác thực **JWT HS256** (Access Token mặc định `15m`, Refresh Token `720h`) hỗ trợ thu hồi riêng lẻ từng thiết bị theo `jti` hoặc thu hồi toàn bộ thiết bị qua `token_version`; mật khẩu được băm bằng thuật toán **bcrypt** (`golang.org/x/crypto v0.52.0`) kèm kiểm tra giới hạn 72 byte; lưu lượng truy cập được kiểm soát bằng thuật toán **Token Bucket** (`golang.org/x/time v0.16.0`) theo IP cho các route công khai, theo UserID cho API đã đăng nhập, và hạn mức AI theo phút/ngày. Các tác vụ chạy ngầm định kỳ (`01:00` trích xuất trí nhớ, `03:00` dọn token thu hồi hết hạn, `04:00` lập sẵn lịch trình ngày theo `APP_TIMEZONE`) được vận hành bằng **Go Goroutine Scheduler** tích hợp ngay trong tiến trình API, và toàn bộ hệ thống backend được đóng gói bằng **Docker** (`Dockerfile` multi-stage từ `golang:1.26-alpine` sang `alpine:latest`) cùng **Docker Compose** cho cả môi trường phát triển và sản xuất.

### 1.4.3. Công cụ phát triển

Quá trình phân tích, lập trình, kiểm thử và triển khai hệ thống sử dụng các công cụ chính sau:
- **Android Studio**: Môi trường phát triển tích hợp (IDE) phục vụ lập trình Kotlin/Jetpack Compose, quản lý Gradle, trình giả lập Android (AVD), kiểm tra cơ sở dữ liệu (Database Inspector) và giám sát tác vụ nền (Background Task Inspector).
- **Visual Studio Code**: Môi trường lập trình chính cho mã nguồn Backend Golang, cấu hình SQL migrations và tệp Docker.
- **Docker & Docker Compose**: Khởi chạy nhất quán hệ thống gồm PostgreSQL, Qdrant và API Server ở cả môi trường phát triển cục bộ lẫn triển khai sản xuất (*production*).
- **Git**: Hệ thống quản lý mã nguồn phân tán phục vụ theo dõi lịch sử thay đổi và phối hợp phát triển các nhánh tính năng (đồng bộ offline, tối ưu lập lịch đa luồng và bảo mật).

---

## 1.5. Tổng kết chương 1

Chương 1 đã trình bày tổng quan về bài toán quản lý công việc cá nhân trong bối cảnh hiện đại, đồng thời khảo sát và đánh giá những hạn chế của các hệ thống hiện hành về tính sẵn sàng ngoại tuyến, hỗ trợ ngôn ngữ tự nhiên tiếng Việt và khả năng cá nhân hóa dài hạn. Từ đó, chương đã hệ thống hóa các cơ sở lý thuyết nền tảng làm kim chỉ nam cho toàn bộ đồ án, bao gồm: kiến trúc **Offline-first** lấy cơ sở dữ liệu cục bộ làm nguồn dữ liệu duy nhất (*SSOT*), giao thức đồng bộ hai chiều *idempotent* kết hợp tối ưu lập lịch đa luồng trên thiết bị di động, cùng mô hình **RAG** kết hợp **LLM (Google Gemini)** và **Vector Database (Qdrant)**. Cuối cùng, chương đã lựa chọn và tổng hợp bộ công nghệ phù hợp cho cả hai phía **Android (Kotlin, Jetpack Compose, Room, WorkManager)** và **Backend (Golang, Gin, PostgreSQL, Qdrant, Docker)**, tạo tiền đề kỹ thuật vững chắc cho quá trình phân tích và thiết kế chi tiết hệ thống ở Chương 2.

### CHƯƠNG 2. PHÂN TÍCH VÀ THIẾT KẾ HỆ THỐNG TASKFLOW AI
- 2.1. Phân tích yêu cầu hệ thống
  - 2.1.1. Yêu cầu chức năng
  - 2.1.2. Yêu cầu phi chức năng (hiệu năng, khả năng chịu lỗi ngoại tuyến, bảo mật)
  - 2.1.3. Biểu đồ Use Case tổng quát và phân rã
  - 2.1.4. Biểu đồ hoạt động và biểu đồ tuần tự các luồng nghiệp vụ chính
- 2.2. Thiết kế kiến trúc tổng thể
  - 2.2.1. Kiến trúc Backend (Clean Architecture + DDD) và Background Scheduler
  - 2.2.2. Kiến trúc ứng dụng Android (MVVM + Offline-first + ServiceLocator)
- 2.3. Thiết kế cơ sở dữ liệu và giao tiếp API
  - 2.3.1. Lược đồ cơ sở dữ liệu quan hệ PostgreSQL và các bản Migration
  - 2.3.2. Lược đồ cơ sở dữ liệu cục bộ Room và chiến lược nâng cấp Migration
  - 2.3.3. Thiết kế tập điểm Vector trên Qdrant
  - 2.3.4. Thiết kế RESTful API và cơ chế bảo mật (JWT, Token Revocation, Rate Limiting)
- 2.4. Tổng kết chương 2

### CHƯƠNG 3. XÂY DỰNG CÁC MODULE CỐT LÕI VÀ TÍCH HỢP TRÍ TUỆ NHÂN TẠO
- 3.1. Xây dựng hệ thống dịch vụ AI trên nền tảng Gemini và Qdrant
  - 3.1.1. Chức năng bóc tách công việc từ ngôn ngữ tự nhiên (AI Quick Add)
  - 3.1.2. Chức năng lập kế hoạch ngày thông minh (Daily AI Planning)
  - 3.1.3. Trợ lý AI Coach theo mô hình RAG và cơ chế đề xuất hành động có kiểm duyệt
  - 3.1.4. Trích xuất bộ nhớ dài hạn tự động và khử trùng lặp ngữ nghĩa Cosine
- 3.2. Xây dựng cơ chế đồng bộ Offline-first và xử lý nghiệp vụ trên Android
  - 3.2.1. Giao thức đồng bộ hai chiều idempotent (Push/Pull, Tombstone, LocalVersion)
  - 3.2.2. Bộ phân tích câu tiếng Việt ngoại tuyến (QuickAddParser) và quy tắc lặp tất định (UUIDv3)
  - 3.2.3. Tối ưu lập lịch đa luồng WorkManager (Coalescing, Micro-batching, Checkpointing, Adaptive Retry)
- 3.3. Xây dựng giao diện người dùng và các tiện ích nền tảng Android
  - 3.3.1. Hệ thống màn hình Jetpack Compose (Hôm nay, Việc làm, Lịch, Tôi, Focus, AI Coach)
  - 3.3.2. Nhắc nhở tương tác, App Widget, Shortcuts và Share Target
- 3.4. Tổng kết chương 3

### CHƯƠNG 4. KẾT QUẢ VÀ THỰC NGHIỆM
- 4.1. Kết quả đạt được
  - 4.1.1. Kết quả triển khai Backend API và đóng gói Docker
  - 4.1.2. Kết quả xây dựng ứng dụng Android TaskFlow AI
- 4.2. Thực nghiệm và kiểm thử hệ thống
  - 4.2.1. Kiểm thử các chức năng nghiệp vụ và AI (Quick Add, Daily Plan, AI Coach RAG)
  - 4.2.2. Kiểm thử đồng bộ Offline-first và Migration Room (Unit Test & Instrumented Test)
  - 4.2.3. Thực nghiệm đối chiếu hiệu năng lập lịch đa luồng (Baseline vs Proposed)
  - 4.2.4. Kiểm thử bảo mật xác thực, phân quyền dữ liệu và giới hạn tần suất
- 4.3. Đánh giá hệ thống và hướng phát triển
- 4.4. Tổng kết chương 4

- **KẾT LUẬN**
- **TÀI LIỆU THAM KHẢO**
- **PHỤ LỤC**

---

## III. TÀI LIỆU THAM KHẢO ĐỂ XÂY DỰNG ĐỀ CƯƠNG

1. Google Developers (2025–2026), *Guide to app architecture & Offline-first architecture*, Android Developers Documentation, https://developer.android.com/topic/architecture
2. Google Developers (2025–2026), *Jetpack Compose, Room Persistence Library & WorkManager Documentation*, Android Developers, https://developer.android.com/develop/ui/compose
3. Robert C. Martin (2017), *Clean Architecture: A Craftsman's Guide to Software Structure and Design*, Prentice Hall.
4. Eric Evans (2003), *Domain-Driven Design: Tackling Complexity in the Heart of Software*, Addison-Wesley.
5. The Go Programming Language & Gin Web Framework Documentation, https://go.dev/doc/ và https://gin-gonic.com/docs/
6. Google AI for Developers (2025–2026), *Gemini API Documentation (Text Generation & Embeddings)*, https://ai.google.dev/gemini-api/docs
7. Qdrant Documentation (2025), *Qdrant Vector Search Engine & Filtering Guide*, https://qdrant.tech/documentation/
8. PostgreSQL Global Development Group, *PostgreSQL 15 Documentation*, https://www.postgresql.org/docs/15/
9. Patrick Lewis et al. (2020), *Retrieval-Augmented Generation for Knowledge-Intensive NLP Tasks*, NeurIPS 2020.

---

## IV. KẾ HOẠCH THỰC HIỆN

| STT | Thời gian | Nội dung thực hiện | Kết quả dự kiến |
| :-: | :--- | :--- | :--- |
| 1 | 02/01/2026 – 18/01/2026 | Khảo sát đề tài, tìm hiểu tài liệu về Clean Architecture, MVVM Offline-first, RAG (Gemini + Qdrant); viết đề cương chi tiết | Hoàn thành Đề cương đồ án tốt nghiệp và thiết kế kiến trúc tổng thể |
| 2 | 19/01/2026 – 15/02/2026 | Phân tích nghiệp vụ, thiết kế CSDL PostgreSQL, Qdrant, Room và đặc tả RESTful API; dựng môi trường Docker Compose | Hoàn thành tài liệu thiết kế hệ thống, lược đồ DB và bộ migration |
| 3 | 16/02/2026 – 22/03/2026 | Phát triển Backend Go: module Auth (JWT, thu hồi token, rate limit), Task/Category/Stats CRUD, API đồng bộ offline và tích hợp Gemini + Qdrant (Quick Add, Daily Plan, AI Coach RAG, Memory Extraction) | Hoàn thành Backend API cùng bộ unit test cho các usecase |
| 4 | 23/03/2026 – 26/04/2026 | Phát triển ứng dụng Android (Kotlin + Jetpack Compose): tầng Room/Migration, Retrofit/OkHttp Authenticator, SyncEngine/WorkManager (kèm tối ưu đa luồng), QuickAddParser tiếng Việt, các màn hình chính, Widget và Notification | Hoàn thành ứng dụng Android hoạt động đầy đủ chế độ offline-first và kết nối Backend |
| 5 | 27/04/2026 – 17/05/2026 | Viết và chạy kiểm thử tự động (Unit Test, `MigrationTest`, `SyncEngineTest`), thực nghiệm đo hiệu năng Baseline vs Proposed, rà soát và khắc phục lỗi bảo mật/lập lịch | Báo cáo kết quả kiểm thử, số liệu thực nghiệm và bản đóng gói Docker hoàn chỉnh |
| 6 | 18/05/2026 – 05/06/2026 | Viết báo cáo Đồ án tốt nghiệp hoàn chỉnh, chuẩn bị slide thuyết trình và kịch bản demo bảo vệ | Quyển báo cáo Đồ án tốt nghiệp hoàn chỉnh và sẵn sàng bảo vệ |

---

<p align="right"><i>Hà Nội, ngày ..... tháng ..... năm 2026</i></p>

| CÁN BỘ HƯỚNG DẪN<br>*(Ký, ghi rõ họ và tên)* | SINH VIÊN<br>*(Ký, ghi rõ họ và tên)* |
| :---: | :---: |
| <br><br><br>**[Học hàm/Học vị. Họ và tên giảng viên]** | <br><br><br>**[Họ và tên sinh viên]** |
