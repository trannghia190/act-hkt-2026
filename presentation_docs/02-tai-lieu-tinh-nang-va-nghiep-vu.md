# 02. Tài Liệu Toàn Bộ Tính Năng & Nghiệp Vụ Hệ Thống

> **Dự án:** ACT-HKT 2026 (ACT PULSE) — Hệ thống Quản trị Nhân sự Nội bộ Hợp nhất (Ascend Tech)
> **Nhánh đối chiếu:** `main` (commit `21871ea`)
> **Triết lý thiết kế:** *"Bám sát 100% quy trình thực tế Ascend Tech đang vận hành — Không bịa quy trình thừa, không hard-code quy định, không dùng AI ra quyết định lương hay đánh giá nhân sự."*

---

## 1. Bức Tranh Tổng Quan 4 Phân Hệ Nghiệp Vụ

Hệ thống giải quyết trọn vẹn 2 bài toán lớn HR đặt hàng (**Chấm công & Đơn từ** + **OKR & Đánh giá hiệu suất**) trên một nền tảng dùng chung thống nhất:

```mermaid
mindmap
  root((ACT-HKT 2026\nAscend Tech HR))
    1. Nền tảng dùng chung & Tổ chức
      Đăng nhập Non-SSO + JWT HS512 + Passkey
      Phân quyền 2 trục độc lập (Role & ManagerScope)
      21 nhóm lồng nhau theo Org Chart
      Hồ sơ NV + Import Excel + Thử việc → Chính thức
      Màn Cần làm hợp nhất (Todo Inbox)
      Tìm kiếm nhanh Ctrl+K & 3 Theme Runtime
      Nhật ký Kiểm toán Append-Only (HTTP 405)
    2. Chấm công, Đơn từ, Phép & Bảng công
      Chấm công 1 chạm 5 lớp chống gian lận
      Lịch công & Lịch nhóm 4 tầng
      4 loại đơn từ (Nghỉ phép, WFH, Đi muộn, Bổ sung)
      Sổ cái phép kế toán + 10 loại nghỉ + Tự hoàn phép lễ
      Bảng công 53 cột chuẩn Pine team + Khiếu nại 2 ngày
      Bộ quy tắc động 13 Rule + Versioning + Rollback
    3. OKR & Đánh giá hiệu suất
      Chu kỳ OKR 3 Phase Dual-Window
      Mục tiêu Công ty 20% + Form 4 Box
      Chép 1-chạm từ Quản lý + Khóa/Xóa có lý do
      Check-in tiến độ kèm minh chứng
      Review & Coaching 1-on-1 giữa năm
      Chấm điểm 1–5 nguyên (Không A/B/C/D)
      OKR Cấp cao & Báo cáo HR 9 trường Excel
    4. Thông báo Đa kênh & Tự động hóa
      39 sự kiện phân nhóm theo vai trò
      3 kênh: Web In-App · Email Ascend Tech · Web Push
      Giờ yên lặng 21h–07h & Hạn mức Push theo vai trò
      Bản tin Digest 08:00 sáng & 13 Cron Job
```

---

## 2. Mô Hình Phân Quyền 2 Trục Độc Lập (Điểm Sáng Nghiệp Vụ)

Thay vì gộp cứng quyền hệ thống với cấp bậc quản lý, hệ thống tách làm **2 trục độc lập** (`Roles.java` + `ManagerScopeService.java`), phản ánh đúng thực tế vận hành tại Ascend Tech:

1. **Trục 1 — Vai trò Hệ thống (`User.role`, do HR khai báo):**
   - Gồm 6 vai trò chuẩn: `EMPLOYEE`, `MANAGER`, `EXECUTIVE`, `HR`, `HR_MANAGER`, `ADMIN` (tương thích ngược `HR_ADMIN`).
   - Quyết định 2 thứ:
     - **Khu vực Nhân sự / Quản trị (`HR_LIKE`):** `ADMIN`, `HR`, `HR_MANAGER` được truy cập toàn bộ quản trị nhân sự, bảng công 53 cột, duyệt khuôn mặt, duyệt thiết bị, bộ quy tắc, audit log, chu kỳ OKR, báo cáo OKR.
     - **Quyền hưởng +3 ngày phép chức vụ/năm (`isPeopleManager`):** **Chỉ duy nhất** `MANAGER` và `HR_MANAGER` được cộng tự động `+3` ngày phép chức vụ (nhân viên thường, `HR` chuyên viên và `ADMIN` không được cộng).
2. **Trục 2 — Phạm vi Quản lý (`managerScope`, tự động suy ra từ Cây Tổ Chức):**
   - Một người có `managerScope = true` khi và chỉ khi người đó là **Quản lý trực tiếp** (`users.manager_id`) của ít nhất 1 nhân sự **HOẶC** là **Trưởng nhóm** (`teams.leader_id`) của ít nhất 1 nhóm.
   - Quyết định toàn bộ nhóm menu **Quản lý** (Duyệt đơn nhóm, Lịch nhóm, Duyệt OKR, Review giữa năm, Review OKR nhóm), sự kiện thông báo quản lý, và hạn mức Push cao hơn (**5/ngày** thay vì 3/ngày).
   - **Ví dụ thực tế:**
     - `138ACT` (Team Lead) có role `EMPLOYEE` nhưng là `leader_id` nhóm Optimus → **vẫn thấy menu Quản lý để duyệt đơn cho team** mà không bị cộng nhầm +3 ngày phép chức vụ.
     - `01HR` có role `HR_MANAGER` và là quản lý trực tiếp của `05ACT` → thấy **đồng thời** khu vực HR toàn công ty VÀ hộp duyệt *"Nhóm tôi"* tách bạch không trùng lặp.

### Ma Trận Phân Quyền Tổng Hợp

| Chức năng / Khu vực | EMPLOYEE | MANAGER / Team Lead (`managerScope`) | HR | HR_MANAGER | ADMIN |
|---|:---:|:---:|:---:|:---:|:---:|
| Chấm công 5 lớp, Đơn của tôi, Lịch công, Số dư phép, Bảng công cá nhân, OKR của tôi | ✅ | ✅ | ✅ | ✅ | ✅ |
| Duyệt đơn nhóm ("Nhóm tôi"), Lịch nhóm, Duyệt OKR & Review OKR nhóm | ❌ *(trừ khi là Lead)* | ✅ | ✅ *(nếu có team)* | ✅ *(nếu có team)* | ✅ |
| Duyệt đơn toàn công ty / Cấp duyệt dự phòng (Fallback) | ❌ | ❌ | ✅ | ✅ | ✅ |
| Bảng công 53 cột, Sửa ô, Chốt/Khóa kỳ, Xuất Excel, Xử lý Khiếu nại | ❌ | ❌ | ✅ | ✅ | ✅ |
| Quản lý Nhân viên, Import Excel, Cây 21 nhóm, Ca/Lễ, Duyệt Thiết bị & Khuôn mặt | ❌ | ❌ | ✅ | ✅ | ✅ |
| Quản trị Sổ phép, Loại nghỉ phép, Import CSV số dư phép, Điều chỉnh phép | ❌ | ❌ | ✅ | ✅ | ✅ |
| Quản trị Chu kỳ OKR, Mục tiêu công ty 20%, Báo cáo 9 trường, OKR Cấp cao | ❌ | ❌ | ✅ | ✅ | ✅ |
| Cấu hình Gmail SMTP, Domain Host, Kích hoạt Cron, Nhật ký Kiểm toán | ❌ | ❌ | ✅ | ✅ | ✅ |
| Phép chức vụ tự động (+3 ngày/năm) | ❌ | ✅ *(chỉ `MANAGER`)* | ❌ | ✅ | ❌ |

---

## 3. Chi Tiết Nghiệp Vụ Từng Phân Hệ

### Phân hệ 1: Nền Tảng Dùng Chung, Danh Tính & Cơ Cấu Tổ Chức (`auth`)

1. **Đăng nhập Non-SSO & An toàn Tài khoản:**
   - Sử dụng tài khoản nội bộ do HR cấp (Mã nhân viên hoặc Email + mật khẩu `BCrypt(12)`), không phụ thuộc Google SSO/Keycloak.
   - Chống dò mật khẩu: sai **5 lần** → khóa tạm **10 phút**; sai **10 lần** → khóa vĩnh viễn chờ HR mở.
   - Tài khoản mới bắt buộc **Đổi mật khẩu lần đầu** (tối thiểu 8 ký tự, chữ hoa, chữ thường, số, ký tự đặc biệt) và **Đăng ký khuôn mặt** trước khi sử dụng đầy đủ.
   - **Quên mật khẩu:** Xác thực tồn tại email trong hệ thống trước khi chuyển bước; gửi **OTP 6 số thực tế** (`SecureRandom`) hiệu lực 15 phút, tối đa 5 lần nhập sai qua Gmail SMTP.
   - **Passkey (WebAuthn):** Cho phép nhân viên đăng ký Touch ID / Face ID / Windows Hello để đăng nhập 1 chạm không cần gõ mật khẩu.
2. **Quản trị Nhân sự & Import Hàng Loạt:**
   - Thêm mới nhân viên kèm **Xem trước quỹ phép Onboarding** (tự tính phép theo ngày vào làm, trạng thái thử việc/chính thức, thâm niên), tự gửi email kích hoạt có mật khẩu tạm.
   - **Import Excel (`.xlsx`) hàng loạt:** Tải file mẫu 2 sheet (*Danh sách nhân viên* + *Danh mục tham chiếu* nhóm/vai trò), báo lỗi chi tiết tới từng dòng & cột, tùy chọn gửi email kích hoạt ngay.
   - **Vòng đời nhân sự hoàn chỉnh:** Chuyển **Thử việc → Chính thức** (tự động cộng bù phép năm bị bỏ qua trong thời gian thử việc) · **Đổi Quản lý trực tiếp / Chuyển nhóm** (tự động bàn giao toàn bộ đơn chờ duyệt sang quản lý mới, không bao giờ làm kẹt đơn) · **Khóa/Mở khóa** · **Nghỉ việc (`INACTIVE`)** (giải phóng email cho nhân sự mới nhưng giữ nguyên mã NV & lịch sử công/phép/OKR).
3. **Cây Tổ Chức 21 Nhóm Lồng Nhau (`06.2025_ACT Org chart`):**
   - Hỗ trợ nhóm cha–con không giới hạn độ sâu, không tạo tầng "Phòng ban" giả vì sơ đồ gốc của Ascend Tech dùng cấu trúc Nhóm.
   - Đổi trưởng nhóm bắt buộc nhập lý do và tự động bàn giao đơn chờ; xóa nhóm bắt buộc chọn nhóm tiếp nhận nếu còn nhân sự.
4. **Ca Làm Việc Ưu Tiên & Lịch Nghỉ Lễ:**
   - Hỗ trợ 1 ca chuẩn `SHIFT_STANDARD` + nhiều ca ngoại lệ theo nhóm/chức danh/cá nhân, sắp xếp thứ tự ưu tiên (dưới cùng ghi đè trên cùng), hỗ trợ khung giờ linh hoạt (flexible shift).
   - **Tự động đối soát Phép khi đổi Ngày lễ (`LeaveHolidayReconciliationService`):** Khi HR thêm/sửa/xóa một ngày nghỉ lễ trùng với các đơn nghỉ phép đã duyệt trước đó, hệ thống tự tính lại số ngày trừ phép, ghi bút toán bù trừ `ADJUST` vào sổ phép và thông báo tới từng nhân viên bị ảnh hưởng!
5. **Màn hình "Cần Làm" Hợp Nhất (`Todo Inbox` — Trang mặc định trên Desktop):**
   - Gom tất cả công việc của cả **Chấm công** lẫn **OKR** vào 1 nơi duy nhất, phân 3 mức ưu tiên **P0 Khẩn cấp** (quá hạn) · **P1 Sớm** · **P2 Theo lịch**, hiển thị ngay thẻ **Tổng phép còn lại**, tách rõ 3 tab: **Việc của tôi** · **Duyệt đơn** (tách *Nhóm tôi* / *Toàn công ty*) · **Đã xong** (tổng hợp việc đã hoàn thành + chấm công hôm nay + quyết định duyệt 7 ngày gần nhất).
   - Hỗ trợ **Duyệt nhanh hàng loạt các mục xanh** (không xung đột, không vi phạm quota) chỉ bằng 1 cú bấm.
6. **Nhật Ký Kiểm Toán Bất Biến (`Audit Log`):**
   - Ghi vết toàn bộ thao tác nhạy cảm: sửa bảng công, duyệt/từ chối đơn, điều chỉnh phép, thay đổi quy định, duyệt thiết bị/khuôn mặt, chấm điểm OKR, đổi cấu hình SMTP/Domain.
   - Bảo vệ ở tầng API theo chuẩn **Append-Only:** mọi yêu cầu `PUT / PATCH / DELETE` lên `/admin/audit-logs/**` đều bị từ chối với mã **`HTTP 405 Method Not Allowed`**.

---

### Phân hệ 2: Chấm Công, Đơn Từ, Sổ Phép, Bảng Công 53 Cột & Bộ Quy Tắc (`attendance`)

1. **Chấm công 1 chạm 5 lớp & Lịch công / Lịch nhóm:**
   - Nhân viên chấm công < 4 giây, nhận phản hồi minh bạch từng lớp xanh/đỏ (xem chi tiết tại Tài liệu `01`).
   - Hỗ trợ ghi nhận giờ **RA** kể cả khi quên chấm giờ **VÀO** (đánh dấu trạng thái `INCOMPLETE` nhắc tạo đơn bổ sung công, tuyệt đối không bịa giờ vào).
   - **Lịch nhóm 4 tầng (`S14`):** Quản lý và thành viên thấy lịch vắng/WFH/nghỉ phép theo phạm vi phân quyền, có cảnh báo khi nhiều người cùng nhóm xin nghỉ trùng ngày.
2. **4 Loại Đơn Từ Chính Thức (Bám sát biểu mẫu Ascend Tech):**

| Loại đơn | Ký hiệu | Hạn mức & Quy tắc mặc định (Cấu hình được trong Rule Engine) | Tiện ích thông minh |
|---|---|---|---|
| **Nghỉ phép** | `LEAVE` | Chặn nhân viên `PROBATION`; kiểm tra đủ số dư khả dụng (trừ phần đang giữ chỗ chờ duyệt); chặn dùng phép tồn cho ngày nghỉ sau hạn 01/07; đính kèm chứng từ bắt buộc cho Ốm/Thai sản | Phát hiện xung đột buổi sáng/chiều với đơn WFH & hỗ trợ tự hủy đơn cũ thay thế |
| **Làm việc từ xa** | `WFH` | Tối đa **2 ngày/tuần** (hỗ trợ 0.5 ngày); nộp bổ sung tối đa **3 ngày** | Ngày WFH được duyệt tự động miễn kiểm tra lớp GPS & Mạng nội bộ khi chấm công (vẫn bắt buộc Khuôn mặt AI & Thiết bị!) |
| **Đi muộn / Về sớm** | `LATE_EARLY` | Tối đa **2 lần/tháng**, tối đa **60 phút/lần**, hạn nộp **3 ngày** | **Auto-fill 1 chạm** đọc trực tiếp từ log chấm công thật (điền sẵn ngày + số phút đi muộn) |
| **Bổ sung công** | `ADJUST` | Tối đa **5 lần/tháng**, hạn nộp **3 ngày làm việc**, chỉ cho ngày quá khứ/hôm nay | Gợi ý trực tiếp từ ngày thiếu giờ vào/ra; khi được duyệt **tự ghi vào `attendance_logs`** và cập nhật bảng công |

   - **Luồng duyệt 1 cấp & Tự duyệt linh hoạt:** Định tuyến tự động: *Quản lý trực tiếp → Trưởng nhóm → HR/Admin*. Hỗ trợ **Lưu nháp** (không trừ quota), **Rút đơn** (tự hoàn phép), **Sửa & gửi lại** đơn bị từ chối, **Duyệt hàng loạt (Bulk Approve)** ghi 1 dòng audit cho cả lô, và quy tắc **Tự duyệt (`allow_self_approval`)** cho quản lý cấp cao không có sếp trực tiếp (gắn nhãn *"Đơn của tôi — tự duyệt"* và ghi vết rõ ràng).
3. **Hệ Thống Quản Lý Nghỉ Phép & Sổ Cái Kế Toán (Leave Ledger):**
   - **10 Loại nghỉ hệ thống** (tinh gọn sau `V90`): `AL` (Phép năm 12 ngày), `S` (Ốm BHXH), `NL` (Nghỉ lễ), `RO` (Nghỉ bù), `CL` (Việc riêng hưởng lương 3 ngày), `ML` (Thai sản nữ 180 ngày), `PL` (Vợ sinh con 5 ngày), `UP` (Không lương), `HIEU` (Hiếu/Cưới 3 ngày), `TANG` (Tang chế 3 ngày — không giới hạn ngày nộp). HR được tạo thêm loại nghỉ mới.
   - **Cơ chế tính phép tự động:**
     - **Cộng phép tháng:** Tự động cộng `+1 ngày/tháng` vào ngày **15** hằng tháng (bỏ qua nhân viên thử việc; tự động cộng bù khi kết thúc thử việc).
     - **Phép thâm niên:** `+1 ngày` cho mỗi **2 năm** công tác tính từ ngày vào làm (tính cả thời gian thử việc).
     - **Phép chức vụ:** `+3 ngày/năm` dành riêng cho `MANAGER` và `HR_MANAGER`.
     - **Luật Phép tồn 3 mốc thời gian:** 01/01–31/03 giữ 100% phép tồn năm cũ · 01/04–30/06 cắt trần tối đa **5 ngày** · từ 01/07 hết hạn về 0 (`EXPIRED`). Khi nghỉ phép năm, hệ thống **ưu tiên trừ phép tồn trước**, nhưng nếu ngày xin nghỉ rơi vào sau 01/07 thì không cho tính vào quỹ phép tồn sắp hết hạn.
   - **Chuyển đổi dữ liệu mượt mà:** Cho phép **Import CSV số dư phép đầu kỳ** (`LeaveBalanceSnapshot`) để khớp ngay với số liệu Excel cũ, mọi biến động phát sinh sau ngày chốt tự động ghi tiếp vào `leave_ledger`.
4. **Bảng Công 53 Cột Chuẩn Tính Lương & Quy Trình Khiếu Nại 2 Ngày:**
   - Lưới bảng công **chính xác 53 cột** (5 cột thông tin + 31 ngày trong tháng + 17 cột tổng hợp tự tính công thức giống hệt file `Pine team_T10.2026_Timekeeping Report.xlsx`: `AY=AM`, `AZ=SUM(...)`, `BA=SUM(...)`).
   - Hỗ trợ ký hiệu chuẩn & ký hiệu nửa ngày ghép (`1.00`, `0.50`, `0.00`, `R`, `R/0.50`, `AL/0.50`, `AL/R`, `NL`, `S`, `V`...).
   - **Sửa ô tại chỗ & Sửa hàng loạt:** HR bấm thẳng vào từng ô hoặc chọn nhiều nhân viên để chỉnh ký hiệu, bắt buộc nhập lý do → ô tự tô đỏ hiển thị dấu vết, ghi `TimesheetCellAudit` + `AuditLog`.
   - **Vòng đời kỳ công khép kín:**
     1. `Draft / Open` (trong tháng): Nhân viên xem *Bảng công của tôi* và gửi khiếu nại ngay nếu phát hiện sai sót.
     2. `Published / Chốt bảng công` (tự động chốt vào ngày `close_day` tháng kế tiếp lúc `01:10` hoặc HR bấm tay): Mở **cửa sổ khiếu nại 2 ngày** (`dispute_window_days = 2`).
     3. `Locked / Khóa kỳ công` (tự động khóa lúc `01:20` sau khi hết hạn khiếu nại, chặn khóa nếu còn khiếu nại chưa xử lý trừ khi HR `force=true` kèm lý do): Đóng băng toàn bộ bảng công và sẵn sàng **Xuất Excel 53 cột 1 click**.
5. **Bộ Quy Tắc Vận Hành Động — 13 Rule Sạch (`Rule Engine`):**
   - Sau đợt dọn dẹp `V91–V92`, **100% các quy định trên hệ thống đều được code thực thi thật (0 config chết)**, gồm 13 quy định chia 4 nhóm:
     - *Đơn từ:* `late_early`, `makeup`, `wfh`, `approval_flow`.
     - *Chấm công & Bảng công:* `attendance_security` (GPS, IP, Wi-Fi, 2 thiết bị, ngưỡng khuôn mặt 85%), `payroll_period` (ngày chốt kỳ, cửa sổ khiếu nại 2 ngày).
     - *Nghỉ phép:* `leave_type_defaults`, `leave_request`, `leave_accrual`, `leave_seniority`, `leave_position_bonus`, `leave_carryover`.
     - *Thông báo:* `notification` (giờ yên lặng, hạn mức push NV/QL, chống lặp 12h).
   - **Versioning + Rollback + 1 Nguồn Sự Thật:** Mỗi lần HR sửa quy định đều tạo phiên bản mới (`v1`, `v2`...) kèm ngày hiệu lực & lý do bắt buộc, hỗ trợ **Hoàn tác (Rollback) 1 chạm**, và lập tức cập nhật giá trị hiển thị trên trang **Nội quy & quy chế (`S19`)** cũng như khung tra cứu **`Ctrl+K`** của nhân viên.

---

### Phân hệ 3: OKR & Đánh Giá Hiệu Suất (`okr`)

Bám sát tuyệt đối tài liệu gốc **`2026 OKR _ Guidance.pdf`** và **`OKR Form.csv`** của Ascend Tech:

1. **Chu kỳ OKR & Máy trạng thái 3 Phase – Cửa sổ Kép (Dual-Window):**
   - Mỗi năm tối đa 1 chu kỳ, toàn hệ thống tối đa 1 chu kỳ đang kích hoạt (`draft` → `active` → `closed`).
   - **3 Giai đoạn nối tiếp không chồng lấn:** `1. Thiết lập (Setup)` → `2. Review giữa năm (Mid-Year)` → `3. Đánh giá cuối năm (Final)`.
   - Mỗi giai đoạn chia rạch ròi **Cửa sổ Nhân viên** (`start_date`–`due_date`) nối tiếp bởi **Cửa sổ Quản lý** (`review_start`–`review_due`). Quản lý có thể cấp quyền mở ngoại lệ (`allow-update`) cho từng nhân viên bổ sung số liệu trong cửa sổ Quản lý.
   - **Mục tiêu chiến lược cấp Công ty (20%):** HR cấu hình cho cả chu kỳ để định hướng toàn công ty, **không tính vào điểm trung bình cá nhân**.
2. **Thiết lập OKR (Form 4 Box chuẩn):**
   - Chia đúng **2 nhóm mục tiêu:** `Business` (Công việc) & `People` (Con người) — **không trọng số KR**, không yêu cầu đính kèm ở bước tạo.
   - **Chép 1-chạm từ Quản lý (`/okr/manager-objectives`):** Nhân viên xem mục tiêu đã duyệt của sếp trực tiếp và bấm 1 chạm để kế thừa.
   - **Box 4 (`Self Proposal`):** Nhân viên điền định hướng phát triển và đề xuất kỳ tới.
   - Khi bấm **Gửi Quản lý duyệt**, toàn bộ ô chuyển chế độ chỉ đọc; mọi thao tác xóa mục tiêu đều là **xóa mềm có lý do bắt buộc** và lưu lịch sử.
3. **Check-in Tiến độ & Review Coaching Giữa năm:**
   - Check-in định kỳ theo tháng/quý: tự điền sẵn số kỳ trước, nhân viên chỉ nhập % mới (0–100%) và đính kèm **minh chứng (ảnh, PDF, Word, Excel ≤ 10MB)**.
   - **Review giữa năm (`S43`):** Danh sách nhân viên sắp theo độ rủi ro; Quản lý ghi **Biên bản Coaching 1-on-1** (phản hồi NV, coaching QL, cam kết H2), có quyền **Điều chỉnh** hoặc **Bớt** mục tiêu (bắt buộc lý do, lưu audit từng trường), hoặc **Mở cho nhân viên tự sửa** (nguyên tắc quản trị: Quản lý *không được tự thêm* mục tiêu thay nhân viên).
4. **Đánh giá Cuối năm, OKR Cấp Cao & Báo cáo HR 9 Trường:**
   - **Đánh giá 4 Box song song:** Nhân viên tự chấm **thang điểm nguyên 1–5** cho từng nhóm Business & People + điền đủ 4 trường (Kết quả, Điều chỉnh, Khó khăn, Bài học) → Quản lý chấm độc lập 1–5 + nhận xét → Hệ thống **tự tính điểm trung bình**, **tuyệt đối không xếp loại A/B/C/D** theo đúng quy định gốc.
   - **OKR Quản lý Cấp cao (`S49` — `/okr/top-level`):** Gom riêng phiếu OKR của các Quản lý cấp cao / Ban Giám đốc (không có sếp trực tiếp trong hệ thống) để HR rà soát và **xuất file Excel nhiều sheet** (1 sheet tổng hợp + mỗi lãnh đạo 1 sheet chi tiết) trình cấp trên phê duyệt.
   - **Báo cáo tổng hợp HR 9 trường (`S25`):** Xuất đúng 9 trường chuẩn (*STT, Họ tên, Code NV, Vị trí, Thời gian công tác tính đến ngày chốt thâm niên, Nhóm, Tên quản lý, Điểm Công việc, Điểm Con người, Điểm TB + Note HR*), kèm 4 biểu đồ KPI & phân bố điểm 1–5 toàn công ty.

---

### Phân hệ 4: Thông Báo Đa Kênh & 13 Tác Vụ Tự Động Hóa (`notification` & Cron Jobs)

1. **Danh mục 39 Sự Kiện & 3 Kênh Phân Phối Bất Đồng Bộ:**
   - 39 sự kiện chia 5 nhóm (`ATTENDANCE`, `REQUEST`, `OKR`, `TIMESHEET`, `SYSTEM`), tự động lọc hiển thị theo đúng vai trò & `managerScope` của từng tài khoản.
   - Gửi đồng thời trên 3 kênh: **Chuông Web In-App** (đồng bộ tức thì) · **Email HTML chuẩn thương hiệu Ascend Tech (tông đỏ đặc trưng + link xử lý trực tiếp)** · **Web Push OS (VAPID ES256)** (đẩy thẳng ra màn hình máy tính/điện thoại, chạy bất đồng bộ qua `AsyncConfig` không làm chậm API).
   - **Chống làm phiền thông minh (Anti-Fatigue):**
     - **Giờ yên lặng (`21:00 – 07:00`):** Tự động hoãn Push ban đêm và dồn sang bản tin sáng hôm sau.
     - **Hạn mức Push/ngày theo vai trò:** Nhân viên tối đa **3 Push/ngày**, Quản lý (`managerScope`) tối đa **5 Push/ngày** (thông báo mức `HIGH` vẫn ưu tiên vượt rào).
     - **Chống lặp (Deduplication):** Không spam cùng 1 sự kiện trong cửa sổ 12 giờ.
     - **Bản tin 08:00 Sáng (`Daily Digest`):** Gửi 1 email tổng hợp duy nhất gồm các thông báo bị hoãn ban đêm + danh sách Việc cần làm thật + số dư phép hiện tại.
   - **Cấu hình Gmail Doanh nghiệp & Reset tức thì:** HR/Admin nhập Gmail & App Password trực tiếp trên Header (email nhận test là *tùy chọn*), hỗ trợ **Reset về chưa thiết lập** chỉ 1 bấm (xóa sạch DB, bộ nhớ & ghi audit).

2. **Tổng Hợp 13 Cron Job Tự Động Hóa (Chạy theo giờ Việt Nam `UTC+7`):**

| Giờ chạy | Cron Job | Nghiệp vụ tự động thực hiện |
|---|---|---|
| `00:05` hằng ngày | `OKRCycleAutoLockJob` | Tự động khóa các giai đoạn OKR đã quá hạn `due_date` và ghi audit |
| `00:10` hằng ngày (+ startup) | `OKRReviewProvisioningJob` | Tự khởi tạo phiếu OKR nháp cho toàn bộ nhân sự Active khi giai đoạn Thiết lập bắt đầu |
| `01:10` hằng ngày | `TimesheetController.autoClose` | Tự chốt bảng công (Publish) vào ngày `close_day` đầu tháng và mở cửa sổ khiếu nại 2 ngày |
| `01:20` hằng ngày | `TimesheetController.autoLock` | Tự khóa kỳ công sau khi hết hạn khiếu nại + độ trễ cấu hình |
| `01:30` ngày 01/01 | `CronController.yearRollover` | Kết chuyển phép năm cũ sang phép tồn đầu năm mới |
| `02:00` hằng ngày (+ startup) | `CronController.monthlyAccrual` | Cộng phép tháng vào ngày 15 (tự catch-up nếu server nghỉ) |
| `02:15` hằng ngày (+ startup) | `CronController.carryExpiry` | Cắt trần phép tồn 01/04 (5 ngày) & hết hạn phép tồn 01/07 về 0 |
| `02:30` hằng ngày (+ startup) | `CronController.seniority` | Tự động cộng phép thâm niên (+1 ngày mỗi 2 năm công tác) |
| `03:15` hằng ngày | `NotificationCleanupJob` | Dọn thông báo **đã đọc** cũ hơn 90 ngày (luôn giữ thông báo chưa đọc) |
| `08:00` hằng ngày | `NotificationDigestJob` | Gửi Email bản tin sáng 08:00 (gộp mục bị hoãn + Việc cần làm + Số dư phép) |
| `08:00` hằng ngày | `OKRCheckInReminderJob` | Nhắc nhân viên chưa check-in OKR trước hạn ≤ 3 ngày |
| `08:05` hằng ngày | `OKRPhaseDeadlineReminderJob` | Nhắc hạn từng giai đoạn OKR đúng đối tượng (NV / QL / HR) trước ≤ 3 ngày |
| Mỗi 30 phút (`06:05–22:35`) | `NotificationReminderJob` | Quét 8 tác nhân thời gian thực: quên chấm vào/ra 30p, quên chấm 2 ngày liên tiếp, sắp hết hạn bổ sung công, SLA duyệt đơn > 48h, phép tồn sắp hết hạn, khiếu nại sắp hết hạn... |

---

## 4. Phạm Vi Đã Hoàn Thiện & Lộ Trình Phát Triển (Minh Bạch Với BGK)

| Giai đoạn | Phạm vi | Trạng thái |
|---|---|---|
| **Hiện tại (MVP Ready)** | Đầy đủ 2 phân hệ lớn (**Chấm công – Đơn từ – Phép – Bảng công 53 cột** & **OKR 4 Box – Đánh giá**) + Nền tảng dùng chung (Rule Engine 13 rule, Audit Log, Todo, Thông báo 3 kênh, AI Face 5 lớp, 3 Theme, Mobile Responsive) | **Đã chạy End-to-End** — sẵn sàng chạy song song 1 tuần với Excel trước khi Go-Live |
| **Phase 1 (1 tháng)** | Phân hệ **CMS nội bộ** (Bảng tin thông báo, kho chính sách & biểu mẫu dùng chung trên nền versioning sẵn có) · Hàng đợi chấm công offline có chữ ký xác thực | Lộ trình tiếp theo |
| **Phase 2 (1 quý)** | Sinh trực tiếp **Phiếu lương (Payslip)** từ bảng công 53 cột & tích hợp phần mềm kế toán | Lộ trình tiếp theo |
| **Phase 3 (2 quý)** | Gắn thiết bị phần cứng chuẩn doanh nghiệp (MDM) & phân tích xu hướng nhân sự/biến động công | Lộ trình mở rộng |
