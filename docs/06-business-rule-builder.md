# 08 — Trình cấu hình quy định (Rule Builder)

> **Quyết định kiến trúc quan trọng nhất của bài toán 1.**
> Một **catalog quy định duy nhất** sinh ra **hai bề mặt**:
> 1. **Trang cấu hình** cho HR (sửa quy định bằng form)
> 2. **Trang tra cứu** cho nhân viên (đọc quy định có hiệu lực)
>
> Nhờ vậy: HR đổi quota → nhân viên thấy ngay quy định mới ở cùng một nguồn. Không có chuyện tài liệu lệch với phần mềm — vì tài liệu **được sinh ra từ** phần mềm.

---

## 1. Vì sao đây là P0

Tài liệu yêu cầu (Mục 6.2):
> *"Các giới hạn được HR **cấu hình trên hệ thống**, không cố định trong phần mềm, và có **ngày hiệu lực** để thay đổi khi quy định thay đổi."*

Nếu chỉ có API mà không có UI → HR vẫn phải gọi API hoặc sửa DB → claim "cấu hình được" là giả. **Judge sẽ hỏi "chỉnh quota bằng cách nào?" và đó là câu hỏi chắc chắn đến.**

**Đây cũng là khoảnh khắc demo mạnh nhất:** HR đổi quota **ngay trên sân khấu**, xác nhận thay đổi, áp dụng từ ngày mai — và nhân viên bên cạnh thấy quy định mới ngay.

---

## 2. Mô hình dữ liệu — có versioning

Mỗi quy định được lưu thành **nhiều phiên bản nối tiếp**. Một phiên bản là một bản ghi gồm:

| Trường | Ý nghĩa | Ràng buộc / giá trị |
|---|---|---|
| `id` | Định danh phiên bản | Khóa chính |
| `rule_key` | Quy định mà phiên bản này thuộc về | Bắt buộc · trỏ tới 1 trong **14 quy định** trong catalog |
| `scope_type` | Phạm vi áp dụng của phiên bản | `global` — mọi quy định trong catalog đều chỉ áp dụng cho **toàn công ty** |
| `scope_ref_id` | Đối tượng cụ thể trong phạm vi (phòng ban / chức danh / ca) | Để trống — quy định luôn áp dụng toàn công ty |
| `value` | Bộ giá trị của quy định tại phiên bản này | Đầy đủ các trường của quy định tương ứng |
| `effective_from` | Ngày bắt đầu có hiệu lực | Bắt buộc |
| `effective_to` | Ngày kết thúc hiệu lực | Để trống = **đang áp dụng**; có giá trị = đã hết hiệu lực |
| `version` | Số thứ tự phiên bản của cùng một phạm vi | Tăng dần theo thời gian |
| `note` | Lý do thay đổi | **Bắt buộc** — ghi vào nhật ký kiểm tra |
| `reverted_from_id` | Phiên bản gốc nếu đây là một lần rollback | Để trống nếu không phải rollback |
| `created_by` / `created_at` | Người tạo · thời điểm tạo | — |

**Quy tắc bất biến:**
- Mỗi `(rule_key, scope_type, scope_ref_id)` có **nhiều phiên bản**, nối tiếp theo `effective_from`.
- **Chỉ một phiên bản "đang áp dụng"** tại một thời điểm cho mỗi quy định.
- Lưu phiên bản mới → phiên bản cũ được đóng (`effective_to = effective_from_mới`).
- **Rollback = tạo phiên bản mới** với giá trị cũ (không xóa lịch sử) → có thể rollback nhiều lần.
- Phiên bản đã hết hiệu lực **vẫn dùng để tính lại lịch sử** (ví dụ: bảng công tháng 5 dùng quy định có hiệu lực tháng 5).

**Phạm vi áp dụng:** mọi quy định trong catalog **chỉ áp dụng cho toàn công ty** (`scope_type` = `global`). HR không ghi đè được theo phòng ban, chức danh hay ca — một quy định, một giá trị, một nguồn sự thật cho toàn công ty.

> **Ghi chú:** cơ chế ghi đè theo phòng ban / chức danh / ca là một khả năng **trong tương lai**, chưa được mở trong bản MVP này.

---

## 3. Catalog — nguồn sự thật duy nhất

Catalog là **danh sách 14 quy định** mà toàn bộ hệ thống đọc. Mỗi quy định mô tả:

| Thuộc tính | Ý nghĩa |
|---|---|
| `key` | Mã định danh của quy định — dùng để tra cứu và ánh xạ tới nơi sử dụng |
| `domain` | Nhóm nghiệp vụ: `timesheet` (chấm công) · `leave` (nghỉ phép) · `okr` (đánh giá OKR) · `system` (hệ thống) |
| `category` | Danh mục nhỏ dùng để gom nhóm trên màn hình cấu hình của HR |
| `name` | Tên quy định hiển thị cho HR và nhân viên |
| `description` | Mô tả ngắn bằng ngôn ngữ nghiệp vụ, hiện ngay dưới tiêu đề trong form cấu hình |
| `fields` | Danh sách trường cấu hình — **form được sinh ra từ danh sách này** |
| `default_value` | Bộ giá trị mặc định khi quy định chưa có phiên bản nào áp dụng |
| `allowed_scopes` | Phạm vi mà quy định này được phép áp dụng. Hiện **mọi quy định chỉ áp dụng cho toàn công ty** (`global`) — không có ghi đè theo phòng ban / chức danh / ca |
| `policy_template` | Câu thông báo hiển thị cho nhân viên trên trang tra cứu, có điền giá trị đang áp dụng |

Mỗi trường cấu hình (`fields`) mô tả:

| Thuộc tính | Ý nghĩa |
|---|---|
| `key` | Mã định danh của trường — dùng để lưu giá trị |
| `label` | Nhãn hiển thị trên form cho HR |
| `type` | Kiểu dữ liệu: số nguyên · số thập phân · công tắc · giờ · ngày-trong-tháng · ngày · lựa chọn · lựa chọn nhiều · chữ |
| `unit` | Đơn vị hiển thị sau ô nhập (vd "lần/tháng", "phút", "mét") |
| `min` / `max` | Giá trị nhỏ nhất / lớn nhất được phép nhập |
| `options` | Danh sách lựa chọn cố định (mỗi lựa chọn có một mã và một nhãn hiển thị) |
| `options_source` | Nguồn lựa chọn động — danh sách phòng ban / chức danh / loại nghỉ lấy từ hệ thống |
| `help` | Gợi ý nghiệp vụ hiển thị dưới ô nhập |
| `default` | Giá trị mặc định của riêng trường này |
| `visible_when` | Điều kiện hiển thị: trường chỉ xuất hiện khi một trường khác đang có giá trị chỉ định |

**Quy tắc bất biến của catalog:** giao diện **không hard-code** form nào. Form được sinh ra từ danh sách trường của catalog. Thêm một quy định mới = thêm 1 mục vào catalog, không sửa giao diện.

### 3.1. Danh sách quy định (13 rule)

Catalog gồm **14 quy định**, chia theo 4 nhóm nghiệp vụ: **Đơn từ** (5), **Chấm công & bảng công** (2), **Nghỉ phép** (5), **Dùng chung & Thông báo** (2).

#### Nhóm "Đơn từ"

##### 3.1.1 · Đi muộn / về sớm — `late_early`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `timesheet` |
| Danh mục (`category`) | Đơn từ |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Số lần được tạo đơn mỗi tháng, thời lượng tối đa mỗi lần và hạn nộp (tính theo ngày, không theo giờ). |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `max_count` | Số lần tối đa | Số nguyên | 2 lần/tháng | 0 – 31 | Số đơn đi muộn/về sớm một nhân viên được tạo trong một tháng. Vượt số này thì **không cho tạo đơn**. |
| `max_minutes` | Thời lượng tối đa mỗi lần | Số nguyên | 60 phút | 1 – 480 | Một đơn không được cover quá số phút này. |
| `submit_within_days` | Hạn nộp sau ngày phát sinh | Số nguyên | 3 ngày | 0 – 15 | Đơn phải gửi **trong vòng N ngày** kể từ ngày đi muộn/về sớm. Không có yêu cầu giờ cụ thể. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `max_count` = 2 · `max_minutes` = 60 · `submit_within_days` = 3 |
| Câu thông báo (`policy_template`) | "Bạn được tạo đơn đi muộn/về sớm **{max_count} lần mỗi tháng**, mỗi lần tối đa **{max_minutes} phút**. Đơn phải gửi **trong vòng {submit_within_days} ngày** kể từ ngày đi muộn/về sớm." |

##### 3.1.2 · Bổ sung chấm công — `makeup`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `timesheet` |
| Danh mục (`category`) | Đơn từ |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Dùng khi quên chấm công hoặc gặp sự cố. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `max_count` | Số lần tối đa | Số nguyên | 5 lần/tháng | 0 – 31 | Số đơn bổ sung chấm công được tạo trong một tháng. |
| `deadline_working_days` | Hạn nộp | Số nguyên | 3 ngày làm việc kể từ ngày quên chấm | 0 – 30 | Tính theo **ngày làm việc** — trừ cuối tuần, ngày lễ và ngày nghỉ phép. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `max_count` = 5 · `deadline_working_days` = 3 |
| Câu thông báo (`policy_template`) | "Đơn bổ sung chấm công tối đa **{max_count} lần mỗi tháng** và phải được gửi trong vòng **{deadline_working_days} ngày làm việc** kể từ ngày bạn quên chấm công." |

##### 3.1.3 · Làm việc từ xa (WFH) — `wfh`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `timesheet` |
| Danh mục (`category`) | Đơn từ |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Quota WFH, thời hạn đăng ký và yêu cầu báo cáo công việc. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `max_count` | Số ngày WFH tối đa | Số nguyên | 2 ngày/tuần | 0 – 7 | Số ngày làm việc từ xa được phép trong một tuần. Vượt quota → không cho tạo đơn. |
| `submit_within_days` | Hạn nộp đơn | Số nguyên | 3 ngày | 0 – 15 | Đơn WFH phải gửi trong vòng N ngày kể từ ngày WFH. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `max_count` = 2 · `submit_within_days` = 3 |
| Câu thông báo (`policy_template`) | "Bạn được đăng ký WFH tối đa **{max_count} ngày mỗi tuần**; đơn phải gửi trong vòng **{submit_within_days} ngày**." |

##### Ghi chú · Bước HR duyệt bổ sung — đã bỏ khỏi catalog

> **Bỏ ngày 01/12/2026.** Trước đây HR muốn đơn **đi muộn / bổ sung công / WFH** của nhóm CA + Mobile
> qua thêm một bước HR. Backend chưa từng đọc rule `hr_approval` — luồng duyệt thực tế hard-code
> 1 cấp (`quản lý trực tiếp → trưởng nhóm → HR`), nên rule này không có hiệu lực. Rule đã được gỡ
> khỏi catalog (migration `V91`). Muốn có bước HR thật phải bổ sung logic duyệt tuần tự ở backend
> rồi mới thêm lại cấu hình.
>
> **Đơn nghỉ phép** vẫn **chỉ cần quản lý trực tiếp duyệt là đủ** — không chuyển HR, không phụ thuộc nhóm
> (quyết định chốt ngày 18/11/2026).

#### Nhóm "Chấm công & bảng công"

##### 3.1.4 · Luồng duyệt đơn — `approval_flow`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `timesheet` |
| Danh mục (`category`) | Phê duyệt |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Hạn xử lý và quyền tự duyệt; các bước duyệt còn lại do backend cố định (quản lý trực tiếp → trưởng nhóm → HR). |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `sla_hours` | Hạn xử lý đơn | Số nguyên | 48 giờ | 1 – 168 | Quá hạn này đơn được nhắc người duyệt. |
| `allow_self_approval` | Cho phép quản lý tự duyệt đơn của mình | Công tắc | Bật | — | Bật: nhân sự từ vai trò tối thiểu trở lên được duyệt đơn do chính mình gửi; đơn hiện trong hộp thư duyệt của họ với cờ `selfRequest` để HR kiểm soát. |
| `self_approval_min_role` | Vai trò tối thiểu được tự duyệt | Lựa chọn | Manager trở lên | Manager trở lên · Executive trở lên · Trưởng/phó phòng Nhân sự trở lên · Chỉ Admin · chỉ hiện khi `allow_self_approval` = Bật | Nhân sự có vai trò thấp hơn vẫn phải qua quản lý trực tiếp. |
| `self_approval_scope` | Phạm vi tự duyệt | Lựa chọn | Mọi lúc | Mọi lúc · Chỉ khi không có quản lý trực tiếp hợp lệ · chỉ hiện khi `allow_self_approval` = Bật | "Mọi lúc": mọi quản lý tự duyệt đơn của mình. "Chỉ khi không có quản lý trực tiếp hợp lệ": chỉ đơn của quản lý cấp cao nhất (không còn ai duyệt) mới tự duyệt. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `sla_hours` = 48 · `allow_self_approval` = Bật · `self_approval_min_role` = Manager trở lên · `self_approval_scope` = Mọi lúc |
| Câu thông báo (`policy_template`) | "Đơn của bạn sẽ được **{approver_label}** xét duyệt. Bạn nhận được thông báo khi có kết quả." |

##### 3.1.5 · Kiểm tra khi chấm công — `attendance_security`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `timesheet` |
| Danh mục (`category`) | Chấm công |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Các lớp kiểm tra để chống chấm công hộ. Không đạt lớp nào thì CHẶN — không có cảnh báo suông. Kiểm tra người thật (liveness) luôn bật; chấm công ngoại tuyến không được hỗ trợ. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `require_internal_network` | Bắt buộc trong mạng nội bộ công ty | Công tắc | Bật | — | Ngoài mạng công ty → chặn. Ngoại lệ duy nhất: ngày WFH đã duyệt. |
| `require_geofence` | Bắt buộc trong bán kính văn phòng | Công tắc | Bật | — | Ngoài bán kính → chặn. Ngoại lệ duy nhất: ngày WFH đã duyệt. |
| `geofence_radius_m` | Bán kính cho phép | Số nguyên | 150 mét | 50 – 5000 · chỉ hiện khi `require_geofence` = Bật | Mặc định 150m — GPS trong tòa nhà lệch 20–50m nên nhỏ hơn sẽ chặn nhầm. |
| `gps_accuracy_tolerance_m` | Sai số GPS tối đa để xác nhận | Số nguyên | 100 mét | 20 – 500 · chỉ hiện khi `require_geofence` = Bật | Sai số GPS kém hơn ngưỡng này → không xác định được vị trí → chặn kèm hướng dẫn. |
| `max_devices` | Số thiết bị được đăng ký | Số nguyên | 2 thiết bị | 1 – 5 | Mặc định mỗi nhân viên được đăng ký **2 thiết bị** (VD: điện thoại + máy tính). Muốn dùng máy thứ 3 thì phải gửi yêu cầu kèm lý do để **HR duyệt**. |
| `require_face_verification` | Bắt buộc xác thực khuôn mặt | Công tắc | Bật | — | Mỗi lần chấm công phải chụp ảnh qua camera và đối chiếu với **hồ sơ khuôn mặt đã đăng ký**. Không khớp → chặn. |
| `face_match_threshold` | Ngưỡng khớp khuôn mặt | Số nguyên (%) | 85% | 70 – 99 · chỉ hiện khi `require_face_verification` = Bật | Điểm tương đồng tối thiểu. Cao hơn → chặt hơn nhưng dễ chặn nhầm khi ánh sáng/kính thay đổi. |
| `face_max_attempts` | Số lần thử khuôn mặt mỗi phiên | Số nguyên | 3 lần | 1 – 10 | Quá số lần → khoá phiên chấm công, hướng dẫn liên hệ HR đăng ký lại. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `require_internal_network` = Bật · `require_geofence` = Bật · `geofence_radius_m` = 150 · `gps_accuracy_tolerance_m` = 100 · `max_devices` = 2 · `require_face_verification` = Bật · `face_match_threshold` = 85 · `face_max_attempts` = 3 |
| Câu thông báo (`policy_template`) | "Chấm công chỉ hợp lệ trên **thiết bị đã đăng ký**, trong **mạng nội bộ công ty**, trong bán kính **{geofence_radius_m}m** quanh văn phòng, và **khuôn mặt khớp hồ sơ đã đăng ký (≥ {face_match_threshold}%)**. Cần có kết nối mạng khi chấm. Bạn được đăng ký tối đa **{max_devices} thiết bị**. Ngoại lệ duy nhất: ngày WFH đã được duyệt." |

##### 3.1.6 · Kỳ công & khiếu nại — `payroll_period`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `timesheet` |
| Danh mục (`category`) | Bảng công |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Chu kỳ tính bảng công và hạn khiếu nại. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `period_start_day` | Kỳ công bắt đầu ngày | Số nguyên | 1 ngày trong tháng | 1 – 28 | Ngày bắt đầu kỳ tính công của tháng. |
| `period_end_mode` | Kỳ công kết thúc | Lựa chọn | Ngày cuối tháng | Ngày cuối tháng · Ngày cố định | Chọn cách tính ngày kết thúc kỳ công. |
| `period_end_day` | Ngày kết thúc | Số nguyên | 25 ngày | 1 – 28 · chỉ hiện khi `period_end_mode` = Ngày cố định | Ngày kết thúc kỳ công khi chọn chế độ ngày cố định. |
| `publish_day` | Ngày công bố bảng công tạm tính | Số nguyên | 11 ngày trong tháng | 1 – 28 | Trong kỳ đang chạy, HR công bố bảng công tạm tính vào ngày này để nhân viên kiểm tra và khiếu nại sớm, thay vì chờ cuối tháng. |
| `dispute_window_days` | Hạn khiếu nại (ngày) | Số nguyên | 2 ngày | 1 – 15 | Số ngày nhân viên khiếu nại được sau khi bảng công được công bố; cũng là số ngày HR có để xử lý mỗi khiếu nại. |
| `lock_delay_days` | Chốt & khóa sau khi kết thúc kỳ | Số nguyên | 3 ngày | 1 – 15 | Số ngày sau ngày cuối kỳ để HR chốt & khóa bảng công. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `period_start_day` = 1 · `period_end_mode` = Ngày cuối tháng · `period_end_day` = 25 · `publish_day` = 11 · `dispute_window_days` = 2 · `lock_delay_days` = 3 |
| Câu thông báo (`policy_template`) | "Bảng công của bạn được tính từ ngày **{period_start_day}** đầu tháng đến cuối tháng. HR công bố bảng công để bạn kiểm tra vào ngày **{publish_day}** hàng tháng, và bạn có **{dispute_window_days} ngày** để khiếu nại nếu thấy sai." |

#### Nhóm "Nghỉ phép"

##### 3.1.7 · Mặc định chung cho mọi loại nghỉ — `leave_type_defaults`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `leave` |
| Danh mục (`category`) | Nghỉ phép |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Tầng 1 trong 3 tầng. Mỗi loại nghỉ ghi đè được phần này theo tham số riêng. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `submit_within_days` | Hạn nộp sau ngày bắt đầu nghỉ | Số nguyên | 3 ngày | 0 – 15 | Đơn phải gửi **trong vòng N ngày** kể từ ngày bắt đầu nghỉ — không yêu cầu báo trước theo giờ. Từng loại ghi đè được. |
| `requires_manager_approval` | Cần quản lý duyệt | Công tắc | Bật | — | Đơn phải qua bước duyệt của quản lý trực tiếp — **đây là bước duyệt duy nhất của đơn nghỉ phép**. |
| `require_document_days` | Cần giấy tờ từ ngày thứ | Số nguyên | 0 ngày | 0 – 30 | 0 = không cần giấy tờ. Từng loại ghi đè được (VD: nghỉ ốm = 2). |

> **Nghỉ phép chỉ có 1 bước duyệt: quản lý trực tiếp.** Không có bước HR duyệt cho bất kỳ loại nghỉ nào —
> kể cả nghỉ dài ngày, tang gia hay thai sản (quyết định chốt 18/11/2026). HR vẫn **nhận thông báo** và
> thấy đơn trong báo cáo, nhưng **không phải bước duyệt**. Vì vậy quy định này **không còn trường** `requires_hr_approval` / `min_days_for_hr_approval`.

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `submit_within_days` = 3 · `requires_manager_approval` = Bật · `require_document_days` = 0 |
| Câu thông báo (`policy_template`) | "Đơn nghỉ phép phải được gửi **trong vòng {submit_within_days} ngày** kể từ ngày bắt đầu nghỉ và được **quản lý trực tiếp duyệt** — không cần chuyển HR." |

##### 3.1.8 · Chính sách nhắc việc — `notification`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `system` |
| Danh mục (`category`) | Thông báo |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Khi nào nhắc, nhắc ai, và nhắc bao nhiêu lần để không spam. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `max_push_per_day` | Số push tối đa/ngày (nhân viên) | Số nguyên | 3 lần | 1 – 10 | Giới hạn số thông báo đẩy một nhân viên nhận trong một ngày. |
| `manager_max_push_per_day` | Số push tối đa/ngày (quản lý) | Số nguyên | 5 lần | 1 – 20 | Quản lý nhận nhiều việc hơn nên được phép nhiều thông báo hơn. |
| `quiet_hours_start` | Bắt đầu giờ yên tĩnh | Giờ | 21:00 | — | Từ giờ này không gửi thông báo đẩy. |
| `quiet_hours_end` | Kết thúc giờ yên tĩnh | Giờ | 07:00 | — | Từ giờ này trở lại bắt đầu gửi thông báo đẩy. |
| `dedupe_window_hours` | Cùng 1 việc chỉ nhắc 1 lần trong | Số nguyên | 12 giờ | 1 – 72 | Khoảng thời gian mà cùng một việc chỉ được nhắc một lần. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `max_push_per_day` = 3 · `manager_max_push_per_day` = 5 · `quiet_hours_start` = 21:00 · `quiet_hours_end` = 07:00 · `dedupe_window_hours` = 12 |
| Câu thông báo (`policy_template`) | "Bạn sẽ nhận thông báo đẩy khi có việc cần làm, tối đa **{max_push_per_day} lần/ngày**, không nhắc trong khung giờ nghỉ." |

##### 3.1.9 · Thời hạn & điều kiện xin nghỉ — `leave_request`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `leave` |
| Danh mục (`category`) | Nghỉ phép |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Giới hạn số ngày được xin nghỉ trước. Hạn nộp và giấy tờ do từng loại nghỉ quy định. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `max_advance_days` | Số ngày được xin trước tối đa | Số nguyên | 180 ngày | 0 – 365 | Đơn nghỉ phải có ngày bắt đầu trong vòng N ngày kể từ hôm nay. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `max_advance_days` = 180 |
| Câu thông báo (`policy_template`) | "Bạn được xin nghỉ trước tối đa **{max_advance_days} ngày**. Hạn nộp và giấy tờ áp dụng theo từng loại nghỉ." |

##### 3.1.10 · Cách cộng phép — `leave_accrual`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `leave` |
| Danh mục (`category`) | Nghỉ phép |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Cộng phép theo tháng hay đầu năm, và số ngày phép năm. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `mode` | Chế độ cộng phép | Lựa chọn | Cộng hàng tháng | Cộng hàng tháng · Cộng đầu năm | Chọn cách phân bổ phép năm. |
| `monthly_day` | Ngày cộng phép hàng tháng | Số nguyên | 15 ngày | 1 – 28 · chỉ hiện khi `mode` = Cộng hàng tháng | Ngày trong tháng mà phép được cộng thêm. |
| `yearly_days` | Số ngày phép năm | Số thập phân | 12 ngày | 0 – 60 · chỉ hiện khi `mode` = Cộng đầu năm | Tổng số phép năm được cộng một lần vào đầu năm. |
| `join_cutoff_day` | Ngày chốt để được cộng phép trong tháng | Số nguyên | 15 ngày | 1 – 28 · chỉ hiện khi `mode` = Cộng hàng tháng | Chỉ người ĐÃ vào làm từ ngày này trở về trước mới được cộng 1 ngày phép trong tháng đó. VD vào 20/11 → tháng 11 không cộng, ngày 15/12 mới cộng. |
| `allow_half_day` | Cho phép nghỉ nửa ngày | Công tắc | Bật | — | Cho phép xin nghỉ nửa ngày. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `mode` = Cộng hàng tháng · `monthly_day` = 15 · `join_cutoff_day` = 15 · `yearly_days` = 12 · `allow_half_day` = Bật |
| Câu thông báo (`policy_template`) | "Phép năm của bạn được cộng **1 ngày vào ngày 15 hàng tháng** (tổng 12 ngày/năm). Chỉ người đã vào làm **từ ngày 15 trở về trước** mới được cộng trong tháng đó — nếu bạn vào làm sau ngày 15 thì tháng đó không cộng, kỳ cộng đầu tiên là ngày 15 của tháng sau." |

##### 3.1.11 · Phép thâm niên — `leave_seniority`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `leave` |
| Danh mục (`category`) | Nghỉ phép |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Cộng thêm phép theo thời gian làm việc. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `enabled` | Bật phép thâm niên | Công tắc | Bật | — | Tắt nếu công ty không cộng phép theo thâm niên. |
| `every_years` | Cộng mỗi | Số nguyên | 2 năm | 1 – 10 | Chu kỳ làm việc để được cộng thêm phép. |
| `days` | Số ngày cộng | Số thập phân | 1 ngày | 0 – 10 | Số phép được cộng thêm mỗi kỳ thâm niên. |
| `accrual_on` | Cộng vào ngày nào | Lựa chọn | `anniversary` — Đúng ngày tròn thâm niên | `anniversary` — Đúng ngày tròn thâm niên · `monthly_day` — Ngày cộng phép hàng tháng | Mặc định cộng ĐÚNG NGÀY TRÒN thâm niên (VD vào 01/03/2021 → cộng ngày 01/03/2023, 01/03/2025…) — công bằng cho người vào giữa năm. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `enabled` = Bật · `every_years` = 2 · `days` = 1 · `accrual_on` = `anniversary` — Đúng ngày tròn thâm niên |
| Câu thông báo (`policy_template`) | "Cứ mỗi **2 năm** làm việc, bạn được cộng thêm **1 ngày phép** — cộng vào **đúng ngày tròn thâm niên** của bạn." |

##### 3.1.12 · Phép theo chức vụ — `leave_position_bonus`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `leave` |
| Danh mục (`category`) | Nghỉ phép |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Cộng thêm phép cho một số chức danh. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `enabled` | Bật phép theo chức vụ | Công tắc | Bật | — | Tắt nếu công ty không cộng phép theo chức danh. |
| `positions` | Chức danh được cộng | Lựa chọn nhiều | Manager | Danh sách chức danh lấy từ hệ thống | Những chức danh được hưởng phép cộng thêm. |
| `days` | Số ngày cộng | Số thập phân | 3 ngày | 0 – 10 | Số phép được cộng thêm cho chức danh đã chọn. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `enabled` = Bật · `positions` = Manager · `days` = 3 |
| Câu thông báo (`policy_template`) | "Người giữ chức danh **Manager** được cộng thêm **3 ngày phép** vào phép hàng năm." |

##### 3.1.13 · Phép tồn — `leave_carryover`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `leave` |
| Danh mục (`category`) | Nghỉ phép |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Chuyển phép sang năm sau và thời điểm hết hạn. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `enabled` | Cho phép chuyển phép tồn | Công tắc | Bật | — | Tắt nếu công ty không cho chuyển phép sang năm sau. |
| `full_until` | Dùng được toàn bộ phép tồn đến | Ngày-trong-tháng | 01/04 | — | Trước mốc này, toàn bộ phép năm cũ vẫn dùng được. |
| `partial_until` | Chỉ còn số ngày giữ lại đến | Ngày-trong-tháng | 01/07 | — | Từ mốc này chỉ còn được giữ một phần nhỏ phép tồn. |
| `partial_days` | Số ngày phép tồn được giữ lại | Số thập phân | 5 ngày | 0 – 30 | Số ngày phép tồn còn được dùng sau khi hết thời gian dùng toàn bộ. |
| `expire_on` | Phép tồn hết hạn từ | Ngày-trong-tháng | 01/07 | — | Từ ngày này phép tồn của năm trước bị hết hạn hoàn toàn. |
| `manual_exempt` | Cho phép HR bảo lưu thủ công | Công tắc | Bật | — | Phần phép tồn được đánh dấu bảo lưu sẽ không bị reset. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `enabled` = Bật · `full_until` = 01/04 · `partial_until` = 01/07 · `partial_days` = 5 · `expire_on` = 01/07 · `manual_exempt` = Bật |
| Câu thông báo (`policy_template`) | "Phép năm chưa dùng của bạn được chuyển sang năm sau. Bạn dùng được **toàn bộ** phép tồn đến **01/04**, sau đó chỉ còn **5 ngày**, và từ **01/07** phép tồn của năm trước bằng 0." |

##### 3.1.14 · Nhóm có bước HR duyệt thêm — `hr_approval`

| Thuộc tính | Nội dung |
|---|---|
| Nhóm nghiệp vụ (`domain`) | `requests` |
| Danh mục (`category`) | Đơn từ |
| Phạm vi áp dụng (`allowed_scopes`) | Toàn công ty |
| Mô tả (`description`) | Chỉ đơn đi muộn / bổ sung công / WFH của một số nhóm mới qua bước HR duyệt thêm; nghỉ phép KHÔNG chuyển HR. |

| Trường | Nhãn hiển thị | Kiểu | Giá trị mặc định | Ràng buộc | Mô tả |
|---|---|---|---|---|---|
| `teams` | Nhóm có bước HR duyệt thêm | Danh sách | `CA`, `Mobile` | — | Mã nhóm bắt buộc Leader duyệt rồi tới HR duyệt. |
| `request_types` | Loại đơn phải qua HR | Danh sách | `LATE_EARLY`, `ADJUST`, `WFH` | — | Các loại đơn áp dụng bước HR duyệt thêm. |

| Thuộc tính | Nội dung |
|---|---|
| Giá trị mặc định (`default_value`) | `teams` = CA, Mobile · `request_types` = LATE_EARLY, ADJUST, WFH |
| Câu thông báo (`policy_template`) | "Đơn **{request_types}** của nhóm **{teams}** phải qua bước HR duyệt thêm." |

#### Nhóm "OKR"

### 3.2. Bảng đối chiếu với quyết định của HR (Mục 7)

Mọi giá trị mặc định trong catalog **khớp đúng** với cột "Quyết định của HR":

| Quyết định HR | Rule | Giá trị mặc định |
|---|---|---|
| Kỳ công 01 → cuối tháng | `payroll_period` | start 1, end last_day |
| Nhân viên khiếu nại trong **2 ngày** | `payroll_period` | `publish_day` = 11, `dispute_window_days` = 2, `lock_delay_days` = 3 |
| Vượt quota đi muộn → **không cho tạo đơn** | `late_early` + engine | `max_count` = 2, chặn server-side |
| WFH: 2 lần/tuần | `wfh` | `max_count` = 2 |
| Bổ sung công: 5 lần/tháng | `makeup` | `max_count` = 5 |
| Rule áp dụng chung, không phân biệt phòng ban | tất cả `allowed_scopes` | `global` — **chỉ toàn công ty**, không ghi đè theo phòng ban |
| ~~Đơn **đi muộn / bổ sung công / WFH** của CA + Mobile có thêm bước HR~~ | — | Đã bỏ (chưa triển khai; luồng duyệt hiện 1 cấp cho mọi loại đơn) |
| **Đơn nghỉ phép chỉ quản lý trực tiếp duyệt** | `leave_type_defaults` | `requires_manager_approval` = Bật, không có bước HR |
| Phép hàng tháng +1 ngày 15 | `leave_accrual` | mode monthly, day 15 |
| Phép thâm niên +1/2 năm | `leave_seniority` | every 2 năm, +1 ngày |
| Phép chức vụ manager +3 | `leave_position_bonus` | positions [Manager], +3 ngày |
| Phép tồn 01/04 → 5 ngày → 01/07 = 0 | `leave_carryover` | 04-01 / 5 ngày / 07-01 |

### 3.2b. Đối chiếu với `doc/Rule chấm công.xlsx` (quy định chính thức của công ty)

> Sheet *"Rule về chấm công (cho team)"* — nguồn quy định **chính thức**, ưu tiên cao hơn Mục 7 của PDF.

| Quyết định trong file Excel | Rule | Giá trị mặc định |
|---|---|---|
| Check in/out, nghỉ trưa, giờ công, ca ngoại lệ | Trang **Ca làm việc** | Bảng `shifts` + phân ca (`ShiftResolver`) — không còn trong rule catalog |
| Quên check in/out: tối đa **5 lần/tháng**, hạn **03 ngày làm việc** | `makeup` | `max_count` 5, `deadline_working_days` 3 |
| Đi muộn/về sớm: **2 lần/tháng**, **≤ 60 phút/lần**, hạn **03 ngày** | `late_early` | `max_count` 2, `max_minutes` 60, `submit_within_days` 3 |
| Đơn phải bấm **SUBMIT** (Save = nháp, không tính quota) | engine | `Request.status = draft\|submitted` |
| Remote: **2 ngày/tuần** | `wfh` | `max_count` 2 — ngày thứ 3 bị chặn |
| Nghỉ phép / ốm / đi muộn: hạn **03 ngày** | Loại nghỉ + `late_early` | `LeaveType.submitWithinDays` 3 · `late_early.submit_within_days` 3 |
| Nghỉ ốm: **bắt buộc attach giấy khám** | Loại nghỉ | `LeaveType.requiresAttachment` |
| Luồng duyệt 1 cấp: quản lý trực tiếp (fallback trưởng nhóm) | `approval_flow` | `teams` trong rule — **không hardcode tên** |
| Phép năm **12 ngày**, cộng ngày 15 hàng tháng | `leave_accrual` | mode monthly, day 15, 12 ngày/năm |
| Phép chức vụ Manager **+3** (tổng 15) | `leave_position_bonus` | positions [Manager], +3 |

---

### 3.3. Bảng ánh xạ rule → nơi sử dụng

> Mỗi rule phải có **ít nhất một nơi đọc nó**. Nếu một rule không được đọc ở đâu → hoặc rule thừa, hoặc thiếu chỗ dùng.

| Rule key | Đọc ở đâu | Ghi chú |
|---|---|---|
| `late_early` | Quota engine khi tạo đơn đi muộn/về sớm | Số lần/tháng + số phút/lần + hạn gửi |
| `makeup` | Quota engine khi tạo đơn bổ sung công | Quota + hạn nộp theo ngày làm việc |
| `wfh` | Quota engine khi đăng ký WFH | Quota/tuần (2 ngày) · hạn đăng ký |
| `approval_flow` | Approval engine — cấu hình luồng duyệt theo nhóm + quyền tự duyệt | **Approver (bắt buộc)** + **viewer (tùy chọn — để phối hợp)** + SLA. Không hardcode tên trưởng nhóm. **Tự duyệt:** `allow_self_approval` / `self_approval_min_role` / `self_approval_scope` — manager trở lên được duyệt đơn của mình; hộp thư duyệt trả cờ `selfRequest` |
| `attendance_security` | Punch service khi check-in | Mạng nội bộ + geofence + **khuôn mặt (khớp; liveness luôn bật)** + số thiết bị |
| `payroll_period` | Job tổng hợp + màn hình bảng công | Kỳ công 01→cuối tháng · **công bố ngày 11** + hạn khiếu nại 2 ngày + khóa sau 3 ngày |
| `leave_type_defaults` | Form xin nghỉ phép (tầng 1) | Mặc định chung cho mọi loại nghỉ |
| `leave_request` | Form xin nghỉ phép (tầng 1, phần thời hạn) | Hạn gửi · đánh dấu gấp · giấy tờ · giới hạn ngày |
| `leave_accrual` | Job cộng phép hàng tháng | Cộng 1 ngày ngày 15 · cho phép nửa ngày · **phép thử việc 2 ngày cộng khi chính thức hoá** |
| `leave_seniority` | Job cộng phép đầu năm | +1 ngày mỗi 2 năm thâm niên, **đúng ngày tròn thâm niên** |
| `leave_position_bonus` | Job cộng phép đầu năm | +3 ngày cho chức danh Manager (tổng 15 ngày/năm) |
| `leave_carryover` | Job mốc 01/04 & 01/07 | Chuyển tồn · giữ 5 ngày · hết hạn = 0 |
| `notification` | Job `scan_and_notify` | Chống spam + giờ nhắc + số push/ngày |

**Nguồn quy định:** `wfh`, `leave_accrual`, `leave_seniority`, `leave_position_bonus`,
`leave_carryover` lấy trực tiếp từ **`doc/Rule chấm công.xlsx`** (sheet *"Rule về chấm công
(cho team)"* — quy định chính thức của công ty). Cấu hình ca/giờ làm nằm ở trang **Ca làm việc**;
thang điểm OKR nằm ở trang **Thiết lập OKR** — cả hai không còn trong rule catalog.

**Lưu ý về tầng kế thừa của nghỉ phép:** `leave_type_defaults` (tầng 1) → tham số của loại nghỉ (tầng 2) →
ghi đè của đơn (tầng 3). Ba rule `leave_*` ở trên đều cộng/trừ **số dư**; còn
`leave_type_defaults` + `leave_request` điều khiển **điều kiện tạo đơn**. Xem `docs/02-business-attendance-time-tracking.md` §2.3.

## 4. UI — Trang cấu hình quy định

### 4.1. Danh sách (màn hình chính)

```
┌─────────────────────────────────────────────────────────────────────────┐
│ Cấu hình quy định                                    [ Lịch sử thay đổi ] │
│                                                                         │
│ ĐƠN TỪ                                          Áp dụng cho            │
│ ┌─────────────────────────────────────────────────────────────────────┐ │
│ │ Đi muộn / về sớm                              Toàn công ty           │ │
│ │ 2 lần/tháng · tối đa 60 phút · nộp trong 3 ngày                   │ │
│ │ Hiệu lực từ 01/10/2026 · phiên bản 2              [ Cấu hình ]      │ │
│ ├─────────────────────────────────────────────────────────────────────┤ │
│ │ Bổ sung chấm công                            Toàn công ty           │ │
│ │ 5 lần/tháng · hạn 3 ngày làm việc · bắt buộc lý do                │ │
│ │ Hiệu lực từ 01/10/2026 · phiên bản 1              [ Cấu hình ]      │ │
│ ├─────────────────────────────────────────────────────────────────────┤ │
│ │ Nhóm có bước HR duyệt thêm                                         │ │
│ │ Đi muộn / bổ sung / WFH · nhóm: CA, Mobile · (nghỉ phép: không áp) │ │
│ │ ⚠ Đơn hôm nay đến hạn nộp                                        │ │
│ │                                                      [ Cấu hình ]      │ │
│ └─────────────────────────────────────────────────────────────────────┘ │
│                                                                         │
│ CHẤM CÔNG & BẢNG CÔNG                                                  │
│ ┌─────────────────────────────────────────────────────────────────────┐ │
│ │ Kiểm tra khi chấm công          Toàn công ty                       │ │
│ │ Mạng nội bộ + GPS + 2 thiết bị + không miễn phút trễ               │ │
│ └─────────────────────────────────────────────────────────────────────┘ │
│ ...                                                                     │
└─────────────────────────────────────────────────────────────────────────┘
```

**Tính năng của danh sách:**
- Nhóm theo `category`, mỗi rule hiển thị **giá trị hiện tại bằng ngôn ngữ tự nhiên** (không phải JSON).
- Mọi rule **đều áp dụng cho toàn công ty** → không có dòng "Áp dụng cho" khác nhau, cũng không có dòng con ghi đè theo phòng ban.
- **Không có 3 trạng thái "Đang áp dụng / Sắp áp dụng / Đã hết hiệu lực"** và cũng không có tab/toggle nào tương ứng. Màn hình chỉ hiện **nút "Lịch sử thay đổi"** — bấm vào để xem các phiên bản trước và rollback.

### 4.2. Panel cấu hình 1 rule

```
┌─────────────────────────────────────────────────────────────────────────┐
│ ← Đi muộn / về sớm                                                      │
│ Số lần được tạo đơn mỗi tháng, thời lượng tối đa mỗi lần và           │
│ thời điểm phải gửi.                                                      │
│                                                                         │
│ GIÁ TRỊ                                                                │
│ ┌─────────────────────────────────────────────────────────────────────┐ │
│ │ Số lần tối đa            [  2  ]  lần/tháng                         │ │
│ │ Thời lượng tối đa/lần    [ 60  ]  phút                              │ │
│ │ Hạn nộp sau ngày phát sinh [ 3 ] ngày                               │ │
│ └─────────────────────────────────────────────────────────────────────┘ │
│                                                                         │
│ HIỆU LỰC TỪ                                                            │
│ ┌─────────────────────────────────────────────────────────────────────┐ │
│ │ [ 12/11/2026 ]  ⓘ Kể từ ngày mai. Đơn đã tạo trước đó không       │ │
│ │                   bị ảnh hưởng.                                     │ │
│ └─────────────────────────────────────────────────────────────────────┘ │
│                                                                         │
│ LÝ DO THAY ĐỔI                                                         │
│ ┌─────────────────────────────────────────────────────────────────────┐ │
│ │ [ Tăng quota vì đội Mobile cần hỗ trợ gấp trong mùa cao điểm  ]    │ │
│ └─────────────────────────────────────────────────────────────────────┘ │
│                                                                         │
│ ┌─────────────────────────────────────────────────────────────────────┐ │
│ │ ⚠ 3 bảng công tháng 10/2026 đã khóa — sẽ không bị đụng tới.       │ │
│ └─────────────────────────────────────────────────────────────────────┘ │
│                                                                         │
│                                            [ Hủy ]  [ Lưu ]         │
└─────────────────────────────────────────────────────────────────────────┘
```

**Không có ô chọn phạm vi:** mọi quy định áp dụng cho **toàn công ty**, nên form không có dropdown "Áp dụng cho".

**Chi tiết form (render generic từ `fields`):**

| Kiểu field | Ô nhập trên UI | Ghi chú |
|---|---|---|
| Số nguyên / số thập phân | Ô nhập số | Có đơn vị hiển thị sau ô, chặn giá trị ngoài khoảng cho phép |
| Công tắc | Công tắc bật/tắt | Có mô tả rõ tác dụng |
| Giờ | Ô chọn giờ | |
| Ngày-trong-tháng | Ô chọn ngày | Hiển thị "01/04" dạng DD/MM |
| Lựa chọn | Danh sách 1 lựa chọn | |
| Lựa chọn nhiều | Danh sách nhiều lựa chọn | Lựa chọn động từ danh sách phòng ban / chức danh / loại nghỉ lấy từ hệ thống |
| Chữ | Ô nhập nhiều dòng | |

**Điều kiện hiển thị (`visible_when`):** field chỉ hiện khi field khác đúng giá trị (ví dụ "Ngày kết thúc" chỉ hiện khi chế độ = "Ngày cố định"). Form phải tự ẩn/hiện — không reload trang.

### 4.3. Xác nhận khi lưu

**Không có màn hình xem trước ảnh hưởng (dry-run).** Thay vào đó, khi HR bấm **"Lưu"**, hệ thống hiện
**hộp thoại xác nhận** gói lại đúng 3 thông tin:

| Nội dung xác nhận | Ví dụ |
|---|---|
| **Thay đổi gì** | Quy định: Đi muộn / về sớm — Số lần tối đa: **2 → 3 lần/tháng** |
| **Ngày hiệu lực** | Hiệu lực từ **12/11/2026** — kể từ ngày mai, đơn đã tạo trước đó không bị ảnh hưởng |
| **Ai bị ảnh hưởng** | **Toàn công ty** · 45 nhân viên sẽ nhận thông báo về quy định mới |

```
┌─────────────────────────────────────────────────────────────────────────┐
│ Xác nhận thay đổi quy định                                               │
│                                                                         │
│ Quy định:  Đi muộn / về sớm                                             │
│ Thay đổi:  Số lần tối đa  2 → 3 lần/tháng                              │
│ Hiệu lực từ: 12/11/2026                                                  │
│                                                                         │
│ Phạm vi áp dụng: Toàn công ty                                            │
│ 45 nhân viên sẽ nhận thông báo về quy định mới                           │
│                                                                         │
│ [ Áp dụng từ 12/11/2026 ]                          [ Hủy ]             │
└─────────────────────────────────────────────────────────────────────────┘
```

- Bấm **"Áp dụng từ …"** → phiên bản mới được tạo. Bấm **"Hủy"** → quay lại form, không có gì thay đổi.
- **Hoàn tác được:** mọi thay đổi đã lưu đều nằm trong **"Lịch sử thay đổi"** (xem §4.4) — từ đó HR có thể **rollback** về phiên bản cũ. Không cần màn hình xem trước riêng.

### 4.4. Lịch sử & rollback

```
┌─────────────────────────────────────────────────────────────────────────┐
│ Lịch sử: Đi muộn / về sớm — Toàn công ty                                │
│                                                                         │
│ v2  Đang áp dụng     2 lần/tháng · 60 phút    từ 12/11/2026             │
│     "Tăng quota vì đội Mobile cần hỗ trợ gấp"              [Rollback]   │
│                                                                         │
│ v1  Đã hết hiệu lực  2 lần/tháng · 45 phút    01/10/2026 → 11/11/2026  │
│     "HR điều chỉnh sau khảo sát"                        [Rollback]    │
│                                                                         │
│ v0  Đã hết hiệu lực  2 lần/tháng · 60 phút    01/08/2026 → 30/09/2026  │
└─────────────────────────────────────────────────────────────────────────┘
```

- Đây là **nút "Lịch sử thay đổi"** — cơ chế duy nhất để xem các phiên bản trước và hoàn tác.
- **Rollback** → mở dialog xin lý do → tạo phiên bản mới với giá trị của phiên bản cũ, hiệu lực từ ngày mai. **Không xóa lịch sử.**

---

## 5. Trang tra cứu cho nhân viên (C6) — cùng catalog

Đây là điểm hay nhất của thiết kế: **trang tra cứu không cần viết lại nội dung** — nó render `policy_template` với giá trị đang áp dụng.

```
┌─────────────────────────────────────────────────────────────────────────┐
│ Quy định nội bộ                        [Danh mục ▾] [Tìm kiếm...]    │
│                                                                         │
│ ĐI MUỘN / VỀ SỚM                                                        │
│ Bạn được tạo đơn đi muộn/về sớm 2 lần mỗi tháng, mỗi lần tối đa       │
│ 60 phút. Đơn phải gửi trong vòng 3 ngày kể từ ngày phát sinh.          │
│                                                                         │
│ Hiệu lực từ 01/10/2026 · Phiên bản 2                                    │
│ Liên quan: Đơn từ · Bảng công                                           │
│                                                                         │
│ BỔ SUNG CHẤM CÔNG                                                       │
│ Đơn bổ sung chấm công tối đa 5 lần mỗi tháng và phải được gửi trong    │
│ vòng 3 ngày làm việc kể từ ngày bạn quên chấm công.                     │
│                                                                         │
│ PHÉP TỒN                                                                │
│ Phép năm chưa dùng của bạn được chuyển sang năm sau. Bạn dùng được      │
│ toàn bộ phép tồn đến 01/04, sau đó chỉ còn 5 ngày, và từ 01/07 phép    │
│ tồn của năm trước bằng 0.                                               │
└─────────────────────────────────────────────────────────────────────────┘
```

**Điểm mạnh:** khi HR đổi quota, trang này **tự đổi theo** — không phải sửa lại tài liệu. Và nó cũng là nguồn cho command palette (Ctrl+K).

---

## 6. API

| Method | Đường dẫn | Ý nghĩa |
|---|---|---|
| GET | `/api/rules/catalog` | Danh sách quy định theo nhóm nghiệp vụ, kèm giá trị đang áp dụng và cờ "có phiên bản tương lai". Danh sách lựa chọn động đã được điền sẵn để giao diện không cần gọi thêm. |
| GET | `/api/rules?rule_key=` | Phiên bản đang áp dụng và tất cả phiên bản (nếu yêu cầu kèm lịch sử). |
| POST | `/api/rules` | Tạo phiên bản mới — kiểm tra theo catalog (kiểu, khoảng giá trị, trường bắt buộc) rồi trả về tóm tắt để giao diện hiện hộp thoại xác nhận khi lưu. |
| GET | `/api/rules/{rule_key}/history` | Lịch sử các phiên bản của một quy định. |
| POST | `/api/rules/{rule_key}/rollback` | Tạo phiên bản mới với giá trị của phiên bản được chọn. |
| GET | `/api/policies` | Trang tra cứu: render câu thông báo với giá trị đang áp dụng (mọi quy định đều áp dụng cho toàn công ty). |

**Kiểm tra giá trị server-side theo catalog** (không tin giao diện):

| Trường hợp | Thông báo cho HR |
|---|---|
| Thiếu trường bắt buộc | "Thiếu trường: {nhãn hiển thị}" |
| Giá trị không phải số | "{nhãn hiển thị} phải là số" |
| Giá trị nhỏ hơn khoảng cho phép | "{nhãn hiển thị} không được nhỏ hơn {giá trị tối thiểu}" |
| Giá trị lớn hơn khoảng cho phép | "{nhãn hiển thị} không được lớn hơn {giá trị tối đa}" |
| Giá trị không thuộc danh sách lựa chọn | "{nhãn hiển thị} phải là danh sách" hợp lệ |

---

## 7. Ảnh hưởng tới lộ trình

| Việc | Khi nào | Ghi chú |
|---|---|---|
| **Định nghĩa catalog** (13 rule) | **D3**, kèm D4 | Làm sớm — từ D3 mọi rule đọc từ catalog, **không** hard-code trong service |
| Lưu trữ + versioning + rollback (BE) | D4 | Cùng lúc với quota engine |
| Hộp thoại xác nhận khi lưu (BE) | D6 | Cùng lúc C6 |
| **UI cấu hình** (FE) — form generic | **D10** | Đây là khối FE lớn nhất, cần chỗ trống |
| Trang tra cứu (C6) — render catalog | D10 | Dùng chung renderer → gần như miễn phí |

**Lưu ý rủi ro:** UI cấu hình là khối lớn. Nếu trượt:
- **Cắt `rollback`** (giữ lịch sử chỉ để xem, không cho rollback) — vẫn giữ được 90% giá trị.
- **Cắt multi-select động** → dùng select 1 giá trị cố định.
- **Không cắt:** form cơ bản, versioning, hộp thoại xác nhận khi lưu, trang tra cứu.

---

## 8. Acceptance criteria

- [ ] HR mở màn hình Cấu hình → thấy **tất cả 14 quy định** với giá trị hiện tại bằng ngôn ngữ tự nhiên
- [ ] Sửa 1 quy định → form đúng kiểu field theo catalog (số có đơn vị, boolean có switch, select có option)
- [ ] Field ẩn/hiện động theo `visible_when` không reload trang
- [ ] Mọi quy định **chỉ áp dụng cho toàn công ty** — không có ô chọn phạm vi trong form, không có ghi đè theo phòng ban / chức danh / ca
- [ ] Màn hình cấu hình **không hiện** 3 trạng thái "Đang áp dụng / Sắp áp dụng / Đã hết hiệu lực" — chỉ có nút **"Lịch sử thay đổi"**
- [ ] Bấm "Lưu" → hiện hộp thoại xác nhận gồm **thay đổi gì · ngày hiệu lực · ai bị ảnh hưởng**; bấm "Hủy" thì không có gì thay đổi
- [ ] Lưu có `note` bắt buộc → ghi vào audit log
- [ ] Mở "Lịch sử thay đổi" → thấy đủ các phiên bản với lý do + người sửa
- [ ] Rollback 1 phiên bản → tạo phiên bản mới với giá trị cũ, lịch sử không bị mất
- [ ] **Trang tra cứu hiển thị đúng giá trị đang áp dụng** — đổi rule xong, trang tra cứu đổi theo ngay
- [ ] Nhân viên không có quyền sửa → nút "Cấu hình" không hiện, API trả 403
- [ ] Giá trị mặc định của catalog khớp **đúng** cột "Quyết định của HR" ở Mục 7
- [ ] Service đọc rule **luôn** qua `resolve_rule()` — không còn chỗ nào hard-code quota

---

## 9. Chống dùng chung tài khoản — thiết kế chi tiết

> **Bối cảnh:** nhân viên A và B dùng chung tài khoản để chấm công hộ cho nhau.
> Đây là lỗ hổng thật — và **device registration đơn thuần không chặn được**, vì khi đó cả máy của A lẫn máy của B đều là thiết bị "đã đăng ký" hợp lệ.

### 9.1 Thẳng thắn về giới hạn

**Không có hệ thống chấm công nào chặn được gian lận cố ý tinh vi.** Ví dụ: A đứng cạnh B, B cầm điện thoại A và check-in hộ. GPS không phân biệt được người cầm máy. Ngay cả nhận diện khuôn mặt cũng chỉ chuyển bài toán sang mức độ khác, không xoá được.

**Điều hệ thống làm được — và đây là mục tiêu thật:**

> Biến gian lận từ *không tốn công gì, không ai biết* → thành *tốn công, và mọi thao tác đều để lại dấu vết cho HR*.

Cộng với quyết định đã có của HR: **đi muộn không có đơn → trừ công theo đúng phút thực tế** → gian lận không mang lại lợi ích tài chính.

### 9.2 Chặn ở gốc (làm cho share account không đáng)

| Cơ chế | Chặn được gì | Mức hiệu quả |
|---|---|---|
| **Đổi mật khẩu bắt buộc + cảnh báo đăng nhập lạ** | Mật khẩu tạm chỉ dùng 1 lần → không có mật khẩu dùng chung lâu dài; mỗi lần đăng nhập từ thiết bị mới đều gửi cảnh báo cho người dùng và quản lý | ⭐⭐⭐⭐ Mạnh — cộng với khuôn mặt + thiết bị đã đăng ký |
| **`max_checkin_per_day = 1`** | Chặn vector **"chia ca"**: 2 người share 1 account → chỉ 1 người được công 1 ngày | ⭐⭐⭐⭐ Chặn trực tiếp lỗ hổng |
| **`max_devices = 2`** | Mỗi tài khoản chỉ có 2 máy được đăng ký; muốn dùng máy thứ 3 phải xin HR duyệt → có dấu vết | ⭐⭐⭐⭐ |
| **Unique `(user_id, work_date)`** | Chặn 2 entry cùng ngày 1 account | ⭐⭐⭐⭐ Chặn ở tầng DB |
| **`device_confirm_required`** | Thêm thiết bị mới → chờ HR duyệt, không tự đăng ký được | ⭐⭐⭐ |
| **Quota tính theo người** | 2 người share → dùng chung quota → bị giới hạn nhiều hơn mức công bằng | ⭐⭐⭐ Kinh tế: làm gian lận không còn đáng |
| **Bắt buộc 2FA** | Chặn khi mật khẩu bị lộ | ⭐⭐⭐ |

**Điểm mấu chốt:** `max_checkin_per_day = 1` + `max_devices = 2` + quota theo người → **2 người share 1 tài khoản thì mỗi người chỉ công được nửa ngày**. Việc chia ca trở nên vô nghĩa về mặt kinh tế. Đây là rào chắn đáng giá nhất và gần như miễn phí.

### 9.3 Minh bạch (rẻ nhất, hiệu quả bất ngờ)

**Hiển thị công khai danh sách thiết bị đang hoạt động**, cho cả người dùng lẫn HR:

```
Thiết bị đã đăng ký
┌────────────────────────────────────────────────────────┐
│ iPhone 15 · A1203          Đăng ký 01/08/2026         │
│ Đăng nhập gần nhất: 12/11/2026 09:41 · Hà Nội        │
│ ● Đang hoạt động                                        │
└────────────────────────────────────────────────────────┘
┌────────────────────────────────────────────────────────┐
│ Galaxy S23 · R5CT2          Đăng ký 28/10/2026         │
│ Đăng nhập gần nhất: 30/10/2026 08:52 · Hà Nội        │
│ ● Đang hoạt động                                        │
└────────────────────────────────────────────────────────┘
```

Khi A đăng nhập từ máy B → **cả hai đều thấy** "Thiết bị của Minh Hà đang hoạt động" (nếu 2 máy cùng lúc) hoặc thấy ngay thiết bị mới xuất hiện. Người biết là bị theo dõi thì ít gian lận hơn. Chi phí gần như 0.

**Kèm cảnh báo tức thì:**

```
🔔 Cảnh báo: Đăng nhập từ thiết bị mới
Bạn vừa đăng nhập từ "iPhone 13 · F2LQ7" — thiết bị này chưa từng
được đăng ký trước đây. Nếu không phải bạn, hãy đổi mật khẩu ngay
và báo cho HR.

[Không phải tôi]  [Đây là tôi — đăng ký thiết bị này]
```

### 9.4 Thứ **không** làm trong 13 ngày

| Ý tưởng | Vì sao không làm |
|---|---|
| Nhận diện khuôn mặt khi chấm công | Cần camera + model + hạ tầng; độ chính xác ngoài văn phòng thấp; xử lý ảnh cá nhân là rủi ro pháp lý |
| Đối chiếu sinh trắc học | Ngoài phạm vi hackathon |
| Ghi hình khi chấm công | Vấn đề quyền riêng tư lớn |
| Phân tích hành vi bằng mô hình dự đoán gian lận | Các lớp chặn ở gốc đã đủ; mô hình dự đoán thêm chi phí + độ không chắc chắn, không bắt được case tinh vi hơn |

### 9.5 Trả lời khi judge hỏi "2 người share tài khoản thì sao?"

> *"Câu hỏi rất đúng chỗ, và em cũng đã cân nhắc khi thiết kế. Nói thật: **không có hệ thống nào chặn được** trường hợp A đứng cạnh B rồi B cầm điện thoại A check-in hộ — GPS không phân biệt được người cầm máy.*
>
> *Nhưng em thiết kế để làm cho việc đó **không đáng làm**:*
>
> *Một — tài khoản chỉ được **check-in 1 lần/ngày** và **2 thiết bị**. Nên 2 người share 1 tài khoản thì mỗi người chỉ công được nửa ngày — chia ca không còn lợi nhuận.*
>
> *Hai — đăng nhập bằng **tài khoản nội bộ do HR cấp**: mật khẩu tạm chỉ dùng 1 lần, bắt buộc đổi khi đăng nhập đầu, kèm cảnh báo đăng nhập lạ. Không có mật khẩu dùng chung lâu dài.*
>
> *Ba — **quota tính theo người** chứ không theo thiết bị.*
>
> *Bốn — **quản lý thiết bị**: muốn dùng máy thứ 3 thì phải gửi yêu cầu kèm lý do để HR duyệt, và máy được cấp có thể đặt hạn → mọi lần thêm máy đều có dấu vết.*
>
> *Năm — **minh bạch**: ai cũng thấy danh sách thiết bị đang hoạt động. Khi có người đăng nhập từ máy mới, cả hai đều nhận cảnh báo ngay.*
>
> *Và cuối cùng, theo đúng quyết định của HR: **đi muộn không có đơn thì trừ công theo đúng phút thực tế** — nên gian lận về mặt tài chính cũng không có lợi."*

### 9.6 Acceptance criteria

- [ ] Check-in lần 2 trong ngày → bị chặn, hiện "đã chấm công vào lúc …"
- [ ] 2 entry cùng `(user_id, work_date)` không tồn tại (unique constraint)
- [ ] Đăng ký máy thứ 3 khi `max_devices = 2` → tạo 1 yêu cầu chờ HR duyệt kèm lý do, không chấm công được ngay
- [ ] Đăng nhập từ thiết bị mới → cả người dùng lẫn quản lý đều nhận cảnh báo
- [ ] Trang "Thiết bị đăng ký" hiển thị thiết bị + thời điểm đăng nhập gần nhất, ai cũng xem được
- [ ] Máy thêm được duyệt có hạn → hệ thống tự thu hồi khi hết hạn, và ghi vào nhật ký thay đổi
