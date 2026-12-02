# 03. 14 Luồng End-to-End (E2E) Trọng Tâm & Hướng Dẫn Thao Tác Trên Giao Diện Frontend UI

> **Mục tiêu:** Tổng hợp **14 luồng nghiệp vụ End-to-End tiêu biểu nhất** phủ trọn 3 vai trò (**Nhân viên** · **Quản lý** · **HR/Admin**) cùng hướng dẫn từng bước bấm cụ thể trên giao diện Web (Desktop & Mobile) giúp người thuyết trình làm chủ 100% buổi Demo sống.
>
> **Địa chỉ chạy Local:** `http://localhost:3000`
> **Tài khoản demo chuẩn (Mật khẩu chung: `123456`):**
> - Nhân viên: `136ACT` *(VŨ VĂN LUẬN)* · `137ACT` *(QA dự phòng)*
> - Quản lý / Trưởng nhóm: `05ACT` *(NGUYỄN THANH TÙNG — Manager)* · `138ACT` *(Đỗ Minh Khôi — Team Lead demo 2 trục quyền)*
> - HR / Admin: `01HR` *(Nguyễn Thị Thu Hà — HR Manager)* · `Admin` *(Quản trị viên)*

---

## Bản Đồ Nhanh 14 Luồng E2E

| # | Tên Luồng E2E | Vai trò tham gia | Phân hệ | Điểm ăn tiền khi Demo |
|---|---|---|---|---|
| **01** | Onboarding Nhân sự (Thêm mới / Import Excel) → Đổi mật khẩu lần đầu | HR → NV | Auth & Org | Xem trước quỹ phép Onboarding, Import file mẫu 2 sheet, ép đổi mật khẩu mạnh |
| **02** | Đăng ký Khuôn mặt Sinh trắc học → HR Duyệt 4 mắt | NV → HR | AI Face | Chặn đeo khẩu trang, duyệt 4 mắt, **tự xóa sạch ảnh thô**, nạp vector 128D vào `pgvector` |
| **03** | Đăng ký Thiết bị Chấm công (2 máy tự duyệt / máy 3 HR duyệt) & Passkey | NV → HR | Security | Hạn mức 2 máy tự kích hoạt, đăng nhập 1 chạm Touch ID / Face ID |
| **04** | Chấm công 1 chạm 5 lớp song song (< 4 giây) | NV | Chấm công | Hiển thị từng lớp xanh/đỏ rõ ràng, Liveness 3 frame, bắt chấm công hộ |
| **05** | Tạo Đơn từ Auto-Fill (Đi muộn / Bổ sung / Nghỉ phép / WFH) → Duyệt Hàng loạt | NV → QL | Đơn từ | Tự đọc log thật điền sẵn phút đi muộn; Bulk Approve 1 thao tác ghi 1 dòng audit |
| **06** | Lịch nhóm 4 tầng, Phát hiện xung đột vắng mặt & Xử lý SLA / Tự duyệt | QL / Team Lead | Quản lý | Thấy ngay ai nghỉ trùng ngày; Team Lead `138ACT` duyệt được dù role `EMPLOYEE` |
| **07** | Bảng công cá nhân → Khiếu nại trong cửa sổ 2 ngày → HR Xử lý cập nhật công | NV ↔ HR | Bảng công | Minh bạch 2 chiều, ô sửa tô đỏ thấy rõ ai sửa & lý do |
| **08** | Vận hành Bảng công 53 cột → Sửa ô/Hàng loạt → Chốt & Khóa kỳ → Xuất Excel | HR | Tính lương | Khớp 100% 53 cột & công thức file thật `Pine team_T10.2026` |
| **09** | Quản trị Sổ phép toàn công ty, Import CSV số dư & Tự động hoàn phép ngày lễ | HR → NV | Nghỉ phép | Đổi ngày lễ → tự động hoàn phép đã duyệt; thẻ "Tổng phép còn lại" tự cộng phép năm + tồn |
| **10** | Sửa Quy định trên Bộ Quy Tắc (13 Rule) → Rollback 1 chạm → Tra cứu `Ctrl+K` | HR → NV | Rule Engine | Đổi quy định không gọi Dev, 1 nguồn sự thật tự cập nhật ngay trang *Nội quy & quy chế* |
| **11** | Vòng đời Thiết lập OKR (Chu kỳ → Mục tiêu công ty 20% → Form 4 Box → Duyệt) | HR → NV → QL | OKR | Chép 1-chạm mục tiêu của Quản lý, 2 nhóm Business/People, khóa sửa sau khi nộp |
| **12** | Check-in Tiến độ OKR (đính kèm minh chứng) & Review Coaching 1-on-1 Giữa năm | NV → QL | OKR | Tự điền số kỳ trước; Quản lý ghi biên bản coaching, điều chỉnh/bớt mục tiêu có audit |
| **13** | Đánh giá OKR Cuối năm (1–5 nguyên) → Review Nhóm → Báo cáo HR 9 trường & OKR Cấp cao | NV → QL → HR | OKR | Điểm TB tự tính không A/B/C/D; Xuất Excel 9 trường & OKR Cấp cao trình BGĐ |
| **14** | Cấu hình/Reset Gmail Doanh nghiệp, Tuỳ chỉnh Thông báo 3 kênh & Audit Log bất biến | HR / Tất cả | Nền tảng | Email test tùy chọn, Reset Gmail 1 chạm, Giờ yên lặng + Digest 08h, Audit Log chặn xóa `HTTP 405` |

---

## Chi Tiết Hướng Dẫn Thao Tác Từng Luồng Trên Frontend UI

---

### Flow 01: Onboarding Nhân Sự (Thêm Mới / Import Excel) → Kích Hoạt & Đổi Mật Khẩu Lần Đầu
- **Tài khoản & Route:** `01HR` (`/admin/employees`) → Nhân viên mới (`/login`)
- **Các bước thao tác trên UI:**
  1. Đăng nhập `01HR` / `123456` → Menu trái mục **Quản trị nhân sự → Quản lý nhân viên** (`/admin/employees`).
  2. **Cách A — Thêm từng người:** Bấm nút **Thêm nhân viên** → mở modal *"Thêm Nhân Viên Mới Vào Tổ Chức"*. Nhập Mã NV, Họ tên, Email, SĐT, chọn Nhóm, Chức danh, Quản lý trực tiếp, Ngày vào làm, Trạng thái (*Thử việc* / *Chính thức*). Quan sát khung **xem trước quỹ phép Onboarding** tự động tính. Bấm **Tạo Nhân Viên & Gửi Email Kích Hoạt** → copy mật khẩu tạm hoặc kiểm tra email kích hoạt mang nhận diện Ascend Tech.
  3. **Cách B — Import hàng loạt:** Bấm nút **Import Excel** → bấm **Tải File Mẫu Excel** (file `.xlsx` gồm 2 sheet: *Danh sách nhân viên* + *Danh mục tham chiếu* nhóm/vai trò) → điền dữ liệu → tải file lên → hệ thống hiển thị báo cáo thành công/lỗi chi tiết theo từng dòng và cho phép **Tải CSV kết quả**.
  4. **Chuyển thử việc sang chính thức (khi hết thử việc):** Tại dòng nhân viên đang thử việc, bấm nút **Kết thúc thử việc** → hệ thống tự động cộng bù phép năm tương ứng.
  5. **Kích hoạt phía Nhân viên:** Đăng nhập tài khoản mới tại `/login` → hệ thống lập tức bật modal bắt buộc ***"Bắt Buộc Đổi Mật Khẩu Lần Đầu"*** (yêu cầu ≥ 8 ký tự, chữ hoa, chữ thường, số, ký tự đặc biệt) → sau khi đổi thành công tự chuyển thẳng sang bước đăng ký khuôn mặt (`/auth/enroll-face`).
- **Kết quả kỳ vọng:** Mọi tài khoản mới đều đi qua quy trình bảo mật chuẩn, tự động đồng bộ vào Cây tổ chức 21 nhóm và Sổ phép mà HR không phải nhập tay nhiều nơi.

---

### Flow 02: Đăng Ký Khuôn Mặt Sinh Trắc Học → HR Duyệt 4 Mắt (Xóa Ảnh Thô)
- **Tài khoản & Route:** `136ACT` (`/auth/enroll-face`) → `01HR` (`/admin/face-enrollments`)
- **Các bước thao tác trên UI:**
  1. **Phía Nhân viên (`136ACT`):** Bấm badge **"Chưa ĐK Mặt"** trên Header (hoặc vào **Hồ sơ cá nhân → Bảo mật & đăng nhập → Đăng ký khuôn mặt**, route `/auth/enroll-face`).
  2. Trên tab **Đăng ký 1 góc (chính diện)**, cấp quyền Webcam, căn mặt vào khung bầu dục (không đeo khẩu trang/che mũi miệng — nếu đeo khẩu trang AI sẽ chặn ngay với cảnh báo cụ thể).
  3. Tick xác nhận **Đồng ý sử dụng dữ liệu sinh trắc học (Consent)** → bấm **Chụp ảnh** → gửi đăng ký. Giao diện chuyển sang trạng thái **Chờ duyệt mặt** (hồ sơ chưa kích hoạt ngay).
  4. **Phía HR (`01HR` — người khác với người đăng ký):** Vào **Quản trị nhân sự → Duyệt khuôn mặt** (`/admin/face-enrollments`), chọn tab **Chờ duyệt**.
  5. Bấm **Xem ảnh** để mở hộp thoại đối chiếu ảnh chụp của nhân viên (hỗ trợ phím `←/→` xem các góc nếu có).
  6. Bấm **Duyệt** (hoặc **Từ chối yêu cầu** kèm lý do bắt buộc để NV chụp lại).
  7. Chuyển sang tab **Đã duyệt** và **Hồ sơ đã nạp**: quan sát trạng thái ảnh gốc đã được **xóa sạch khỏi DB** và nhân viên đã có mặt trong danh sách vector 128D trên `pgvector`.
- **Điểm nhấn Demo:** Nguyên tắc **4 mắt** (HR không tự duyệt chính mình) và **xóa 100% ảnh thô ngay sau khi duyệt** để bảo vệ quyền riêng tư tuyệt đối.

---

### Flow 03: Đăng Ký Thiết Bị Chấm Công & Cài Đặt Passkey Đăng Nhập Không Mật Khẩu
- **Tài khoản & Route:** `136ACT` (`/attendance/devices`, `/account/passkey`) → `01HR` (`/admin/devices`)
- **Các bước thao tác trên UI:**
  1. **Đăng ký thiết bị chấm công:** Đăng nhập `136ACT` → Menu **Cá nhân → Thiết bị của tôi** (`/attendance/devices`) → bấm **Đăng ký thiết bị mới** (`/attendance/devices/add`).
  2. Hệ thống tự nhận diện trình duyệt/OS và `deviceKey` (`dev-...`). Nhập tên gợi nhớ thiết bị:
     - Nếu đang có `< 2` máy (trong hạn mức `max_devices = 2`): thiết bị được **kích hoạt ngay lập tức**.
     - Nếu là **máy thứ 3**: bắt buộc nhập lý do và chuyển sang trạng thái **Chờ HR duyệt**.
  3. **HR duyệt máy thứ 3 (`01HR`):** Vào **Quản trị nhân sự → Quản lý thiết bị** (`/admin/devices`), tab **Chờ duyệt** → bấm **Duyệt** (hoặc **Xoá yêu cầu** có ghi chú audit).
  4. **Đăng ký Passkey đăng nhập 1 chạm:** Nhân viên vào **Cá nhân → Passkey & bảo mật** (`/account/passkey`) → bấm **Đăng ký passkey** → xác thực vân tay / Face ID trên máy.
  5. Đăng xuất ra màn `/login` → bấm **"Đăng nhập bằng Passkey (Vân tay / Face ID)"** → vào thẳng hệ thống không cần gõ mã NV hay mật khẩu.
- **Điểm nhấn Demo:** Passkey tách biệt với thiết bị chấm công (không chiếm slot 2 máy), mang lại trải nghiệm đăng nhập hiện đại chuẩn WebAuthn/FIDO2.

---

### Flow 04: Chấm Công 1 Chạm Với Khung 5 Lớp Chống Gian Lận Song Song (< 4 Giây)
- **Tài khoản & Route:** `136ACT` (`/attendance/checkin` — hoặc mở URL trên điện thoại sẽ tự vào thẳng màn này!)
- **Các bước thao tác trên UI:**
  1. Đăng nhập `136ACT` → bấm **Chấm công** ở Sidebar (hoặc nút tròn đỏ **Chấm Công** ở giữa thanh điều hướng dưới đáy trên Mobile).
  2. Webcam trước tự động bật với khung tròn dẫn hướng *"Nhìn thẳng vào camera"*. Hệ thống hiển thị sẵn ca làm việc hôm nay, trạng thái thiết bị, và banner nhắc nếu hôm qua quên check-out.
  3. Chọn chế độ **VÀO** (hoặc **RA** — hệ thống tự gợi ý theo khung giờ ca) → bấm nút tròn lớn **VÀO** / **RA**.
  4. Trong chưa đầy **4 giây**, quan sát **Khung 5 lớp kiểm tra** cập nhật trạng thái tuần tự:
     - `1. Khóa thiết bị đã đăng ký`
     - `2. Mạng nội bộ công ty (Wi-Fi / IP server)`
     - `3. Tọa độ GPS trong bán kính văn phòng (150m, sai số ≤ 100m)`
     - `4. Khung giờ ca làm việc hợp lệ`
     - `5. Nhận diện khuôn mặt AI & Liveness (3 frame, ngưỡng ≥ 85%)`
  5. **Trường hợp thành công:** 5 lớp đều xanh, hiện % độ khớp khuôn mặt, giờ server UTC+7 và ghi nhận công hôm nay.
  6. **Trường hợp bị chặn (ví dụ sai IP/GPS/mặt):** Lớp bị lỗi tô đỏ rõ ràng kèm hướng dẫn hành động ngay (ví dụ: link tạo đơn WFH nếu ngoài bán kính GPS, hiện IP thực server thấy nếu sai mạng, hoặc cảnh báo `PROXY_PUNCH_DETECTED` nếu dùng mặt người khác).
- **Điểm nhấn Demo:** Chỉ **1 chạm thay vì 4 thao tác**, minh bạch tuyệt đối lớp nào chặn và vì sao.

---

### Flow 05: Tạo Đơn Từ Tự Điền (Auto-Fill) & Quản Lý Duyệt Hàng Loạt (Bulk Approve)
- **Tài khoản & Route:** `136ACT` (`/attendance/requests`) → `05ACT` (`/attendance/approvals` hoặc `/todo`)
- **Các bước thao tác trên UI:**
  1. **Phía Nhân viên (`136ACT`):** Vào **Chấm công → Đơn của tôi** (`/attendance/requests`). Quan sát 3 thẻ hạn mức ở đầu trang: **Đi muộn**, **Bổ sung công**, **WFH tuần này**.
  2. **Demo Auto-fill 1 chạm:** Nếu có ngày đi muộn hoặc thiếu giờ ra (như tài khoản `137ACT`), bấm ngay nút gợi ý **+ Đi muộn {p}p** hoặc **+ Giờ ra** → form tạo đơn tự điền sẵn ngày và số phút từ log chấm công thật!
  3. **Tạo đơn mới:** Bấm **Tạo đơn mới** → chọn 1 trong 4 loại (`Nghỉ phép`, `WFH`, `Đi muộn / Về sớm`, `Bổ sung chấm công`), chọn ngày/ca (sáng/chiều/cả ngày), đính kèm chứng từ nếu là Nghỉ ốm/Thai sản → bấm **Lưu nháp** (nếu chưa gửi) hoặc **Gửi duyệt**. *(Nếu tạo WFH trùng buổi với đơn Nghỉ phép đã có, hệ thống cảnh báo xung đột và cho phép tự hủy đơn cũ thay thế.)*
  4. **Phía Quản lý (`05ACT`):** Vào **Quản lý → Duyệt đơn** (`/attendance/approvals`), tab **Chờ duyệt**.
  5. **Duyệt hàng loạt (2 thao tác thay vì 12 lần duyệt):** Tick chọn nhiều đơn (hoặc vào màn **Cần làm** `/todo` → tab **Duyệt đơn** → bấm nút **Duyệt nhanh {N} mục xanh**) → bấm **Duyệt {N} đơn đã chọn** → xác nhận.
  6. **Từ chối & Sửa gửi lại:** Với 1 đơn cần từ chối, bấm **Từ chối** → nhập lý do bắt buộc. Quay lại `136ACT` → tab **Bị từ chối** → bấm **Sửa & gửi lại** mà không cần tạo đơn từ đầu.
- **Điểm nhấn Demo:** Giảm 12 thao tác duyệt mỗi tuần của Quản lý xuống còn **2 cú bấm**, đồng thời ghi **1 dòng Audit Log tổng hợp** cho cả lô duyệt.

---

### Flow 06: Lịch Nhóm 4 Tầng, Cảnh Báo Xung Đột & Phân Quyền 2 Trục (Team Lead)
- **Tài khoản & Route:** `05ACT` & `138ACT` (`/attendance/team-schedule`, `/attendance/approvals`)
- **Các bước thao tác trên UI:**
  1. Đăng nhập `05ACT` → vào **Chấm công → Lịch nhóm** (`/attendance/team-schedule`).
  2. Quan sát lưới lịch hiển thị ai đang nghỉ phép, WFH, đi muộn trong tuần/tháng của cả đội; các ngày có nhiều thành viên vắng mặt cùng lúc tự hiện **cảnh báo xung đột**.
  3. Mở **Quản lý → Duyệt đơn** (`/attendance/approvals`): kiểm tra **badge quá hạn SLA (> 48h)** ở các đơn treo lâu và nhãn ***"Đơn của tôi — tự duyệt"*** (nếu là quản lý cấp cao được bật rule tự duyệt).
  4. **Demo Phân quyền 2 trục:** Đăng nhập tài khoản **`138ACT`** (role `EMPLOYEE`, nhưng là trưởng nhóm Optimus):
     - Sidebar vẫn hiện đầy đủ mục **Quản lý → Duyệt đơn** để phê duyệt đơn cho thành viên nhóm mình.
     - Vào **Số dư phép** (`/attendance/leaves`) để chứng minh `138ACT` **không bị cộng nhầm +3 ngày phép chức vụ** như `MANAGER` / `HR_MANAGER`.
- **Điểm nhấn Demo:** Giải quyết bài toán thực tế rất phổ biến ở công ty công nghệ: Tech Lead / Scrum Master duyệt công cho team nhưng chức danh HR vẫn là Senior Engineer.

---

### Flow 07: Bảng Công Cá Nhân → Gửi Khiếu Nại Trong 2 Ngày → HR Đối Chiếu & Cập Nhật
- **Tài khoản & Route:** `136ACT` (`/attendance/my-timesheet`) ↔ `01HR` (`/attendance/disputes`)
- **Các bước thao tác trên UI:**
  1. **Phía Nhân viên (`136ACT`):** Vào **Chấm công → Bảng công của tôi** (`/attendance/my-timesheet`), chọn tháng cần xem.
  2. Xem lưới lịch công và bảng chi tiết từng ngày. Bấm vào một ô đã được HR chỉnh sửa (tô viền/nền đỏ) → xem đầy đủ **ký hiệu cũ → mới, người sửa, thời điểm và lý do** (minh bạch 2 chiều).
  3. Bấm vào một ngày có sai sót công (khi kỳ công đang `Mở` hoặc trong **cửa sổ khiếu nại 2 ngày** sau khi HR chốt) → nhập nội dung khiếu nại, đính kèm ảnh chứng minh (nếu có) → bấm **Gửi khiếu nại lên HR**.
  4. **Phía HR (`01HR`):** Vào **Chấm công & phép → Khiếu nại bảng công** (`/attendance/disputes`).
  5. Bấm vào dòng khiếu nại để mở trang chi tiết (`/attendance/disputes/:id`): đối chiếu log gốc với yêu cầu nhân viên → chọn mã công cập nhật + nhập lý do kiểm toán → bấm **Duyệt & cập nhật bảng công** (hoặc chọn nhiều đơn trên danh sách → bấm **Duyệt & sửa ô hàng loạt**).
- **Kết quả kỳ vọng:** Ô bảng công cập nhật tức thì, tự ghi lịch sử sửa ô và thông báo kết quả ngay cho nhân viên.

---

### Flow 08: Vận Hành Bảng Công 53 Cột Chuẩn Lương → Sửa Ô → Chốt/Khóa Kỳ → Xuất Excel
- **Tài khoản & Route:** `01HR` (`/attendance/timesheet`)
- **Các bước thao tác trên UI:**
  1. Đăng nhập `01HR` → vào **Chấm công & phép → Bảng công & chốt** (`/attendance/timesheet`).
  2. Chọn tháng và nhóm (hoặc toàn công ty). Dùng bộ lọc nhanh (`Tất cả`, `Đi muộn`, `Có OT`, `Thiếu công`) và cuộn ngang để trình diễn đủ **53 cột** (5 cột thông tin + 31 ngày + **17 cột tổng hợp tự tính** khớp công thức `Pine team_T10.2026`).
  3. **Sửa 1 ô tại chỗ:** Bấm thẳng vào một ô ngày bất kỳ → nhập ký hiệu mới (VD: `1.00`, `R/0.50`, `AL`) + nhập **lý do bắt buộc** → bấm **Lưu Thay Đổi & Ghi Vết** → ô tự tô đỏ và 17 cột tổng hợp tự tính lại tức thì.
  4. **Sửa hàng loạt:** Tick chọn nhiều nhân viên → bấm **Sửa hàng loạt** → chọn ngày & ký hiệu + lý do → bấm **Đặt giá trị hàng loạt** (ghi 1 bản ghi audit cho cả lô).
  5. **Chốt & Khóa kỳ công:** Bấm **Chốt bảng công** (mở cửa sổ khiếu nại 2 ngày cho nhân viên) → sau khi xử lý hết khiếu nại, bấm **Khoá kỳ công** (đóng băng dữ liệu, không cho sửa/khiếu nại thêm).
  6. **Xuất file tính lương:** Bấm **Xuất Excel** → tải file `.xlsx` 53 cột mở thẳng trong Excel/Google Sheets để BGK đối chiếu trực tiếp với file gốc của công ty.
- **Điểm nhấn Demo:** Thay thế hoàn toàn **1–2 ngày gộp tay 37 file Excel** của HR mỗi kỳ lương bằng **1 cú click**.

---

### Flow 09: Quản Trị Sổ Phép Toàn Công Ty, Import CSV Đầu Kỳ & Tự Động Hoàn Phép Khi Đổi Ngày Lễ
- **Tài khoản & Route:** `01HR` (`/attendance/leave-table`, `/attendance/leave-ledger`, `/admin/shifts`) → `136ACT` (`/attendance/leaves`)
- **Các bước thao tác trên UI:**
  1. **Xem & Điều chỉnh phép toàn công ty (`01HR`):** Vào **Chấm công & phép → Bảng phép toàn công ty** (`/attendance/leave-table`). Quan sát cột cố định bên trái và đủ các cột *Đã cấp · Tồn cũ · Thâm niên · Đã dùng · Năm còn · Tồn còn · Ốm*.
  2. **Import số dư đầu kỳ từ Excel/CSV:** Bấm nút mở modal *"Nhập CSV số dư phép"* → tải file mẫu → xem trước thay đổi (Preview) → xác nhận nạp mốc số dư đầu kỳ (`LeaveBalanceSnapshot`).
  3. **Điều chỉnh trực tiếp & Kiểm tra Sổ cái:** Bấm **Ghi sổ điều chỉnh** cho 1 nhân viên (nhập số ngày cộng/trừ + lý do) → mở **Sổ phép nhân viên** (`/attendance/leave-ledger`) để thấy bút toán append-only vừa phát sinh (có nút **Xuất CSV**).
  4. **Đổi ngày lễ tự động hoàn phép:** Vào **Quản trị nhân sự → Ca làm việc & ngày lễ** (`/admin/shifts`), tab **Lịch nghỉ lễ** → bấm **Thêm ngày lễ** trùng vào một ngày nhân viên đã được duyệt nghỉ phép năm → hệ thống tự động hoàn lại ngày phép đó qua bút toán `ADJUST` và bắn thông báo cho nhân viên!
  5. **Phía Nhân viên (`136ACT`):** Mở **Chấm công → Số dư phép** (`/attendance/leaves`) → thấy ngay thẻ **Phép còn lại** (tự cộng phép năm + phép tồn), chi tiết công chuẩn/chức vụ/thâm niên và lịch sử biến động minh bạch.

---

### Flow 10: Đổi Quy Định Không Cần Gọi Dev (13 Rule Động) → Rollback 1 Chạm → Tra Cứu `Ctrl+K`
- **Tài khoản & Route:** `01HR` (`/admin/rules`) → `136ACT` (`/attendance/policy-doc` & `Ctrl+K`)
- **Các bước thao tác trên UI:**
  1. **Phía HR (`01HR`):** Vào **Cấu hình & hệ thống → Bộ quy tắc** (`/admin/rules`). Lọc hoặc tìm một quy định (ví dụ: *Đi muộn / Về sớm* hoặc *Bảo mật chấm công — bán kính GPS / ngưỡng khuôn mặt*).
  2. Bấm nút **Sửa** trên thẻ quy định → thay đổi một tham số (VD: đổi số lần đi muộn tối đa/tháng từ `2` lên `3`), chọn **Ngày hiệu lực**, nhập **Lý do bắt buộc** → bấm **Lưu phiên bản mới**.
  3. Bấm nút **Lịch sử** trên cùng quy định đó → xem đầy đủ các phiên bản `v1`, `v2`... ai sửa lúc nào vì sao → bấm thử nút **Rollback** để hoàn tác về bản trước chỉ bằng **1 chạm**.
  4. **Phía Nhân viên (`136ACT`):**
     - Bấm phím tắt **`Ctrl+K`** (hoặc **`⌘K`** trên Mac) ở bất cứ màn nào → gõ không dấu `"di muon"` hoặc `"phep"` → chọn kết quả quy định.
     - Hoặc mở **Chấm công → Nội quy & quy chế** (`/attendance/policy-doc`): quan sát câu quy định đã tự động điền sẵn đúng giá trị HR vừa lưu cùng ngày hiệu lực đang áp dụng!
- **Điểm nhấn Demo:** Chứng minh khái niệm **1 Nguồn Sự Thật (Single Source of Truth)**: 1 lần HR lưu trên form → tự động áp dụng cho API validate + tự động cập nhật trang nội quy cho toàn công ty.

---

### Flow 11: Vòng Đời Thiết Lập OKR (Chu Kỳ → Mục Tiêu Công Ty 20% → Chép 1-Chạm → Quản Lý Duyệt)
- **Tài khoản & Route:** `01HR` (`/okr/cycles`) → `136ACT` (`/okr/my-okr`) → `05ACT` (`/okr/team-approvals`)
- **Các bước thao tác trên UI:**
  1. **HR cấu hình Chu kỳ (`01HR`):** Vào **OKR → Chu kỳ OKR** (`/okr/cycles`) → bấm **Chu kỳ mới** (hoặc mở chu kỳ hiện tại `/okr/cycles/:id`). Cấu hình 3 phase (*Thiết lập · Giữa năm · Cuối năm* kèm cửa sổ NV & cửa sổ QL), nhập **Mục tiêu chiến lược cấp Công ty (20%)** → bấm **Kích hoạt**. *(Hệ thống tự tạo phiếu OKR nháp cho toàn bộ nhân viên Active.)*
  2. **Nhân viên thiết lập OKR (`136ACT`):** Vào **OKR → Tổng quan OKR** (`/okr/dashboard`) xem Mục tiêu Công ty 20% → chuyển sang **OKR của tôi** (`/okr/my-okr`).
  3. Quan sát thanh `OKRPhaseTimeline` 5 bước và 2 nhóm mục tiêu **Business** & **People**:
     - Bấm **+ Chép 1-chạm** từ danh sách mục tiêu đã duyệt của Quản lý (`05ACT`) để kế thừa nhanh, hoặc bấm **+ Thêm đầu việc** nhập tay.
     - Thử bấm **Xoá** 1 mục → modal bắt buộc nhập lý do (xóa mềm lưu lịch sử).
     - Kéo xuống **Box 4 — Định hướng & đề xuất kỳ** → nhập nội dung → bấm **Lưu nháp**.
     - Bấm **Gửi Quản lý duyệt** → toàn bộ ô lập tức chuyển sang chế độ chỉ đọc (có thể bấm **Rút lại để sửa** nếu sếp chưa duyệt).
  4. **Quản lý duyệt OKR (`05ACT`):** Vào **Quản lý → Duyệt OKR** (`/okr/team-approvals`), tab **Chờ duyệt** → bấm **Xem chi tiết 2 nhóm** của `136ACT` → bấm **Phê duyệt** (hoặc trả lại kèm góp ý).

---

### Flow 12: Check-in Tiến Độ OKR (Kèm Minh Chứng) & Review Coaching 1-on-1 Giữa Năm
- **Tài khoản & Route:** `136ACT` (`/okr/my-okr`) → `05ACT` (`/okr/mid-year-review`)
- **Các bước thao tác trên UI:**
  1. **Nhân viên Check-in (`136ACT`):** Tại **OKR của tôi** (`/okr/my-okr`), trên từng mục tiêu bấm **Check-in tiến độ** → modal tự điền sẵn số kỳ trước, chỉ cần nhập % tiến độ mới (`0–100%`), ghi chú tiến độ và tải lên tệp **minh chứng** (ảnh/PDF/Word/Excel ≤ 10MB) → lưu. Bấm **Lịch sử** để xem chuỗi tiến độ bất biến.
  2. **Quản lý Review & Coaching giữa năm (`05ACT`):** Vào **Quản lý → Review giữa năm** (`/okr/mid-year-review`).
  3. Chọn `136ACT` từ danh sách nhóm (tự xếp nhân viên có rủi ro cao lên đầu).
  4. Nhập **Biên bản coaching 1-on-1** (Phản hồi nhân viên · Nội dung Coaching · Cam kết nửa cuối năm) → bấm **Lưu biên bản coaching**.
  5. Trên từng mục tiêu cần điều chỉnh theo thực tế kinh doanh:
     - Bấm **Điều chỉnh** (sửa tên/mô tả/hạn → nhập lý do → **Lưu điều chỉnh**).
     - Hoặc bấm **Bớt** (nhập lý do → **Xác nhận bớt**).
     - Nếu cần bổ sung mục tiêu mới: bấm **Mở cho nhân viên sửa** (**Xác nhận mở**) để chính nhân viên chủ động nhập (đúng tinh thần quản trị OKR).

---

### Flow 13: Đánh Giá OKR Cuối Năm (Form 4 Box 1–5) → Review Nhóm → Báo Cáo HR 9 Trường & OKR Cấp Cao
- **Tài khoản & Route:** `136ACT` (`/okr/my-okr`) → `05ACT` (`/okr/team-review`, `/okr/assessment`) → `01HR` (`/okr/summary-report`, `/okr/top-level`)
- **Các bước thao tác trên UI:**
  1. **Nhân viên tự đánh giá (`136ACT`):** Tại **OKR của tôi** (khi vào phase Cuối năm) → mở mục **Tự đánh giá cuối năm (Form 4 Box)**: điền đủ 4 trường cho **Box 2 (Business)** và **Box 3 (People)** (*Kết quả · Điều chỉnh · Khó khăn · Bài học*), chọn điểm **nguyên 1–5** → xem điểm trung bình tự tính → bấm **Nộp bản tự đánh giá**.
  2. **Quản lý chấm điểm & Review cả nhóm (`05ACT`):** Vào **Quản lý → Review OKR nhóm** (`/okr/team-review`). Xem bảng so sánh 3 cột điểm (Business / People / TB) của cả đội. Bấm **Mở form đánh giá →** (vào `/okr/assessment?employeeCode=136ACT`) → nhập điểm độc lập 1–5 + nhận xét bắt buộc → bấm **Lưu điểm Quản lý** (hoặc chọn nhiều người → **Chấm hàng loạt**).
  3. **HR Tổng hợp Báo cáo 9 trường (`01HR`):** Vào **OKR → Báo cáo OKR** (`/okr/summary-report`) → xem biểu đồ tiến độ, phân bố điểm 1–5 (không xếp loại A/B/C/D), bảng đúng **9 trường chuẩn HR** → bấm **Xuất Excel** và **Chốt & khoá chu kỳ** khi hoàn tất.
  4. **OKR Quản lý Cấp cao (`01HR`):** Vào **OKR → OKR cấp cao** (`/okr/top-level`) → lọc trạng thái *Chờ trình cấp cao* → bấm **Xem phiếu** hoặc bấm **Xuất Excel trình cấp trên** (sinh file nhiều sheet: 1 tổng hợp + 1 sheet riêng cho từng lãnh đạo để trình Ban Giám đốc).

---

### Flow 14: Cấu Hình/Reset Gmail Doanh Nghiệp, Tuỳ Chỉnh Thông Báo 3 Kênh & Kiểm Chứng Audit Log Bất Biến
- **Tài khoản & Route:** `01HR` (Header **Gmail**, `/admin/system-config`, `/admin/audit-logs`, `/account/notifications`)
- **Các bước thao tác trên UI:**
  1. **Cấu hình & Reset Gmail Doanh nghiệp (`01HR`):** Bấm nút **Gmail** trên thanh Header → mở modal *"Thiết Lập Gmail Doanh Nghiệp & Gửi Email Thật"*.
     - Nhập Gmail doanh nghiệp & Google App Password 16 ký tự.
     - Email người nhận kiểm thử là **Tùy chọn**: để trống → nút hiện **`💾 Lưu Cấu Hình`**; nhập email thật → nút đổi thành **`🚀 Lưu Cấu Hình & Gửi Thử Ngay`** để gửi email mẫu thương hiệu Ascend Tech đỏ.
     - Khi cần ngắt kết nối: bấm **`Reset về chưa thiết lập`** → xác nhận → hệ thống xóa sạch cấu hình DB/RAM về trạng thái *Chưa kết nối* và ghi Audit Log.
  2. **Cấu hình Domain Host:** Vào **Cấu hình & hệ thống → Cấu hình Domain Host** (`/admin/system-config`) → chọn preset (`Localhost`, `Staging`, `Production`) → xem trước 4 URL mẫu tự sinh cho email → bấm **Lưu cấu hình Domain**.
  3. **Cá nhân hóa Thông báo Đa kênh (bất kỳ vai trò nào):** Vào **Cá nhân → Tuỳ chỉnh thông báo** (`/account/notifications`) → bật **Web Push** (**Bật thông báo đẩy**), chọn kênh (*Web / Email / Push*) cho từng sự kiện trong 39 sự kiện, cài **Khung giờ yên lặng** (`21:00–07:00`) để mọi push ban đêm tự gộp vào **Email Digest 08:00 sáng**.
  4. **Kiểm chứng tính bất biến Nhật ký Kiểm toán (`01HR`):** Vào **Cấu hình & hệ thống → Nhật ký kiểm toán** (`/admin/audit-logs`) → lọc theo nhóm (*Bảng công*, *Quy định*, *Thiết bị*, *Điểm OKR*...) → quan sát toàn bộ dấu vết thao tác trong buổi demo đều được ghi đủ → thử bấm nút kiểm thử xoá (server trả `HTTP 405 Method Not Allowed` chứng minh **Append-Only tuyệt đối**) → bấm **Xuất Excel / CSV**.
  5. **Đổi 3 Theme Runtime:** Bấm biểu tượng **Palette** trên Header → chuyển mượt giữa **Ascend Clean** (sáng), **Midnight Rail** (rail tối), **Bento Studio** (nền tối) để kết thúc demo đầy ấn tượng!
