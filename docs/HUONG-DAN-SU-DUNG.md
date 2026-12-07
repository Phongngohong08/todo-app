# Hướng dẫn sử dụng — TaskFlow AI

Ứng dụng quản lý công việc (To-Do List) tích hợp AI, thiết kế tối giản. Tài liệu này hướng dẫn người dùng cuối sử dụng toàn bộ tính năng của ứng dụng.

---

## Mục lục
1. [Bắt đầu: Đăng ký & Đăng nhập](#1-bắt-đầu-đăng-ký--đăng-nhập)
2. [Bố cục ứng dụng](#2-bố-cục-ứng-dụng)
3. [Tab Hôm nay: Ngày của tôi & lịch trình AI](#3-tab-hôm-nay-ngày-của-tôi--lịch-trình-ai)
4. [Thêm việc nhanh (gõ câu tự nhiên)](#4-thêm-việc-nhanh-gõ-câu-tự-nhiên)
5. [Tab Việc làm: danh sách & bộ lọc](#5-tab-việc-làm-danh-sách--bộ-lọc)
6. [Chi tiết công việc](#6-chi-tiết-công-việc)
7. [Việc lặp lại](#7-việc-lặp-lại)
8. [Hẹn giờ tập trung (Pomodoro)](#8-hẹn-giờ-tập-trung-pomodoro)
9. [Tab Lịch](#9-tab-lịch)
10. [Tab Tôi: mục tiêu, thống kê, tổng kết tuần](#10-tab-tôi-mục-tiêu-thống-kê-tổng-kết-tuần)
11. [AI Coach](#11-ai-coach)
12. [Nhắc nhở & thông báo](#12-nhắc-nhở--thông-báo)
13. [Widget, lối tắt & chia sẻ](#13-widget-lối-tắt--chia-sẻ)
14. [Lịch sử & Thùng rác](#14-lịch-sử--thùng-rác)
15. [Thiết lập](#15-thiết-lập)
16. [Chế độ Offline](#16-chế-độ-offline)
17. [Câu hỏi thường gặp](#17-câu-hỏi-thường-gặp)

---

## 1. Bắt đầu: Đăng ký & Đăng nhập

- **Đăng ký**: mở app lần đầu → nhấn **"Đăng ký ngay"** → nhập Họ tên, Email, Mật khẩu (tối thiểu 8 ký tự, không dùng mật khẩu quá phổ biến như `12345678`) → **Tạo tài khoản**.
- **Đăng nhập**: nhập Email + Mật khẩu → **Đăng nhập**. Sau khi đăng nhập, app mở tab **Hôm nay**.
- Nhập sai mật khẩu 5 lần liên tiếp thì tài khoản bị khóa đăng nhập 15 phút (app vẫn báo "Tài khoản hoặc mật khẩu không chính xác"). Đợi hết thời gian khóa rồi thử lại.
- Nếu điện thoại có dấu hiệu đã root, app cảnh báo một lần rồi vẫn dùng bình thường.
- Phiên đăng nhập được giữ tự động; nếu hết hạn, app sẽ tự đưa bạn về màn đăng nhập.
- Toàn bộ dữ liệu (công việc, bước con, danh mục, thứ tự sắp xếp, mục tiêu, lịch sử chat AI) lưu theo tài khoản — đăng nhập trên máy khác sẽ thấy đầy đủ.
- **Đăng xuất**: vào **Tôi → ⚙ Thiết lập → Tài khoản** (xem [mục 15](#15-thiết-lập)).

---

## 2. Bố cục ứng dụng

Thanh điều hướng dưới có 4 tab:

| Tab | Dùng để |
| :--- | :--- |
| ☀ **Hôm nay** | Chọn việc làm hôm nay ("Ngày của tôi"), xem mục tiêu ngày, lịch trình AI |
| ✔ **Việc làm** | Toàn bộ công việc, tìm kiếm, lọc, sắp xếp |
| 📅 **Lịch** | Xem việc theo ngày trong tháng |
| 👤 **Tôi** | Mục tiêu & chuỗi ngày, thống kê, tổng kết tuần, AI Coach, lịch sử, thùng rác, thiết lập |

---

## 3. Tab Hôm nay: Ngày của tôi & lịch trình AI

Tab **Hôm nay** trả lời câu hỏi *"hôm nay mình làm gì?"*.

### Thẻ đầu trang
- Ngày hôm nay và lời chào.
- **Vòng tiến độ mục tiêu**: ví dụ `2/5` = đã xong 2 trên mục tiêu 5 việc/ngày.
- **🔥 Chuỗi ngày**: số ngày liên tiếp đạt mục tiêu, kèm kỷ lục. Ngày nghỉ (cài trong Thiết lập) không làm đứt chuỗi.
- Nút 🤖 mở **AI Coach**.

### ☀ Ngày của tôi
- Là danh sách việc **bạn chọn** cho hôm nay (khác với "việc có hạn hôm nay"). Mỗi sáng danh sách tự làm mới.
- Thêm việc vào Ngày của tôi bằng: nút ☀ ở mục **Gợi ý**, menu **⋮ → Thêm vào Ngày của tôi** trên thẻ việc, công tắc trong màn chi tiết, hoặc tích **"☀ Thêm vào Ngày của tôi"** khi tạo nhanh.
- Tích ô tròn (hoặc vuốt sang phải) để hoàn thành; có **Hoàn tác** ở thanh thông báo phía dưới.

### Gợi ý cho hôm nay
App gợi ý những việc nên cân nhắc: **quá hạn**, **đến hạn hôm nay**, **hôm qua đã chọn mà chưa xong**, và **ưu tiên cao chưa có hạn**. Nhấn ☀ để thêm từng việc, hoặc **Thêm tất cả**.

### 🗓 Lịch trình AI
- Nhấn **Xếp lịch** / **Xếp lại**: AI xếp các việc thành khung giờ. Nếu bạn đã chọn Ngày của tôi, AI **chỉ xếp các việc đã chọn**; mỗi khung dài đúng **thời lượng ước tính** của việc (nếu có).
- **Tích ô tròn** trên khung giờ để hoàn thành việc ngay trên lịch.
- **Bấm vào giờ** bên trái để đổi giờ bắt đầu — các khung phía sau bị trùng sẽ tự dời xuống; hoặc chọn **Bỏ khỏi lịch**.
- Nút **▶** bắt đầu hẹn giờ tập trung cho việc đó.
- Khi danh sách việc thay đổi (thêm việc mới vào Ngày của tôi, xóa việc…), app hiện dòng **"Danh sách việc đã thay đổi so với lịch — nhấn để xếp lại"**.
- Lịch trình AI cần mạng. Mỗi người có giới hạn lượt dùng AI mỗi phút/mỗi ngày.

---

## 4. Thêm việc nhanh (gõ câu tự nhiên)

Nhấn nút **+** (ở tab Hôm nay hoặc Việc làm) rồi **gõ như nói chuyện**. App hiểu ngay khi bạn gõ — **không cần mạng** — và tô màu phần đã hiểu, kèm dòng **"Hiểu là: …"** để bạn kiểm tra:

```
Nộp báo cáo mai 3h chiều !cao #Công việc
```
→ tiêu đề **Nộp báo cáo**, hạn **ngày mai 15:00**, ưu tiên **Cao**, danh mục **Công việc**.

| Bạn gõ | App hiểu |
| :--- | :--- |
| `hôm nay`, `mai`, `ngày mai`, `ngày kia` | Ngày |
| `thứ 2` … `thứ 7`, `t2` … `t7`, `chủ nhật`, `cn` | Thứ gần nhất (kể cả hôm nay) |
| `thứ 6 tuần sau`, `tuần sau`, `cuối tuần` | Thứ của tuần sau / thứ 2 tuần sau / Chủ nhật |
| `15/10`, `15/10/2027` | Ngày cụ thể (ngày đã qua trong năm → năm sau) |
| `3 ngày nữa`, `sau 2 tuần` | Tính từ hôm nay |
| `3h`, `15:30`, `9 giờ sáng`, `8h rưỡi tối`, `3h chiều` | Giờ (không ghi buổi: 1–6 giờ hiểu là chiều) |
| `sáng mai`, `tối nay`, `chiều mai` | Ngày + giờ mặc định của buổi (9:00 / 12:00 / 15:00 / 20:00) |
| `!cao`, `!gấp`, `p1` · `!tb`, `p2` · `!thấp`, `p3` | Độ ưu tiên |
| `#Công việc`, `#work`, `#Học tiếng Anh` | Danh mục (tên chưa có sẽ được tạo mới) |
| `hằng ngày`, `mỗi tuần`, `mỗi tháng`, `mỗi thứ 2 và thứ 5` | Việc lặp lại |

- Gõ **không dấu** cũng được (`nop bao cao mai 3h chieu`).
- Chỉ có ngày mà không có giờ → việc **cả ngày**: chỉ tính là quá hạn khi sang ngày hôm sau.
- Phần app không nhận ra thì chọn bằng chip bên dưới (**Hạn**, **Danh mục**, **Ưu tiên**).
- **Chi tiết**: mở form đầy đủ với nội dung đã điền. **Mẫu**: thư viện việc làm sẵn. **AI**: gửi câu dài/phức tạp cho AI phân tích (cần mạng).
- Ô trống thì có các **mẫu gợi ý** (💧 Uống nước, 📚 Học tập…) để điền nhanh.

---

## 5. Tab Việc làm: danh sách & bộ lọc

### Các nhóm
| Nhóm | Gồm |
| :--- | :--- |
| **Quá hạn** (màu đỏ) | Việc đã qua hạn. Nút **Dời tất cả → Sang hôm nay / Sang ngày mai** dời hết một lần (có Hoàn tác) |
| **Hôm nay** | Việc đến hạn trong hôm nay |
| **Sắp tới** | Việc có hạn sau hôm nay |
| **Chưa có hạn** | Việc chưa đặt hạn |
| **Đã xong hôm nay** | Việc hoàn thành trong hôm nay (tích lại để mở lại) |

### Tìm & lọc
- **Ô tìm kiếm**: lọc theo tiêu đề/mô tả.
- **Bộ lọc nhanh**: Tất cả · **Quá hạn** · **Ưu tiên cao** · **Chưa có hạn** · **Việc lặp**.
- **Danh mục**: Mọi danh mục / Cá nhân / Công việc / Khác / danh mục bạn tự tạo.
- **Sắp xếp**: Thủ công (kéo-thả) / Hạn chót / Ưu tiên / Tên (A-Z). Nút ☰ ở thẻ đầu trang bật chế độ **kéo-thả**.
- **Kéo danh sách xuống** để đồng bộ ngay với máy chủ.

### Trên mỗi thẻ việc
- **Ô tròn** / **vuốt sang phải**: hoàn thành. **🚩**: đổi độ ưu tiên. **⋮**: Thêm vào Ngày của tôi · Bắt đầu tập trung · Chỉnh sửa · Xóa.
- Dòng **⚡ Nên làm trước · lý do** (ví dụ *"Quá hạn 2 ngày · Ưu tiên cao"*, *"Hạn trong 5 giờ"*) đánh dấu tối đa 3 việc nên làm trước, dựa trên hạn chót và độ ưu tiên.
- Chip ở đáy thẻ: danh mục, hạn (*Hôm nay*, *Ngày mai 15:00*, *T6 10/07*…), ⏱ thời lượng, ☑ tiến độ bước con, kiểu lặp.
- ☀ = đang trong Ngày của tôi · ☁ = thay đổi chưa gửi lên máy chủ · 🔁 = việc lặp.

---

## 6. Chi tiết công việc

Bấm vào thẻ để mở. Các mục:

1. **📝 Tên & Mô tả**.
2. **☀ Ngày của tôi** — công tắc thêm/bỏ việc khỏi danh sách hôm nay.
3. **🎯 Độ ưu tiên** — Thấp / Trung bình / Cao.
4. **📅 Hạn chót** — chọn nhanh (Hôm nay / Ngày mai / 3 ngày sau / Cuối tuần / Không), hoặc chọn **ngày** và (tùy chọn) **giờ**. Không chọn giờ = **Cả ngày**.
5. **⏱ Thời lượng ước tính** — 15 phút … 3 giờ. Giúp AI xếp lịch trong ngày đúng độ dài.
6. **🏷️ Danh mục** — chọn hoặc tạo danh mục mới (tối đa 50 ký tự).
7. **🔁 Lặp lại** — xem [mục 7](#7-việc-lặp-lại).
8. **🔔 Lời nhắc** — việc có giờ: đúng giờ / trước 5, 10, 30 phút, 1 giờ, 1 ngày. Việc cả ngày: buổi sáng của ngày đến hạn (giờ đặt trong Thiết lập) hoặc trước 1 ngày.
9. **✅ Các bước con** — checklist có thanh tiến độ.

Trên thanh tiêu đề (việc đã có): **⏱** bắt đầu tập trung; **⋮ → Bỏ qua lần này** (việc lặp) · **Xóa**.

---

## 7. Việc lặp lại

- Chọn **Hằng ngày / Hằng tuần / Hằng tháng**, rồi **Mỗi N** ngày/tuần/tháng (ví dụ *mỗi 2 tuần vào T2, T4*).
- **Lần tiếp theo tính từ**:
  - **Lịch cố định** — ví dụ *họp mỗi thứ 2*: làm trễ cũng không đổi lịch.
  - **Ngày hoàn thành** — ví dụ *tưới cây 3 ngày sau lần tưới trước*: làm trễ thì lần sau dời theo.
- **Ngày kết thúc** (tùy chọn): không tạo lần lặp nào sau ngày này.
- Khi hoàn thành một việc lặp, **lần kế tiếp được tạo ngay** (kể cả khi offline), hạn luôn ở tương lai. Mở lại việc vừa xong sẽ thu hồi lần kế tiếp nếu nó chưa được làm.
- **Bỏ qua lần này** (menu ⋮ trong chi tiết): chuyển sang lần kế tiếp mà **không** tính là hoàn thành (không ảnh hưởng thống kê/chuỗi ngày).
- Việc lặp cần có hạn chót. Bước con được chép (chưa tích) sang lần kế tiếp.

---

## 8. Hẹn giờ tập trung (Pomodoro)

- Mở từ: nút **▶** trên lịch trình AI, **⋮ → Bắt đầu tập trung** trên thẻ, nút **⏱** trong chi tiết, hoặc lối tắt **Tập trung** (nhấn giữ icon app).
- Một phiên **25 phút** tập trung → nghỉ **5 phút**. 🍅 đếm số phiên đã xong cho việc đó.
- Đóng app vẫn đếm đúng; hết giờ có thông báo (kèm nút **Việc đã xong**). Khi đang chạy, tab Hôm nay hiện thanh đếm ngược nhỏ.
- **✓ Việc đã xong**: hoàn thành việc và kết thúc phiên.

---

## 9. Tab Lịch

- **◀ ▶** chuyển tháng; ngày có việc có **chấm màu** theo độ ưu tiên.
- Việc lặp hiện ở **tất cả các ngày lặp** trong 12 tháng tới (tôn trọng "mỗi N" và ngày kết thúc); các lần tương lai hiện **mờ** với nhãn "dự kiến".
- Bấm một ngày để xem danh sách việc; bấm việc để mở chi tiết.

---

## 10. Tab Tôi: mục tiêu, thống kê, tổng kết tuần

- **Thẻ mục tiêu**: tiến độ hôm nay, 🔥 chuỗi ngày, kỷ lục. Bấm để sửa mục tiêu.
- **Lối tắt**: 📅 Tổng kết tuần · 🤖 AI Coach · ✅ Đã hoàn thành · 🗑️ Thùng rác. Nút **⚙** góc trên mở Thiết lập.
- **📊 Thống kê**: số việc Hoàn thành / Đang chờ / **Ngày đạt mục tiêu** trong năm; bản đồ nhiệt cả năm; phân bố việc đang chờ theo danh mục.
- **📈 Biểu đồ**: số việc hoàn thành 7 ngày qua.
- **🧠 Trí nhớ AI**: các thói quen AI quan sát được; **Phân tích thói quen bằng AI** để cập nhật, xóa được từng mục.

### Tổng kết tuần
Xem lại 7 ngày gần nhất: số việc xong và **so với tuần trước (▲/▼ %)**, biểu đồ từng ngày, **ngày năng suất nhất**, số ngày đạt mục tiêu, số việc **xong trễ hạn**, số việc **đang quá hạn**, việc đã làm theo danh mục, và danh mục **đang tồn nhiều nhất**. Nút **Nhờ AI Coach lập kế hoạch tuần tới** mở AI Coach với câu hỏi đã soạn sẵn từ số liệu tuần này.

Tối Chủ nhật 19:00 app gửi thông báo nhắc xem Tổng kết tuần (tắt được trong Thiết lập).

---

## 11. AI Coach

- Mở từ nút 🤖 ở tab Hôm nay hoặc lối tắt ở tab Tôi.
- Nhắn tin để được tư vấn sắp xếp công việc, tạo động lực, phân tích thói quen trì hoãn. Có sẵn các **gợi ý câu hỏi** khi bắt đầu.
- **Đề xuất hành động**: dưới câu trả lời, AI có thể đề xuất tối đa 3 thay đổi cụ thể — ví dụ *"Dời 2 việc quá hạn sang sáng mai"*, *"Chia 'Viết luận văn' thành 4 bước"*, *"Đưa 3 việc vào Ngày của tôi"*. **Không có gì thay đổi cho tới khi bạn bấm Áp dụng.**
- AI ghi nhớ thói quen của bạn theo thời gian; cuộc trò chuyện được lưu theo tài khoản.
- Cần mạng; mỗi người có giới hạn lượt dùng AI mỗi phút/mỗi ngày.

---

## 12. Nhắc nhở & thông báo

- **Quyền thông báo** chỉ được hỏi khi bạn **đặt hạn chót/nhắc việc lần đầu**, bật tóm tắt buổi sáng, hoặc bắt đầu phiên tập trung (Android 13+).
- **Nhắc việc**: theo mục 🔔 Lời nhắc trong chi tiết (không cần mạng). Việc cả ngày được nhắc vào giờ mặc định buổi sáng (Thiết lập → Thông báo).
- Trên thông báo nhắc việc có 3 nút:
  - **Hoàn thành** — đánh dấu xong ngay (cả khi không có mạng).
  - **Hoãn 1 giờ**.
  - **Hoãn…** — chọn *15 phút nữa / 1 giờ / 3 giờ / Tối nay 20:00 / Sáng mai 08:00 / Thứ 2 tuần sau* (cuối tuần).
- Việc đã được hoàn thành trên thiết bị khác sẽ không bị nhắc nữa.
- **Tóm tắt buổi sáng** (mặc định 07:30): *"3 việc đến hạn · 1 việc quá hạn · 4 việc trong Ngày của tôi"*. Ngày trống thì không gửi. Bấm để mở tab Hôm nay.
- **Tổng kết tuần**: tối Chủ nhật 19:00.

---

## 13. Widget, lối tắt & chia sẻ

### Widget màn hình chính
1. Nhấn giữ vùng trống màn hình chính → **Widgets** → **TaskFlow AI** → kéo ra màn hình.
2. Widget liệt kê việc chưa xong, **Ngày của tôi (☀) lên đầu**, hạn quá hạn tô đỏ.
3. **Bấm ○** để hoàn thành ngay trên widget · **bấm tên việc** để mở việc đó · **+** để thêm việc · bấm tiêu đề để mở tab Hôm nay.

### Lối tắt (nhấn giữ icon app)
**Thêm việc** · **Hôm nay** · **Tập trung**.

### Chia sẻ từ app khác
Trong trình duyệt, Zalo, ghi chú… chọn **Chia sẻ → Thêm vào TaskFlow**: thanh tạo nhanh mở ra với nội dung đã điền sẵn (ngày giờ trong câu cũng được nhận ra).

---

## 14. Lịch sử & Thùng rác

- **Đã hoàn thành** (tab Tôi): việc đã xong, gom theo ngày hoàn thành; nút ↺ để mở lại.
- **Thùng rác** (tab Tôi): việc đã xóa được giữ **30 ngày** — kể cả việc xóa trên thiết bị khác. **Khôi phục** đưa việc trở lại (và đồng bộ lên máy chủ); **Xóa vĩnh viễn** hoặc **Dọn sạch** để xóa hẳn. Nếu đang offline, việc xóa hẳn sẽ hoàn tất sau khi đồng bộ.
- Ngay sau khi xóa / hoàn thành / dời hạn, thanh thông báo phía dưới có nút **Hoàn tác**.

---

## 15. Thiết lập

Mở **Tôi → ⚙**:
- **🌗 Giao diện**: Sáng / Tối / Theo hệ thống.
- **🕐 Nhịp sinh hoạt**: giờ bắt đầu buổi sáng, kết thúc buổi tối, thời lượng phiên làm việc mặc định (15–480 phút) — AI dùng để xếp lịch trình.
- **🎯 Mục tiêu hằng ngày**: số việc muốn hoàn thành mỗi ngày (1–50) và **ngày nghỉ** (ví dụ T7, CN — không làm đứt chuỗi).
- **🏷️ Danh mục**: thêm / xóa danh mục tự tạo (3 danh mục mặc định không xóa được).
- Nhấn **Lưu thiết lập** cho các mục trên (lưu theo tài khoản).
- **🔔 Thông báo** (áp dụng ngay, theo từng máy): bật/tắt và giờ **tóm tắt buổi sáng**, bật/tắt **tổng kết tuần**, **giờ nhắc cho việc "cả ngày"**.
- **👤 Tài khoản**:
  - **Khóa ứng dụng** — cần điện thoại đã đặt mã khóa màn hình. Khi bật, app hỏi vân tay/khuôn mặt/mã máy lúc mở và khi quay lại sau 30 giây; không chụp được màn hình app; thông báo và widget không hiện tên việc.
  - **Đổi mật khẩu** — nhập mật khẩu hiện tại và mật khẩu mới hai lần. Máy này vẫn đăng nhập; các thiết bị khác sẽ phải đăng nhập lại.
  - **Xóa tài khoản** — nhập mật khẩu để xác nhận. Bạn bị đăng xuất ở mọi thiết bị, không đăng nhập lại được; dữ liệu bị xóa hẳn sau 30 ngày. Thay đổi chưa đồng bộ trên máy bị bỏ.
  - **Đăng xuất khỏi máy này** — các thiết bị khác vẫn đăng nhập.
  - **Đăng xuất khỏi mọi thiết bị** — dùng khi mất điện thoại hoặc đăng nhập nhầm ở máy lạ.
  - App gửi nốt các thay đổi chưa đồng bộ trước khi đăng xuất; nếu đang offline, app hỏi lại vì đăng xuất lúc đó sẽ làm mất các thay đổi chưa gửi.
- **ℹ️ Giới thiệu**: phiên bản và hỏi đáp nhanh.

---

## 16. Chế độ Offline

App lưu mọi thứ trên máy trước, nên **dùng bình thường khi mất mạng**:
- Thêm (kể cả gõ câu tự nhiên), sửa, hoàn thành, xóa, khôi phục, sắp xếp, Ngày của tôi, bước con, danh mục, hẹn giờ tập trung — tất cả vẫn hoạt động.
- Banner phía trên danh sách cho biết đang offline và số thay đổi đang chờ gửi; thẻ chưa gửi có biểu tượng **☁**.
- Khi có mạng trở lại, app **tự đồng bộ** (không cần mở app) — hoặc kéo danh sách xuống để đồng bộ ngay.
- Thống kê, mục tiêu, chuỗi ngày, tổng kết tuần, lịch sử, thùng rác, tóm tắt buổi sáng đều tính trên máy nên xem được khi offline.
- Các tính năng AI (Lịch trình AI, AI Coach, phân tích bằng AI, Trí nhớ AI) cần có mạng.

---

## 17. Câu hỏi thường gặp

**Chọn "Hôm nay" lúc chiều mà việc báo quá hạn?**
→ Không còn nữa: chọn ngày mà không chọn giờ là việc **cả ngày**, chỉ quá hạn khi sang ngày hôm sau. Nếu bạn đã chọn một giờ cụ thể thì việc quá hạn sau giờ đó.

**Không nhận được thông báo nhắc việc?**
→ Kiểm tra đã cấp quyền thông báo cho app (Cài đặt hệ thống → Ứng dụng → TaskFlow AI → Thông báo), và công việc có đặt hạn chót chưa.

**Gõ câu mà app hiểu sai?**
→ Xem dòng **"Hiểu là: …"** trước khi lưu; chỉnh lại bằng chip bên dưới hoặc nhấn **Chi tiết**. Câu phức tạp hãy dùng nút **AI**. Tên người như "Mai" viết hoa giữa câu không bị hiểu là "ngày mai".

**Bấm hoàn thành, xóa hoặc dời hạn nhầm?**
→ Bấm **Hoàn tác** trên thanh thông báo phía dưới. Nếu đã lỡ: việc đã xong mở lại được ở nhóm "Đã xong hôm nay" hoặc **Tôi → Đã hoàn thành**; việc đã xóa khôi phục ở **Tôi → Thùng rác** (trong 30 ngày).

**Chuỗi ngày bị đứt dù cuối tuần tôi nghỉ?**
→ Đặt **ngày nghỉ** trong Thiết lập → Mục tiêu hằng ngày. Ngày nghỉ không làm được việc nào cũng không làm đứt chuỗi.

**Đổi sang máy khác có mất dữ liệu không?**
→ Không — công việc, bước con, danh mục, mục tiêu và lịch sử chat đều lưu theo tài khoản. Cài đặt thông báo là theo từng máy.

**Thay đổi làm trên máy A chưa thấy ở máy B?**
→ Kéo danh sách xuống trên máy B để đồng bộ ngay. Nếu cả hai máy cùng sửa một việc khi offline, bản đồng bộ sau cùng sẽ được giữ.

**Widget không cập nhật?**
→ Mở app một lần; widget tự làm mới sau mỗi thay đổi.
