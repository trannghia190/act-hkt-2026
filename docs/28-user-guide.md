# HƯỚNG DẪN SỬ DỤNG HỆ THỐNG ACT-HKT 2026
### Quản lý Nhân sự & Đánh giá Hiệu suất — Tài liệu dành cho người dùng cuối

> **Phiên bản tài liệu:** `v1.0.0`
> **Cập nhật lần cuối:** `03/12/2026`
> **Hệ thống:** ACT-HKT 2026 — Worklife & Performance Management System
> **Đối tượng:** Nhân viên · Quản lý / Trưởng nhóm · HR · Quản trị viên (Admin)

---

## MỤC LỤC

| Phần | Nội dung |
|:---|:---|
| [1. Bắt đầu trong 5 phút](#1-bắt-đầu-trong-5-phút) | Truy cập, đăng nhập, làm quen giao diện |
| [2. Vai trò và quyền](#2-vai-trò-và-quyền) | Ai thấy được menu nào |
| [3. Nhân viên — Chấm công](#3-nhân-viên--chấm-công) | Chấm công, lịch công, đơn từ, phép, bảng công |
| [4. Nhân viên — OKR](#4-nhân-viên--okr) | Thiết lập OKR, check-in, tự đánh giá |
| [5. Nhân viên — Tài khoản & bảo mật](#5-nhân-viên--tài-khoản--bảo-mật) | Khuôn mặt, thiết bị, passkey, hồ sơ |
| [6. Quản lý — Duyệt đơn & duyệt OKR](#6-quản-lý--duyệt-đơn--duyệt-okr) | Duyệt đơn, đánh giá OKR, review nhóm |
| [7. HR — Chấm công & phép](#7-hr--chấm-công--phép) | Bảng công, chốt kỳ, khiếu nại, sổ phép |
| [8. HR — Quản trị nhân sự](#8-hr--quản-trị-nhân-sự) | Nhân viên, cây quản lý, ca làm việc, thiết bị, khuôn mặt |
| [9. HR — Cấu hình & báo cáo](#9-hr--cấu-hình--báo-cáo) | Bộ quy tắc, nhật ký kiểm toán, cấu hình hệ thống, báo cáo OKR |
| [10. Công cụ hỗ trợ](#10-công-cụ-hỗ-trợ) | Ctrl+K, trợ lý ảo, thông báo, giao diện, mobile |
| [11. Xử lý sự cố thường gặp](#11-xử-lý-sự-cố-thường-gặp) | FAQ theo triệu chứng |
| [12. Phụ lục](#12-phụ-lục) | Thuật ngữ, tài liệu liên quan |

---

## 1. Bắt đầu trong 5 phút

### 1.1. Truy cập hệ thống

| Môi trường | Địa chỉ |
|:---|:---|
| Máy tính (desktop) | Do HR gửi link truy cập nội bộ |
| Điện thoại (mobile) | Cùng link, giao diện tự động thu gọn |

> **Lưu ý:** Hệ thống **không có app riêng** — dùng trình duyệt (Chrome, Edge, Safari). Mở link và ghim (Add to Home Screen) để dùng như app.

### 1.2. Đăng nhập lần đầu

Quy trình onboarding tạo tài khoản của bạn gồm **4 bước bắt buộc**:

```
Bước 1  Nhận email kích hoạt từ HR
             ↓
Bước 2  Đăng nhập bằng mã nhân viên / email + mật khẩu tạm
             ↓
Bước 3  Bắt buộc đổi mật khẩu (server chặn các API nghiệp vụ nếu chưa đổi)
             ↓
Bước 4  Đăng ký khuôn mặt (bắt buộc để chấm công)
```

**Màn đăng nhập** (`/login`):

| Trường | Ghi chú |
|:---|:---|
| Mã nhân viên hoặc email | Ví dụ `136ACT` hoặc `email@congty.com` |
| Mật khẩu | Mật khẩu tạm do HR cấp |
| Đăng nhập bằng Passkey | Nếu đã đăng ký vân tay / Face ID |
| Quên mật khẩu? | Gửi OTP 6 chữ số qua email |

> **Không có đăng nhập Google/SSO.** Vai trò của bạn được hệ thống tự xác định từ hồ sơ nhân sự — bạn **không chọn vai trò** khi đăng nhập.

### 1.3. Quên mật khẩu

1. Bấm **Quên mật khẩu?** trên màn đăng nhập.
2. Nhập **Email hoặc Mã nhân viên**.
3. Kiểm tra email → nhập **mã OTP 6 chữ số** (hiệu lực **15 phút**, sai tối đa **5 lần**).
4. Đặt mật khẩu mới rồi xác nhận lại.

**Yêu cầu mật khẩu mới:** tối thiểu **8 ký tự**, có **chữ hoa + chữ thường + chữ số + ký tự đặc biệt** (`!@#$…`).

> ⚠️ Tài khoản đang **khoá** hoặc **ngừng** không thể tự mở khoá qua bước này — liên hệ HR.

### 1.4. Làm quen giao diện

**Sidebar (menu bên trái)** được chia thành các nhóm, tự động hiện/ẩn theo vai trò của bạn:

| Nhóm | Nội dung |
|:---|:---|
| **Hôm nay** | Cần làm · Thông báo |
| **Chấm công** | Chấm công · Đơn của tôi · Lịch công · Lịch nhóm · Số dư phép · Bảng công của tôi · Nội quy & quy chế |
| **OKR** | Tổng quan OKR · OKR của tôi |
| **Cá nhân** | Hồ sơ cá nhân · Tuỳ chỉnh thông báo · Thiết bị của tôi · Passkey & bảo mật |
| **Quản lý** *(chỉ khi có cấp dưới)* | Duyệt đơn · Duyệt OKR · Review giữa năm · Review OKR nhóm |
| **Chấm công & phép** *(HR)* | Bảng công & chốt · Khiếu nại bảng công · Bảng phép toàn công ty · Sổ phép nhân viên |
| **Quản trị nhân sự** *(HR)* | Quản lý nhân viên · Cây quản lý · Ca làm việc & ngày lễ · Loại nghỉ phép · Quản lý thiết bị · Duyệt khuôn mặt |
| **Cấu hình & hệ thống** *(HR)* | Bộ quy tắc · Nhật ký kiểm toán · Cấu hình hệ thống · Trợ lý ảo & LLM |

**Badge đếm** trên menu (số nhỏ màu đỏ/vàng) cho biết bạn đang có bao nhiêu việc chờ:
`Cần làm` · `Thông báo` · `Đơn của tôi` · `Duyệt đơn` · `Khiếu nại` · `Duyệt khuôn mặt`.

**Màn hình mặc định khi đăng nhập:**
- **Desktop** → vào thẳng **"Cần làm"** (danh sách việc chờ bạn).
- **Mobile** → vào thẳng **"Chấm công"** (nút tròn đỏ giữa màn hình).

**Trên mobile**, thanh điều hướng dưới cùng có 4 nút: **Cần Làm · Chấm Công · Đơn Từ · OKR**, cộng nút mở toàn bộ menu.

---

## 2. Vai trò và quyền

Hệ thống phân biệt **2 trục độc lập**:

| Trục | Ý nghĩa | Quyết định |
|:---|:---|:---|
| **Vai trò (role)** | Chức vụ HR khai trong hồ sơ | Mở khu vực Nhân sự / Admin |
| **Phạm vi quản lý** | Bạn có cấp dưới trực tiếp trong cây quản lý | Mở nhóm menu Quản lý |

> **Quan trọng:** Một trưởng phòng Nhân sự vừa là người duyệt đơn vừa quản lý nhóm sẽ thấy **cả hai** nhóm menu. Vai trò và phạm vi quản lý được **gộp**, không loại trừ nhau.

### Bảng quyền theo vai trò

| Nhóm menu | Nhân viên | Quản lý / Trưởng nhóm | HR | Admin |
|:---|:---:|:---:|:---:|:---:|
| Hôm nay (Cần làm, Thông báo) | ✅ | ✅ | ✅ | ✅ |
| Chấm công (cá nhân) | ✅ | ✅ | ✅ | ✅ |
| OKR (Tổng quan, OKR của tôi) | ✅ | ✅ | ✅ | ✅ |
| Cá nhân (Hồ sơ, Thiết bị, Passkey) | ✅ | ✅ | ✅ | ✅ |
| Quản lý (Duyệt đơn, Duyệt OKR, Review) | ❌ | ✅ | ✅ | ✅ |
| Chấm công & phép (Bảng công, Khiếu nại, Sổ phép) | ❌ | ❌ | ✅ | ✅ |
| Quản trị nhân sự (NV, Cây quản lý, Ca, Thiết bị, Khuôn mặt) | ❌ | ❌ | ✅ | ✅ |
| Cấu hình & hệ thống (Bộ quy tắc, Audit, Cấu hình) | ❌ | ❌ | ✅ | ✅ |
| Chu kỳ OKR, Báo cáo OKR, OKR cấp cao | ❌ | ❌ | ✅ | ✅ |

**Nhãn vai trò trong hệ thống:**

| Mã | Hiển thị |
|:---|:---|
| `EMPLOYEE` | Nhân viên |
| `MANAGER` | Quản lý |
| `EXECUTIVE` | Ban điều hành |
| `HR` | Nhân sự |
| `HR_MANAGER` | Trưởng/phó phòng Nhân sự |
| `ADMIN` | Quản trị viên |

---

## 3. Nhân viên — Chấm công

### 3.1. Chấm công (`/attendance/checkin`)

> Mở màn này trên điện thoại → hệ thống tự bật camera và vào thẳng nút chấm.

#### 5 lớp xác thực song song

Mỗi lần chấm công, hệ thống chạy **5 lớp kiểm tra cùng lúc**:

| # | Lớp kiểm tra | Điều kiện đạt |
|:---:|:---|:---|
| 1 | **Khóa thiết bị đã đăng ký** | Máy đang dùng đã được HR duyệt |
| 2 | **Mạng nội bộ công ty (Wi-Fi/IP)** | IP của bạn thuộc dải IP văn phòng |
| 3 | **Tọa độ GPS trong bán kính văn phòng** | Bán kính 150m, sai số GPS ≤ 100m |
| 4 | **Khung giờ ca làm việc hợp lệ** | Trong khung vào/ra của ca của bạn |
| 5 | **Nhận diện khuôn mặt AI & Liveness** | Khớp ≥ 85%, chống ảnh giả |

**Không đạt bất kỳ lớp nào → bị chặn, không ghi công.**

#### Cách chấm công

1. Mở màn **Chấm công** → cho phép trình duyệt dùng camera.
2. Hệ thống hiển thị trạng thái: ca làm việc hôm nay, trạng thái thiết bị, cảnh báo nếu hôm qua quên chấm ra.
3. Chọn chế độ **VÀO** hoặc **RA** (hệ thống tự gợi ý theo khung giờ ca, bạn vẫn đổi được).
4. Bấm nút lớn **VÀO** / **RA**.
5. Xem 5 lớp kiểm tra chuyển từ vàng → xanh. Thành công trong khoảng **4 giây**.

#### Khi bị chặn — hệ thống nói rõ lý do và đưa nút xử lý

| Lý do bị chặn | Thông báo & cách xử lý |
|:---|:---|
| **Ngoài bán kính GPS** | Nút **"Tạo đơn WFH"** (nếu bạn đang làm việc từ xa) hoặc **"Cấu hình GPS văn phòng"** (HR) |
| **Sai IP mạng** | Hiện IP server nhìn thấy + nút **"Cấu hình dải IP văn phòng"** (HR) |
| **GPS sai số lớn** | Nút **"Thử lại ở gần cửa sổ"** |
| **Chưa đăng ký khuôn mặt** | Thông báo *"Bạn chưa đăng ký khuôn mặt trên hệ thống…"* + nút **"Đăng ký khuôn mặt ngay"** |
| **Khuôn mặt không khớp / chấm hộ** | Cảnh báo chấm công hộ. Còn **3 lượt**; hết lượt sẽ bị **khoá** |
| **Thiết bị chưa được duyệt** | Thông báo thiết bị đang chờ HR duyệt |
| **Mất kết nối** | *"Không thể kết nối máy chủ. Vui lòng kiểm tra mạng và thử lại — nếu đã quên chấm công, hãy tạo đơn bổ sung công khi có mạng."* |

#### Lưu ý quan trọng

> ⚠️ **Chấm RA khi chưa có giờ VÀO**: hệ thống sẽ hỏi xác nhận. Nếu bạn đồng ý, lần chấm này **chỉ ghi giờ RA** và ngày công sẽ ở trạng thái *"Thiếu giờ vào"* — bạn cần tạo đơn bổ sung công.

> ⚠️ **Chấm công hộ**: hệ thống so khuôn mặt 1:N để phát hiện. Người dùng thường chỉ đối chiếu được **khuôn mặt của chính mình**. Quản lý/HR và luồng chấm công nội bộ vẫn có thể phát hiện chấm hộ.

### 3.2. Lịch công (`/attendance/calendar`)

Xem lịch công theo tháng. Mỗi ô ngày hiển thị trạng thái:

| Trạng thái | Ý nghĩa |
|:---|:---|
| Đủ công | Chấm đủ giờ vào/ra, hợp lệ |
| Đi muộn | Có chấm vào muộn (có chấm đỏ) |
| Nghỉ phép / WFH | Đã có đơn được duyệt |
| Thiếu giờ | Thiếu giờ vào hoặc giờ ra (có chấm đỏ) |
| Ngày lễ / Cuối tuần | Không tính công |
| Chưa tới | Ngày tương lai |

**Chấm đỏ** ở góc ô = ngày có vấn đề (đi muộn hoặc thiếu giờ).

**Badge "KN"** = ngày đó **đã có khiếu nại** (tooltip ghi rõ: HR đã xử lý / bị từ chối / HR đang xử lý).

**Bấm vào một ngày** → bảng chi tiết bên dưới:
- Giờ vào/ra, giờ làm, trạng thái.
- Nếu đi muộn: cảnh báo *"Bạn đã check-in muộn N phút so với ca chuẩn"* + nút tạo đơn đi muộn/về sớm.
- Nếu thiếu giờ ra: cảnh báo *"Ngày này chưa có giờ check-out. Hãy tạo đơn bổ sung công…"* + nút tạo đơn bổ sung công.

**5 thẻ thống kê đầu trang:** tổng giờ làm thực tế · công chuẩn · số lần đi muộn (cảnh báo *"Vượt quota miễn phạt"* nếu > 2 lần) · số ngày phép còn lại · số ngày WFH hợp lệ.

### 3.3. Đơn của tôi (`/attendance/requests`)

Đây là nơi bạn gửi mọi đơn từ. **4 loại đơn:**

| Loại đơn | Khi nào dùng | Trường chính |
|:---|:---|:---|
| **Nghỉ phép** (`LEAVE`) | Nghỉ ngày hoặc nửa ngày | Loại nghỉ, Từ ngày – Đến ngày, Số ngày, Lý do, Giấy tờ |
| **Làm việc từ xa** (`WFH`) | Làm việc ở nhà | Ngày hoặc khoảng ngày, Buổi (nếu nửa ngày), Lý do |
| **Đi muộn / Về sớm** (`LATE_EARLY`) | Đến muộn hoặc về sớm | Hình thức (Đi muộn/Về sớm), Giờ thực tế, Số phút, Lý do |
| **Bổ sung công** (`ADJUST`) | Quên chấm công | Giờ vào/ra cần bổ sung, Lý do |

#### Hạn mức & hạn nộp (hiển thị ở đầu trang)

| Loại đơn | Hạn mức | Hạn nộp |
|:---|:---|:---|
| Đi muộn/Về sớm | **2 lần/tháng**, tối đa **60 phút**/lần | Trong **3 ngày** |
| Bổ sung công | **5 lần/tháng** | Trong **3 ngày làm việc** |
| WFH | **2 ngày/tuần**, tối thiểu **0.5 ngày** | Đăng ký lùi tối đa **3 ngày** |
| Nghỉ phép | Theo số dư phép còn lại | Theo hạn của từng loại nghỉ |

> Các hạn mức này do **HR cấu hình** trong *Bộ quy tắc* — có thể thay đổi. Số liệu bạn thấy luôn là con số đang có hiệu lực.

#### Tạo đơn — các bước

1. Bấm **"Tạo đơn mới"**.
2. Chọn **Loại Đơn Yêu Cầu**.
3. Điền các trường theo loại đơn.
4. Nhập **Lý Do Chi Tiết & Minh Chứng**, đính kèm **giấy tờ** (ảnh/PDF) nếu loại nghỉ yêu cầu.
5. Bấm **"Lưu nháp"** (chưa gửi, không trừ quota, quản lý chưa thấy) hoặc **gửi luôn**.

#### Auto-fill từ log chấm công thật

Nếu hệ thống phát hiện bạn **đi muộn** hoặc **thiếu giờ ra**, banner đầu trang hiện *"Có N ngày chấm công cần bổ sung đơn"* kèm nút bấm nhanh **"+ Đi muộn {số}p"** hoặc **"+ Giờ ra"** — form mở ra **đã điền sẵn** ngày và số phút lấy từ log chấm công thật.

#### Trùng ngày với đơn cũ

Khi tạo đơn nghỉ phép/WFH trùng ngày đã có đơn, hệ thống hỏi xác nhận. Chọn **huỷ đơn cũ** để đơn mới có hiệu lực (có ghi nhật ký `AUTO_CANCEL_DUPLICATE`).

#### Trạng thái đơn & thao tác

| Trạng thái | Nhãn hiển thị | Bạn có thể làm gì |
|:---|:---|:---|
| Nháp | *"Nháp — chưa gửi"* | **Sửa nháp**, **Gửi duyệt** |
| Chờ duyệt | *"Đang chờ quản lý duyệt"* | Chỉ **xem** hoặc **Hủy đơn** — không sửa được |
| Đã duyệt | *"Đã duyệt"* | Xem chi tiết |
| Bị từ chối | *"Bị từ chối"* | **Sửa & gửi lại** |
| Đã hủy | *"Đã hủy"* | Xem |
| Quá hạn | *"Quá hạn — tự đóng"* | Xem, kèm lý do từ quản lý |

> **Vì sao không sửa được đơn đang chờ?** Đơn đã vào hàng đợi của quản lý — nếu bạn sửa, quản lý duyệt nhầm nội dung cũ. Hãy **hủy** rồi tạo đơn mới.

**Xem chi tiết đơn** (`/attendance/requests/:id`): hiển thị timeline các bước (đã gửi → quản lý duyệt → kết quả), lý do, file đính kèm (tải xuống được), và các thông tin chi tiết như *"08:55 · muộn 25 phút so với mốc vào ca 09:30"*.

### 3.4. Số dư phép (`/attendance/leaves`)

Xem số dư phép của bạn và toàn bộ sổ phép cá nhân.

**Các thẻ số dư:**
- **Phép còn lại** = Phép năm + Phép tồn.
- **Phép năm** (12 ngày/năm, cộng tự động ngày 15 hằng tháng) — *"Cấp theo quy chế (chưa gồm chức vụ & thâm niên)"*.
- **Phép tồn** (phép chưa dùng hết năm trước được chuyển sang).
- **Phép ốm (BHXH)** — số ngày đã dùng, cần giấy tờ, **không trừ phép năm**.
- Dải phân bổ: **Công chuẩn** · **Phép chức vụ** (+3 ngày/năm cho quản lý) · **Phép thâm niên** (+1 ngày mỗi 2 năm) · **đã dùng**.

> ⚠️ **Luật phép tồn**: trước **01/04** giữ toàn bộ; từ **01/04–01/07** chỉ giữ tối đa **5 ngày**; từ **01/07** về 0. Hệ thống hiển thị banner cảnh báo rõ tình trạng phép tồn của bạn.

**Sổ phép** — bảng chi tiết từng lần ghi sổ, lọc theo: `Tất cả · Phép năm · Phép tồn · Phép ốm · Nghỉ bù · Chức vụ · Thâm niên`, và chọn năm. Có nút **xuất CSV** sổ phép.

> **Nhân viên thử việc** chưa được cộng phép năm — banner *"Chưa được cộng phép năm… cộng bù từ ngày vào làm khi chuyển chính thức"*, và nút xin nghỉ phép bị vô hiệu hoá. Hãy dùng đơn **WFH** trong thời gian thử việc.

### 3.5. Bảng công của tôi (`/attendance/my-timesheet`)

Xem bảng công chi tiết của bạn theo kỳ (tháng).

**Bộ lọc kỳ** được suy ra từ hôm nay — chọn nhanh kỳ hiện tại, kỳ trước, hoặc chọn tháng/năm.

**Bảng chi tiết 11 cột:** `Ngày · Thứ · Ca làm · Vào · Ra · Giờ làm · Muộn · Ký hiệu · Trạng thái · Khiếu nại · Ghi chú`

**Ký hiệu công:**

| Ký hiệu | Ý nghĩa |
|:---|:---|
| Công chuẩn | Đủ 8 giờ |
| `NL` | Ngày lễ |
| `S` | Nghỉ ốm (BHXH) — không trừ phép năm |
| `RO` | Nghỉ bù |
| `UP` | Không lương |

**Chỉ số tổng hợp:** Phép năm · Ngày lễ · Muộn · Nghỉ ốm · Nghỉ bù · Không lương.

**Khiếu nại bảng công** — bấm nút **"Khiếu nại"** ở dòng tương ứng. Chọn chế độ xử lý:
- **Sửa giờ vào/ra** — điền giờ vào và giờ ra đề xuất.
- **Chuyển thành nghỉ** — đổi sang loại nghỉ phép tương ứng.

Khiếu nại chỉ tạo được khi **kỳ công đã công bố** và **còn trong hạn** (mặc định 2 ngày sau khi công bố). Sau khi HR xử lý, dòng đó mang badge **"KN"** và hiển thị trạng thái xử lý.

### 3.6. Lịch nhóm (`/attendance/team-schedule`)

Xem lịch công của nhóm bạn thuộc — ai đi làm, ai nghỉ, ai vắng mặt trong từng ngày. Hữu ích để biết trước ai sẽ vắng mặt hôm nay.

> Phạm vi hiển thị phụ thuộc phạm vi quản lý của bạn: trưởng nhóm chỉ thấy nhóm mình, không thấy toàn công ty.

### 3.7. Nội quy & quy chế (`/attendance/policy-doc`)

Trang tra cứu **nội quy đang có hiệu lực** — cùng nguồn dữ liệu với *Bộ quy tắc* của HR nhưng hiển thị dạng dễ đọc cho người lao động.

- Ô tìm kiếm: *"Tìm quy định (VD: phép, WFH, đi muộn)…"*
- Danh mục quy tắc gồm: Đi muộn/Về sớm · Bổ sung chấm công · WFH · Nhóm có bước HR duyệt · Luồng duyệt đơn · Kiểm tra khi chấm công · Chống dùng chung tài khoản · Giờ làm việc · Ca & bộ gán ca · Đi muộn không có đơn · Kỳ công & khiếu nại · Mặc định loại nghỉ · Thời hạn xin nghỉ · Cách cộng phép · Phép thâm niên · Phép theo chức vụ · Phép tồn · Cách đánh giá OKR · Chính sách nhắc việc.

> Nội quy hiển thị ở đây **tự động cập nhật** khi HR đổi quy định — bạn không cần chờ HR gửi lại.

---

## 4. Nhân viên — OKR

### 4.1. Tổng quan OKR (`/okr/dashboard`)

Màn hình tổng quan của bạn:
- **Phase hiện tại** và hạn check-in kỳ hiện tại.
- **Tiến độ 2 nhóm**: *Thành tựu công việc (Business)* và *Thành tựu con người (People)*.
- **Điểm trung bình** tự tính (Business + People) / 2 — badge *"Tự tính 100%"*, không có ô nhập tay.
- **Mục tiêu công ty (20%)** — để tham khảo, định hướng. **Phần này không tính vào điểm trung bình cá nhân.**
- Danh sách việc OKR cần làm.

### 4.2. OKR của tôi (`/okr/my-okr`)

Đây là **workspace duy nhất** cho toàn bộ vòng đời OKR của bạn — nội dung hiển thị đổi theo phase đang mở (thiết lập / check-in / tự đánh giá).

#### Phase 1 — Thiết lập OKR

1. **Thêm đầu việc** vào 2 nhóm *Business* và *People*. Nhập tiêu đề, mô tả, chỉ số đo lường, tiêu chí hoàn thành.
2. **Nhân bản từ mục tiêu của quản lý** — bấm nút nhân bản để lấy mục tiêu mà quản lý gán, không phải gõ lại.
3. **Xoá đầu việc** — bắt buộc nhập lý do; mục đã xoá vẫn nằm trong *"Lịch sử các mục đã xoá"*.
4. **Lưu nháp** — lưu định hướng & đề xuất, chưa gửi ai.
5. **Gửi Quản lý duyệt** — phải có **ít nhất 1 đầu việc** ở mỗi nhóm mới gửi được.

> **Phân bổ 20% / 80%**: mục tiêu công ty chiếm 20% (tham khảo, không tính điểm); phần cá nhân của bạn chiếm 80%.

#### Phase 2 — Check-in tiến độ

- Bấm **"Check-in tiến độ"** → cập nhật % hoàn thành cho từng đầu việc, kèm **minh chứng** (file đính kèm).
- Nhấn `Ctrl/⌘ + Enter` để lưu nhanh.
- Tiến độ được **hệ thống tự tính** — bạn không nhập tay tổng.
- Bấm **"Lịch sử"** để xem lịch sử check-in của một đầu việc.

#### Phase 3 — Tự đánh giá (Form 4 Box)

Form đánh giá gồm **4 hộp**:

| Hộp | Nội dung |
|:---|:---|
| **Box 1 — Thông tin nhân viên** | Tự động điền từ hồ sơ (họ tên, mã NV, vị trí, phòng ban, quản lý, ngày vào làm, thâm niên). Nhân viên mới có cảnh báo *"Nhân viên mới — đánh giá theo N tháng thực tế"* |
| **Box 2 — Thành tựu công việc (Business)** | Danh sách mục tiêu, tiến độ check-in, điểm tự chấm + điểm quản lý chấm |
| **Box 3 — Thành tựu con người (People)** | Tương tự Box 2 |
| **Box 4 — Định hướng & đề xuất phát triển** | 3 ô: *Định hướng phát triển* · *Đề xuất* · *Điểm cần cải thiện* (tuỳ chọn) |

**Thang điểm 1–5, chỉ chấm điểm nguyên** — badge *"Chấm 1–5 · không điểm lẻ"*.

> **Điểm trung bình tự tính**: `(điểm Business + điểm People) / 2`. Badge *"Không có ô nhập tay"*. Điểm quản lý chấm hiển thị cạnh điểm tự chấm, kèm chênh lệch.

**Nút "Nộp bản tự đánh giá"** — chỉ bật khi đã điền **đủ cả điểm tự chấm của 2 nhóm và cả 2 trường "Kết quả"**.

#### Các trạng thái bạn sẽ gặp

| Trạng thái | Ý nghĩa | Bạn làm được gì |
|:---|:---|:---|
| Đang soạn | Chưa gửi | Sửa tự do |
| **Đã gửi, chờ duyệt** | Quản lý chưa xử lý | **Rút lại để sửa** (hệ thống hỏi xác nhận) |
| **Đã khoá** | Quản lý đã duyệt | Chỉ xem |
| **Được trả lại** | Quản lý trả về kèm góp ý | Sửa theo góp ý rồi gửi lại |
| **Được mở lại** | Quản lý mở quyền sửa | Sửa & gửi lại |

### 4.3. Cấu trúc 3 phase của một chu kỳ OKR

```
Thiết lập OKR  →  Review giữa năm  →  Đánh giá cuối năm
   (setup)            (midyear)              (final)
```

Mỗi phase có **2 cửa sổ**: cửa sổ nhân viên cập nhật và cửa sổ quản lý duyệt/chấm điểm. Đến hạn mà quản lý chưa xử lý, quản lý có thể **mở lại** phase kèm lý do.

---

## 5. Nhân viên — Tài khoản & bảo mật

### 5.1. Đăng ký khuôn mặt (`/auth/enroll-face`)

> **Bắt buộc** trước khi chấm công. Hệ thống sẽ tự chuyển bạn sang màn này sau khi đổi mật khẩu lần đầu.

**Các bước:**
1. Cấp quyền trình duyệt dùng camera.
2. Nhìn thẳng vào camera, căn mặt vào khung.
3. Bấm **"Chụp ảnh"**.

**Lưu ý khi chụp:** nhìn thẳng tâm camera, ánh sáng đủ rõ, tháo khẩu trang và kính che khuôn mặt.

> 🔒 **Quyền riêng tư**: hệ thống **không lưu ảnh gốc** — chỉ giữ **vector 128 chiều** để so khớp. Độ phân giải tối ưu 640×640.

**Sau khi gửi**: hồ sơ ở trạng thái *"chờ HR duyệt"*. **Chỉ khi HR duyệt** thì hồ sơ mới có hiệu lực chấm công. Nếu HR từ chối, bạn nhận được lý do và có thể chụp lại.

### 5.2. Thiết bị của tôi (`/attendance/devices`)

- Danh sách máy đã đăng ký, badge **"thiết bị hiện tại"** cho máy bạn đang dùng.
- Trạng thái: **đang hoạt động** (đã duyệt) hoặc **chờ HR duyệt**.
- Nút **"Đăng ký thiết bị mới"** → màn `/attendance/devices/add`:
  - Hệ thống tự sinh **mã định danh thiết bị** (giữ nguyên kể cả khi cập nhật trình duyệt).
  - Nhập **Tên / Model thiết bị** (VD: `iPhone 15 Pro, MacBook Pro M3…`).
  - **Hạn mức 2 thiết bị**: nếu còn hạn mức → **kích hoạt ngay, không cần lý do, không chờ HR**. Máy thứ 3 trở đi → bắt buộc nhập **lý do** và chờ HR duyệt.
- **Xoá thiết bị**: xác nhận trước khi xoá. Thiết bị đã xoá **không chấm công được nữa** tới khi đăng ký lại.

### 5.3. Passkey & bảo mật (`/account/passkey`)

Đăng ký **passkey** (vân tay / Face ID / Windows Hello) để đăng nhập không cần gõ mật khẩu.

- Vào **Cá nhân → Passkey & bảo mật** → bấm **"Đăng ký passkey"** → xác thực trên máy.
- Sau đó, màn đăng nhập có nút **"Đăng nhập bằng Passkey (Vân tay / Face ID)"**.

> Passkey **tách biệt** với thiết bị chấm công — **không** chiếm slot 2 máy.

### 5.4. Hồ sơ cá nhân (`/account/profile`)

- **Phần bạn tự sửa:** ảnh đại diện, họ tên, số điện thoại.
- **Phần chỉ đọc (do HR quản lý):** email, tên đăng nhập, phòng ban, chức danh, quản lý trực tiếp, ngày vào làm.
- Nút **"Đổi mật khẩu"** — nhập mật khẩu hiện tại + mật khẩu mới. Nhân viên **chỉ đổi được mật khẩu của chính mình**; Admin/HR mới đổi hộ được.

### 5.5. Tuỳ chỉnh thông báo (`/account/notifications`)

Cấu hình nhận thông báo theo **3 kênh × từng loại sự kiện**:

| Kênh | Cách hoạt động |
|:---|:---|
| **Web** | Thông báo trên thanh đầu trang |
| **Email** | Gom vào **digest 08:00** sáng |
| **Push** | Web Push trên trình duyệt (bật từng thiết bị) |

Thêm: **khung giờ yên tĩnh** (chặn push trong giờ nghỉ), số thiết bị đang đăng ký push, nút mở nhanh **"Cần làm"** và **"Duyệt đơn"**.

---

## 6. Quản lý — Duyệt đơn & duyệt OKR

### 6.1. Duyệt đơn (`/attendance/approvals`)

Hộp thư duyệt của bạn.

**Các tab lọc:** `Chờ duyệt` · `Đã duyệt` · `Bị từ chối` — kèm số đếm cập nhật ngay sau khi bạn duyệt/từ chối.

**Mỗi đơn hiển thị:** loại đơn, nhân viên gửi, nhóm, thời gian gửi, lý do, số ngày/phút, và **hạn SLA** (mặc định 48h).

**Các nút thao tác:**

| Nút | Hệ quả |
|:---|:---|
| **Duyệt** | Đơn được duyệt, ghi log chấm công/nghỉ phép tương ứng |
| **Từ chối** | Mở modal, **bắt buộc nhập lý do** (để gửi thông báo cho nhân viên) |
| **Duyệt N đơn đã chọn** | Duyệt hàng loạt — **chỉ ghi 1 dòng audit cho cả lô** |
| **Từ chối N đơn đã chọn** | Từ chối hàng loạt, **một lý do chung** áp dụng cho cả lô, gửi tới từng nhân viên |

> **Đơn của chính bạn** hiển thị kèm nhãn **"Đơn của tôi — tự duyệt"**. Cấp quản lý trở lên có thể tự duyệt đơn của mình theo cấu hình luồng duyệt (`allow_self_approval`, mặc định bật, từ cấp manager trở lên). Nếu tự duyệt mà không nhập lý do, hệ thống tự ghi chú *"Tự duyệt đơn của tôi theo cấu hình luồng duyệt"*.

> **HR thấy mọi đơn đang chờ của toàn công ty** để kiểm soát — kể cả đơn thuộc nhóm khác.

**Từ chối cần lý do** vì lý do sẽ được gửi thẳng cho nhân viên.

### 6.2. Duyệt OKR (`/okr/team-approvals`)

**Các tab:** `Chờ duyệt` · `Đã duyệt` · `Tất cả`.

**Ba hành động:**

| Hành động | Điều kiện | Hệ quả |
|:---|:---|:---|
| **Phê duyệt** | Đơn OKR đang ở trạng thái *"đã gửi"* | OKR chuyển sang **đã khoá** — nhân viên không sửa được nữa. **Góp ý bắt buộc.** |
| **Trả lại yêu cầu chỉnh sửa kèm góp ý** | Đơn OKR đang ở trạng thái *"đã gửi"* | Nhân viên nhận góp ý và sửa lại. **Góp ý bắt buộc.** |
| **Mở lại quyền chỉnh sửa cho nhân viên** | OKR đã khoá | Nhân viên sửa & gửi lại |

> **OKR cấp cao** (cấp trên cùng) được đánh giá **ngoài hệ thống** — không hiện trong danh sách duyệt này.

### 6.3. Review OKR nhóm (`/okr/team-review`)

Bảng nhân viên trong nhóm kèm tiến độ, điểm tự chấm, điểm quản lý chấm, cảnh báo.

**Bộ lọc:** tìm kiếm, trạng thái, nhóm, **"chỉ có cảnh báo"**.

**Bấm vào một dòng** → mở màn chấm điểm chi tiết.

**"Chấm hàng loạt (N)"** — chọn nhiều nhân viên, chấm cùng một bộ điểm. Hệ thống báo cáo số thành công / số lỗi.

### 6.4. Chấm điểm Form 4 Box (`/okr/assessment`)

Màn chấm điểm chi tiết cho từng nhân viên:

- **Chọn nhân viên** trong danh sách nhóm.
- **Box 2 (Business)** và **Box 3 (People)**: chấm điểm **1–5 nguyên**, xem điểm tự chấm của nhân viên và chênh lệch.
- **Điểm trung bình quản lý** — tự tính, không nhập tay.
- **Ghi chú quản lý** — bắt buộc.
- **"Cho phép nhân viên cập nhật tiến độ"** — mở quyền cho nhân viên check-in.
- Nút **"Lưu điểm Quản lý"**.

> Nếu bạn không phải quản lý (hoặc đang xem chính mình), màn này tự chuyển về **OKR của tôi**.

### 6.5. Review giữa năm (`/okr/mid-year-review`)

Danh sách nhân viên (kèm badge cảnh báo & tiến độ) bên trái, chi tiết bên phải:

- **Tiến độ Business / People**.
- **Cảnh báo vi phạm quy tắc**.
- **"Điều chỉnh" / "Bớt"** mục tiêu — **bắt buộc nhập lý do**, mọi thay đổi đều có audit trail.
- **3 ô biên bản coaching**: *Góp ý cho nhân viên* · *Coaching của quản lý* · *Cam kết H2*.
- **Audit trail** hiển thị từng thay đổi.
- Nút **"Mở cho nhân viên sửa"**.

---

## 7. HR — Chấm công & phép

### 7.1. Bảng công & chốt (`/attendance/timesheet`)

Bảng công toàn công ty theo kỳ (tháng), theo lưới **53 cột** chuẩn Excel ACT.

**Bộ lọc:** từ khoá, nhóm/phòng ban, lọc nhanh, sắp xếp. Có thể **lưu bộ lọc** để dùng lại.

**Thanh trạng thái kỳ công:**

| Trạng thái | Ý nghĩa |
|:---|:---|
| `Đang mở` | Kỳ hiện tại, đang nhận chấm công |
| `Đang tạm tính — chưa công bố` | Nhân viên **chưa** được khiếu nại |
| `Đã chốt` | Đã công bố → mở cửa sổ khiếu nại (mặc định **2 ngày**) |
| `Đã khoá` | Hết cửa sổ khiếu nại → khoá |

Bảng thống kê nhắc nhở: *"Còn N ngày khiếu nại; sau đó HR khoá"* / *"Hôm nay là hạn cuối khiếu nại"* / *"Đã hết cửa sổ khiếu nại — chờ khoá tự động"*.

#### Sửa ô công

Bấm vào một ô → hộp thoại hiện ký hiệu hiện tại và yêu cầu nhập **ký hiệu công mới**.

> ⚠️ Mọi ô sửa đều **ghi log kiểm toán** (ai, lúc nào, giá trị cũ → mới, lý do).
> ⚠️ Nếu kỳ đã khoá, sửa ô chỉ được khi bật *"Cho phép điều chỉnh sau khi khoá"* trong Cấu hình Kỳ công & khiếu nại — khi đó **bắt buộc nhập lý do**.

#### Các nút kỳ công

| Nút | Điều kiện | Hệ quả |
|:---|:---|:---|
| **Xuất Excel** | Luôn | Xuất file `.xlsx` 53 cột theo bộ lọc hiện tại |
| **Chốt bảng công** | Kỳ đã kết thúc & chưa chốt | *"Kỳ sẽ dừng nhận khiếu nại tự do; nhân viên còn N ngày khiếu nại kể từ hôm nay, sau đó khoá hoàn toàn."* |
| **Khoá kỳ công** | Đã chốt | *"Sau khi khoá, nhân viên KHÔNG khiếu nại được nữa."* Nếu còn khiếu nại mở, hệ thống hỏi **khoá cưỡng bức** (có ghi audit) |

### 7.2. Khiếu nại bảng công (`/attendance/disputes`)

Danh sách khiếu nại của nhân viên. Lọc theo trạng thái (`Chờ xử lý` · `Đã xử lý` · `Đã từ chối` · `Quá hạn — tự đóng`), sắp theo hạn, có đếm ngược.

**Mở chi tiết 1 khiếu nại** (`/attendance/disputes/:id`) — bảng **3 cột đối chiếu dữ liệu thật**:
1. **Log chấm công** — giờ vào/ra thực tế.
2. **Đơn từ** — đơn liên quan (WFH / nghỉ phép / điều chỉnh).
3. **Ô bảng công** — ký hiệu công hiện tại.

Kèm **gợi ý theo quy tắc** — ví dụ nếu nhân viên xin nghỉ mà đã có WFH cùng ngày, hệ thống nhắc quy tắc liên quan.

**Ba cách xử lý:**

| Hành động | Hệ quả | Lý do |
|:---|:---|:---|
| **Duyệt & sửa ô** | Ô bảng công được ghi lại đúng yêu cầu | Bắt buộc |
| **Bổ sung công (chờ duyệt)** | Tạo đơn **ADJUST** ở trạng thái chờ duyệt — **không sửa bảng công ngay**. Chỉ khi đơn được duyệt thì ngày công mới thay đổi | Bắt buộc |
| **Từ chối** | Khiếu nại đóng, nhân viên nhận lý do | Bắt buộc |

> Ngoài ra bạn có thể **đổi chế độ xử lý** (chế độ nhân viên xin đã chọn sẵn — HR đổi được trước khi duyệt): *Sửa giờ vào/ra* · *Chuyển thành WFH* · *Chuyển thành nghỉ*.
> Mọi thao tác đều **ghi audit + gửi thông báo** cho nhân viên.

### 7.3. Bảng phép toàn công ty (`/attendance/leave-table`)

Xem & quản lý số dư phép của toàn công ty. Có nút **Xuất Excel Sổ Cái** (CSV theo bộ lọc), và bấm vào một người để mở đúng sổ phép của nhân viên đó.

### 7.4. Sổ phép nhân viên (`/attendance/leave-ledger`)

Sổ phép chi tiết từng nhân viên: mọi lần cộng/trừ phép với nghiệp vụ, số ngày và số dư sau. Có **modal điều chỉnh phép** — báo lỗi tại chỗ nếu thiếu lý do hoặc số ngày.

---

## 8. HR — Quản trị nhân sự

### 8.1. Quản lý nhân viên (`/admin/employees`)

**4 thẻ thống kê:** Tổng nhân sự · Đang hoạt động · Chưa có nhóm · Chưa có quản lý.

**Bộ lọc:** chip theo nhóm (lấy động từ API), từ khoá, nhóm, chức danh/vai trò, trạng thái. Bấm lại đầu cột để đảo chiều sắp xếp.

**Bảng 9 cột:** Họ và tên (+email) · Mã NV · Chức danh (+vai trò) · Nhóm · Chuỗi cấp trên (người duyệt) · Ngày vào làm · Ngày tạo hồ sơ · Trạng thái · Thao tác.

> Nhân viên **thiếu nhóm** hoặc **thiếu quản lý** được đánh dấu đỏ — đây là nguyên nhân phổ biến khiến đơn của họ bị kẹt không ai duyệt.

#### Thêm nhân viên

1. Bấm **"Thêm nhân viên"**.
2. Nhập mã NV (mặc định dạng `ACT####`), họ tên, email, nhóm, chức danh, vai trò, quản lý trực tiếp, ngày vào làm, trạng thái (*Thử việc* / *Chính thức*).
3. Bấm **"Tạo Nhân Viên & Gửi Email Kích Hoạt"**.
4. Modal **"Thông tin tài khoản"** hiện mật khẩu tạm — bấm **copy toàn bộ thông tin đăng nhập** để gửi cho nhân viên.

> **Quy tắc mật khẩu tạm:** bắt đầu bằng `Act@`, có chữ hoa + chữ thường + số + ký tự đặc biệt, tối thiểu 8 ký tự; loại bỏ ký tự dễ nhầm (`I`, `O`, `0`, `1`).

#### Import Excel

1. Bấm **"Import Excel"** → **"Tải File Mẫu Excel"** (file `.xlsx` có 2 sheet: *Danh sách nhân viên* + *Danh mục tham chiếu* nhóm/vai trò).
2. Điền dữ liệu → tải file lên.
3. Màn kết quả: **tổng dòng / thành công / lỗi** + danh sách dòng lỗi (số dòng, mã NV, họ tên, email, thông điệp).
4. Bấm **copy toàn bộ thông tin đăng nhập** hoặc **xuất CSV kết quả**.

#### Các thao tác khác

| Thao tác | Ghi chú |
|:---|:---|
| **Sửa hồ sơ** | Sửa thông tin, nhóm, chức danh, vai trò |
| **Chuyển nhóm** | **Bắt buộc lý do.** Sếp trực tiếp tự đổi theo trưởng nhóm của nhóm đích |
| **Đổi quản lý** | **Bắt buộc lý do.** Đổi chuỗi duyệt |
| **Cấp lại mật khẩu** | Hiện mật khẩu tạm để gửi cho nhân viên |
| **Kết thúc thử việc** | Chỉ hiện với người đang thử việc. Tự động **cộng bù phép năm** và mở quyền nghỉ phép/OKR |
| **Nghỉ việc** | **Bắt buộc lý do.** Giữ lịch sử chấm công. Mã NV không tái sử dụng; email có thể cấp lại cho người mới |
| **Kích hoạt lại** | Hiện với trạng thái *Ngừng* hoặc *Đang khoá* |
| **Vô hiệu hoá / Xoá mềm** | Xác nhận. Không xoá cứng lịch sử |

### 8.2. Cây quản lý (`/admin/org-tree`)

**Ba chế độ xem:**
1. **Sơ Đồ Graph (Đồ Thị)** — mặc định, có zoom/pan/auto-fit.
2. **Thẻ Phân Tầng** — card theo tầng.
3. **Cây Thư Mục** — cây expand/collapse.

**Công cụ:** Thu nhỏ · Phóng to · Vừa màn hình · Bật/tắt chế độ một màn hình · Mở rộng/thu gọn tất cả.

**Thống kê:** Tổng phòng ban · Tổng nhân sự · Đơn chờ duyệt · **Điểm nghẽn duyệt** · *"An toàn 100%"* khi không có điểm lỗi.

**Cảnh báo tự động:** người thiếu sếp, nhóm thiếu trưởng.

**Ngăn chi tiết bên phải** (khi chọn một nhóm): mã nhóm, trưởng nhóm phê duyệt — hoặc cảnh báo *"Chưa có người duyệt trực tiếp — đơn từ sẽ bị tắc"*. Danh sách thành viên với 3 tab: **Tất cả** · **Có đơn chờ** · **Thiếu sếp**.

**Các thao tác quản trị:**

| Thao tác | Ghi chú |
|:---|:---|
| **+ Tạo Nhóm Gốc** | Tạo nhóm cấp cao nhất |
| **Tạo nhóm con** | Trưởng nhóm ban đầu có thể để trống |
| **Đổi trưởng nhóm** | Bắt buộc chọn người mới + lý do. **Mọi đơn đang chờ duyệt của nhóm được bàn giao tự động** sang trưởng mới. Nút **"Xác Nhận & Bàn Giao Đơn"** |
| **Đổi tên nhóm** | Tên mới bắt buộc (≤100 ký tự), lý do bắt buộc. **Mã nhóm được sinh lại** |
| **Xóa Nhóm** | Không thể hoàn tác. Nếu còn thành viên, **bắt buộc chọn nhóm nhận** |

> Trang này mở cho **mọi nhân viên xem**; các nút quản trị bị ẩn nếu bạn không có quyền.

### 8.3. Ca làm việc & ngày lễ (`/admin/shifts`)

Hai tab: **Ca làm việc** · **Lịch nghỉ lễ**.

#### Ca làm việc

**Quy tắc quan trọng:**
- **`SHIFT_STANDARD`** là ca chuẩn toàn công ty — **sửa được nhưng không tắt/xoá được**.
- Ca khác là **ca ngoại lệ** — áp dụng theo **tên nhóm**, **chức danh** hoặc **mã nhân viên cụ thể**; có thêm **danh sách loại trừ** (chỉ ca ngoại lệ mới có).
- **Thứ tự ưu tiên**: ca càng **dưới** danh sách càng ưu tiên cao. Người khớp nhiều ca sẽ nhận ca dưới cùng. Nút **↑/↓** để sắp xếp lại, badge thứ tự và dòng chú thích *"ưu tiên cao nhất"*.
- Tắt/xoá ca ngoại lệ → nhân sự rơi về ca ưu tiên thấp hơn hoặc ca chuẩn.
- Ca **linh hoạt**: ví dụ 08–10h vào, 17–19h ra; nếu tổng ≥ 8h thì vẫn tính đủ 1 công.

**Mỗi thẻ ca hiển thị:** mã ca, tên, badge (*Mặc định toàn công ty* / *ca ngoại lệ* / *ưu tiên #x/y* / *đang tắt* / *ưu tiên cao nhất*), 4 ô giờ (Vào ca · Ra ca · Nghỉ trưa · Giờ/ngày), khung linh hoạt, geofence & dải IP hoặc phạm vi gán, và các nút Tắt/Bật · Sửa · Xoá.

**Form ca:** Mã + Tên (bắt buộc) · Vào từ/đến · Ra từ/đến · Nghỉ trưa từ/đến · Số giờ/ngày · Geofence (m) · Checkbox *"Ca linh hoạt"* (hiện 4 mốc linh hoạt) · Nhóm/Chức danh/Nhân viên áp dụng · Loại trừ nhân viên.

> Ca ngoại lệ **phải có ít nhất một** nhóm, chức danh hoặc nhân viên áp dụng.

#### Lịch nghỉ lễ

- Danh sách: tên ngày lễ, ngày bắt đầu → ngày kết thúc (mũi tên nếu nghỉ nhiều ngày), badge **hưởng lương / không lương**, người tạo.
- Modal: Tên (bắt buộc) · Từ ngày (bắt buộc) · Đến ngày (tuỳ chọn — để trống nếu lễ chỉ 1 ngày) · Checkbox *"Hưởng lương"*.
- Xoá ngày lễ có cảnh báo: ngày đó trở lại **ngày làm việc**.

### 8.4. Loại nghỉ phép (`/admin/leave-types`)

Danh mục loại nghỉ phép. Mỗi loại cấu hình:
- **Mã** · **Tên** · **Số ngày mặc định** · **Yêu cầu giấy tờ** · **Hưởng lương** · **Trừ phép năm** · **Đơn vị** (ngày / nửa ngày) · **Hạn nộp đơn (ngày)**.

Bộ lọc: `Tất cả` · `Hệ thống` · `Tùy chỉnh` · `Đang tắt`.

### 8.5. Quản lý thiết bị (`/admin/devices`)

**Tab "Chờ duyệt"** — yêu cầu thêm thiết bị vượt hạn mức. Bấm **"Duyệt"** → *"Duyệt thiết bị có hiệu lực ngay."* hoặc xoá yêu cầu kèm ghi chú audit.

**Tab "Đang hoạt động"** — thiết bị đã duyệt, đang chấm công được.

> ⚠️ **Xoá thiết bị chỉ bỏ đăng ký — lịch sử chấm công vẫn được giữ.**

### 8.6. Duyệt khuôn mặt (`/admin/face-enrollments`)

**4 tab:** `Chờ duyệt` · `Đã duyệt` · `Bị từ chối` · `Hồ sơ đã nạp`.

- Bấm **"Xem ảnh"** để đối chiếu ảnh (dùng phím `←/→` xem các góc nếu có).
- **Duyệt** → xác nhận *"Duyệt khuôn mặt cho {tên}? Hồ sơ sẽ có hiệu lực chấm công ngay."*
- **Từ chối** → bắt buộc nhập lý do (nhân viên sẽ chụp lại).
- Tab **"Hồ sơ đã nạp"**: xoá hồ sơ → *"Mẫu đã nạp sẽ mất hiệu lực chấm công ngay; nhân viên phải đăng ký lại và chờ duyệt."*

> 👁️ **Nguyên tắc 4 mắt**: HR **không tự duyệt hồ sơ của chính mình**. Yêu cầu do chính người đang đăng nhập gửi sẽ bị hệ thống chặn.

---

## 9. HR — Cấu hình & báo cáo

### 9.1. Bộ quy tắc (`/admin/rules`)

Trung tâm cấu hình **quy định nghiệp vụ** — thay đổi ở đây áp dụng **ngay** cho toàn công ty, và trang *Nội quy & quy chế* của nhân viên tự cập nhật theo.

**Danh mục quy tắc (theo nhóm):**

| Nhóm | Quy tắc |
|:---|:---|
| **REQUESTS** | Đi muộn/Về sớm · Bổ sung chấm công · WFH · Nhóm có bước HR duyệt thêm · Luồng duyệt đơn |
| **ATTENDANCE** | Kiểm tra khi chấm công · Chống dùng chung tài khoản · Giờ làm việc · Ca & bộ gán ca |
| **TIMESHEET** | Đi muộn không có đơn · Kỳ công & khiếu nại |
| **LEAVE** | Mặc định chung mọi loại nghỉ · Thời hạn & điều kiện xin nghỉ · Cách cộng phép · Phép thâm niên · Phép theo chức vụ · Phép tồn |
| **OKR** | Cách đánh giá (thang 1–5, 2 nhóm Business/People, **không xếp loại A/B/C/D**) |
| **SHARED** | Chính sách nhắc việc |

**Cách sửa:**
1. Bấm vào quy tắc cần sửa.
2. Sửa các trường — mỗi trường có nhãn tiếng Việt và mô tả ý nghĩa.
3. Ô ghi chú: ghi lý do thay đổi (VD: *"HR chốt tăng quota 2 → 3"*) — **bắt buộc** để cấu hình có hiệu lực.
4. Bấm **"Lưu phiên bản mới"** → hộp thoại **xác nhận** nêu rõ: tên quy định, ngày hiệu lực, lý do, và cảnh báo *"Thay đổi áp dụng cho TOÀN CÔNG TY và sẽ tạo phiên bản mới"*.

**Tính năng quan trọng:**
- **Versioning** — mỗi lần lưu tạo 1 phiên bản mới có ngày hiệu lực; quy tắc đã tuỳ chỉnh hiển thị badge `v{n} · hiệu lực {ngày}`.
- **Rollback** — bấm vào phiên bản cũ → nhập **lý do rollback (bắt buộc)** → xác nhận *"Hoàn tác về phiên bản này? Hệ thống sẽ tạo phiên bản mới, không xoá lịch sử."*
- **Lịch sử thay đổi** — ai đổi, lúc nào, từ gì sang gì. **Không bao giờ xoá lịch sử** — rollback cũng tạo phiên bản mới.
- Mọi lần lưu đều **ghi audit log**.

> ⚠️ **Không có dry-run.** Hệ thống hỏi xác nhận bằng hộp thoại trước khi ghi — hãy đọc kỹ nội dung xác nhận.

**Tìm kiếm:** *"Tìm quy định (VD: phép, khuôn mặt, duyệt đơn)…"*

### 9.2. Nhật ký kiểm toán (`/admin/audit-logs`)

Sổ bằng chứng **append-only** — không thể sửa hay xoá. Dùng để trả lời khiếu nại và đối soát.

**5 thẻ thống kê:** Tổng bản ghi · Bảng công · Quy định · Đơn từ · Nhân sự.

**Chip lọc nhóm sự kiện:** Tất cả · Bảng công · Duyệt/từ chối đơn · Khiếu nại · Quy định · Thiết bị · Nhân sự · Nhóm & cơ cấu.

**Bộ lọc nâng cao:** từ khoá · nhân viên bị tác động · khoảng ngày từ–đến · người thực hiện.

**Bảng 7 cột:** Thời điểm · Người thực hiện · Hành động · Đối tượng · **Thay đổi (giá trị cũ → mới) & Lý do** · Thiết bị/IP · Thao tác.

**Xuất CSV** — file `ACT_Audit_Logs_{timestamp}.csv` với đầy đủ cột giá trị cũ/mới/lý do/IP.

> 🔒 Cột cuối có nút **"Thử xoá"** — đây là **kiểm chứng tính bất biến**, không phải chức năng xoá. Hệ thống sẽ **từ chối** (HTTP 405/403) và hiện thông báo chặn thành công.

### 9.3. Cấu hình hệ thống (`/admin/system-config`)

Cấu hình lưu trong bảng `system_configs` của PostgreSQL — **tồn tại vĩnh viễn**, không mất khi restart server.

| Nhóm cấu hình | Nội dung |
|:---|:---|
| **Tên miền gốc (Domain Host)** | Áp dụng ngay cho email & thông báo phát sinh sau khi lưu. Có **Xem trước liên kết tự động** |
| **Cấu hình gửi email Gmail Doanh nghiệp** | SMTP cho thông báo qua email |
| **Trợ lý ảo** | Bật/tắt tính năng trợ lý ảo |
| **Trạng thái cấu hình** | Đọc trực tiếp từ DB |

### 9.4. Trợ lý ảo & LLM (`/admin/assistant-config`)

Cấu hình nhà cung cấp LLM cho **fallback phân loại câu lệnh** của trợ lý ảo.

- Bật/tắt **fallback LLM**. Khi bật, câu lệnh chưa khớp rule sẽ được LLM phân loại (chỉ trả intent + tháng, **không trả văn bản tự do**).
- **Tắt LLM** thì trợ lý vẫn chạy các tra cứu rule-first bình thường.
- Cấu hình: đường dẫn API (VD: `https://api.openai.com/v1`), model (mặc định `gpt-4o-mini`), trạng thái, lý do thay đổi.

> 🔒 **Dữ liệu nghiệp vụ luôn lấy từ endpoint có phân quyền** — LLM không tự truy cập dữ liệu.

### 9.5. Chu kỳ OKR (`/okr/cycles`)

HR tạo và vận hành chu kỳ OKR.

**Danh sách chu kỳ theo năm**, mỗi chu kỳ có timeline **3 phase**.

**Nút "Kích hoạt"** — chu kỳ nháp thành chu kỳ đang hoạt động. Chỉ **1 chu kỳ hoạt động** tại một thời điểm; chu kỳ đang hoạt động phải được ẩn hoặc chốt & khoá trước.

**Màn chi tiết chu kỳ** (`/okr/cycles/:id`):
- Cấu hình **3 phase theo mốc thật** — mỗi phase có **2 cửa sổ** (nhân viên cập nhật → quản lý duyệt).
- **Thang điểm 1–5** · **Tần suất check-in** · **Mục tiêu công ty** (20%).
- Nút: **Kích hoạt** · **Tạm ẩn** · **Chốt & khoá** · **Mở lại chu kỳ** (kèm lý do) · **Nhắc những người còn việc chưa xong** ở phase sắp hết hạn (≤ 3 ngày).
- Hệ thống cảnh báo **xung đột cửa sổ phase** trước khi lưu.

### 9.6. Báo cáo OKR (`/okr/summary-report`)

**4 thẻ tổng quan:** tổng số · đã nộp · đã được quản lý chấm điểm · điểm trung bình công ty.

**Bảng 9 trường báo cáo HR** (cột chính): hồ sơ nhân viên · tiến độ Business/People · điểm tự chấm · điểm quản lý chấm · điểm trung bình · trạng thái · **Note của HR** · ghi chú thâm niên.

> **Note của HR** — gõ trực tiếp trong ô, **lưu tự động khi bấm ra khỏi ô** (blur). Sau khi chu kỳ đã đóng, ô Note bị khoá.

**Nút "Chốt & khoá chu kỳ"** — hiện danh sách điều kiện chặn; nếu chốt sớm, **bắt buộc nhập lý do**.

**Nút "Xuất Excel"** — xuất báo cáo 9 trường.

### 9.7. OKR cấp cao (`/okr/top-level`)

Báo cáo cho Ban điều hành: hồ sơ các quản lý cấp cao, bảng đánh giá, cảnh báo *"quản lý chưa được gán"*. Bấm **"Xem phiếu"** mở phiếu đánh giá 4 hộp ở chế độ chỉ đọc. Có nút xuất Excel.

---

## 10. Công cụ hỗ trợ

### 10.1. Command Palette — `Ctrl + K`

Nhấn **`Ctrl + K`** (hoặc `⌘ + K` trên macOS) mọi lúc để mở ô tìm kiếm chức năng nhanh.

- Tìm theo **nhân viên, đơn từ, quy định** — gõ tiếng Việt không dấu cũng ra (VD: `phep`, `dieu`, `wfh`).
- Danh mục màn hình hiện theo **vai trò của bạn** — không thấy mục của người khác.
- Dùng phím **↑/↓** để di chuyển, **Enter** để mở.

### 10.2. Trợ lý ảo

Bấm nút **Trợ lý ảo** để hỏi nhanh dữ liệu nghiệp vụ. Gõ lệnh hoặc dùng giọng nói (nếu trình duyệt hỗ trợ).

**Các câu hỏi gợi ý:**
- *"phép còn lại"* · *"tôi còn bao nhiêu ngày nghỉ"*
- *"một tuần có mấy ngày WFH"* · *"tôi còn WFH được mấy ngày"*
- *"tháng này đi muộn mấy lần"* · *"còn mấy lần bổ sung chấm công"*
- *"bảng công tháng này"* · *"ca làm của tôi"*
- *"quy định nghỉ ốm như thế nào"* · *"bán kính chấm công là bao nhiêu"*

**Không nhớ câu lệnh?** Hỏi *"bạn có thể làm gì"* (hoặc *"hướng dẫn"*, *"các câu lệnh mẫu"*) — trợ lý liệt kê đầy đủ các nhóm khả năng kèm câu mẫu, theo đúng vai trò của bạn (nhân viên / quản lý / HR).

**Hạn mức của bạn** (WFH tuần này, đi muộn, bổ sung công) luôn trả về **số đã dùng / tối đa / còn lại** theo tuần và tháng hiện tại — khớp với thẻ số liệu ở trang *Đơn của tôi*.

**Quy định & quy chế** được trả lời bằng **giá trị đang áp dụng** (đọc trực tiếp từ Rule Engine, không bịa): hạn mức, hạn nộp, điều kiện từng loại nghỉ (nghỉ ốm, lễ tết, thai sản, nghỉ bù, không lương, hiếu hỉ…), quy định chấm công, kỳ công & khiếu nại.

**Tạo đơn nhanh (4 loại):** *"nghỉ phép ngày mai"*, *"tạo đơn WFH ngày mai"*, *"đi muộn 20 phút hôm nay"*, *"bổ sung chấm công hôm qua"* — trợ lý điền sẵn form **đúng loại đơn** (nghỉ phép · WFH · đi muộn/về sớm · bổ sung chấm công), bạn kiểm tra rồi bấm **Gửi đơn**. Trợ lý **không bao giờ tự gửi**.

> ⚠️ Loại nghỉ cần giấy tờ (nghỉ ốm, thai sản…) sẽ hiện ô **chọn file (ảnh/PDF ≤ 10MB)** ngay trong form; giấy tờ được tải lên cùng lúc khi gửi đơn.

**Xem đơn chờ duyệt:** *"có đơn nào đang chờ duyệt không"* · *"đơn của tôi duyệt chưa"* — nhân viên thấy danh sách đơn của mình đang chờ (loại & ngày); quản lý/HR thấy số đơn đang chờ trong hộp duyệt theo loại.

**Quản lý / HR — duyệt hoặc từ chối hàng loạt:** *"duyệt tất cả đơn đang chờ"* · *"hủy tất cả đơn"*. Trợ lý liệt kê **số đơn đang chờ theo loại** trong hộp duyệt của bạn và dựng **thẻ xác nhận**; **chỉ thực hiện khi bạn bấm Xác nhận**. Với "hủy/từ chối" phải nhập **lý do** (gửi tới nhân viên). Trợ lý xử lý từng đơn và báo số thành công / lỗi.

**Câu hỏi ngoài các mẫu trên:** trợ lý có thể tự chọn nguồn dữ liệu phù hợp (chỉ đọc) để trả lời — ví dụ trạng thái chấm công hôm nay, ca làm, bảng công theo tháng, danh mục loại nghỉ, lịch nhóm, thông báo, việc cần làm, ngày lễ, OKR (theo quyền: OKR cá nhân cho mọi người; review nhóm cho quản lý; tổng hợp công ty chỉ HR/Admin)… Dữ liệu luôn đúng phạm vi của bạn và trợ lý **không thực hiện thao tác ghi**.

**Khi trợ lý chưa hiểu ý bạn**, nó sẽ gợi ý lại các mẫu câu trên.

> ⚠️ **Tính năng này đang thử nghiệm** và do HR bật/tắt trong *Cấu hình hệ thống*. Nếu không thấy nút trợ lý, hãy liên hệ HR.

### 10.3. Thông báo (`/notifications`)

- Số badge trên menu **Thông báo** = số thông báo chưa đọc.
- Mở menu thông báo trên thanh đầu trang để xem nhanh.
- Trang thông báo đầy đủ cho mobile: lọc theo trạng thái đã đọc/chưa đọc, đánh dấu đã đọc hàng loạt.
- **Bật thông báo đẩy**: hệ thống hỏi khi bạn mở app — bấm **"Bật ngay"**.

### 10.4. Đổi giao diện

Bấm biểu tượng **bảng màu** trên thanh đầu trang → chọn 1 trong 3 giao diện. Lựa chọn được lưu và áp dụng cho tài khoản của bạn.

### 10.5. Cần làm (`/todo`)

**Trang mặc định khi đăng nhập trên desktop.**

Gom **mọi việc đang chờ bạn** từ nhiều nguồn: đơn cần duyệt, OKR cần duyệt, việc check-in, thông báo.

**3 tab chính** (kèm số đếm):
- **Việc của tôi** — việc cá nhân cần bạn làm.
- **Duyệt đơn** — chỉ hiện nếu bạn có quyền duyệt.
- **Đã xong** — việc đã hoàn tất.

**Trong tab "Duyệt đơn"**, có sub-tab tách 2 phạm vi: **"Nhóm tôi"** (đơn của cấp dưới trực tiếp) và **"Toàn công ty"** (chỉ HR/Admin — bộ phận Nhân sự làm fallback khi nhân viên không có sếp hợp lệ).

- **Ô tìm kiếm**: *"Tìm việc, đơn từ, người gửi…"*
- **Bộ lọc ưu tiên**: *Khẩn cấp* (đỏ — *"Cần duyệt ngay"*) · *Sớm* (vàng — *"Hạn 1–3 ngày tới"*) · *Theo lịch* (xanh — *"Kế hoạch dài hạn"*) — kèm số đếm.
- **Phân nhóm theo hạn**: *Quá hạn* · *Sắp tới hạn* · *Hôm nay* · *Thông tin*.
- Mỗi việc có chip nguồn + nút hành động. Menu **⋯** chứa các việc phụ (*"Đã xong"*, *"Xoá"*).
- Hiển thị số việc **đã xong hôm nay**.

### 10.6. Trên điện thoại

- **Thanh điều hướng dưới**: Cần Làm · Chấm Công · Đơn Từ · OKR.
- Nút **mở toàn bộ menu** ở góc phải.
- Menu dạng **drawer** trượt ra.
- Chấm công: camera mở tự động, nút chấm lớn ở giữa màn hình.
- Bảng công cuộn ngang — **cột Ngày cố định** ở bên trái.
- Thông báo lỗi chấm công hiện **ở đầu trang** và tự cuộn tới để bạn không phải tự kéo.

---

## 11. Xử lý sự cố thường gặp

### Không đăng nhập được

| Triệu chứng | Cách xử lý |
|:---|:---|
| *"Tài khoản hoặc mật khẩu không chính xác."* | Kiểm tra lại mã NV / email và mật khẩu. Mật khẩu phân biệt **hoa/thường** |
| Tài khoản **đang khoá** hoặc **ngừng** | Không tự mở khoá được — liên hệ HR |
| Quên mật khẩu | Dùng OTP qua email. OTP hết hạn sau **15 phút**, sai tối đa **5 lần** |
| *"Mã OTP không chính xác hoặc đã hết hạn"* | Yêu cầu mã mới — không thử lại mã cũ |
| Bị chặn đổi mật khẩu lần đầu | Server chặn các API nghiệp vụ cho tới khi đổi xong. Hoàn tất bước này trước |

### Không chấm công được

| Lỗi hiển thị | Nguyên nhân | Cách xử lý |
|:---|:---|:---|
| *"Bạn chưa đăng ký khuôn mặt…"* | Chưa đăng ký | Bấm **"Đăng ký khuôn mặt ngay"** |
| Hồ sơ khuôn mặt *"chờ HR duyệt"* | Chưa được duyệt | Chờ HR duyệt ở *Duyệt khuôn mặt* |
| Lớp **thiết bị** đỏ | Máy chưa được duyệt | *Thiết bị của tôi* → đăng ký máy. Nếu đã đủ hạn mức 2 mà vẫn bị chặn, liên hệ HR |
| Lớp **mạng** đỏ | Đang dùng mạng ngoài văn phòng | Kết nối Wi-Fi văn phòng. Nếu bạn làm việc từ xa, tạo **đơn WFH** |
| Lớp **GPS** đỏ | Ngoài bán kính 150m văn phòng | Đến gần văn phòng, hoặc tạo **đơn WFH** |
| Lớp **GPS** đỏ + *"Thử lại ở gần cửa sổ"* | Sai số GPS lớn (mây, trong phòng kín) | Bấm nút thử lại ở gần cửa sổ |
| Lớp **khuôn mặt** đỏ | Ảnh không khớp / chấm hộ / chưa đủ sáng | Còn 3 lượt — thử lại với ánh sáng tốt, tháo khẩu trang. Hết lượt sẽ bị khoá |
| Lớp **khung giờ ca** đỏ | Ngoài khung vào/ra của ca | Chờ đến khung giờ, hoặc tạo **đơn đi muộn/về sớm** nếu hợp lý |
| *"Không thể kết nối máy chủ…"* | Mất mạng | Kiểm tra mạng, thử lại. Nếu đã quên chấm công, tạo **đơn bổ sung công** khi có mạng |

### Vấn đề với đơn từ

| Triệu chứng | Giải thích |
|:---|:---|
| Không gửi được đơn nghỉ phép | Hết phép, hoặc bạn đang **thử việc** (chưa có phép năm) — dùng đơn WFH |
| Vượt hạn mức đi muộn / WFH / bổ sung công | Đã dùng hết quota kỳ này — chờ kỳ sau hoặc liên hệ HR |
| *"Đơn đã gửi quản lý — không sửa được nữa"* | Đơn đang chờ duyệt. Hãy **hủy** rồi tạo đơn mới |
| *"Đã lưu nháp — không trừ quota, quản lý chưa thấy"* | Bạn đang ở chế độ nháp — bấm **Gửi** để gửi thật |
| Yêu cầu giấy tờ bị chặn | Loại nghỉ của bạn **bắt buộc** có giấy tờ (VD: nghỉ ốm) |
| Trùng ngày với đơn cũ | Chọn **huỷ đơn cũ** khi hệ thống hỏi |
| Không tạo được khiếu nại | Kỳ chưa công bố, hoặc quá hạn khiếu nại (mặc định 2 ngày sau công bố) |

### Vấn đề với bảng công & phép

| Triệu chứng | Giải thích |
|:---|:---|
| Bảng công trống | Bạn chưa chấm công ngày đó, hoặc kỳ chưa công bố |
| Ngày báo *"Thiếu giờ vào"* | Bạn chỉ chấm RA. Tạo **đơn bổ sung công** |
| Số dư phép không khớp | Số dư tính từ **sổ phép (ledger)**. Mọi điều chỉnh của HR đều ghi vào sổ — xem *Số dư phép* để tra sổ |
| Báo hết phép tồn | Đúng theo luật phép tồn (01/04 giữ tối đa 5 ngày; từ 01/07 về 0) |
| Nhân viên mới không có phép | Đang thử việc. HR bấm **"Kết thúc thử việc"** để cộng bù phép |

### Vấn đề với OKR

| Triệu chứng | Giải thích |
|:---|:---|
| *"Không có chu kỳ OKR đang hoạt động"* | HR chưa kích hoạt chu kỳ cho năm hiện tại |
| Không gửi được bộ OKR | Cần **ít nhất 1 đầu việc** ở mỗi nhóm (Business và People) |
| Không sửa được OKR | OKR đã **khoá** sau khi quản lý duyệt. Bấm **"Rút lại để sửa"** (nếu đang chờ duyệt) |
| Bị trả lại | Quản lý đã gửi góp ý — đọc góp ý, sửa rồi gửi lại |
| Không thấy nút chấm điểm | Bạn không phải quản lý, hoặc đang xem chính mình — màn tự chuyển về *OKR của tôi* |
| Không chấm được điểm lẻ | Thang điểm **1–5 nguyên** |
| Không thấy quản lý trong danh sách chấm điểm | Quản lý cấp cao được đánh giá **ngoài hệ thống** |

### Không thấy một mục menu

| Nguyên nhân | Cách kiểm tra |
|:---|:---|
| Bạn chưa có cấp dưới trực tiếp | Nhóm menu **Quản lý** chỉ hiện khi hệ thống suy ra bạn có phạm vi quản lý từ cây quản lý |
| Bạn không thuộc nhóm Nhân sự | Nhóm menu HR chỉ hiện với vai trò HR/Admin |
| Nhân sự thiếu nhóm/quản lý | HR nhìn thấy điểm này ở *Quản lý nhân viên* (ô đỏ) và *Cây quản lý* |
| Đang xem trên mobile | Mở menu bằng nút góc phải |

---

## 12. Phụ lục

### 12.1. Bảng thuật ngữ

| Thuật ngữ | Ý nghĩa |
|:---|:---|
| **Chấm công (Punch)** | Ghi nhận giờ vào/ra |
| **Lớp xác thực** | Một trong 5 điều kiện phải đạt khi chấm công |
| **Geofence** | Bán kính 150m quanh văn phòng — GPS phải nằm trong đó |
| **Liveness** | Kiểm tra ảnh chụp là người thật, không phải ảnh/người giả |
| **Ký hiệu công** | Mã công trong bảng công (chuẩn, NL, S, RO, UP) |
| **Kỳ công** | Tháng tính công (publish → khiếu nại → khoá) |
| **Công bố kỳ** | Công bố bảng công → mở cửa sổ khiếu nại 2 ngày |
| **Khoá kỳ** | Kết thúc kỳ công — không khiếu nại được nữa |
| **Khiếu nại bảng công** | Nhân viên yêu cầu xem lại một ngày công cụ thể |
| **Quota / hạn mức** | Số lần gửi đơn tối đa trong kỳ (đi muộn, WFH, bổ sung công) |
| **Sổ phép (ledger)** | Bảng ghi mọi lần cộng/trừ phép — nguồn sự thật của số dư |
| **Phép tồn** | Phép năm trước chưa dùng hết, chuyển sang năm sau |
| **Phép ốm (BHXH)** | Nghỉ ốm — cần giấy tờ, **không trừ phép năm** |
| **Form 4 Box** | Form đánh giá OKR gồm 4 hộp (thông tin / Business / People / định hướng) |
| **Check-in** | Cập nhật tiến độ mục tiêu định kỳ |
| **Phase** | Giai đoạn của chu kỳ OKR: thiết lập → giữa năm → cuối năm |
| **Cấp 4 mắt** | HR không tự duyệt hồ sơ khuôn mặt của chính mình |
| **Append-only** | Nhật ký kiểm toán không sửa được, xoá không được |
| **Rollback** | Quay về phiên bản cấu hình trước, 1 chạm |
| **Passkey** | Khoá sinh trắc học (vân tay / Face ID) để đăng nhập |

### 12.2. Tài liệu liên quan

| Tài liệu | Dùng để |
|:---|:---|
| [`01-business-shared-core.md`](01-business-shared-core.md) | Đặc tả nghiệp vụ nền tảng dùng chung |
| [`02-business-attendance-time-tracking.md`](02-business-attendance-time-tracking.md) | Đặc tả chi tiết bài toán Chấm công |
| [`03-business-okr-performance.md`](03-business-okr-performance.md) | Đặc tả chi tiết bài toán OKR |
| [`04-business-convenience-features.md`](04-business-convenience-features.md) | 15 tính năng tiện ích C1–C15 |
| [`06-business-rule-builder.md`](06-business-rule-builder.md) | Đặc tả Trình cấu hình quy định |
| [`09-business-ba-po-guidelines.md`](09-business-ba-po-guidelines.md) | Hướng dẫn cho BA & PO |
| [`22-system-changelog-and-status-tracker.md`](22-system-changelog-and-status-tracker.md) | Nhật ký thay đổi hệ thống |
| [`../presentation_docs/03-14-flow-e2e-va-huong-dan-su-dung-ui.md`](../presentation_docs/03-14-flow-e2e-va-huong-dan-su-dung-ui.md) | 14 luồng E2E để demo |
| [`../mockups/index.html`](../mockups/index.html) | 45 màn hình UI mockup (S00 → S49) |

### 12.3. Mã màn hình (để tra cứu nhanh)

| Mã | Màn hình | Mã | Màn hình |
|:---:|:---|:---:|:---|
| S02 | Cần làm | S29 | Hồ sơ cá nhân |
| S04m | Thông báo (mobile) | S32 | Loại nghỉ phép |
| S05 | Chấm công | S35 | Nhật ký kiểm toán |
| S06 | Lịch công | S36 | Tuỳ chỉnh thông báo |
| S08 | Đơn của tôi | S40 | Quản lý nhân viên |
| S09 | Số dư phép | S41 | Cây quản lý |
| S11 | Bảng công của tôi | S42 | Duyệt OKR |
| S12 | Duyệt đơn | S43 | Review giữa năm |
| S14 | Lịch nhóm | S44 | Chu kỳ OKR |
| S15 | Bảng công & chốt | S45 | Khiếu nại bảng công |
| S16 | Bộ quy tắc | S46 | Bảng phép toàn công ty |
| S19 | Nội quy & quy chế | S47 | Sổ phép nhân viên |
| S20 | Tổng quan OKR | S48 | Cấu hình hệ thống |
| S21 | OKR của tôi | S49 | Trợ lý ảo & LLM / OKR cấp cao |
| S24 | Review OKR nhóm | | |
| S25 | Báo cáo OKR | | |
| S26 | Ca làm việc & ngày lễ | | |
| S27 | Thiết bị của tôi | | |
| S28 | Quản lý thiết bị | | |

---

> **Tài liệu này mô tả trạng thái hệ thống tại thời điểm 03/12/2026.** Khi HR thay đổi quy định (hạn mức, khung giờ, hạn nộp đơn), các con số trong tài liệu có thể đã thay đổi — **trang "Nội quy & quy chế" của hệ thống luôn là nguồn sự thật hiện hành**.
