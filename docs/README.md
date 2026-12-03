# Hệ Thống Quản Lý Nhân Sự & Đánh Giá Hiệu Suất ACT-HKT 2026
## Tài Liệu Đặc Tả Nghiệp Vụ, Kiến Trúc & Hướng Dẫn Phát Triển Cho Toàn Dự Án

> **Dự án:** ACT Hackathon 2026  
> **Phiên bản:** v2.2.0 Production-Ready Architecture  
> **Nguyên tắc cốt lõi:**
> 1. Hợp nhất Chấm công, Đơn từ & OKR trên một nền tảng duy nhất (ACT-HKT 2026).
> 2. 100% quy tắc nghiệp vụ cấu hình động qua Rule Engine (13 quy tắc, Versioning, Rollback, hộp thoại xác nhận khi lưu — không có dry-run).
> 3. Chấm công 5 lớp xác thực song song: nhận diện khuôn mặt + liveness, thiết bị đã đăng ký, WiFi nội bộ, Geofence 150m, đúng ca.
> 4. Đăng nhập bằng **tài khoản nội bộ** (HR cấp → email kích hoạt → bắt buộc đổi mật khẩu → đăng ký khuôn mặt); vai trò tự xác định từ tài khoản — không chọn vai trò.
> 5. Gửi email thông báo thật qua Gmail SMTP doanh nghiệp.

---

## 📚 Bản Đồ Danh Mục Tài Liệu Kỹ Thuật (Sequential Documentation Index)

Danh mục toàn bộ 28 tài liệu kỹ thuật và đặc tả nghiệp vụ của hệ thống được đánh chỉ số tuần tự, không trùng lặp, chia thành 3 nhóm chuyên biệt:

### 📑 Nhóm 1: Nghiệp Vụ & Đặc Tả Yêu Cầu Sản Phẩm (Business Specifications - BA/PO)

| Index | Tên Tệp Tài Liệu | Nội Dung Trọng Tâm & Nghiệp Vụ |
|:---:|---|---|
| **01** | [01-business-shared-core.md](01-business-shared-core.md) | Nền tảng dùng chung: đăng nhập tài khoản nội bộ (Non-SSO) + vai trò tự xác định, FaceProfile (không lưu ảnh thô), 2 thiết bị, Todo Inbox (S02), thông báo đa kênh & Command Palette Ctrl+K (S03). |
| **02** | [02-business-attendance-time-tracking.md](02-business-attendance-time-tracking.md) | Bài toán 1 Chấm công: 5 lớp xác thực song song (khuôn mặt + liveness · thiết bị · mạng · GPS · ca), 8 loại nghỉ, Quota Engine, số dư phép & sổ cái phép, lưới bảng công 53 cột chuẩn Excel ACT. |
| **03** | [03-business-okr-performance.md](03-business-okr-performance.md) | Bài toán 2 Quản trị OKR & Đánh giá hiệu suất: Chu kỳ 4 giai đoạn, Form 4 Box (20% Company + 80% Individual), Thang điểm 1-5 nguyên ở tầng nhóm, Báo cáo 9 trường chuẩn HR và Calibration Board. |
| **04** | [04-business-convenience-features.md](04-business-convenience-features.md) | 15 tính năng tiện ích theo vai trò (C1–C15): Todo Inbox, nhắc việc theo actor, Ctrl+K, sửa bảng công tại chỗ, duyệt hàng loạt, cấu hình quy định, chấm công 1 chạm + khuôn mặt… |
| **05** | [05-business-data-model.md](05-business-data-model.md) | Mô hình dữ liệu nghiệp vụ tổng thể: Sơ đồ thực thể quan hệ (ERD), từ điển dữ liệu các bảng Core, Attendance, Leave, OKR, Audit Log và pgvector. |
| **06** | [06-business-rule-builder.md](06-business-rule-builder.md) | Đặc tả Trình cấu hình quy định (Rule Builder): S16/S17, 13 luật chấm công/phép, Versioning, Rollback, xác nhận khi lưu (không dry-run) và trang tra cứu nội quy S19. |
| **07** | [07-business-mobile-punch.md](07-business-mobile-punch.md) | Đặc tả chấm công trên điện thoại (S05m): web responsive — không có app riêng; camera + khuôn mặt + liveness, 1 chạm < 4s, offline 24h và đồng bộ khi có mạng. |
| **08** | [08-business-tasks-checklist.md](08-business-tasks-checklist.md) | Danh mục bảng kiểm tra nhiệm vụ chi tiết (Checklist P0/P1/P2) phân theo từng giai đoạn phát triển và tiêu chí nghiệm thu acceptance criteria. |
| **09** | [09-business-ba-po-guidelines.md](09-business-ba-po-guidelines.md) | Hướng dẫn cho BA & PO: hành trình người dùng 2 module, 15 tính năng C1–C15, 28 quyết định đã chốt và tiêu chí nghiệm thu. |
| **10** | [10-business-feature-comments.md](10-business-feature-comments.md) | Tổng hợp các ý kiến đóng góp, phản hồi người dùng và ghi chú mở rộng nghiệp vụ cho các chu kỳ cập nhật tiếp theo. |

---

### 💻 Nhóm 2: Kiến Trúc Kỹ Thuật & Triển Khai Hệ Thống (Technical & Engineering Specifications)

> Nhóm 2 mô tả kiến trúc kỹ thuật do team backend duy trì. Khi có điểm mâu thuẫn về **nghiệp vụ**, Nhóm 1 (01–09) là nguồn sự thật.

| Index | Tên Tệp Tài Liệu | Nội Dung Trọng Tâm & Dịch Vụ Đảm Nhiệm |
|:---:|---|---|
| **11** | [11-tech-architecture-overview.md](11-tech-architecture-overview.md) | Kiến trúc tổng thể hệ thống (C4 Model): Sơ đồ microservices, công nghệ Java Spring Boot + Python FastAPI + React TS + Postgres pgvector + Redis, luồng dữ liệu trung tâm. |
| **12** | [12-tech-auth-user-management.md](12-tech-auth-user-management.md) | Kỹ thuật xác thực người dùng: JWT lifecycle, rate limit, Gmail SMTP, API tạo/import nhân sự và Face Enrollment. |
| **13** | [13-tech-attendance-checkin.md](13-tech-attendance-checkin.md) | Thuật toán chấm công bảo mật 5 lớp: AI Face Embedding 512D + Liveness detection, Công thức khoảng cách Haversine Geofence, Xác thực WiFi BSSID/IP, Đồng bộ NTP Server Time. |
| **14** | [14-tech-requests-approval-workflow.md](14-tech-requests-approval-workflow.md) | Kỹ thuật workflow duyệt đơn: State machine 4 loại đơn, Bộ kiểm tra hạn ngạch (Quota Engine), Ma trận duyệt động (Default vs Custom), Cơ chế Auto-escalation SLA 48h. |
| **15** | [15-tech-leave-balance-accrual.md](15-tech-leave-balance-accrual.md) | Thuật toán tích lũy phép tự động: Tích lũy +1 ngày vào ngày 15 hàng tháng, Phép chức vụ (+3) & thâm niên (+1/2 năm), Ứng trước phép (Advance), Cronjob dọn phép tồn 01/04 & 01/07. |
| **16** | [16-tech-timesheet-payroll-export.md](16-tech-timesheet-payroll-export.md) | Kỹ thuật bảng công + sửa ô có audit trail + khiếu nại 2 ngày + khóa kỳ công & xuất Excel. **Cần đồng bộ: doc ghi 45 cột, nghiệp vụ chốt 53 cột — xem `23-tech-gap-map` C-02.** |
| **17** | [17-tech-okr-performance-appraisal.md](17-tech-okr-performance-appraisal.md) | Kỹ thuật phân hệ OKR: Form 4 Box, pipeline phê duyệt 5 bước, báo cáo HR 9 trường. **Cần đồng bộ: doc còn xếp loại A/B/C/D + Calibration Board, nghiệp vụ đã bỏ — xem `23-tech-gap-map` C-03.** |
| **18** | [18-tech-rule-engine-configuration.md](18-tech-rule-engine-configuration.md) | Kiến trúc Rule Engine: phân tích cú pháp AST, quản lý phiên bản (version hash), rollback trong 1 click và cache Redis. |
| **19** | [19-tech-notifications-todo-inbox.md](19-tech-notifications-todo-inbox.md) | Kỹ thuật Notification Engine & Todo Inbox S02: WebSocket thời gian thực, Ma trận 17 sự kiện thông báo, Digest email 8h00 sáng, Thuật toán Command Palette Ctrl+K (S03) fuzzy search. |
| **20** | [20-tech-api-spec-and-db-schema.md](20-tech-api-spec-and-db-schema.md) | Toàn văn DDL Cơ sở dữ liệu vật lý (PostgreSQL 16 + pgvector) và Danh mục toàn bộ hơn 60+ RESTful API Endpoints cho các phân hệ Core, Attendance, Leave, OKR, Admin. |
| **21** | [21-tech-code-conventions.md](21-tech-code-conventions.md) | Quy ước mã nguồn doanh nghiệp: Cấu trúc thư mục repository (`hkt/`), Chuẩn đặt tên Clean Architecture, Exception handling, Cấu hình bảo mật Spring Security và UI Theme tokens. |
| **22** | [22-system-changelog-and-status-tracker.md](22-system-changelog-and-status-tracker.md) | **Tài liệu quản trị trạng thái & nhật ký thay đổi dự án (Living Changelog)**: Cập nhật liên tục toàn bộ các thay đổi Business, Technical, Features, API và Ma trận tiến độ thực tế. |
| **23** | [23-tech-gap-map.md](23-tech-gap-map.md) | **Bản đồ chênh lệch giữa tài liệu kỹ thuật (11–22) + mã nguồn `hkt/` và nghiệp vụ đã chốt (01–09)**: 19 mâu thuẫn trực tiếp · 8 nhóm nghiệp vụ còn thiếu · 14 chỗ code đang theo bản cũ · thứ tự ưu tiên xử lý. |
| **24** | [24-review-pr.md](24-review-pr.md) | Đánh giá PR và các điểm cần sửa trước khi merge. |
| **25** | [25-execution-plan-nghia.md](25-execution-plan-nghia.md) | Kế hoạch thực thi 21 task (C + D + E) bám theo `task-tracking.xlsx`. |
| **26** | [26-design-system-rules.md](26-design-system-rules.md) | **Quy tắc design system cho 3 theme**: nút (primary/secondary/outline/danger/success/ghost), tab & segmented control, badge trạng thái, form, card/bảng/modal, rail, checklist trước khi merge. |
| **27** | [27-tech-security-hardening.md](27-tech-security-hardening.md) | **Gia cố bảo mật (2026-11-29)**: reset mật khẩu OTP thật, chặn IDOR đổi mật khẩu, JWT `typ` access/refresh, CORS & security headers/CSP, xác thực HS512 cho AI Face, strip token nội bộ ở Nginx, bind `127.0.0.1`, tắt Swagger mặc định, biến `JWT_SECRET`/`INTERNAL_API_TOKEN` — kèm hướng dẫn nâng cấp & kiểm thử. |

### 👥 Nhóm 3: Hướng Dẫn Sử Dụng Cho Người Dùng Cuối

| Index | Tên Tệp Tài Liệu | Nội Dung Trọng Tâm |
|:---:|---|---|
| **28** | [28-user-guide.md](28-user-guide.md) | Hướng dẫn dành cho **nhân viên · quản lý · HR** dùng hệ thống hằng ngày: quy trình đăng nhập lần đầu, chấm công 5 lớp, gửi 4 loại đơn từ, xem phép & bảng công, thiết lập & tự đánh giá OKR, duyệt đơn/OKR, quản trị nhân sự, cấu hình quy định, cùng mục **xử lý sự cố thường gặp** và bảng thuật ngữ. |

> 📖 **Đây là tài liệu để đào tạo người dùng và gửi cho họ đọc** — khác hoàn toàn với Nhóm 1 (đặc tả nghiệp vụ cho BA/PO) và Nhóm 2 (kiến trúc cho developer).

> ⚠️ **Đọc `23-tech-gap-map.md` trước khi code.** Nhóm 2 đang mô tả một hệ thống khác với hệ thống đã chốt (45 cột, xếp loại A/B/C/D, dry-run, ủy quyền, 1 thiết bị, Keycloak…). Khi có mâu thuẫn, **Nhóm 1 (01–09) là nguồn sự thật**. *Phần đăng nhập đã đồng thuận: cả hai đều là Non-SSO — chỉ còn gỡ Keycloak + đồng bộ TTL token.*

---

## 🚀 Hướng Dẫn Dành Cho AI Agent & Developer Bắt Đầu Triển Khai
1. **Khảo sát giao diện:** Mở tệp [mockups/index.html](../mockups/index.html) trên trình duyệt để đối chiếu 45 màn hình trực quan từ S00 đến S46.
2. **Khởi động môi trường phát triển cục bộ:** Chạy script `./start-dev.sh` tại thư mục gốc để khởi chạy toàn bộ 6 dịch vụ hệ thống (PostgreSQL, Redis, Keycloak, Spring Boot Core, FastAPI AI Face, React Frontend).
3. **Khởi tạo cơ sở dữ liệu:** Đọc kỹ [20-tech-api-spec-and-db-schema.md](20-tech-api-spec-and-db-schema.md) để chạy các câu lệnh DDL tạo bảng và quan hệ Foreign Key.
4. **Theo dõi tiến độ dự án (3 Tabs chuyên biệt):** Tệp Excel [`ACT_HR_2026_Project_Tracking.xlsx`](../ACT_HR_2026_Project_Tracking.xlsx) được chia thành 3 tab độc lập:
   * **Tab 1 — Nền Tảng Dùng Chung:** Đăng nhập tài khoản nội bộ (HR cấp → email kích hoạt → đổi mật khẩu → đăng ký khuôn mặt) + vai trò tự xác định, FaceProfile, Todo Inbox, Command Palette Ctrl+K, thông báo, Rule Engine (13 luật, Versioning, Rollback, xác nhận khi lưu), tổ chức linh hoạt và audit log.
   * **Tab 2 — Chấm Công & Đơn Từ:** Chấm công 1 chạm trên web responsive + khuôn mặt/liveness, WiFi/Geofence, 4 loại đơn từ, Quota engine, ma trận duyệt động, Auto-escalation SLA 48h, phép năm & luật phép tồn, bảng công 53 cột, sửa ô tại chỗ, khiếu nại 2 ngày và khóa kỳ công.
   * **Tab 3 — Quản Trị & Đánh Giá OKR:** Thiết lập OKR đầu năm (20% Company + 80% Individual), Form 4 Box, chấm điểm 1–5 ở tầng nhóm, chu kỳ cấu hình được, quy trình 5 bước, báo cáo 9 trường; không xếp loại A/B/C/D.

---

## 🏗️ Kiến Trúc Kho Mã Nguồn & Cấu Trúc Dự Án (Repository Structure)

Toàn bộ mã nguồn hệ thống được đặt tập trung trong thư mục **`hkt/`**, phân tách rành mạch giữa 2 dịch vụ Backend (Java Spring Boot Core & Python AI Face Service), 1 ứng dụng Frontend phân chia module theo Sidebar Menu và tầng DevOps (Docker + Kubernetes):

```
act-hkt-2026/
├── start-dev.sh                    # 🚀 Script khởi chạy toàn bộ hệ thống ở Local trong 1 chạm
├── ACT_HR_2026_Project_Tracking.xlsx # Bảng theo dõi tiến độ chi tiết hàng trăm tính năng cho QA/Dev
├── docs/                           # 28 Tài liệu Markdown đặc tả kiến trúc & nghiệp vụ (01 -> 28)
├── mockups/index.html              # 45 Màn hình UI Mockup hoàn chỉnh
└── hkt/                            # 🚀 Toàn bộ source codes Backend & Frontend
    ├── backend/
    │   ├── core-service/           # Java Spring Boot 3 (ACT-HKT Core: Auth, Attendance & OKR)
    │   │   ├── src/main/java/com/act/pulse/
    │   │   │   ├── PulseApplication.java
    │   │   │   ├── common/         # BaseEntity, ApiResponse, GlobalExceptionHandler
    │   │   │   ├── config/         # Security, Redis, Mail, Swagger
    │   │   │   └── modules/        # 3 Modules chuẩn hóa (controller, service, repository, entity, dto):
    │   │   │       ├── auth/       # Xác thực, đổi mật khẩu lần đầu, phân quyền
    │   │   │       ├── attendance/ # Chấm công, đơn từ, sổ phép, bảng công 53 cột
    │   │   │       └── okr/        # Form 4 Box, thang điểm 1-5, báo cáo HR 9 trường
    │   │   ├── src/main/resources/ # application.yml & db/migration
    │   │   ├── pom.xml             # Maven dependencies (pulse-core-service)
    │   │   └── Dockerfile          # Multi-stage Eclipse Temurin 21
    │   │
    │   └── ai-face-service/        # Python FastAPI (Face Recognition, Liveness, OCR & Vector Search)
    │       ├── app/
    │       │   ├── main.py         # FastAPI entrypoint (/verify, /enroll)
    │       │   ├── api/v1/         # Endpoints
    │       │   ├── core/           # App configuration & pgvector connection
    │       │   ├── models/         # Pydantic schemas & Vector models
    │       │   └── services/       # Face detection, embedding & anti-spoofing
    │       ├── requirements.txt    # FastAPI, OpenCV, MediaPipe, pgvector
    │       └── Dockerfile          # Python 3.11 slim
    │
    ├── frontend/                   # Vite + React 18 + TypeScript + TailwindCSS
    │   ├── src/
    │   │   ├── config/             # sidebar.config.ts (Định nghĩa menu chuẩn theo mockup)
    │   │   ├── components/layout/  # Sidebar.tsx, Rail, Header
    │   │   ├── modules/            # Phân rã theo menu tính năng trên Sidebar:
    │   │   │   ├── attendance/     # checkin, calendar, timesheet, requests, approvals, leaves, rules
    │   │   │   ├── okr/            # dashboard, my-okr, approvals, assessment, calibration, reports
    │   │   │   └── shared/         # auth, todo, admin, notifications
    │   │   ├── services/           # Axios API clients
    │   │   ├── types/              # TypeScript domain models
    │   │   └── utils/              # Helper formatters
    │   ├── package.json
    │   ├── vite.config.ts
    │   └── Dockerfile
    │
    └── deploy/
        ├── docker/
        │   └── docker-compose.yml  # Local All-in-One: Postgres (pgvector), Redis, Keycloak, Core, AI, Frontend
        └── k8s/base/               # Kubernetes Manifests: Deployments, Services, Ingress, Kustomization
```
