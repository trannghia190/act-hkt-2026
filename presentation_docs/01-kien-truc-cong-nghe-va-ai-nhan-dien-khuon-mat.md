# 01. Kiến Trúc Hệ Thống, Công Nghệ & Chuyên Sâu AI Nhận Diện Khuôn Mặt

> **Dự án:** ACT-HKT 2026 (ACT PULSE) — Hệ thống Quản trị Nhân sự Nội bộ Ascend Tech
> **Nhánh đối chiếu:** `main` (commit `21871ea`)

---

## Phần I. Cấu Trúc Thư Mục Dự Án (Monorepo Structure)

Toàn bộ dự án được tổ chức theo mô hình **Monorepo** rõ ràng, tách biệt rạch ròi giữa lõi nghiệp vụ, microservice AI sinh trắc học, giao diện người dùng, hạ tầng triển khai và bộ kiểm thử tự động:

```text
act-hkt-2026/
├── hkt/
│   ├── backend/
│   │   ├── core-service/              # Spring Boot 3.3.4 (Java 21) — Modular Monolith nghiệp vụ lõi
│   │   │   ├── pom.xml
│   │   │   └── src/main/
│   │   │       ├── java/com/act/pulse/
│   │   │       │   ├── PulseApplication.java       # Khởi chạy & khóa múi giờ Asia/Ho_Chi_Minh (UTC+7)
│   │   │       │   ├── common/                     # BaseEntity, ApiResponse, EmailService, SystemConfig, Roles, JWT
│   │   │       │   ├── config/                     # SecurityConfig, AsyncConfig, GlobalExceptionHandler
│   │   │       │   └── modules/
│   │   │       │       ├── auth/                   # 7 Controllers: Auth, Org, Import, FaceAdmin, Todo, Cron, SystemConfig
│   │   │       │       ├── attendance/             # 9 Controllers: Check-in 5 lớp, Request, Leave, Timesheet 53 cột, Rules, Devices, WebAuthn, Disputes
│   │   │       │       ├── okr/                    # 4 Controllers: OKR, Cycles, Check-in, Mid-Year + 4 Cron Jobs
│   │   │       │       └── notification/           # 1 Controller + Dispatcher đa kênh (Web/Email/Push) + 3 Cron Jobs
│   │   │       └── resources/
│   │   │           ├── application.yml
│   │   │           └── db/migration/               # 92 file SQL Flyway (V1 → V92) quản lý 41 bảng CSDL
│   │   │
│   │   └── ai-face-service/           # Python 3.11 FastAPI — Microservice AI Nhận diện Khuôn mặt
│   │       ├── app/main.py            # Toàn bộ pipeline YuNet + SFace ONNX + Liveness + Mask Check + pgvector
│   │       ├── models/                # Tự tải YuNet (2023mar) & SFace (2021dec) ONNX khi khởi động
│   │       ├── requirements.txt
│   │       └── Dockerfile
│   │
│   ├── frontend/                      # React 18 + TypeScript + Vite 5 + Tailwind CSS 3 SPA
│   │   ├── nginx.conf                 # Reverse proxy + Security Headers + CSP + Chặn /ai-face/internal/
│   │   ├── public/
│   │   │   ├── sw.js                  # Service Worker xử lý Web Push Notification (VAPID)
│   │   │   └── theme-init.js          # Khởi tạo theme trước khi render (tuân thủ CSP không dùng inline script)
│   │   └── src/
│   │       ├── App.tsx & AppRoutes.tsx
│   │       ├── components/            # Layout (Sidebar, Header, MobileBottomNav, CommandPalette, ThemeSwitcher, EnterpriseGmailModal)
│   │       ├── modules/               # auth/, shared/ (todo, admin, notifications), attendance/, okr/, account/
│   │       ├── services/              # authSession.ts, authFetch.ts (auto-refresh JWT), api.client.ts
│   │       ├── theme/                 # 3 theme runtime: Ascend Clean, Midnight Rail, Bento Studio
│   │       └── utils/                 # roles.ts, deviceIdentity.ts, push.ts, export.utils.ts
│   │
│   └── deploy/
│       ├── docker/docker-compose.yml  # 5 core services + 2 profile (Caddy TLS & Cloudflare Tunnel)
│       └── k8s/base/                  # Kustomize manifests (namespace: act-hr-system)
│
├── tests/                             # Bộ kiểm thử đa tầng (12 JUnit + 55 API Python + 19 UI/Playwright + 9 Robot Suites + 6 Excel)
├── docs/                              # Tài liệu phân tích nghiệp vụ, kỹ thuật & proposal Hackathon
├── mockups/deck/                      # Slide deck HTML bản động (live.html) & bản tĩnh (index.html) kèm 24 ảnh chụp thật
├── presentation_docs/                 # Bộ tài liệu ôn tập & thuyết trình Hackathon
├── run-local.sh                       # Script chạy toàn bộ hệ thống từ source tại local
└── deploy-server.sh                   # Script deploy 1 lệnh lên server production (Docker + Auto SSL / Cloudflare Tunnel)
```

---

## Phần II. Kiến Trúc Tổng Thể (High-Level System Architecture)

Hệ thống được thiết kế theo mô hình **Modular Monolith kết hợp Specialized AI Microservice**:
- Toàn bộ nghiệp vụ nhân sự (Chấm công, Nghỉ phép, Bảng công, Quy tắc động, OKR, Thông báo) nằm chung trong **Core Service (Spring Boot 3)** để đảm bảo tính toàn vẹn giao dịch ACID (Database Transaction), chia sẻ chung 1 bảng `audit_logs`, 1 màn hình `Todo Inbox` và tránh độ phức tạp phân tán không cần thiết.
- **Duy nhất phần Nhận diện Khuôn mặt AI** được tách thành microservice độc lập (`ai-face-service` viết bằng Python FastAPI) nhằm:
  1. Tận dụng hệ sinh thái Computer Vision chuẩn công nghiệp của Python (`OpenCV`, `NumPy`, `ONNX`).
  2. **Cô lập rủi ro & độc lập mở rộng (Scale independently):** Nếu hệ thống AI cần nâng cấp model hoặc chịu tải cao vào khung giờ cao điểm 08:30 sáng, lõi nghiệp vụ nhân sự/lương/OKR hoàn toàn không bị ảnh hưởng.
  3. **Hiện thực hóa triết lý cốt lõi:** *"AI không quyết định lương hay đánh giá nhân sự — AI chỉ trả về điểm tương đồng khuôn mặt; quyết định đạt hay không vẫn do Rule Engine tất định của Core Service."*

```mermaid
flowchart TB
    subgraph Clients["Người dùng cuối (Web Responsive — Không cần cài App)"]
        Desktop["Desktop Browser (Chrome / Safari / Edge)"]
        Mobile["Mobile Browser (Safari / Chrome + Web Push SW)"]
    end

    subgraph Edge["Tầng Biên & Bảo Mật"]
        Caddy["Caddy TLS (HTTPS Auto Let's Encrypt)\nhoặc Cloudflare Tunnel"]
        Nginx["Nginx Reverse Proxy (Port 80/3000)\n• CSP & Security Headers\n• Strip X-Internal-Token\n• Block /ai-face/internal/* → 404"]
    end

    subgraph AppTier["Tầng Ứng Dụng"]
        Core["Core Service (Spring Boot 3.3.4 · Java 21 · :8080)\n• Auth / JWT HS512 / WebAuthn Passkey\n• Attendance 5-Layer · Leave Ledger · Timesheet 53-Col\n• Dynamic Rule Engine (13 Rules)\n• OKR 4-Box Lifecycle · Unified Todo\n• Async Notification Dispatcher + 13 Cron Jobs"]
        AI["AI Face Service (FastAPI · Python 3.11 · :8000)\n• OpenCV YuNet (Face Detection)\n• OpenCV SFace ONNX (128D Embedding)\n• 3-Frame Motion Liveness + Mask Check\n• 1:1 Verify & 1:N Proxy Punch Detection"]
    end

    subgraph DataTier["Tầng Dữ Liệu & Dịch Vụ Ngoài"]
        PG[("PostgreSQL 16 + pgvector\n41 bảng · 92 Flyway Migrations\nface_profiles vector(512)")]
        Redis[("Redis 7\nCache & Session Support")]
        SMTP["Gmail SMTP (STARTTLS :587)\n& Web Push (VAPID ES256)"]
    end

    Desktop & Mobile --> Caddy --> Nginx
    Nginx -- "/ (SPA Static)" --> Desktop
    Nginx -- "/api/v1/*" --> Core
    Nginx -- "/ai-face/api/v1/*" --> AI
    Core <-- "X-Internal-Token (HMAC)\n/internal/face/* & /verify-json" --> AI
    Core --> PG
    Core --> Redis
    Core -- "Async ThreadPool" --> SMTP
    AI -- "asyncpg (pgvector)\n+ SQLite Cache" --> PG
```

---

## Phần III. Ngăn Xếp Công Nghệ & Các Quyết Định Kỹ Thuật Nổi Bật

### 1. Backend Core Service (`hkt/backend/core-service`)
- **Nền tảng:** Java 21 + Spring Boot `3.3.4` + Maven.
- **Cơ sở dữ liệu:** PostgreSQL 16 (`pgvector/pgvector:pg16`), Hibernate/JPA + **Flyway** quản lý chặt chẽ **92 migration (`V1` → `V92`)** với **41 bảng**.
- **Đồng bộ Múi giờ Tuyệt đối (UTC+7):** `PulseApplication.main()` khóa `TimeZone.setDefault(Asia/Ho_Chi_Minh)` trước khi Spring khởi tạo, đồng bộ đồng thời trên JVM, Jackson JSON, JDBC Hibernate và HikariCP (`SET TIME ZONE 'Asia/Ho_Chi_Minh'`), triệt tiêu hoàn toàn lỗi lệch ngày chấm công/phép giữa server quốc tế và Việt Nam.
- **Bảo mật & Xác thực (Security Hardening):**
  - **Custom JWT HS512 (`jjwt 0.12.6`):** Access Token **15 phút** (`typ=access`, claims `uid`, `ec`, `role`, `scope`), Refresh Token **7 ngày** (`typ=refresh`, `jti`) lưu dưới dạng **SHA-256 hash** trong bảng `refresh_tokens`, hỗ trợ xoay vòng token (rotation) và thu hồi tức thì khi đổi mật khẩu, đăng xuất hoặc khóa tài khoản.
  - **Chống Bruteforce Đăng nhập:** Đếm số lần sai trong DB (`REQUIRES_NEW` transaction): sai 5 lần → khóa tạm 10 phút; sai 10 lần → khóa vĩnh viễn (cần HR mở khóa).
  - **Chống IDOR & Kiểm tra trạng thái tức thời:** `JwtAuthenticationFilter` đọc ưu tiên header `X-Auth-Token` (tránh đụng `Authorization` của proxy/ngrok), tra `UserRepository` mỗi request để chặn ngay tài khoản vừa bị khóa/nghỉ việc, và ép tài khoản `FORCE_CHANGE_PASSWORD` chỉ gọi được `/auth/*`.
  - **Mã hóa mật khẩu:** `BCryptPasswordEncoder(12)`.
  - **Passkey / WebAuthn (`com.yubico:webauthn-server-core 2.10.1`):** Dùng riêng cho đăng nhập không mật khẩu (Touch ID / Face ID / Windows Hello), `UserVerificationRequirement.REQUIRED`, challenge dùng 1 lần hết hạn sau 120 giây, hỗ trợ động nhiều origin (localhost + Cloudflare Tunnel).
- **Xử lý Bất đồng bộ & Tự động hóa:**
  - `AsyncConfig` cấu hình `notificationExecutor` (`core=2, max=8, queue=500`, `CallerRunsPolicy`, graceful shutdown 20s) tách việc gửi SMTP (~4–5s) và Web Push ra khỏi luồng HTTP chính.
  - **13 `@Scheduled` Cron Job** tự động hóa toàn diện vòng đời công, phép, OKR và thông báo (kèm cơ chế tự bù khi khởi động server).
- **Xuất Báo cáo & Thông báo:**
  - **Apache POI (`poi-ooxml 5.3.0`):** Sinh file Excel chuẩn 53 cột cho bảng công và báo cáo OKR nhiều sheet.
  - **Web Push (`dev.blanke.webpush 6.1.3`):** Đẩy thông báo OS bằng chuẩn VAPID ES256.

### 2. Frontend SPA (`hkt/frontend`)
- **Nền tảng:** React `18.3.1` + TypeScript `5.6.3` + Vite `5.4.9` + React Router `6.27` + TanStack React Query `5.59` + Tailwind CSS `3.4.14` + Lucide Icons + Leaflet `1.9.4` (bản đồ bán kính chấm công GPS).
- **Quản lý phiên thông minh (`authSession.ts` & `authFetch.ts`):**
  - Can thiệp toàn cục `window.fetch` để tự chuyển `Bearer` sang `X-Auth-Token`, chống gọi trùng `POST /auth/refresh` khi nhiều API hết hạn cùng lúc (singleton promise), phân biệt lỗi mất mạng tạm thời (không đá văng user) với token hết hạn thật sự, và đồng bộ đa tab.
- **Hệ thống 3 Theme Runtime & Responsive thật sự:**
  - 3 giao diện chuyển đổi trực tiếp không cần tải lại trang (lưu DB + localStorage): **Ascend Clean** (sáng), **Midnight Rail** (rail tối, nội dung sáng — mặc định), **Bento Studio** (nền tối).
  - Bố cục Mobile thiết kế riêng (không chỉ co nhỏ desktop): vào thẳng màn Chấm công trên điện thoại, thanh điều hướng 5 mục dưới đáy (`MobileBottomNav`), bảng 53 cột chuyển sang danh sách 2 dòng không tràn ngang trên 7 độ rộng màn hình (`320px` → `1440px`).
  - Tìm kiếm toàn cục **`Cmd+K` / `Ctrl+K` (`CommandPalette`)** hỗ trợ tìm tiếng Việt không dấu, lọc theo đúng quyền tài khoản.

### 3. Hạ Tầng Triển Khai & Bảo Mật Biên (`hkt/deploy/`)
- **Docker Compose:** 5 service cốt lõi (`postgres`, `redis`, `core-service`, `ai-face-service`, `frontend` Nginx) + 2 profile tùy chọn (`caddy` tự cấp HTTPS Let's Encrypt và `cloudflared` mở tunnel demo nhanh).
- **Cô lập mạng (Network Isolation):** Chỉ duy nhất Nginx (`frontend`) mở ra ngoài; toàn bộ DB, Redis, Core `:8080`, AI `:8000` bind chặt vào `127.0.0.1`.
- **Nginx Hardening (`nginx.conf`):**
  - Chặn tuyệt đối `location /ai-face/internal/ { return 404; }`.
  - Xóa sạch mọi header `X-Internal-Token` từ bên ngoài trước khi proxy sang AI Service.
  - Bật đầy đủ `HSTS`, `X-Frame-Options: SAMEORIGIN`, `X-Content-Type-Options: nosniff`, `Permissions-Policy` (chỉ cấp camera/GPS cho `self`) và `CSP` nghiêm ngặt (`script-src 'self'`, không cho phép inline script).
- **Sẵn sàng Kubernetes:** Có sẵn bộ manifest Kustomize tại `hkt/deploy/k8s/base/`.

---

## Phần IV. Chuyên Sâu: Hệ Thống AI Nhận Diện Khuôn Mặt & Chấm Công Sinh Trắc Học 5 Lớp

Đây là điểm sáng kỹ thuật quan trọng nhất cần làm rõ trước Ban Giám khảo cả về **thuật toán Computer Vision**, **kiến trúc tích hợp**, lẫn **bảo mật & quyền riêng tư**.

### 1. Công Nghệ & Mô Hình AI Sử Dụng (`hkt/backend/ai-face-service/app/main.py`)
- **Runtime:** Python 3.11 + FastAPI `2.1.0` + `opencv-python-headless` + `NumPy` + `asyncpg` + `pgvector`.
- **Chạy thuần CPU — Không cần GPU:** Lựa chọn cặp mô hình chính chủ nhẹ và tối ưu từ **OpenCV Zoo (ONNX)**:
  1. **Dò khuôn mặt & 5 điểm mốc (Face Detection & 5-Point Landmarks):** **YuNet ONNX** (`face_detection_yunet_2023mar.onnx`), kích thước đầu vào `320×320`, `score_threshold = 0.45`, `nms_threshold = 0.3`, `top_k = 5000`.
  2. **Trích xuất đặc trưng sinh trắc học (Face Recognition):** **SFace ONNX** (`face_recognition_sface_2021dec.onnx`), thực hiện căn chỉnh affine (`alignCrop`) khuôn mặt về kích thước chuẩn **`112×112`**, sau đó trích xuất **vector đặc trưng 128 chiều (`128D float32`)** và chuẩn hóa L2 (độ dài đơn vị `||v|| = 1`).
  3. **Tự động tải model:** Nếu chưa có file trong thư mục `models/`, service tự động tải từ OpenCV Zoo lúc khởi động (~39 MB tổng cộng).

### 2. Pipeline Xử Lý Ảnh & Các Cổng Kiểm Soát Chất Lượng (CV Pipeline)

Mỗi bức ảnh gửi vào `ai-face-service` phải đi qua chuỗi xử lý khoa học sau:

| Bước | Hàm xử lý (`app/main.py`) | Cơ chế kỹ thuật & Ngưỡng thực tế | Mục đích |
|---|---|---|---|
| **1. Kiểm tra chất lượng ảnh** | `check_image_quality` | • Độ phân giải tối thiểu **`48×48 px`**<br>• Độ sáng trung bình ảnh xám trong khoảng **`[15.0, 250.0]`** (loại ảnh quá tối hoặc lóa trắng)<br>• Độ sắc nét Laplacian variance **`>= 3.0`** | Chặn ảnh mờ, ngược sáng, che camera (`QUALITY_FAILED`) |
| **2. Kiểm tra Liveness (chống ảnh in / ảnh tĩnh)** | `check_liveness` | • Frontend chụp **3 frame liên tiếp cách nhau 120ms** khi nhân viên bấm chấm công<br>• Chuyển sang ảnh xám, tính hiệu tuyệt đối trung bình giữa các frame liên tiếp (`cv2.absdiff(a, b).mean()`)<br>• Yêu cầu `max_motion >= 0.25` (`FACE_LIVENESS_MOTION`) | Ngăn hành vi đưa ảnh in tĩnh hoặc màn hình đóng băng trước camera (`LIVENESS_FAILED`) |
| **3. Dò khuôn mặt đa tầng (4-Stage Detection)** | `extract_face_embedding` | • **Tầng 1:** YuNet trên ảnh gốc<br>• **Tầng 2:** Nếu chưa thấy mặt → chuẩn hóa ánh sáng bằng **CLAHE** trên kênh độ sáng `Y` (hệ màu YCrCb, `clipLimit=2.0, tileGridSize=8×8`) rồi chạy YuNet<br>• **Tầng 3:** Nếu ảnh lớn `> 640px` → thu nhỏ về cạnh lớn nhất `640px`, chạy YuNet rồi quy đổi ngược tọa độ bounding box & 5 landmark<br>• **Tầng 4 (Fallback verify):** Haar Cascade (`minSize=36×36`) hoặc center-crop → resize `112×112` → vẫn đưa qua **SFace** để vector luôn nằm đúng cùng không gian 128D | Đảm bảo độ ổn định cao dưới điều kiện ánh sáng văn phòng yếu hoặc camera điện thoại độ phân giải quá lớn |
| **4. Phát hiện khẩu trang / vật che (chỉ khi ĐĂNG KÝ)** | `check_face_uncovered` | • Dò mặt nghiêm ngặt bằng YuNet (`detect_primary_face`, không fallback)<br>• `alignCrop` về `112×112` (mắt `y≈51`, mũi `y≈72`, miệng `y≈92`)<br>• Lấy vùng tham chiếu **trán/giữa hai mắt** `[30:50, 36:76]` làm mẫu màu da cá nhân, so sánh với vùng **mũi-miệng-cằm** `[68:106, 30:82]` bằng **mặt nạ da YCrCb** (`Y>40, Cr∈[133,180], Cb∈[77,135]`) kết hợp khoảng cách màu cá nhân trong không gian **CIELAB** (`dist < 16.0`, `|ΔL| < 60`)<br>• Yêu cầu tỷ lệ điểm ảnh da vùng dưới **`>= 35%`** (`FACE_MASK_MIN_SKIN_RATIO = 0.35`) | Ngăn nhân viên đeo khẩu trang, che tay khi tạo hồ sơ mẫu; vẫn chịu được nhiều tông da và ánh sáng khác nhau mà vẫn loại khẩu trang trắng/đen/xám |
| **5. Trích xuất & Ghép đa góc (Enrollment)** | `enroll_face_json` | • Trích vector 128D cho ảnh chính diện (`frontal_image`) + tùy chọn góc trái (`left_image`) & góc phải (`right_image`)<br>• Nếu chỉ có 1 ảnh chính diện → tự tăng cường bằng ảnh lật ngang (`cv2.flip(img, 1)`) để cân bằng đối xứng ánh sáng/góc mặt<br>• Tính **trung bình cộng các vector** rồi chuẩn hóa L2 | Tạo vector mẫu đại diện bền vững trước thay đổi góc nghiêng nhẹ và ánh sáng |

### 3. Toán Học So Khớp Cosine, Hiệu Chuẩn Điểm & Phát Hiện Chấm Công Hộ

1. **Độ tương đồng Cosine gốc (`raw_score`):**
   Vì hai vector 128D đã được chuẩn hóa L2, độ tương đồng cosine chính là tích vô hướng:
   $$\text{raw\_score} = \mathbf{v}_{\text{query}} \cdot \mathbf{v}_{\text{enrolled}} \in [-1, 1]$$
2. **Hiệu chuẩn sang thang phần trăm nghiệp vụ (`calibrate_sface_score`):**
   Theo tài liệu chính thức của OpenCV `cv::FaceRecognizerSF::FR_COSINE`, ngưỡng cùng một người là **`0.363`**. Để HR dễ hiểu và cấu hình trực quan bằng thang phần trăm trên Rule Engine (mặc định **`85%`**), hệ thống ánh xạ phi tuyến:
   - $\text{raw\_score} \ge 0.363 \implies \text{confidence} \in [0.85, 0.999]$ (trong đó $0.363 \to 85\%$, $0.75 \to 98\%$, $1.0 \to 99.9\%$).
   - $0 < \text{raw\_score} < 0.363 \implies \text{confidence} \in [0.20, 0.84]$ (không đạt).
   - $\text{raw\_score} \le 0 \implies \text{confidence} \in [0.00, 0.20]$.
   - Ngưỡng đạt `similarity_threshold` được Core Service đọc động từ Rule Engine (`attendance_security.face_match_threshold / 100.0`, mặc định `0.85`) và truyền vào từng lần gọi.
3. **Cơ chế Chống Dò Danh Tính & Phát Hiện Chấm Công Hộ (`PROXY_PUNCH_DETECTED`):**
   - **Phân quyền gọi AI (`authorize_face_caller`):**
     - Nếu người dùng thường gọi trực tiếp bằng Bearer JWT (AI tự xác thực chữ ký HS512 + `typ="access"` + hạn `exp`), hệ thống **ép đối chiếu 1:1 duy nhất với mã nhân viên `ec` trong token** — ngăn kẻ xấu gửi ảnh để dò danh tính đồng nghiệp.
     - Khi **Core Service** gọi nội bộ kèm `X-Internal-Token` (hoặc Admin/HR), AI chạy song song đối chiếu **1:1** với tài khoản đang đăng nhập và **1:N** với toàn bộ hồ sơ đang kích hoạt:
       - **Khớp chính chủ (`expected_conf >= threshold`):** Trả về `is_matched = true`.
       - **Bắt quả tang Chấm công hộ:** Nếu mặt KHÔNG khớp chính chủ, NHƯNG khớp mạnh với một nhân viên khác (`best_conf >= threshold` **và** `best_conf > expected_conf + 0.10`) → trả về **`is_proxy_punch_detected = true`**, `error_code = "PROXY_PUNCH_DETECTED"`, chỉ rõ khuôn mặt đó khớp với ai để chặn và ghi vết kiểm toán!
       - **Chưa đạt ngưỡng:** Trả về `FACE_NOT_MATCHED` kèm % tương đồng thực tế để nhân viên căn lại góc máy.

### 4. Luồng Đăng Ký 2 Bước (Duyệt 4 Mắt) & Quyền Riêng Tư Sinh Trắc Học

```mermaid
sequenceDiagram
    actor NV as Nhân viên (Browser)
    participant Core as Core Service (Spring Boot)
    participant AI as AI Face Service (FastAPI)
    participant PG as PostgreSQL (pgvector)
    actor HR as HR / Admin (Người khác)

    NV->>Core: POST /api/v1/auth/enroll-face (frontal/left/right + consent=true)
    Core->>AI: POST /api/v1/face/enroll-json [X-Internal-Token]
    AI->>AI: Quality Gate + YuNet + Mask Check (≥35% da) + SFace 128D
    AI-->>Core: { status: "EXTRACTED", embedding: [128 floats] } (KHÔNG kích hoạt)
    Core->>PG: Lưu face_enrollment_requests (status='pending', ảnh tạm, embedding_json)
    Core->>HR: Gửi thông báo FACE_ENROLLMENT_SUBMITTED + ghi AuditLog

    HR->>Core: Xem ảnh trên màn /admin/face-enrollments → Bấm "Duyệt"
    Core->>Core: Kiểm tra 4 mắt (reviewer != applicant)
    Core->>AI: POST /internal/face/identity/activate [X-Internal-Token]
    AI->>PG: Lưu face_profiles (embedding 128D đệm 0 → vector(512), status='active')
    AI->>PG: UPDATE users SET face_enrolled = TRUE
    AI->>AI: Đồng bộ SQLite cache & RAM employee_db
    AI-->>Core: { status: "ACTIVE" }
    Core->>PG: Đổi request → 'approved' & XÓA SẠCH ảnh thô (frontal/left/right = NULL)
    Core->>NV: Gửi thông báo FACE_ENROLLMENT_APPROVED + ghi AuditLog
```

**5 Cam kết Bảo mật & Quyền riêng tư dữ liệu sinh trắc học:**
1. **Bắt buộc đồng ý rõ ràng (Explicit Consent):** Phải tick đồng ý (`consent = true`), lưu mốc thời gian `consent_at`.
2. **Không lưu trữ ảnh thô dài hạn:** Ảnh chụp chỉ tồn tại tạm thời trong bảng `face_enrollment_requests` ở trạng thái `pending` để HR đối chiếu bằng mắt; ngay khi HR bấm **Duyệt**, **Từ chối**, hoặc khi NV gửi yêu cầu mới thay thế (`superseded`), toàn bộ ảnh thô bị **xóa về `NULL`**. Ảnh chụp lúc chấm công hằng ngày chỉ xử lý trên RAM, **không bao giờ lưu ra đĩa hay DB**.
3. **Nguyên tắc 4 mắt (Separation of Duties):** HR/Admin **không thể tự duyệt** khuôn mặt của chính mình (`requireDifferentReviewer`).
4. **Lưu trữ đồng bộ 3 tầng:** PostgreSQL `pgvector` (`face_profiles.embedding` kiểu `vector(512)` — 128D thật + 384 số `0` đệm) là nguồn chuẩn duy nhất (Single Source of Truth) để triển khai nhiều máy/đổi máy không mất dữ liệu; đồng bộ cache vào SQLite + RAM khi khởi động giúp tốc độ đối chiếu tính bằng mili-giây.
5. **Quyền tự xóa hồ sơ:** Nhân viên (hoặc HR) có thể đặt lại/xóa hồ sơ khuôn mặt bất cứ lúc nào (`DELETE /auth/face-profile/{code}`), hệ thống xóa đồng thời trên SQLite, RAM và chuyển `face_profiles.status = 'reset'` trên PostgreSQL.

### 5. Pipeline Chấm Công 5 Lớp Chạy Song Song (`AttendanceServiceImpl`)

Khi nhân viên bấm nút **VÀO** / **RA** trên màn `/attendance/checkin`, Frontend chụp 3 frame liveness + lấy tọa độ GPS + đính kèm `deviceKey` & `hardwareFingerprint` gửi về `POST /api/v1/attendance/check-in`. Core Service **luôn lấy danh tính từ JWT, giờ từ Server (UTC+7), IP từ kết nối mạng thật** (chỉ đọc `X-Forwarded-For` nếu đi qua proxy nội bộ tin cậy), **từ chối thẳng chấm công offline** (`OFFLINE_NOT_SUPPORTED`), và đánh giá **đồng thời cả 5 lớp** (tất cả đều phải đạt mới ghi nhận công — không có ngoại lệ "ghi công gắn cờ"):

```mermaid
flowchart LR
    Punch["Nhân viên bấm VÀO / RA\n(1 chạm · 3 frame + GPS + deviceKey)"] --> Core["Core Service\nĐọc JWT + Giờ Server + IP Thật"]
    Core --> L1["Lớp 1: THIẾT BỊ\n• deviceKey đã đăng ký & duyệt\n• Tối đa 2 máy (máy 3 HR duyệt)\n• Kiểm tra hardwareFingerprint"]
    Core --> L2["Lớp 2: MẠNG NỘI BỘ\n• IP Server khớp dải văn phòng\n• Hoặc Wi-Fi BSSID\n• (Miễn nếu có đơn WFH duyệt)"]
    Core --> L3["Lớp 3: VỊ TRÍ GPS\n• Haversine ≤ 150m (50–5000m)\n• Sai số GPS ≤ 100m\n• (Miễn nếu có đơn WFH duyệt)"]
    Core --> L4["Lớp 4: CA LÀM VIỆC\n• ShiftResolver theo độ ưu tiên\n• Đúng khung giờ ca / ca linh hoạt\n• Quên check-in vẫn cho ghi check-out (INCOMPLETE)"]
    Core --> L5["Lớp 5: KHUÔN MẶT AI\n• YuNet + SFace 128D (ngưỡng 85%)\n• Liveness 3 frame (≥ 0.25)\n• Bắt chấm công hộ 1:N\n• (KHÔNG miễn khi WFH!)"]
    L1 & L2 & L3 & L4 & L5 --> Gate{"Cả 5 lớp\nđều PASS?"}
    Gate -- "Có" --> Save["Ghi attendance_logs\n(1 dòng/NV/ngày)\nLưu điểm khớp, khoảng cách GPS, shift_id"]
    Gate -- "Không" --> Block["CHẶN & Trả về chi tiết\nTừng lớp xanh/đỏ + Hướng dẫn khắc phục"]
```

**Định danh Thiết bị Thông minh (`deviceIdentity.ts`):**
- `deviceKey`: Chuỗi ngẫu nhiên 128-bit `dev-<32 hex>` lưu song song ở `localStorage` + Cookie 1 năm (tự phục hồi nếu 1 bên bị xóa), khắc phục việc trình duyệt đổi User-Agent sau cập nhật.
- `hardwareFingerprint`: Mã băm 64-bit `hw-<16 hex>` từ độ phân giải màn hình, múi giờ, CPU cores, RAM, WebGL GPU renderer — dùng để gắn cờ cảnh báo `hardware_mismatch_at` cho HR (ghi Audit Log) nếu phát hiện chuyển cookie sang máy khác mà không chặn nhầm người dùng nâng cấp trình duyệt.

### 6. Ghi Chú Kỹ Thuật Quan Trọng Khi Trả Lời Q&A (Đối Chiếu Code Thật vs Tài Liệu Cũ)
Để tránh bị "hớ" trước BGK kỹ thuật, cần nắm chắc 4 điểm thực tế của bản `main` hiện tại:
1. **Không còn chấm công Offline:** Đã chủ động loại bỏ khỏi code (`OFFLINE_NOT_SUPPORTED`) vì dữ liệu client gửi sau không kiểm chứng được và ảnh hưởng trực tiếp bảng lương; nhân viên mất mạng sẽ tạo đơn **Bổ sung công** có kiểm soát.
2. **WebAuthn / Passkey tách riêng khỏi Chấm công:** Từ bản `V47`, Passkey chỉ phục vụ **Đăng nhập không mật khẩu** (Touch ID / Face ID / Windows Hello), không chiếm hạn mức 2 thiết bị chấm công.
3. **Liveness thực tế là chuyển động giữa 3 frame liên tiếp** (`cv2.absdiff`, ngưỡng `0.25`) chạy trên server Python — nhẹ, nhanh (< 4s tổng toàn luồng), không cần chớp mắt phức tạp hay tải model nặng trên trình duyệt điện thoại.
4. **Hồ sơ khuôn mặt trên UI mặc định đăng ký 1 góc chính diện** (backend & AI đã hỗ trợ sẵn ghép trung bình 3 góc `frontal` + `left` + `right`, hoặc tự lật ngang mirror flip khi chụp 1 góc).
