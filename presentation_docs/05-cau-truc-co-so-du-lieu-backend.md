# 05. Tài Liệu Cấu Trúc Cơ Sở Dữ Liệu Tầng BackEnd — ACT-HKT 2026

> **Nguồn đối chiếu:** Trích xuất trực tiếp từ schema PostgreSQL thực tế sau khi chạy đủ **92 Flyway Migrations (`V1` → `V92`)** trên nhánh `main` và ánh xạ **1:1** với toàn bộ **39 JPA `@Entity`** của `core-service`.
> **Hệ quản trị:** **PostgreSQL 16** (cài sẵn extension `plpgsql`, `uuid-ossp`, **`vector` / `pgvector` 0.8.7**) · Quản lý phiên bản schema bằng **Flyway** · Truy cập tầng ứng dụng qua **Spring Data JPA / Hibernate** (Core Service) và **psycopg / pgvector** (AI Face Service chỉ ghi bảng `face_profiles`).

---

## 1. Tổng Quan Quy Mô & Nguyên Tắc Thiết Kế DB

| Chỉ số kiến trúc DB | Giá trị thực tế | Ghi chú kỹ thuật |
|---|---|---|
| **Tổng số bảng nghiệp vụ** | **39 bảng** *(+ `flyway_schema_history`)* | Ánh xạ **1:1** với 39 lớp `@Entity` (cùng lớp cha trừu tượng `BaseEntity`) |
| **Tổng số cột** | **498 cột** | Đầy đủ kiểu dữ liệu chuẩn SQL, `UUID`, `JSONB`, `BYTEA`, `vector(512)` |
| **Khóa ngoại (Foreign Keys)** | **55 ràng buộc FK** | Bảo toàn toàn vẹn tham chiếu giữa Tổ chức, Chấm công, Đơn từ, Phép, Bảng công, OKR & Thông báo |
| **Chỉ mục (Indexes)** | **94 chỉ mục** | Gồm PK, Unique, Composite B-Tree và **5 Partial Index** đặc thù hiệu năng & nghiệp vụ |
| **Flyway Migrations** | **92 file SQL (`V1` → `V92`)** | Nằm tại `hkt/backend/core-service/src/main/resources/db/migration/` |
| **Extensions PostgreSQL** | `plpgsql` · `uuid-ossp` · `vector (0.8.7)` | Dùng `uuid_generate_v4()` sinh khóa chính và `pgvector` so khớp 1:N khuôn mặt |

### 6 Đặc Điểm Kiến Trúc Cơ Sở Dữ Liệu Nổi Bật

1. **Khóa chính UUID toàn cục:** Mọi bảng kế thừa `BaseEntity` đều sử dụng khóa chính `UUID` (`id`) kèm dấu thời gian chuẩn `created_at` / `updated_at`, tránh đoán ID tuần tự qua API.
2. **Lưu vector sinh trắc học chuẩn `pgvector` — không lưu ảnh thô dài hạn:** Cột `face_profiles.embedding` dùng kiểu `vector(512)` (AI Face Service trích vector SFace 128D và pad lên 512 khi ghi). Ảnh chụp đăng ký chỉ tồn tại tạm trong `face_enrollment_requests` lúc `status = 'pending'` và bị set `NULL` ngay khi HR duyệt 4 mắt hoặc từ chối.
3. **Sổ cái & Kiểm toán bất biến (Append-Only):** Các bảng `leave_ledger`, `audit_logs`, `timesheet_audit_logs`, `okr_audit_logs` chỉ cho phép ghi nối tiếp — đảm bảo truy vết đầy đủ trước/sau mọi thao tác công, phép, quy định và OKR.
4. **Bảo vệ ràng buộc nghiệp vụ cứng ngay tại tầng DB bằng Partial Unique Index:**
   - `users_email_unique_active`: Chỉ ép duy nhất `lower(email)` với nhân sự chưa nghỉ việc (`status IS DISTINCT FROM 'INACTIVE'`), cho phép tái sử dụng email nếu nhân viên cũ đã nghỉ.
   - `uq_face_enroll_req_pending`: Mỗi nhân viên chỉ có tối đa **1** yêu cầu đăng ký khuôn mặt đang chờ duyệt (`WHERE status = 'pending'`).
   - `uq_okr_cycles_one_active`: Đảm bảo toàn công ty tại mọi thời điểm chỉ có tối đa **1** chu kỳ OKR đang kích hoạt (`WHERE status = 'active'`).
   - `idx_notifications_user_unread` (`WHERE is_read = false`) & `idx_notif_deliveries_deferred` (`WHERE consumed_at IS NULL`): Tối ưu truy vấn chuông thông báo chưa đọc và gom email bản tin sáng 08:00 Digest.
5. **Kết hợp cấu trúc quan hệ chặt + `JSONB` bán cấu trúc linh hoạt:** Dùng `JSONB` cho các phần cần mở rộng không phải sửa schema liên tục như `requests.payload`, `requests.applied_parameters`, `leave_types.config`, `okr_cycles.phases`, `okr_cycles.company_objectives`, `okr_reviews.self_assessment` / `manager_assessment`, `notification_preferences.events`.
6. **Lưu tệp minh chứng trực tiếp trong DB (`BYTEA`):** Các bảng `request_attachments`, `dispute_attachments`, `okr_checkin_attachments` lưu tệp minh chứng dạng nhị phân `BYTEA` cùng `mime_type`/`size_bytes`, giúp triển khai gọn nhẹ bằng 1 PostgreSQL mà không cần cấu hình thêm Object Storage (S3/MinIO).

---

## 2. Sơ Đồ Quan Hệ Thực Thể (ERD) Theo 3 Miền Nghiệp Vụ

### 2.1. ERD Miền Tổ chức, Xác thực, Thiết bị & AI Khuôn mặt

```mermaid
erDiagram
    teams ||--o{ teams : parent_id
    teams ||--o{ users : team_id
    users ||--o{ teams : leader_id
    users ||--o{ users : manager_id
    users ||--o{ refresh_tokens : user_id
    users ||--o{ passkey_credentials : user_id
    users ||--o{ devices : user_id
    users ||--o| face_profiles : user_id
    users ||--o{ face_enrollment_requests : user_id
```

### 2.2. ERD Module 1 — Chấm công, Đơn từ, Sổ phép & Bảng công

```mermaid
erDiagram
    users ||--o{ attendance_logs : user_id
    shifts ||--o{ attendance_logs : shift_id
    devices ||--o{ attendance_logs : device_id
    users ||--o{ requests : user_id
    requests ||--o{ request_attachments : request_id
    users ||--o{ leave_ledger : user_id
    requests ||--o{ leave_ledger : request_id
    users ||--o{ leave_balance_snapshot : user_id
    users ||--o{ timesheets : user_id
    timesheets ||--o{ timesheet_cells : timesheet_id
    timesheet_cells ||--o{ timesheet_audit_logs : cell_id
    users ||--o{ timesheet_disputes : user_id
    timesheet_disputes ||--o{ dispute_attachments : dispute_id
```

### 2.3. ERD Module 2 (OKR) & Nền tảng Dùng chung

```mermaid
erDiagram
    okr_cycles ||--o{ okr_reviews : cycle_id
    users ||--o{ okr_reviews : user_id
    okr_reviews ||--o{ okr_items : review_id
    okr_reviews ||--o| okr_midyear_reviews : review_id
    okr_reviews ||--o{ okr_audit_logs : review_id
    okr_items ||--o{ okr_checkins : item_id
    okr_checkins ||--o{ okr_checkin_attachments : checkin_id
    rules ||--o{ rule_versions : rule_id
    users ||--o{ notifications : user_id
    users ||--o| notification_preferences : user_id
    users ||--o{ notification_deliveries : user_id
    notifications ||--o{ notification_deliveries : notification_id
    users ||--o{ push_subscriptions : user_id
    users ||--o{ todo_completions : user_id
    users ||--o{ todo_custom_tasks : user_id
    users ||--o{ audit_logs : actor_id
```

---

## 3. Danh Mục Tổng Hợp 39 Bảng Theo 7 Nhóm Nghiệp Vụ

| STT | Nhóm nghiệp vụ | Bảng PostgreSQL | JPA `@Entity` | Số cột | Số FK | Vai trò tóm tắt |
|---|---|---|---|---|---|---|
| 01 | Tổ chức, Nhân sự, Xác thực & Bảo mật | [`users`](#bảng-users) | `User` | 24 | 3 | Hồ sơ nhân sự, tài khoản đăng nhập, vai trò chức danh (`role`), phân cấp quản lý (`manager_id`), nhóm (`team_id`), loại hợp đồng (`employment_type`), giao diện (`theme`) và trạng thái sinh trắc học. |
| 02 | Tổ chức, Nhân sự, Xác thực & Bảo mật | [`teams`](#bảng-teams) | `Team` | 7 | 2 | Cây cơ cấu tổ chức 21 phòng/nhóm lồng nhau (`parent_id`) và trưởng nhóm phụ trách (`leader_id`) — nguồn gốc của trục phân quyền `managerScope`. |
| 03 | Tổ chức, Nhân sự, Xác thực & Bảo mật | [`refresh_tokens`](#bảng-refresh-tokens) | `RefreshToken` | 12 | 1 | Quản lý JWT Refresh Token theo cơ chế Token Rotation (`jti`, `token_hash`, `revoked_at`, `revoked_reason`) cho phép thu hồi phiên tức thì. |
| 04 | Tổ chức, Nhân sự, Xác thực & Bảo mật | [`login_attempts`](#bảng-login-attempts) | `LoginAttempt` | 9 | 0 | Chống tấn công Brute-force đăng nhập: đếm số lần sai mật khẩu theo `identifier` và khóa tạm thời tới `locked_until`. |
| 05 | Tổ chức, Nhân sự, Xác thực & Bảo mật | [`passkey_credentials`](#bảng-passkey-credentials) | `PasskeyCredential` | 15 | 1 | Lưu khóa công khai WebAuthn/FIDO2 (`public_key_cose`, `sign_count`) cho đăng nhập không mật khẩu bằng Face ID / Touch ID / Windows Hello. |
| 06 | Tổ chức, Nhân sự, Xác thực & Bảo mật | [`webauthn_challenges`](#bảng-webauthn-challenges) | `WebAuthnChallenge` | 9 | 0 | Lưu nonce thử thách (challenge) dùng 1 lần có thời hạn (`expires_at`, `used`) phục vụ nghi thức đăng ký/xác thực WebAuthn & khóa thiết bị. |
| 07 | Sinh trắc học Khuôn mặt AI & Thiết bị Chấm công | [`face_profiles`](#bảng-face-profiles) | `FaceProfile` | 13 | 3 | Hồ sơ vector sinh trắc học khuôn mặt chuẩn `pgvector` (`vector(512)`, SFace 128D pad lên 512). |
| 08 | Sinh trắc học Khuôn mặt AI & Thiết bị Chấm công | [`face_enrollment_requests`](#bảng-face-enrollment-requests) | `FaceEnrollmentRequest` | 15 | 2 | Yêu cầu đăng ký khuôn mặt chờ HR duyệt 4 mắt (`status = 'pending'`). |
| 09 | Sinh trắc học Khuôn mặt AI & Thiết bị Chấm công | [`devices`](#bảng-devices) | `DeviceRegistration` | 15 | 2 | Danh sách thiết bị chấm công đã đăng ký của nhân viên (tối đa 2 máy auto-approve, máy thứ 3 cần HR duyệt), gắn `device_fingerprint` (`deviceKey`), thông tin trình duyệt/OS và khóa WebAuthn. |
| 10 | Module 1 (Chấm công) — Log Chấm công, Ca làm việc & Ngày lễ | [`attendance_logs`](#bảng-attendance-logs) | `AttendanceLog` | 22 | 3 | Nhật ký chấm công vào/ra (`CHECK_IN` / `CHECK_OUT`) ghi trực tiếp từ 5 lớp xác thực (IP thật, GPS, độ chính xác, ca, điểm khớp khuôn mặt, ảnh/trạng thái minh chứng, cờ WFH). |
| 11 | Module 1 (Chấm công) — Log Chấm công, Ca làm việc & Ngày lễ | [`shifts`](#bảng-shifts) | `Shift` | 27 | 0 | Định nghĩa ca làm việc chuẩn và ca ngoại lệ (giờ vào/ra, giờ nghỉ trưa, khung linh hoạt, độ ưu tiên `priority`, phạm vi áp dụng `target_team_ids`/`target_user_ids` và danh sách loại trừ). |
| 12 | Module 1 (Chấm công) — Log Chấm công, Ca làm việc & Ngày lễ | [`holidays`](#bảng-holidays) | `Holiday` | 9 | 0 | Lịch ngày nghỉ lễ/Tết (hỗ trợ khoảng `holiday_date` → `end_date`), là căn cứ tính bảng công và kích hoạt tự động hoàn phép khi HR cập nhật lễ. |
| 13 | Module 1 (Chấm công) — Đơn từ & Sổ cái Nghỉ phép | [`requests`](#bảng-requests) | `RequestEntity` | 17 | 2 | Đơn từ hợp nhất cho 4 loại đơn (`LEAVE`, `WFH`, `LATE_EARLY`, `SUPPLEMENT`), lưu dữ liệu động trong `payload` (JSONB), ảnh chụp tham số rule tại thời điểm nộp (`applied_parameters`) và chuỗi phê duyệt. |
| 14 | Module 1 (Chấm công) — Đơn từ & Sổ cái Nghỉ phép | [`request_attachments`](#bảng-request-attachments) | `RequestAttachment` | 8 | 2 | Tệp minh chứng đính kèm đơn từ (giấy khám bệnh, giấy kết hôn...) lưu trực tiếp nhị phân `BYTEA` gắn với `requests`. |
| 15 | Module 1 (Chấm công) — Đơn từ & Sổ cái Nghỉ phép | [`leave_types`](#bảng-leave-types) | `LeaveType` | 14 | 0 | Danh mục 10 loại nghỉ phép hệ thống (`is_system = true`) và các loại do HR tự thêm: ký hiệu bảng công (`symbol`), tỷ lệ hưởng lương (`paid_ratio`), tham số cấu hình (`config` JSONB). |
| 16 | Module 1 (Chấm công) — Đơn từ & Sổ cái Nghỉ phép | [`leave_ledger`](#bảng-leave-ledger) | `LeaveLedgerEntry` | 13 | 2 | Sổ cái phép kế toán Append-Only ghi từng giao dịch cộng/trừ/hoàn phép (`delta`, `entry_type`, `year`, `effective_date`, `request_id`). |
| 17 | Module 1 (Chấm công) — Đơn từ & Sổ cái Nghỉ phép | [`leave_balance_snapshot`](#bảng-leave-balance-snapshot) | `LeaveBalanceSnapshot` | 12 | 2 | Bảng chốt số dư phép theo năm (`user_id`, `year`) giúp tăng tốc tra cứu bảng phép toàn công ty và lưu vết phép tồn chuyển sang năm sau. |
| 18 | Module 1 (Chấm công) — Bảng công & Khiếu nại Công | [`timesheets`](#bảng-timesheets) | `Timesheet` | 10 | 1 | Bản ghi bảng công theo từng nhân viên & kỳ tháng/năm (`period_month`, `period_year`), quản lý trạng thái mở/khóa (`status`, `locked_at`, `locked_by`). |
| 19 | Module 1 (Chấm công) — Bảng công & Khiếu nại Công | [`timesheet_cells`](#bảng-timesheet-cells) | `TimesheetCell` | 8 | 1 | Từng ô công theo ngày (`timesheet_id`, `work_date`): ký hiệu công chuẩn (`1.00`, `P`, `W`, `L`...), cờ chỉnh sửa tay bởi HR (`is_manual_override`) và lý do sửa. |
| 20 | Module 1 (Chấm công) — Bảng công & Khiếu nại Công | [`timesheet_audit_logs`](#bảng-timesheet-audit-logs) | `TimesheetCellAudit` | 8 | 2 | Nhật ký kiểm toán riêng cho từng lần chỉnh sửa ô bảng công (`old_symbol` → `new_symbol`, `reason`, `changed_by`). |
| 21 | Module 1 (Chấm công) — Bảng công & Khiếu nại Công | [`timesheet_disputes`](#bảng-timesheet-disputes) | `TimesheetDispute` | 15 | 2 | Khiếu nại sai lệch bảng công của nhân viên trong cửa sổ 2 ngày sau chốt kỳ (`work_date`, loại yêu cầu, giờ vào/ra đề nghị, trạng thái xử lý của HR). |
| 22 | Module 1 (Chấm công) — Bảng công & Khiếu nại Công | [`dispute_attachments`](#bảng-dispute-attachments) | `DisputeAttachment` | 8 | 2 | Tệp ảnh/tài liệu bằng chứng đính kèm khiếu nại bảng công lưu dạng `BYTEA`. |
| 23 | Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit | [`okr_cycles`](#bảng-okr-cycles) | `OKRCycle` | 17 | 1 | Quản trị chu kỳ OKR theo năm (chỉ duy nhất 1 chu kỳ `active` tại 1 thời điểm nhờ partial unique index), chứa cấu trúc 3 giai đoạn (`phases` JSONB) và Mục tiêu chiến lược công ty 20% (`company_objectives` JSONB). |
| 24 | Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit | [`okr_reviews`](#bảng-okr-reviews) | `OKRReview` | 48 | 3 | Phiếu đánh giá OKR trung tâm của mỗi nhân viên theo chu kỳ (`user_id`, `cycle_id`): Form 4 Box (Self Proposal, Business, People, Improvement Area), tự chấm & quản lý chấm (thang 1–5 nguyên), điểm TB, ghi chú HR, trạng thái duyệt & khóa. |
| 25 | Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit | [`okr_items`](#bảng-okr-items) | `OKRItem` | 12 | 1 | Danh sách từng mục tiêu con thuộc 2 nhóm `BUSINESS` / `PEOPLE` trong phiếu `okr_reviews` (tiêu đề, mô tả, % tiến độ, nguồn sao chép từ mục tiêu Quản lý, trạng thái điều chỉnh giữa năm). |
| 26 | Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit | [`okr_checkins`](#bảng-okr-checkins) | `OKRCheckIn` | 12 | 3 | Lịch sử các lần Check-in cập nhật tiến độ định kỳ cho từng `okr_items` (mức độ tự tin, tiến độ kỳ trước → mới, kết quả đạt được, vướng mắc). |
| 27 | Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit | [`okr_checkin_attachments`](#bảng-okr-checkin-attachments) | `OKRCheckInAttachment` | 8 | 0 | Minh chứng đính kèm cho mỗi lần Check-in OKR (ảnh, PDF, Excel) lưu `BYTEA`. |
| 28 | Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit | [`okr_midyear_reviews`](#bảng-okr-midyear-reviews) | `OKRMidYearReview` | 9 | 2 | Biên bản trao đổi Coaching 1-on-1 giữa năm gắn 1:1 với `okr_reviews` (tóm tắt phản hồi, kế hoạch hành động, quyết định điều chỉnh mục tiêu). |
| 29 | Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit | [`okr_audit_logs`](#bảng-okr-audit-logs) | `OKRAuditLog` | 12 | 2 | Nhật ký lưu vết bất biến mọi chuyển trạng thái, phê duyệt, mở khóa, điều chỉnh giữa năm và chấm điểm OKR. |
| 30 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`rules`](#bảng-rules) | `Rule` | 9 | 0 | Bộ quy tắc vận hành động (Rule Engine): lưu 13 quy định chuẩn đang có hiệu lực (`rule_key`, `category`, `current_value` JSON, `effective_from`). |
| 31 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`rule_versions`](#bảng-rule-versions) | `RuleVersion` | 9 | 2 | Lịch sử toàn bộ phiên bản thay đổi của từng quy định (`version_number`, `value_json`, `reason`, `effective_from`) phục vụ kiểm toán và Rollback 1 chạm. |
| 32 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`system_configs`](#bảng-system-configs) | `SystemConfig` | 7 | 0 | Cấu hình kỹ thuật cấp hệ thống động lưu DB (ví dụ cấu hình Gmail SMTP doanh nghiệp, bật/tắt thông báo email, thiết lập chung) để HR/Admin chỉnh trực tiếp không cần restart server. |
| 33 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`notifications`](#bảng-notifications) | `Notification` | 10 | 1 | Hộp thư thông báo In-App cho người dùng (39 loại sự kiện), có partial index `idx_notifications_user_unread` tối ưu truy vấn badge chưa đọc và `action_url` điều hướng thẳng màn hình xử lý. |
| 34 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`notification_preferences`](#bảng-notification-preferences) | `NotificationPreference` | 10 | 1 | Tùy chỉnh cá nhân hóa thông báo từng người dùng: bật/tắt theo kênh (Web/Email/Push), khung giờ yên lặng (`21:00–07:00`), hạn mức Push/ngày và cấu hình từng sự kiện (`events` JSONB). |
| 35 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`notification_deliveries`](#bảng-notification-deliveries) | `NotificationDelivery` | 11 | 2 | Nhật ký chuyển phát & hàng đợi gom bản tin sáng (Digest 08:00): theo dõi trạng thái gửi từng kênh, chống gửi trùng và đánh dấu `consumed_at` khi đã gom vào email Digest. |
| 36 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`push_subscriptions`](#bảng-push-subscriptions) | `PushSubscription` | 8 | 1 | Lưu VAPID Web Push subscription (`endpoint`, `p256dh`, `auth`) theo từng trình duyệt/thiết bị để đẩy thông báo OS ngay cả khi đóng tab. |
| 37 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`todo_completions`](#bảng-todo-completions) | `TodoCompletion` | 3 | 1 | Ghi nhận trạng thái đánh dấu 'Xong' của người dùng trên các đầu việc hệ thống sinh tự động tại màn hình *Cần làm (Todo Inbox)*. |
| 38 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`todo_custom_tasks`](#bảng-todo-custom-tasks) | `TodoCustomTask` | 10 | 1 | Đầu việc cá nhân do người dùng tự tạo thêm trên màn hình *Cần làm* (tiêu đề, hạn chót, mức ưu tiên, trạng thái hoàn thành). |
| 39 | Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán | [`audit_logs`](#bảng-audit-logs) | `AuditLog` | 13 | 1 | Nhật ký kiểm toán tổng thể toàn hệ thống dạng **Append-Only** (chặn mọi thao tác sửa/xóa HTTP 405), ghi nhận `actor_id`, `action`, `entity_type`, `entity_id`, `before_data`, `after_data`, `ip_address`. |

---

## 4. Chi Tiết Toàn Bộ 39 Bảng & 498 Cột

### 4.1. Nhóm 1 · Tổ chức, Nhân sự, Xác thực & Bảo mật

*Quản lý nhân sự, cây tổ chức 21 nhóm, phân quyền 2 trục, phiên JWT và Passkey WebAuthn.*

#### Bảng `users`

- **JPA Entity:** [`User`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/auth/entity/User.java)
- **Mô tả:** Hồ sơ nhân sự, tài khoản đăng nhập, vai trò chức danh (`role`), phân cấp quản lý (`manager_id`), nhóm (`team_id`), loại hợp đồng (`employment_type`), giao diện (`theme`) và trạng thái sinh trắc học.
- **Quy mô:** `24` cột · `3` khóa ngoại · `4` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `employee_code` | `character varying(30)` | Có | — | UNIQUE |
| 3 | `full_name` | `character varying(150)` | Có | — | — |
| 4 | `email` | `character varying(150)` | Có | — | — |
| 5 | `password_hash` | `character varying(255)` | Có | — | — |
| 6 | `role` | `character varying(30)` | Có | `'EMPLOYEE'::character varying` | — |
| 7 | `team_id` | `uuid` | Không | — | FK → `teams.id` |
| 8 | `manager_id` | `uuid` | Không | — | FK → `users.id` |
| 9 | `shift_id` | `uuid` | Không | — | FK → `shifts.id` |
| 10 | `joined_date` | `date` | Có | — | — |
| 11 | `status` | `character varying(30)` | Không | `'ACTIVE'::character varying` | — |
| 12 | `must_change_password` | `boolean` | Không | `false` | — |
| 13 | `face_enrolled` | `boolean` | Không | `false` | — |
| 14 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 15 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 16 | `activated_at` | `timestamp with time zone` | Không | — | — |
| 17 | `position_id` | `uuid` | Không | — | — |
| 18 | `hire_date` | `date` | Không | — | — |
| 19 | `position_name` | `character varying(100)` | Không | — | — |
| 20 | `phone` | `character varying(20)` | Không | — | — |
| 21 | `avatar_url` | `text` | Không | — | — |
| 22 | `theme` | `character varying(20)` | Có | `'midnight-rail'::character varying` | — |
| 23 | `employment_type` | `character varying(20)` | Không | — | — |
| 24 | `official_date` | `date` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_users_manager`: `CREATE INDEX idx_users_manager ON public.users USING btree (manager_id)`
  - `users_email_unique_active`: `CREATE UNIQUE INDEX users_email_unique_active ON public.users USING btree (lower((email)::text)) WHERE ((status)::text IS DISTINCT FROM 'INACTIVE'::text)`
  - `users_employee_code_key`: `CREATE UNIQUE INDEX users_employee_code_key ON public.users USING btree (employee_code)`
  - `users_pkey`: `CREATE UNIQUE INDEX users_pkey ON public.users USING btree (id)`

#### Bảng `teams`

- **JPA Entity:** [`Team`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/Team.java)
- **Mô tả:** Cây cơ cấu tổ chức 21 phòng/nhóm lồng nhau (`parent_id`) và trưởng nhóm phụ trách (`leader_id`) — nguồn gốc của trục phân quyền `managerScope`.
- **Quy mô:** `7` cột · `2` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `name` | `character varying(100)` | Có | — | — |
| 3 | `leader_id` | `uuid` | Không | — | FK → `users.id` |
| 4 | `is_special_approval` | `boolean` | Không | `false` | — |
| 5 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 6 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 7 | `parent_id` | `uuid` | Không | — | FK → `teams.id` |

- **Chỉ mục (Indexes):**
  - `idx_teams_parent`: `CREATE INDEX idx_teams_parent ON public.teams USING btree (parent_id)`
  - `teams_pkey`: `CREATE UNIQUE INDEX teams_pkey ON public.teams USING btree (id)`

#### Bảng `refresh_tokens`

- **JPA Entity:** [`RefreshToken`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/auth/entity/RefreshToken.java)
- **Mô tả:** Quản lý JWT Refresh Token theo cơ chế Token Rotation (`jti`, `token_hash`, `revoked_at`, `revoked_reason`) cho phép thu hồi phiên tức thì.
- **Quy mô:** `12` cột · `1` khóa ngoại · `4` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `jti` | `uuid` | Có | — | UNIQUE |
| 4 | `token_hash` | `character varying(128)` | Có | — | — |
| 5 | `issued_at` | `timestamp with time zone` | Có | `now()` | — |
| 6 | `expires_at` | `timestamp with time zone` | Có | — | — |
| 7 | `revoked_at` | `timestamp with time zone` | Không | — | — |
| 8 | `revoked_reason` | `character varying(50)` | Không | — | — |
| 9 | `ip_address` | `character varying(50)` | Không | — | — |
| 10 | `user_agent` | `character varying(200)` | Không | — | — |
| 11 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 12 | `updated_at` | `timestamp(6) without time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_refresh_token_hash`: `CREATE INDEX idx_refresh_token_hash ON public.refresh_tokens USING btree (token_hash)`
  - `idx_refresh_token_user`: `CREATE INDEX idx_refresh_token_user ON public.refresh_tokens USING btree (user_id, revoked_at)`
  - `refresh_tokens_jti_key`: `CREATE UNIQUE INDEX refresh_tokens_jti_key ON public.refresh_tokens USING btree (jti)`
  - `refresh_tokens_pkey`: `CREATE UNIQUE INDEX refresh_tokens_pkey ON public.refresh_tokens USING btree (id)`

#### Bảng `login_attempts`

- **JPA Entity:** [`LoginAttempt`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/auth/entity/LoginAttempt.java)
- **Mô tả:** Chống tấn công Brute-force đăng nhập: đếm số lần sai mật khẩu theo `identifier` và khóa tạm thời tới `locked_until`.
- **Quy mô:** `9` cột · `0` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `identifier` | `character varying(150)` | Có | — | — |
| 3 | `ip_address` | `character varying(50)` | Không | — | — |
| 4 | `failed_count` | `integer` | Có | `0` | — |
| 5 | `locked_until` | `timestamp with time zone` | Không | — | — |
| 6 | `permanently_locked` | `boolean` | Có | `false` | — |
| 7 | `last_failed_at` | `timestamp with time zone` | Không | — | — |
| 8 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 9 | `created_at` | `timestamp(6) without time zone` | Có | — | — |

- **Chỉ mục (Indexes):**
  - `login_attempts_pkey`: `CREATE UNIQUE INDEX login_attempts_pkey ON public.login_attempts USING btree (id)`
  - `uq_login_attempt_identifier`: `CREATE UNIQUE INDEX uq_login_attempt_identifier ON public.login_attempts USING btree (identifier)`

#### Bảng `passkey_credentials`

- **JPA Entity:** [`PasskeyCredential`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/PasskeyCredential.java)
- **Mô tả:** Lưu khóa công khai WebAuthn/FIDO2 (`public_key_cose`, `sign_count`) cho đăng nhập không mật khẩu bằng Face ID / Touch ID / Windows Hello.
- **Quy mô:** `15` cột · `1` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | — | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `credential_id` | `character varying(255)` | Có | — | — |
| 4 | `public_key_cose` | `bytea` | Có | — | — |
| 5 | `user_handle_b64` | `character varying(64)` | Không | — | — |
| 6 | `signature_count` | `bigint` | Có | `0` | — |
| 7 | `transports` | `character varying(255)` | Không | — | — |
| 8 | `backup_eligible` | `boolean` | Không | — | — |
| 9 | `backup_state` | `boolean` | Không | — | — |
| 10 | `authenticator_attachment` | `character varying(32)` | Không | — | — |
| 11 | `label` | `character varying(100)` | Không | — | — |
| 12 | `last_used_at` | `timestamp without time zone` | Không | — | — |
| 13 | `revoked_at` | `timestamp without time zone` | Không | — | — |
| 14 | `created_at` | `timestamp without time zone` | Có | `now()` | — |
| 15 | `updated_at` | `timestamp without time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `ix_passkey_credentials_user`: `CREATE INDEX ix_passkey_credentials_user ON public.passkey_credentials USING btree (user_id)`
  - `passkey_credentials_pkey`: `CREATE UNIQUE INDEX passkey_credentials_pkey ON public.passkey_credentials USING btree (id)`
  - `ux_passkey_credentials_credential_id`: `CREATE UNIQUE INDEX ux_passkey_credentials_credential_id ON public.passkey_credentials USING btree (credential_id)`

#### Bảng `webauthn_challenges`

- **JPA Entity:** [`WebAuthnChallenge`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/WebAuthnChallenge.java)
- **Mô tả:** Lưu nonce thử thách (challenge) dùng 1 lần có thời hạn (`expires_at`, `used`) phục vụ nghi thức đăng ký/xác thực WebAuthn & khóa thiết bị.
- **Quy mô:** `9` cột · `0` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | — | **PK** |
| 2 | `user_id` | `uuid` | Không | — | — |
| 3 | `ceremony_type` | `character varying(16)` | Có | — | — |
| 4 | `request_json` | `text` | Có | — | — |
| 5 | `origin` | `character varying(255)` | Có | — | — |
| 6 | `expires_at` | `timestamp without time zone` | Có | — | — |
| 7 | `consumed_at` | `timestamp without time zone` | Không | — | — |
| 8 | `created_at` | `timestamp without time zone` | Có | `now()` | — |
| 9 | `updated_at` | `timestamp without time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `ix_webauthn_challenges_expires`: `CREATE INDEX ix_webauthn_challenges_expires ON public.webauthn_challenges USING btree (expires_at)`
  - `ix_webauthn_challenges_user`: `CREATE INDEX ix_webauthn_challenges_user ON public.webauthn_challenges USING btree (user_id, ceremony_type)`
  - `webauthn_challenges_pkey`: `CREATE UNIQUE INDEX webauthn_challenges_pkey ON public.webauthn_challenges USING btree (id)`

### 4.2. Nhóm 2 · Sinh trắc học Khuôn mặt AI & Thiết bị Chấm công

*Lưu trữ vector khuôn mặt `pgvector`, quy trình HR duyệt mặt 4 mắt (xóa sạch ảnh thô) và quản lý thiết bị đăng ký.*

#### Bảng `face_profiles`

- **JPA Entity:** [`FaceProfile`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/auth/entity/FaceProfile.java)
- **Mô tả:** Hồ sơ vector sinh trắc học khuôn mặt chuẩn `pgvector` (`vector(512)`, SFace 128D pad lên 512). Chỉ lưu vector đặc trưng, tuyệt đối không lưu ảnh thô; AI Face Service là nơi duy nhất ghi cột `embedding`.
- **Quy mô:** `13` cột · `3` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id`, UNIQUE |
| 3 | `embedding` | `vector(512)` | Có | — | — |
| 4 | `model_version` | `character varying(30)` | Có | `'sface-512-v1'::character varying` | — |
| 5 | `status` | `character varying(20)` | Có | `'active'::character varying` | — |
| 6 | `consent_at` | `timestamp with time zone` | Không | — | — |
| 7 | `enrolled_at` | `timestamp with time zone` | Không | — | — |
| 8 | `enrolled_by` | `uuid` | Không | — | FK → `users.id` |
| 9 | `reset_by` | `uuid` | Không | — | FK → `users.id` |
| 10 | `reset_reason` | `text` | Không | — | — |
| 11 | `last_verified_at` | `timestamp with time zone` | Không | — | — |
| 12 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 13 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `face_profiles_pkey`: `CREATE UNIQUE INDEX face_profiles_pkey ON public.face_profiles USING btree (id)`
  - `face_profiles_user_id_key`: `CREATE UNIQUE INDEX face_profiles_user_id_key ON public.face_profiles USING btree (user_id)`

#### Bảng `face_enrollment_requests`

- **JPA Entity:** [`FaceEnrollmentRequest`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/auth/entity/FaceEnrollmentRequest.java)
- **Mô tả:** Yêu cầu đăng ký khuôn mặt chờ HR duyệt 4 mắt (`status = 'pending'`). Chứa tạm `frontal_photo`/`left_photo`/`right_photo` để HR đối chiếu và set `NULL` sạch ảnh ngay khi HR duyệt hoặc từ chối.
- **Quy mô:** `15` cột · `2` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `embedding_json` | `text` | Có | — | — |
| 4 | `model_version` | `character varying(30)` | Có | `'sface-512-v1'::character varying` | — |
| 5 | `frontal_photo` | `text` | Không | — | — |
| 6 | `left_photo` | `text` | Không | — | — |
| 7 | `right_photo` | `text` | Không | — | — |
| 8 | `status` | `character varying(20)` | Có | `'pending'::character varying` | — |
| 9 | `consent_at` | `timestamp with time zone` | Không | — | — |
| 10 | `submitted_at` | `timestamp with time zone` | Có | `now()` | — |
| 11 | `reviewed_by` | `uuid` | Không | — | FK → `users.id` |
| 12 | `reviewed_at` | `timestamp with time zone` | Không | — | — |
| 13 | `reject_reason` | `text` | Không | — | — |
| 14 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 15 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `face_enrollment_requests_pkey`: `CREATE UNIQUE INDEX face_enrollment_requests_pkey ON public.face_enrollment_requests USING btree (id)`
  - `idx_face_enroll_req_status`: `CREATE INDEX idx_face_enroll_req_status ON public.face_enrollment_requests USING btree (status, submitted_at)`
  - `uq_face_enroll_req_pending`: `CREATE UNIQUE INDEX uq_face_enroll_req_pending ON public.face_enrollment_requests USING btree (user_id) WHERE ((status)::text = 'pending'::text)`

#### Bảng `devices`

- **JPA Entity:** [`DeviceRegistration`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/DeviceRegistration.java)
- **Mô tả:** Danh sách thiết bị chấm công đã đăng ký của nhân viên (tối đa 2 máy auto-approve, máy thứ 3 cần HR duyệt), gắn `device_fingerprint` (`deviceKey`), thông tin trình duyệt/OS và khóa WebAuthn.
- **Quy mô:** `15` cột · `2` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `device_fingerprint` | `character varying(255)` | Có | — | UNIQUE |
| 4 | `device_model` | `character varying(100)` | Không | — | — |
| 5 | `os_version` | `character varying(50)` | Không | — | — |
| 6 | `is_approved` | `boolean` | Không | `true` | — |
| 7 | `approved_by` | `uuid` | Không | — | FK → `users.id` |
| 8 | `last_active_at` | `timestamp with time zone` | Không | — | — |
| 9 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 10 | `updated_at` | `timestamp(6) without time zone` | Không | — | — |
| 11 | `device_type` | `character varying(16)` | Không | — | — |
| 12 | `user_agent` | `character varying(255)` | Không | — | — |
| 13 | `request_reason` | `character varying(500)` | Không | — | — |
| 14 | `hardware_fingerprint` | `character varying(255)` | Không | — | — |
| 15 | `hardware_mismatch_at` | `timestamp without time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `devices_device_fingerprint_key`: `CREATE UNIQUE INDEX devices_device_fingerprint_key ON public.devices USING btree (device_fingerprint)`
  - `devices_pkey`: `CREATE UNIQUE INDEX devices_pkey ON public.devices USING btree (id)`

### 4.3. Nhóm 3 · Module 1 (Chấm công) — Log Chấm công, Ca làm việc & Ngày lễ

*Ghi nhận log chấm công 5 lớp theo thời gian thực cùng danh mục ca làm việc và lịch nghỉ lễ.*

#### Bảng `attendance_logs`

- **JPA Entity:** [`AttendanceLog`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/AttendanceLog.java)
- **Mô tả:** Nhật ký chấm công vào/ra (`CHECK_IN` / `CHECK_OUT`) ghi trực tiếp từ 5 lớp xác thực (IP thật, GPS, độ chính xác, ca, điểm khớp khuôn mặt, ảnh/trạng thái minh chứng, cờ WFH).
- **Quy mô:** `22` cột · `3` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `shift_id` | `uuid` | Không | — | FK → `shifts.id` |
| 4 | `device_id` | `uuid` | Không | — | FK → `devices.id` |
| 5 | `work_date` | `date` | Có | — | — |
| 6 | `check_in_at` | `timestamp with time zone` | Không | — | — |
| 7 | `check_out_at` | `timestamp with time zone` | Không | — | — |
| 8 | `is_offline_sync` | `boolean` | Có | `false` | — |
| 9 | `wifi_bssid` | `character varying(100)` | Không | — | — |
| 10 | `latitude` | `numeric(10,8)` | Không | — | — |
| 11 | `longitude` | `numeric(11,8)` | Không | — | — |
| 12 | `distance_meters` | `numeric(10,2)` | Không | — | — |
| 13 | `status` | `character varying(30)` | Có | `'VALID'::character varying` | — |
| 14 | `face_check_status` | `character varying(20)` | Không | — | — |
| 15 | `face_match_score` | `numeric(5,2)` | Không | — | — |
| 16 | `face_liveness_passed` | `boolean` | Không | — | — |
| 17 | `face_checked_at` | `timestamp with time zone` | Không | — | — |
| 18 | `face_attempts` | `integer` | Có | `1` | — |
| 19 | `reject_reason` | `character varying(200)` | Không | — | — |
| 20 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 21 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 22 | `type` | `character varying(20)` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `attendance_logs_pkey`: `CREATE UNIQUE INDEX attendance_logs_pkey ON public.attendance_logs USING btree (id)`
  - `idx_attendance_user_date`: `CREATE INDEX idx_attendance_user_date ON public.attendance_logs USING btree (user_id, work_date DESC)`
  - `uq_attendance_user_date`: `CREATE UNIQUE INDEX uq_attendance_user_date ON public.attendance_logs USING btree (user_id, work_date)`

#### Bảng `shifts`

- **JPA Entity:** [`Shift`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/Shift.java)
- **Mô tả:** Định nghĩa ca làm việc chuẩn và ca ngoại lệ (giờ vào/ra, giờ nghỉ trưa, khung linh hoạt, độ ưu tiên `priority`, phạm vi áp dụng `target_team_ids`/`target_user_ids` và danh sách loại trừ).
- **Quy mô:** `27` cột · `0` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `code` | `character varying(50)` | Có | — | UNIQUE |
| 3 | `name` | `character varying(100)` | Có | — | — |
| 4 | `check_in_start` | `time without time zone` | Có | — | — |
| 5 | `check_in_end` | `time without time zone` | Có | — | — |
| 6 | `check_out_start` | `time without time zone` | Có | — | — |
| 7 | `check_out_end` | `time without time zone` | Có | — | — |
| 8 | `lunch_break_start` | `time without time zone` | Không | `'12:00:00'::time without time zone` | — |
| 9 | `lunch_break_end` | `time without time zone` | Không | `'13:00:00'::time without time zone` | — |
| 10 | `required_work_hours` | `numeric(4,2)` | Không | `8.00` | — |
| 11 | `is_active` | `boolean` | Không | `true` | — |
| 12 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 13 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 14 | `is_flexible` | `boolean` | Có | `false` | — |
| 15 | `flexible_checkin_from` | `time without time zone` | Không | — | — |
| 16 | `flexible_checkin_to` | `time without time zone` | Không | — | — |
| 17 | `flexible_checkout_from` | `time without time zone` | Không | — | — |
| 18 | `flexible_checkout_to` | `time without time zone` | Không | — | — |
| 19 | `geofence_radius_m` | `integer` | Không | `150` | — |
| 20 | `ip_ranges` | `text` | Không | — | — |
| 21 | `is_exception` | `boolean` | Có | `false` | — |
| 22 | `requires_hr_approval` | `boolean` | Có | `false` | — |
| 23 | `target_group` | `character varying(100)` | Không | — | — |
| 24 | `target_position` | `character varying(100)` | Không | — | — |
| 25 | `priority` | `integer` | Có | `100` | — |
| 26 | `target_employees` | `text` | Không | — | — |
| 27 | `exclude_employees` | `text` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `shifts_code_key`: `CREATE UNIQUE INDEX shifts_code_key ON public.shifts USING btree (code)`
  - `shifts_pkey`: `CREATE UNIQUE INDEX shifts_pkey ON public.shifts USING btree (id)`

#### Bảng `holidays`

- **JPA Entity:** [`Holiday`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/Holiday.java)
- **Mô tả:** Lịch ngày nghỉ lễ/Tết (hỗ trợ khoảng `holiday_date` → `end_date`), là căn cứ tính bảng công và kích hoạt tự động hoàn phép khi HR cập nhật lễ.
- **Quy mô:** `9` cột · `0` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `name` | `character varying(150)` | Có | — | — |
| 3 | `holiday_date` | `date` | Có | — | — |
| 4 | `is_paid` | `boolean` | Có | `true` | — |
| 5 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 6 | `updated_at` | `timestamp(6) without time zone` | Không | — | — |
| 7 | `end_date` | `date` | Không | — | — |
| 8 | `created_by` | `uuid` | Không | — | — |
| 9 | `created_by_name` | `character varying(150)` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `holidays_pkey`: `CREATE UNIQUE INDEX holidays_pkey ON public.holidays USING btree (id)`
  - `uq_holiday_date`: `CREATE UNIQUE INDEX uq_holiday_date ON public.holidays USING btree (holiday_date)`

### 4.4. Nhóm 4 · Module 1 (Chấm công) — Đơn từ & Sổ cái Nghỉ phép

*Hệ thống đơn từ hợp nhất (4 loại đơn + đính kèm) và sổ cái phép kế toán append-only.*

#### Bảng `requests`

- **JPA Entity:** [`RequestEntity`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/RequestEntity.java)
- **Mô tả:** Đơn từ hợp nhất cho 4 loại đơn (`LEAVE`, `WFH`, `LATE_EARLY`, `SUPPLEMENT`), lưu dữ liệu động trong `payload` (JSONB), ảnh chụp tham số rule tại thời điểm nộp (`applied_parameters`) và chuỗi phê duyệt.
- **Quy mô:** `17` cột · `2` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `request_type` | `character varying(20)` | Có | — | — |
| 4 | `leave_type` | `character varying(20)` | Không | — | — |
| 5 | `payload` | `jsonb` | Có | — | — |
| 6 | `applied_parameters` | `jsonb` | Không | — | — |
| 7 | `work_date` | `date` | Không | — | — |
| 8 | `minutes` | `integer` | Không | — | — |
| 9 | `reason` | `text` | Có | — | — |
| 10 | `status` | `character varying(20)` | Có | `'DRAFT'::character varying` | — |
| 11 | `current_step` | `integer` | Có | `0` | — |
| 12 | `decided_by` | `uuid` | Không | — | FK → `users.id` |
| 13 | `decided_at` | `timestamp with time zone` | Không | — | — |
| 14 | `decision_comment` | `text` | Không | — | — |
| 15 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 16 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 17 | `end_date` | `date` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_requests_status`: `CREATE INDEX idx_requests_status ON public.requests USING btree (status, work_date)`
  - `idx_requests_user`: `CREATE INDEX idx_requests_user ON public.requests USING btree (user_id, status)`
  - `requests_pkey`: `CREATE UNIQUE INDEX requests_pkey ON public.requests USING btree (id)`

#### Bảng `request_attachments`

- **JPA Entity:** [`RequestAttachment`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/RequestAttachment.java)
- **Mô tả:** Tệp minh chứng đính kèm đơn từ (giấy khám bệnh, giấy kết hôn...) lưu trực tiếp nhị phân `BYTEA` gắn với `requests`.
- **Quy mô:** `8` cột · `2` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `request_id` | `uuid` | Có | — | FK → `requests.id` |
| 3 | `file_name` | `character varying(255)` | Có | — | — |
| 4 | `content_type` | `character varying(100)` | Không | — | — |
| 5 | `size_bytes` | `bigint` | Có | `0` | — |
| 6 | `data` | `bytea` | Có | — | — |
| 7 | `uploaded_by` | `uuid` | Không | — | FK → `users.id` |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `idx_request_attachment_request`: `CREATE INDEX idx_request_attachment_request ON public.request_attachments USING btree (request_id)`
  - `request_attachments_pkey`: `CREATE UNIQUE INDEX request_attachments_pkey ON public.request_attachments USING btree (id)`

#### Bảng `leave_types`

- **JPA Entity:** [`LeaveType`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/LeaveType.java)
- **Mô tả:** Danh mục 10 loại nghỉ phép hệ thống (`is_system = true`) và các loại do HR tự thêm: ký hiệu bảng công (`symbol`), tỷ lệ hưởng lương (`paid_ratio`), tham số cấu hình (`config` JSONB).
- **Quy mô:** `14` cột · `0` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `code` | `character varying(20)` | Có | — | UNIQUE |
| 3 | `name` | `character varying(150)` | Có | — | — |
| 4 | `default_days` | `numeric(6,2)` | Không | — | — |
| 5 | `requires_attachment` | `boolean` | Có | `false` | — |
| 6 | `is_active` | `boolean` | Có | `true` | — |
| 7 | `config` | `jsonb` | Không | — | — |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 9 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 10 | `is_paid` | `boolean` | Có | `true` | — |
| 11 | `deducts_annual_leave` | `boolean` | Có | `false` | — |
| 12 | `unit` | `character varying(20)` | Có | `'DAY'::character varying` | — |
| 13 | `submit_within_days` | `integer` | Có | `3` | — |
| 14 | `is_system` | `boolean` | Có | `false` | — |

- **Chỉ mục (Indexes):**
  - `leave_types_code_key`: `CREATE UNIQUE INDEX leave_types_code_key ON public.leave_types USING btree (code)`
  - `leave_types_pkey`: `CREATE UNIQUE INDEX leave_types_pkey ON public.leave_types USING btree (id)`

#### Bảng `leave_ledger`

- **JPA Entity:** [`LeaveLedgerEntry`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/LeaveLedgerEntry.java)
- **Mô tả:** Sổ cái phép kế toán Append-Only ghi từng giao dịch cộng/trừ/hoàn phép (`delta`, `entry_type`, `year`, `effective_date`, `request_id`). Không bao giờ sửa số dư trực tiếp.
- **Quy mô:** `13` cột · `2` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `leave_type` | `character varying(20)` | Có | — | — |
| 4 | `action` | `character varying(20)` | Có | — | — |
| 5 | `amount` | `numeric(6,2)` | Có | — | — |
| 6 | `balance_after` | `numeric(6,2)` | Có | — | — |
| 7 | `reason` | `text` | Không | — | — |
| 8 | `performed_by` | `uuid` | Không | — | FK → `users.id` |
| 9 | `performed_by_system` | `boolean` | Có | `false` | — |
| 10 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 11 | `updated_at` | `timestamp(6) without time zone` | Không | — | — |
| 12 | `effective_date` | `date` | Không | — | — |
| 13 | `request_id` | `uuid` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_leave_ledger_request`: `CREATE INDEX idx_leave_ledger_request ON public.leave_ledger USING btree (request_id)`
  - `idx_leave_ledger_user`: `CREATE INDEX idx_leave_ledger_user ON public.leave_ledger USING btree (user_id, created_at DESC)`
  - `leave_ledger_pkey`: `CREATE UNIQUE INDEX leave_ledger_pkey ON public.leave_ledger USING btree (id)`

#### Bảng `leave_balance_snapshot`

- **JPA Entity:** [`LeaveBalanceSnapshot`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/LeaveBalanceSnapshot.java)
- **Mô tả:** Bảng chốt số dư phép theo năm (`user_id`, `year`) giúp tăng tốc tra cứu bảng phép toàn công ty và lưu vết phép tồn chuyển sang năm sau.
- **Quy mô:** `12` cột · `2` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `year` | `integer` | Có | — | — |
| 4 | `used_days` | `numeric(6,2)` | Có | `0` | — |
| 5 | `carried_days` | `numeric(6,2)` | Có | `0` | — |
| 6 | `total_remaining_days` | `numeric(6,2)` | Có | `0` | — |
| 7 | `note` | `text` | Không | — | — |
| 8 | `imported_by` | `uuid` | Không | — | FK → `users.id` |
| 9 | `imported_at` | `timestamp with time zone` | Có | `now()` | — |
| 10 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 11 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 12 | `cutoff_date` | `date` | Không | — | — |

- **Ràng buộc bảng (Composite Unique / Check):**
  - `UNIQUE (user_id, year)` (`uq_leave_balance_snapshot_user_year`)
- **Chỉ mục (Indexes):**
  - `idx_leave_balance_snapshot_user`: `CREATE INDEX idx_leave_balance_snapshot_user ON public.leave_balance_snapshot USING btree (user_id)`
  - `leave_balance_snapshot_pkey`: `CREATE UNIQUE INDEX leave_balance_snapshot_pkey ON public.leave_balance_snapshot USING btree (id)`
  - `uq_leave_balance_snapshot_user_year`: `CREATE UNIQUE INDEX uq_leave_balance_snapshot_user_year ON public.leave_balance_snapshot USING btree (user_id, year)`

### 4.5. Nhóm 5 · Module 1 (Chấm công) — Bảng công & Khiếu nại Công

*Bảng công chuẩn tính lương theo kỳ tháng, chỉnh sửa ô có audit và luồng khiếu nại công trong 2 ngày.*

#### Bảng `timesheets`

- **JPA Entity:** [`Timesheet`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/Timesheet.java)
- **Mô tả:** Bản ghi bảng công theo từng nhân viên & kỳ tháng/năm (`period_month`, `period_year`), quản lý trạng thái mở/khóa (`status`, `locked_at`, `locked_by`).
- **Quy mô:** `10` cột · `1` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `period_month` | `integer` | Có | — | — |
| 4 | `period_year` | `integer` | Có | — | — |
| 5 | `status` | `character varying(20)` | Có | `'draft'::character varying` | — |
| 6 | `published_at` | `timestamp with time zone` | Không | — | — |
| 7 | `dispute_deadline` | `timestamp with time zone` | Không | — | — |
| 8 | `locked_at` | `timestamp with time zone` | Không | — | — |
| 9 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 10 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |

- **Ràng buộc bảng (Composite Unique / Check):**
  - `UNIQUE (user_id, period_month, period_year)` (`uq_timesheet_user_period`)
- **Chỉ mục (Indexes):**
  - `timesheets_pkey`: `CREATE UNIQUE INDEX timesheets_pkey ON public.timesheets USING btree (id)`
  - `uq_timesheet_user_period`: `CREATE UNIQUE INDEX uq_timesheet_user_period ON public.timesheets USING btree (user_id, period_month, period_year)`

#### Bảng `timesheet_cells`

- **JPA Entity:** [`TimesheetCell`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/TimesheetCell.java)
- **Mô tả:** Từng ô công theo ngày (`timesheet_id`, `work_date`): ký hiệu công chuẩn (`1.00`, `P`, `W`, `L`...), cờ chỉnh sửa tay bởi HR (`is_manual_override`) và lý do sửa.
- **Quy mô:** `8` cột · `1` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `timesheet_id` | `uuid` | Có | — | FK → `timesheets.id` |
| 3 | `work_date` | `date` | Có | — | — |
| 4 | `symbol` | `character varying(20)` | Không | — | — |
| 5 | `work_minutes` | `integer` | Có | `0` | — |
| 6 | `is_manual` | `boolean` | Có | `false` | — |
| 7 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 8 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |

- **Ràng buộc bảng (Composite Unique / Check):**
  - `UNIQUE (timesheet_id, work_date)` (`uq_timesheet_cell`)
- **Chỉ mục (Indexes):**
  - `timesheet_cells_pkey`: `CREATE UNIQUE INDEX timesheet_cells_pkey ON public.timesheet_cells USING btree (id)`
  - `uq_timesheet_cell`: `CREATE UNIQUE INDEX uq_timesheet_cell ON public.timesheet_cells USING btree (timesheet_id, work_date)`

#### Bảng `timesheet_audit_logs`

- **JPA Entity:** [`TimesheetCellAudit`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/TimesheetCellAudit.java)
- **Mô tả:** Nhật ký kiểm toán riêng cho từng lần chỉnh sửa ô bảng công (`old_symbol` → `new_symbol`, `reason`, `changed_by`).
- **Quy mô:** `8` cột · `2` khóa ngoại · `1` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `timesheet_cell_id` | `uuid` | Có | — | FK → `timesheet_cells.id` |
| 3 | `old_value` | `character varying(20)` | Không | — | — |
| 4 | `new_value` | `character varying(20)` | Không | — | — |
| 5 | `reason` | `text` | Có | — | — |
| 6 | `changed_by` | `uuid` | Không | — | FK → `users.id` |
| 7 | `ip_address` | `character varying(50)` | Không | — | — |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `timesheet_audit_logs_pkey`: `CREATE UNIQUE INDEX timesheet_audit_logs_pkey ON public.timesheet_audit_logs USING btree (id)`

#### Bảng `timesheet_disputes`

- **JPA Entity:** [`TimesheetDispute`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/TimesheetDispute.java)
- **Mô tả:** Khiếu nại sai lệch bảng công của nhân viên trong cửa sổ 2 ngày sau chốt kỳ (`work_date`, loại yêu cầu, giờ vào/ra đề nghị, trạng thái xử lý của HR).
- **Quy mô:** `15` cột · `2` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `character varying(20)` | Có | — | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `work_date` | `date` | Có | — | — |
| 4 | `reason` | `text` | Có | — | — |
| 5 | `status` | `character varying(20)` | Có | `'PENDING'::character varying` | — |
| 6 | `deadline` | `timestamp with time zone` | Không | — | — |
| 7 | `resolution_action` | `character varying(30)` | Không | — | — |
| 8 | `resolved_by` | `uuid` | Không | — | FK → `users.id` |
| 9 | `resolved_at` | `timestamp with time zone` | Không | — | — |
| 10 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 11 | `requested_check_in` | `time without time zone` | Không | — | — |
| 12 | `requested_check_out` | `time without time zone` | Không | — | — |
| 13 | `requested_kind` | `character varying(20)` | Có | `'TIME_FIX'::character varying` | — |
| 14 | `requested_leave_type` | `character varying(20)` | Không | — | — |
| 15 | `requested_half_day` | `character varying(10)` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_dispute_status`: `CREATE INDEX idx_dispute_status ON public.timesheet_disputes USING btree (status)`
  - `timesheet_disputes_pkey`: `CREATE UNIQUE INDEX timesheet_disputes_pkey ON public.timesheet_disputes USING btree (id)`

#### Bảng `dispute_attachments`

- **JPA Entity:** [`DisputeAttachment`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/DisputeAttachment.java)
- **Mô tả:** Tệp ảnh/tài liệu bằng chứng đính kèm khiếu nại bảng công lưu dạng `BYTEA`.
- **Quy mô:** `8` cột · `2` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `dispute_id` | `character varying(20)` | Có | — | FK → `timesheet_disputes.id` |
| 3 | `file_name` | `character varying(255)` | Có | — | — |
| 4 | `content_type` | `character varying(100)` | Không | — | — |
| 5 | `size_bytes` | `bigint` | Có | `0` | — |
| 6 | `data` | `bytea` | Có | — | — |
| 7 | `uploaded_by` | `uuid` | Không | — | FK → `users.id` |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `dispute_attachments_pkey`: `CREATE UNIQUE INDEX dispute_attachments_pkey ON public.dispute_attachments USING btree (id)`
  - `idx_dispute_attachment_dispute`: `CREATE INDEX idx_dispute_attachment_dispute ON public.dispute_attachments USING btree (dispute_id)`

### 4.6. Nhóm 6 · Module 2 (OKR) — Chu kỳ, Form 4 Box, Check-in, Coaching & Audit

*Vòng đời OKR 3 giai đoạn (Thiết lập · Review giữa năm · Đánh giá cuối năm), minh chứng check-in và kiểm toán OKR.*

#### Bảng `okr_cycles`

- **JPA Entity:** [`OKRCycle`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/okr/entity/OKRCycle.java)
- **Mô tả:** Quản trị chu kỳ OKR theo năm (chỉ duy nhất 1 chu kỳ `active` tại 1 thời điểm nhờ partial unique index), chứa cấu trúc 3 giai đoạn (`phases` JSONB) và Mục tiêu chiến lược công ty 20% (`company_objectives` JSONB).
- **Quy mô:** `17` cột · `1` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `name` | `character varying(150)` | Có | — | — |
| 3 | `cycle_year` | `integer` | Có | — | — |
| 4 | `phases` | `jsonb` | Có | — | — |
| 5 | `checkin_interval` | `character varying(20)` | Có | `'MONTHLY'::character varying` | — |
| 6 | `scale_min` | `integer` | Có | `1` | — |
| 7 | `scale_max` | `integer` | Có | `5` | — |
| 8 | `score_categories` | `integer` | Có | `2` | — |
| 9 | `status` | `character varying(20)` | Có | `'active'::character varying` | — |
| 10 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 11 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 12 | `alignment_enabled` | `boolean` | Có | `false` | — |
| 13 | `company_objectives` | `jsonb` | Có | `'[]'::jsonb` | — |
| 14 | `seniority_cutoff_date` | `date` | Không | — | — |
| 15 | `director_reviewed_at` | `timestamp with time zone` | Không | — | — |
| 16 | `director_reviewed_by` | `uuid` | Không | — | FK → `users.id` |
| 17 | `director_review_comment` | `text` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `okr_cycles_pkey`: `CREATE UNIQUE INDEX okr_cycles_pkey ON public.okr_cycles USING btree (id)`
  - `uq_okr_cycles_one_active`: `CREATE UNIQUE INDEX uq_okr_cycles_one_active ON public.okr_cycles USING btree (status) WHERE ((status)::text = 'active'::text)`
  - `uq_okr_cycles_year`: `CREATE UNIQUE INDEX uq_okr_cycles_year ON public.okr_cycles USING btree (cycle_year)`

#### Bảng `okr_reviews`

- **JPA Entity:** [`OKRReview`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/okr/entity/OKRReview.java)
- **Mô tả:** Phiếu đánh giá OKR trung tâm của mỗi nhân viên theo chu kỳ (`user_id`, `cycle_id`): Form 4 Box (Self Proposal, Business, People, Improvement Area), tự chấm & quản lý chấm (thang 1–5 nguyên), điểm TB, ghi chú HR, trạng thái duyệt & khóa.
- **Quy mô:** `48` cột · `3` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `cycle_id` | `uuid` | Có | — | FK → `okr_cycles.id` |
| 3 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 4 | `manager_id` | `uuid` | Không | — | FK → `users.id` |
| 5 | `business_score` | `integer` | Không | — | — |
| 6 | `people_score` | `integer` | Không | — | — |
| 7 | `average_score` | `numeric(3,2)` | Không | — | — |
| 8 | `self_assessment` | `jsonb` | Không | — | — |
| 9 | `manager_assessment` | `jsonb` | Không | — | — |
| 10 | `status` | `character varying(20)` | Có | `'draft'::character varying` | — |
| 11 | `locked_at` | `timestamp with time zone` | Không | — | — |
| 12 | `reopened_at` | `timestamp with time zone` | Không | — | — |
| 13 | `submitted_at` | `timestamp with time zone` | Không | — | — |
| 14 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 15 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 16 | `box2_attachment_url` | `character varying(255)` | Không | — | — |
| 17 | `box2_business_text` | `text` | Không | — | — |
| 18 | `box2_manager_score` | `integer` | Không | — | — |
| 19 | `box2_self_score` | `integer` | Không | — | — |
| 20 | `box3_attachment_url` | `character varying(255)` | Không | — | — |
| 21 | `box3_manager_score` | `integer` | Không | — | — |
| 22 | `box3_people_text` | `text` | Không | — | — |
| 23 | `box3_self_score` | `integer` | Không | — | — |
| 24 | `box4_proposal` | `text` | Không | — | — |
| 25 | `current_step` | `integer` | Không | — | — |
| 26 | `cycle_year` | `integer` | Có | — | — |
| 27 | `final_average_score` | `numeric(3,2)` | Không | — | — |
| 28 | `final_ranking` | `character varying(10)` | Không | — | — |
| 29 | `manager_feedback` | `text` | Không | — | — |
| 30 | `box4_improvement_area` | `text` | Không | — | — |
| 31 | `box1_results` | `text` | Không | — | — |
| 32 | `box1_adjustments` | `text` | Không | — | — |
| 33 | `box1_difficulties` | `text` | Không | — | — |
| 34 | `box1_lessons` | `text` | Không | — | — |
| 35 | `manager_comment` | `text` | Không | — | — |
| 36 | `box4_submitted_at` | `timestamp with time zone` | Không | — | — |
| 37 | `box2_results` | `text` | Không | — | — |
| 38 | `box2_adjustments` | `text` | Không | — | — |
| 39 | `box2_difficulties` | `text` | Không | — | — |
| 40 | `box2_lessons` | `text` | Không | — | — |
| 41 | `box3_results` | `text` | Không | — | — |
| 42 | `box3_adjustments` | `text` | Không | — | — |
| 43 | `box3_difficulties` | `text` | Không | — | — |
| 44 | `box3_lessons` | `text` | Không | — | — |
| 45 | `hr_note` | `text` | Không | — | — |
| 46 | `midyear_update_override` | `boolean` | Có | `false` | — |
| 47 | `final_update_override` | `boolean` | Có | `false` | — |
| 48 | `box4_direction` | `text` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `okr_reviews_pkey`: `CREATE UNIQUE INDEX okr_reviews_pkey ON public.okr_reviews USING btree (id)`
  - `uq_okr_reviews_user_year`: `CREATE UNIQUE INDEX uq_okr_reviews_user_year ON public.okr_reviews USING btree (user_id, cycle_year)`

#### Bảng `okr_items`

- **JPA Entity:** [`OKRItem`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/okr/entity/OKRItem.java)
- **Mô tả:** Danh sách từng mục tiêu con thuộc 2 nhóm `BUSINESS` / `PEOPLE` trong phiếu `okr_reviews` (tiêu đề, mô tả, % tiến độ, nguồn sao chép từ mục tiêu Quản lý, trạng thái điều chỉnh giữa năm).
- **Quy mô:** `12` cột · `1` khóa ngoại · `1` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `review_id` | `uuid` | Có | — | FK → `okr_reviews.id` |
| 3 | `group_type` | `character varying(20)` | Có | — | — |
| 4 | `title` | `text` | Có | — | — |
| 5 | `detail` | `text` | Không | — | — |
| 6 | `weight` | `integer` | Không | — | — |
| 7 | `progress` | `integer` | Có | `0` | — |
| 8 | `deleted_at` | `timestamp with time zone` | Không | — | — |
| 9 | `delete_reason` | `text` | Không | — | — |
| 10 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 11 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |
| 12 | `due_date` | `date` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `okr_items_pkey`: `CREATE UNIQUE INDEX okr_items_pkey ON public.okr_items USING btree (id)`

#### Bảng `okr_checkins`

- **JPA Entity:** [`OKRCheckIn`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/okr/entity/OKRCheckIn.java)
- **Mô tả:** Lịch sử các lần Check-in cập nhật tiến độ định kỳ cho từng `okr_items` (mức độ tự tin, tiến độ kỳ trước → mới, kết quả đạt được, vướng mắc).
- **Quy mô:** `12` cột · `3` khóa ngoại · `4` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `batch_id` | `uuid` | Có | — | — |
| 3 | `review_id` | `uuid` | Có | — | FK → `okr_reviews.id` |
| 4 | `item_id` | `uuid` | Có | — | FK → `okr_items.id` |
| 5 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 6 | `period` | `character varying(10)` | Có | — | — |
| 7 | `previous_value` | `double precision` | Không | — | — |
| 8 | `new_value` | `double precision` | Có | — | — |
| 9 | `progress_snapshot` | `integer` | Có | — | — |
| 10 | `note` | `text` | Không | — | — |
| 11 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 12 | `updated_at` | `timestamp with time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_okr_checkins_batch`: `CREATE INDEX idx_okr_checkins_batch ON public.okr_checkins USING btree (batch_id)`
  - `idx_okr_checkins_item`: `CREATE INDEX idx_okr_checkins_item ON public.okr_checkins USING btree (item_id, created_at DESC)`
  - `idx_okr_checkins_review_period`: `CREATE INDEX idx_okr_checkins_review_period ON public.okr_checkins USING btree (review_id, period)`
  - `okr_checkins_pkey`: `CREATE UNIQUE INDEX okr_checkins_pkey ON public.okr_checkins USING btree (id)`

#### Bảng `okr_checkin_attachments`

- **JPA Entity:** [`OKRCheckInAttachment`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/okr/entity/OKRCheckInAttachment.java)
- **Mô tả:** Minh chứng đính kèm cho mỗi lần Check-in OKR (ảnh, PDF, Excel) lưu `BYTEA`.
- **Quy mô:** `8` cột · `0` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `batch_id` | `uuid` | Có | — | — |
| 3 | `file_name` | `character varying(255)` | Có | — | — |
| 4 | `content_type` | `character varying(100)` | Không | — | — |
| 5 | `size_bytes` | `bigint` | Có | — | — |
| 6 | `data` | `bytea` | Có | — | — |
| 7 | `uploaded_by` | `uuid` | Không | — | — |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `idx_okr_checkin_attachments_batch`: `CREATE INDEX idx_okr_checkin_attachments_batch ON public.okr_checkin_attachments USING btree (batch_id)`
  - `okr_checkin_attachments_pkey`: `CREATE UNIQUE INDEX okr_checkin_attachments_pkey ON public.okr_checkin_attachments USING btree (id)`

#### Bảng `okr_midyear_reviews`

- **JPA Entity:** [`OKRMidYearReview`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/okr/entity/OKRMidYearReview.java)
- **Mô tả:** Biên bản trao đổi Coaching 1-on-1 giữa năm gắn 1:1 với `okr_reviews` (tóm tắt phản hồi, kế hoạch hành động, quyết định điều chỉnh mục tiêu).
- **Quy mô:** `9` cột · `2` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `review_id` | `uuid` | Có | — | FK → `okr_reviews.id`, UNIQUE |
| 3 | `manager_id` | `uuid` | Có | — | FK → `users.id` |
| 4 | `employee_feedback` | `text` | Không | — | — |
| 5 | `manager_coaching` | `text` | Không | — | — |
| 6 | `h2_commitment` | `text` | Không | — | — |
| 7 | `status` | `character varying(20)` | Có | `'draft'::character varying` | — |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 9 | `updated_at` | `timestamp with time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_okr_midyear_manager`: `CREATE INDEX idx_okr_midyear_manager ON public.okr_midyear_reviews USING btree (manager_id)`
  - `okr_midyear_reviews_pkey`: `CREATE UNIQUE INDEX okr_midyear_reviews_pkey ON public.okr_midyear_reviews USING btree (id)`
  - `okr_midyear_reviews_review_id_key`: `CREATE UNIQUE INDEX okr_midyear_reviews_review_id_key ON public.okr_midyear_reviews USING btree (review_id)`

#### Bảng `okr_audit_logs`

- **JPA Entity:** [`OKRAuditLog`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/okr/entity/OKRAuditLog.java)
- **Mô tả:** Nhật ký lưu vết bất biến mọi chuyển trạng thái, phê duyệt, mở khóa, điều chỉnh giữa năm và chấm điểm OKR.
- **Quy mô:** `12` cột · `2` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `review_id` | `uuid` | Không | — | FK → `okr_reviews.id` |
| 3 | `cycle_id` | `uuid` | Không | — | FK → `okr_cycles.id` |
| 4 | `item_id` | `uuid` | Không | — | — |
| 5 | `actor_id` | `uuid` | Không | — | — |
| 6 | `actor_name` | `character varying(150)` | Không | — | — |
| 7 | `action` | `character varying(50)` | Có | — | — |
| 8 | `field_name` | `character varying(100)` | Không | — | — |
| 9 | `old_value` | `text` | Không | — | — |
| 10 | `new_value` | `text` | Không | — | — |
| 11 | `reason` | `text` | Không | — | — |
| 12 | `created_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `idx_okr_audit_cycle`: `CREATE INDEX idx_okr_audit_cycle ON public.okr_audit_logs USING btree (cycle_id, created_at DESC)`
  - `idx_okr_audit_review`: `CREATE INDEX idx_okr_audit_review ON public.okr_audit_logs USING btree (review_id, created_at DESC)`
  - `okr_audit_logs_pkey`: `CREATE UNIQUE INDEX okr_audit_logs_pkey ON public.okr_audit_logs USING btree (id)`

### 4.7. Nhóm 7 · Nền tảng Dùng chung — Rule Engine, Thông báo đa kênh, Todo & Kiểm toán

*Các bảng nền tảng phục vụ xuyên suốt cả 2 Module Chấm công và OKR.*

#### Bảng `rules`

- **JPA Entity:** [`Rule`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/Rule.java)
- **Mô tả:** Bộ quy tắc vận hành động (Rule Engine): lưu 13 quy định chuẩn đang có hiệu lực (`rule_key`, `category`, `current_value` JSON, `effective_from`). Đồng bộ 1 nguồn sự thật ra trang Nội quy.
- **Quy mô:** `9` cột · `0` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `rule_key` | `character varying(100)` | Có | — | UNIQUE |
| 3 | `name` | `character varying(200)` | Có | — | — |
| 4 | `category` | `character varying(50)` | Có | — | — |
| 5 | `data_type` | `character varying(30)` | Có | — | — |
| 6 | `current_value` | `text` | Có | — | — |
| 7 | `description` | `text` | Không | — | — |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 9 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `rules_pkey`: `CREATE UNIQUE INDEX rules_pkey ON public.rules USING btree (id)`
  - `rules_rule_key_key`: `CREATE UNIQUE INDEX rules_rule_key_key ON public.rules USING btree (rule_key)`

#### Bảng `rule_versions`

- **JPA Entity:** [`RuleVersion`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/RuleVersion.java)
- **Mô tả:** Lịch sử toàn bộ phiên bản thay đổi của từng quy định (`version_number`, `value_json`, `reason`, `effective_from`) phục vụ kiểm toán và Rollback 1 chạm.
- **Quy mô:** `9` cột · `2` khóa ngoại · `1` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `rule_id` | `uuid` | Có | — | FK → `rules.id` |
| 3 | `version` | `character varying(20)` | Có | — | — |
| 4 | `value` | `text` | Có | — | — |
| 5 | `effective_from` | `timestamp with time zone` | Có | — | — |
| 6 | `change_reason` | `text` | Có | — | — |
| 7 | `created_by` | `uuid` | Không | — | FK → `users.id` |
| 8 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 9 | `updated_at` | `timestamp(6) without time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `rule_versions_pkey`: `CREATE UNIQUE INDEX rule_versions_pkey ON public.rule_versions USING btree (id)`

#### Bảng `system_configs`

- **JPA Entity:** [`SystemConfig`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/common/entity/SystemConfig.java)
- **Mô tả:** Cấu hình kỹ thuật cấp hệ thống động lưu DB (ví dụ cấu hình Gmail SMTP doanh nghiệp, bật/tắt thông báo email, thiết lập chung) để HR/Admin chỉnh trực tiếp không cần restart server.
- **Quy mô:** `7` cột · `0` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `config_key` | `character varying(100)` | Có | — | UNIQUE |
| 3 | `config_value` | `text` | Không | — | — |
| 4 | `description` | `character varying(255)` | Không | — | — |
| 5 | `updated_by` | `character varying(100)` | Không | — | — |
| 6 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 7 | `updated_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `idx_system_configs_key`: `CREATE INDEX idx_system_configs_key ON public.system_configs USING btree (config_key)`
  - `system_configs_config_key_key`: `CREATE UNIQUE INDEX system_configs_config_key_key ON public.system_configs USING btree (config_key)`
  - `system_configs_pkey`: `CREATE UNIQUE INDEX system_configs_pkey ON public.system_configs USING btree (id)`

#### Bảng `notifications`

- **JPA Entity:** [`Notification`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/Notification.java)
- **Mô tả:** Hộp thư thông báo In-App cho người dùng (39 loại sự kiện), có partial index `idx_notifications_user_unread` tối ưu truy vấn badge chưa đọc và `action_url` điều hướng thẳng màn hình xử lý.
- **Quy mô:** `10` cột · `1` khóa ngoại · `4` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `title` | `character varying(200)` | Có | — | — |
| 4 | `content` | `text` | Có | — | — |
| 5 | `type` | `character varying(50)` | Có | — | — |
| 6 | `priority` | `character varying(20)` | Không | `'MEDIUM'::character varying` | — |
| 7 | `action_url` | `character varying(255)` | Không | — | — |
| 8 | `is_read` | `boolean` | Không | `false` | — |
| 9 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 10 | `event_key` | `character varying(50)` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_notifications_event_key`: `CREATE INDEX idx_notifications_event_key ON public.notifications USING btree (user_id, event_key, created_at DESC)`
  - `idx_notifications_user_created`: `CREATE INDEX idx_notifications_user_created ON public.notifications USING btree (user_id, created_at DESC)`
  - `idx_notifications_user_unread`: `CREATE INDEX idx_notifications_user_unread ON public.notifications USING btree (user_id, created_at DESC) WHERE (is_read = false)`
  - `notifications_pkey`: `CREATE UNIQUE INDEX notifications_pkey ON public.notifications USING btree (id)`

#### Bảng `notification_preferences`

- **JPA Entity:** [`NotificationPreference`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/notification/entity/NotificationPreference.java)
- **Mô tả:** Tùy chỉnh cá nhân hóa thông báo từng người dùng: bật/tắt theo kênh (Web/Email/Push), khung giờ yên lặng (`21:00–07:00`), hạn mức Push/ngày và cấu hình từng sự kiện (`events` JSONB).
- **Quy mô:** `10` cột · `1` khóa ngoại · `1` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `user_id` | `uuid` | Có | — | FK → `users.id`, **PK** |
| 2 | `quiet_hours_enabled` | `boolean` | Có | `true` | — |
| 3 | `quiet_hours_start` | `time without time zone` | Có | `'21:00:00'::time without time zone` | — |
| 4 | `quiet_hours_end` | `time without time zone` | Có | `'07:00:00'::time without time zone` | — |
| 5 | `max_push_per_day` | `integer` | Có | `3` | — |
| 6 | `dedupe_hours` | `integer` | Có | `12` | — |
| 7 | `push_enabled` | `boolean` | Có | `true` | — |
| 8 | `events` | `jsonb` | Có | `'{}'::jsonb` | — |
| 9 | `created_at` | `timestamp with time zone` | Có | `now()` | — |
| 10 | `updated_at` | `timestamp with time zone` | Có | `now()` | — |

- **Chỉ mục (Indexes):**
  - `notification_preferences_pkey`: `CREATE UNIQUE INDEX notification_preferences_pkey ON public.notification_preferences USING btree (user_id)`

#### Bảng `notification_deliveries`

- **JPA Entity:** [`NotificationDelivery`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/notification/entity/NotificationDelivery.java)
- **Mô tả:** Nhật ký chuyển phát & hàng đợi gom bản tin sáng (Digest 08:00): theo dõi trạng thái gửi từng kênh, chống gửi trùng và đánh dấu `consumed_at` khi đã gom vào email Digest.
- **Quy mô:** `11` cột · `2` khóa ngoại · `4` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `event_key` | `character varying(50)` | Có | — | — |
| 4 | `channel` | `character varying(10)` | Có | — | — |
| 5 | `notification_id` | `uuid` | Không | — | FK → `notifications.id` |
| 6 | `dedupe_key` | `character varying(255)` | Không | — | — |
| 7 | `delivered_at` | `timestamp with time zone` | Có | `now()` | — |
| 8 | `title` | `character varying(255)` | Không | — | — |
| 9 | `content` | `text` | Không | — | — |
| 10 | `action_url` | `character varying(500)` | Không | — | — |
| 11 | `consumed_at` | `timestamp with time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_notif_deliveries_daily`: `CREATE INDEX idx_notif_deliveries_daily ON public.notification_deliveries USING btree (user_id, channel, delivered_at DESC)`
  - `idx_notif_deliveries_dedupe`: `CREATE INDEX idx_notif_deliveries_dedupe ON public.notification_deliveries USING btree (user_id, event_key, delivered_at DESC)`
  - `idx_notif_deliveries_deferred`: `CREATE INDEX idx_notif_deliveries_deferred ON public.notification_deliveries USING btree (user_id, channel, delivered_at DESC) WHERE (consumed_at IS NULL)`
  - `notification_deliveries_pkey`: `CREATE UNIQUE INDEX notification_deliveries_pkey ON public.notification_deliveries USING btree (id)`

#### Bảng `push_subscriptions`

- **JPA Entity:** [`PushSubscription`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/notification/entity/PushSubscription.java)
- **Mô tả:** Lưu VAPID Web Push subscription (`endpoint`, `p256dh`, `auth`) theo từng trình duyệt/thiết bị để đẩy thông báo OS ngay cả khi đóng tab.
- **Quy mô:** `8` cột · `1` khóa ngoại · `3` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `endpoint` | `text` | Có | — | UNIQUE |
| 4 | `p256dh` | `text` | Có | — | — |
| 5 | `auth` | `text` | Có | — | — |
| 6 | `user_agent` | `character varying(255)` | Không | — | — |
| 7 | `created_at` | `timestamp with time zone` | Có | `now()` | — |
| 8 | `last_used_at` | `timestamp with time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `idx_push_subscriptions_user`: `CREATE INDEX idx_push_subscriptions_user ON public.push_subscriptions USING btree (user_id)`
  - `push_subscriptions_endpoint_key`: `CREATE UNIQUE INDEX push_subscriptions_endpoint_key ON public.push_subscriptions USING btree (endpoint)`
  - `push_subscriptions_pkey`: `CREATE UNIQUE INDEX push_subscriptions_pkey ON public.push_subscriptions USING btree (id)`

#### Bảng `todo_completions`

- **JPA Entity:** [`TodoCompletion`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/TodoCompletion.java)
- **Mô tả:** Ghi nhận trạng thái đánh dấu 'Xong' của người dùng trên các đầu việc hệ thống sinh tự động tại màn hình *Cần làm (Todo Inbox)*.
- **Quy mô:** `3` cột · `1` khóa ngoại · `1` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `user_id` | `uuid` | Có | — | FK → `users.id`, **PK** |
| 2 | `todo_id` | `character varying(50)` | Có | — | **PK** |
| 3 | `completed_at` | `timestamp with time zone` | Không | `now()` | — |

- **Chỉ mục (Indexes):**
  - `todo_completions_pkey`: `CREATE UNIQUE INDEX todo_completions_pkey ON public.todo_completions USING btree (user_id, todo_id)`

#### Bảng `todo_custom_tasks`

- **JPA Entity:** [`TodoCustomTask`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/TodoCustomTask.java)
- **Mô tả:** Đầu việc cá nhân do người dùng tự tạo thêm trên màn hình *Cần làm* (tiêu đề, hạn chót, mức ưu tiên, trạng thái hoàn thành).
- **Quy mô:** `10` cột · `1` khóa ngoại · `2` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `character varying(64)` | Có | — | **PK** |
| 2 | `user_id` | `uuid` | Có | — | FK → `users.id` |
| 3 | `title` | `character varying(255)` | Có | — | — |
| 4 | `description` | `text` | Không | — | — |
| 5 | `urgency` | `character varying(20)` | Có | `'today'::character varying` | — |
| 6 | `module` | `character varying(20)` | Có | `'system'::character varying` | — |
| 7 | `action_url` | `character varying(255)` | Không | — | — |
| 8 | `action_label` | `character varying(100)` | Không | — | — |
| 9 | `due_date` | `character varying(50)` | Không | — | — |
| 10 | `created_at` | `timestamp without time zone` | Có | `now()` | — |

- **Chỉ mục (Indexes):**
  - `idx_todo_custom_tasks_user`: `CREATE INDEX idx_todo_custom_tasks_user ON public.todo_custom_tasks USING btree (user_id, created_at DESC)`
  - `todo_custom_tasks_pkey`: `CREATE UNIQUE INDEX todo_custom_tasks_pkey ON public.todo_custom_tasks USING btree (id)`

#### Bảng `audit_logs`

- **JPA Entity:** [`AuditLog`](file:///Users/sang/Projects/App/act-hkt-2026/hkt/backend/core-service/src/main/java/com/act/pulse/modules/attendance/entity/AuditLog.java)
- **Mô tả:** Nhật ký kiểm toán tổng thể toàn hệ thống dạng **Append-Only** (chặn mọi thao tác sửa/xóa HTTP 405), ghi nhận `actor_id`, `action`, `entity_type`, `entity_id`, `before_data`, `after_data`, `ip_address`.
- **Quy mô:** `13` cột · `1` khóa ngoại · `1` chỉ mục

| # | Tên cột | Kiểu dữ liệu | NOT NULL | Mặc định (Default) | Ràng buộc (PK / FK / Unique) |
|---|---|---|---|---|---|
| 1 | `id` | `uuid` | Có | `uuid_generate_v4()` | **PK** |
| 2 | `action` | `character varying(100)` | Có | — | — |
| 3 | `entity_name` | `character varying(100)` | Có | — | — |
| 4 | `entity_id` | `character varying(100)` | Không | — | — |
| 5 | `user_id` | `uuid` | Không | — | FK → `users.id` |
| 6 | `user_code` | `character varying(50)` | Không | — | — |
| 7 | `user_name` | `character varying(150)` | Không | — | — |
| 8 | `old_value` | `text` | Không | — | — |
| 9 | `new_value` | `text` | Không | — | — |
| 10 | `reason` | `text` | Không | — | — |
| 11 | `ip_address` | `character varying(50)` | Không | — | — |
| 12 | `created_at` | `timestamp with time zone` | Không | `now()` | — |
| 13 | `updated_at` | `timestamp(6) without time zone` | Không | — | — |

- **Chỉ mục (Indexes):**
  - `audit_logs_pkey`: `CREATE UNIQUE INDEX audit_logs_pkey ON public.audit_logs USING btree (id)`

---

## 5. Dòng Thời Gian Tiến Hóa Schema Qua 92 Flyway Migrations (`V1` → `V92`)

| Giai đoạn | Khoảng phiên bản | Nội dung chính đã áp dụng vào DB |
|---|---|---|
| **1. Khởi tạo lõi & Nghiệp vụ nền** | `V1` – `V8_1` | Khởi tạo schema dùng chung (`users`, `teams`, `attendance_logs`, `requests`, `rules`, `rule_versions`, `audit_logs`, `face_profiles`, `devices`), bổ sung `leave_types`, `leave_ledger`, `shifts`, vị trí chức danh & cây báo cáo. |
| **2. Bảng công, Khiếu nại & Đơn từ nâng cao** | `V9` – `V29` | Bổ sung `timesheets`, `timesheet_cells`, `timesheet_audit_logs`, `timesheet_disputes`, `todo_completions`, `request_attachments`, `end_date` nghỉ nhiều ngày, ca ưu tiên theo nhóm/người dùng và ngày lễ theo khoảng. |
| **3. Hệ thống OKR hoàn chỉnh (Form 4 Box)** | `V30` – `V40`, `V61` – `V65` | Mở rộng `okr_reviews` đủ 4 Box & Self Proposal, thêm `okr_checkins`, `okr_checkin_attachments`, `okr_midyear_reviews`, `okr_audit_logs`, mục tiêu công ty 20%, báo cáo HR cutoff + ghi chú HR, OKR cấp cao & partial unique index 1 chu kỳ active. |
| **4. Bảo mật Passkey, Thiết bị & AI Face 4 mắt** | `V43` – `V53`, `V68`, `V72`, `V75` – `V78` | Bổ sung `dispute_attachments`, `webauthn_challenges`, `passkey_credentials`, cấu hình mạng/GPS văn phòng, `face_enrollment_requests` (duyệt mặt 4 mắt xóa ảnh thô) và chuẩn hóa `device_fingerprint` (`deviceKey`). |
| **5. Thông báo đa kênh & Todo cá nhân** | `V54` – `V59`, `V66` – `V67`, `V82` – `V84` | Thêm `notification_preferences`, `notification_deliveries`, `push_subscriptions`, `todo_custom_tasks`, `system_configs` (cấu hình Gmail động), `users.theme` và hạn mức Push riêng cho Quản lý. |
| **6. Sổ phép, Org Chart 21 nhóm & Tinh gọn Rule** | `V60`, `V69` – `V74`, `V79` – `V81`, `V85` – `V92` | Partial unique email cho user active, `leave_balance_snapshot`, liên kết `leave_ledger.request_id`, nạp cây 21 nhóm theo Org Chart, tách vai trò `HR` vs `HR_MANAGER`, bổ sung `employment_type` và dọn sạch rule thừa (còn đúng 13 rule chuẩn). |
